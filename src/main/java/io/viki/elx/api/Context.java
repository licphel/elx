package io.viki.elx.api;

import io.viki.elx.lib.NativeCall;
import io.viki.elx.lib.SourceResolver;

import io.viki.elx.compile.Compiler;
import io.viki.elx.lib.ValueSpan;
import io.viki.elx.lib.SymbolTable;
import io.viki.elx.memory.Slot;
import io.viki.elx.memory.Memory;
import io.viki.elx.memory.JavaMemory;
import io.viki.elx.memory.Arena;
import io.viki.elx.memory.ElxHeap;
import io.viki.elx.memory.ExtHeap;
import io.viki.elx.memory.JavaRegs;
import io.viki.elx.memory.HeapRoot;
import io.viki.elx.memory.PinMode;
import io.viki.elx.vm.CallFrame;
import io.viki.elx.vm.VM;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;

/**
 * Owns one ELX runtime, its globals, module cache, managed heap, and host adapters.
 * Compile source into a reusable {@link CompiledScript}, execute it for an owned {@link Result},
 * and retain script values with {@link Pin}. Closing the Context invalidates all dependent
 * handles; close Results, Pins, and Cursors before the Context whenever possible.
 *
 * <p>A Context and its handles are thread-confined. Synchronous script-to-host-to-script
 * reentry on the same thread is supported. Independent Contexts have separate globals and heaps;
 * a Pin cannot cross that boundary. Publish a CompiledScript or immutable library definitions
 * when sharing code between Contexts.</p>
 */
public final class Context implements AutoCloseable {
  private final Memory memory = new JavaMemory();
  private final Arena arena = new Arena(memory);
  private final ElxHeap heap = new ElxHeap(arena);
  private final ExtHeap external = new ExtHeap(heap);
  private final JavaRegs registers = new JavaRegs(arena);
  private final VM vm = new VM(heap, external, registers);
  private final Compiler compiler = new Compiler();
  private final HostAdapters adapters = new HostAdapters();
  private final Containers containers = new Containers(this);
  private final Map<String, HostFunction> natives = new LinkedHashMap<>();
  private SymbolTable symbols = new SymbolTable();
  // Keep a bounded set of cleared scalar slots for nested callbacks and their results.
  private static final int MAX_SPARE_CELLS = 8;
  private final ArrayDeque<HeapRoot> spareCells = new ArrayDeque<>(MAX_SPARE_CELLS);
  // Cache only short field names, never their values or table positions.
  private static final int KEY_CACHE_SIZE = 32;
  private static final int MAX_KEY_LENGTH = 64;
  private final @Nullable String[] keys = new String[KEY_CACHE_SIZE];
  private final @Nullable HeapRoot[] keyRoots = new HeapRoot[KEY_CACHE_SIZE];
  private boolean closed;

  private Context() {
    vm.hostContext(this);
  }

  /**
   * Creates an independent runtime with the standard built-ins available.
   * The caller owns the Context and must close it after all script work has finished.
   *
   * @return new thread-confined runtime
   */
  public static Context open() {
    return new Context();
  }

  /**
   * Returns the factory for managed tables and lists owned by this Context.
   * Each container produced by the factory has an independent, caller-owned Pin.
   *
   * @return container factory
   * @throws IllegalStateException if this Context is closed
   */
  public Containers containers() {
    ensureOpen();
    return containers;
  }

  /**
   * Imports one Java value and retains it independently of globals or a result list.
   * Java null becomes ELX null; {@link VoidValue#INSTANCE} becomes void. Passing a Pin copies
   * its value without transferring ownership and requires that it belongs to this Context.
   *
   * @param value Java value or same-Context Pin, possibly null
   * @return caller-owned Pin, including for primitives, void, and null
   * @throws IllegalArgumentException if a supplied Pin belongs to another Context
   */
  public Pin value(@Nullable Object value) {
    ValueCells values = capture(new @Nullable Object[]{value});
    return new Pin(values);
  }

  /**
   * Compiles a script using the current installed native definitions and a synthetic source name.
   * Compilation does not execute the script or change its globals.
   *
   * @param source ELX script source
   * @return immutable code reusable by independent Contexts
   * @throws CompileException if preprocessing or parsing fails
   */
  public CompiledScript compile(String source) {
    return compile("<script>", source);
  }

  /**
   * Compiles a script with a source name used in diagnostics and stack traces.
   * The current Library functions can satisfy compile-time native declarations.
   *
   * @param sourceName diagnostic source name
   * @param source complete ELX script
   * @return immutable compiled code, without live heap values
   * @throws CompileException if preprocessing or parsing fails
   */
  public CompiledScript compile(String sourceName, String source) {
    ensureOpen();
    return new CompiledScript(compiler.compile(sourceName, source, symbols));
  }

  /**
   * Compiles trusted generated glue with access to reserved underscore-prefixed names.
   * Ordinary user source should use {@link #compile(String, String)}. This entry point changes
   * name validation, not the privileges of code once it executes.
   *
   * @param sourceName diagnostic source name
   * @param source trusted host-generated source
   * @return immutable compiled code
   * @throws CompileException if preprocessing or parsing fails
   */
  public CompiledScript compileHost(String sourceName, String source) {
    ensureOpen();
    return new CompiledScript(compiler.compileInternal(sourceName, source, symbols));
  }

  /**
   * Compiles and immediately executes source in this Context's existing global environment.
   * The caller owns the returned snapshot even when the script returns zero values.
   *
   * @param source ELX script source
   * @return owned results that remain valid across later invocations
   * @throws CompileException if the source cannot be compiled
   */
  public Result eval(String source) {
    return execute(compile(source));
  }

  /**
   * Executes compiled code without top-level arguments, sharing this Context's globals.
   * Existing global mutations remain visible to subsequent invocations.
   *
   * @param script reusable compiled code
   * @return caller-owned return snapshot
   */
  public Result execute(CompiledScript script) {
    return execute(script, Call.of());
  }

  /**
   * Executes compiled code with positional arguments and captures its complete return list.
   * The argument packet and any supplied Pins remain caller-owned. Named arguments require a
   * function signature and therefore cannot be supplied to a top-level script.
   *
   * @param script reusable compiled code
   * @param arguments open positional argument packet
   * @return caller-owned snapshot of zero to sixteen returned values
   * @throws IllegalArgumentException if named arguments or foreign-Context Pins are supplied
   * @throws IllegalStateException if the Context or arguments are closed
   */
  public Result execute(CompiledScript script, Call arguments) {
    arguments.ensureOpen();
    if (!arguments.named.isEmpty()) {
      throw new IllegalArgumentException("Top-level scripts do not declare named parameters");
    }
    try (NativeCall frame = runtime().call(arguments.size())) {
      arguments.copyTo(this, frame);
      return new Result(capture(frame.invoke(script.image)));
    }
  }

  /**
   * Retains the current value of a global, including void when the name is absent.
   * The Pin is a snapshot of the value, not a live binding: replacing the global does not replace it.
   *
   * @param name global variable name
   * @return independently owned Pin
   */
  public Pin pin(String name) {
    try (NativeCall frame = runtime().call(1)) {
      vm.getGlobal(name, CallFrame.address(frame, 0));
      return pin(frame, 0);
    }
  }

  /**
   * Exports a global as a Java value, or an independently owned Pin for an internal object.
   * A missing global exports {@link VoidValue#INSTANCE}; explicit null exports Java null.
   *
   * @param name global variable name
   * @return exported scalar, host object, null, void sentinel, or caller-owned Pin
   */
  public @Nullable Object get(String name) {
    try (Pin pin = pin(name)) {
      return pin.get();
    }
  }

  /**
   * Imports a Java value into the global environment, replacing any existing binding.
   * Passing a Pin preserves language object identity without transferring that Pin's ownership.
   *
   * @param name global variable name
   * @param value imported value or same-Context Pin, possibly null
   * @throws IllegalArgumentException if a supplied Pin belongs to another Context
   */
  public void set(String name, @Nullable Object value) {
    try (NativeCall frame = runtime().call(1)) {
      write(frame, 0, value);
      vm.setGlobal(name, CallFrame.address(frame, 0));
    }
  }

  /**
   * Retains the live global table also exposed as env inside scripts.
   * Mutating this table changes the Context's global bindings.
   *
   * @return caller-owned Pin to the global table
   */
  public Pin globals() {
    try (NativeCall frame = runtime().call(1)) {
      frame.set(0, Type.TABLE, vm.globals());
      return pin(frame, 0);
    }
  }

  /**
   * Looks up and invokes the current value of a global using normal language call semantics.
   * Use a retained function Pin when later global replacement should not affect the call target.
   *
   * @param function global name of the callable value
   * @param arguments caller-owned argument packet
   * @return caller-owned return snapshot
   */
  public Result call(String function, Call arguments) {
    ensureOpen();
    arguments.ensureOpen();
    if (arguments.named.isEmpty()) {
      try (NativeCall frame = vm.call(arguments.size())) {
        arguments.copyTo(this, frame);
        return new Result(capture(frame.invoke(function)));
      }
    }
    try (Pin callable = pin(function)) {
      return callable.call(arguments);
    }
  }

  /**
   * Copies a Library's current bindings into globals and records its functions for native linking.
   * Installation accumulates definitions from previous libraries and replaces matching global names.
   * Later changes to the Library builder do not affect this Context until installed again.
   * Referenced Java objects and callback state are shared rather than cloned.
   *
   * @param library definitions to install; must not contain Context-local Pins
   * @throws IllegalStateException if this Context is closed
   */
  public void install(Library library) {
    ensureOpen();
    library.definitions.forEach(this::set);
    library.definitions.forEach((name, value) -> {
      if (value instanceof HostFunction function) natives.put(name, function);
      else natives.remove(name);
    });
    symbols = new SymbolTable();
    natives.forEach((name, function) -> symbols.function(name, new NativeBinding(function)));
  }

  /**
   * Selects the synchronous text sink used by print and formatting output.
   * The sink receives already formatted fragments, including any language-requested newlines.
   *
   * @param output consumer invoked on this Context's thread
   */
  public void output(Consumer<String> output) {
    runtime().output(output);
  }

  /**
   * Limits interpreter instructions for each outermost invocation, including synchronous reentry.
   * The limit is checked at interpreter safe points and does not time-limit Java callbacks.
   *
   * @param instructions positive instruction budget
   * @throws IllegalArgumentException if the limit is not positive
   */
  public void budget(long instructions) {
    runtime().budget(instructions);
  }

  /**
   * Runs managed garbage collection with pressure, allowing weak roots to be reclaimed.
   * Open API Pins and Results remain strong roots. Host GC hooks run synchronously on this thread;
   * Java garbage collection and external resource ownership remain separate.
   */
  public void collect() {
    runtime().collect(true);
  }

  /**
   * Sets the base directory for subsequent filesystem module lookups.
   * Already cached modules retain their current values until explicitly unloaded.
   *
   * @param directory base directory; relative paths use the Java working directory
   */
  public void moduleDirectory(Path directory) {
    runtime().modules().directory(directory);
  }

  /**
   * Appends a source resolver in registration order, before ordinary filesystem lookup.
   * Bundled standard libraries keep priority. Returning null delegates to the next resolver.
   * Changing resolvers does not replace already cached modules.
   *
   * @param resolver callback retained for the lifetime of this Context
   */
  public void moduleResolver(ModuleResolver resolver) {
    runtime().modules().addHandler(name -> {
      String source = resolver.resolve(name);
      return source == null ? null : new SourceResolver.Source(name, source);
    });
  }

  /**
   * Loads and caches a module using the same rules as script require.
   * The first returned value is the module value; a module returning no values yields true.
   * Circular requires are rejected. The returned Pin owns its retention separately from the cache.
   *
   * @param name module name, optionally ending in .elx
   * @return caller-owned Pin to the cached module value
   * @throws IllegalStateException if a circular load is detected
   * @throws java.io.UncheckedIOException if no module source can be read
   */
  public Pin require(String name) {
    try (NativeCall frame = runtime().call(1)) {
      vm.modules().require(name, CallFrame.address(frame, 0));
      return pin(frame, 0);
    }
  }

  /**
   * Removes a module from the cache so that a later require reloads its source.
   * Previously acquired Pins and references remain valid while independently retained.
   *
   * @param name exact module cache key used by require
   * @throws IllegalStateException if that module is currently loading
   */
  public void unload(String name) {
    runtime().modules().unload(name);
  }

  HeapRoot acquireCells(int size) {
    ensureOpen();
    if (size == 1 && !spareCells.isEmpty()) {
      return spareCells.pop();
    }
    long address = heap.allocate(ElxHeap.Layout.VALUES, Math.max(1, size));
    return heap.pin(address, PinMode.STRONG);
  }

  void releaseCells(HeapRoot root, int size) {
    if (!closed && size == 1 && spareCells.size() < MAX_SPARE_CELLS) {
      Slot.write(memory, root.address(), Type.VOID, 0);
      spareCells.push(root);
    } else {
      root.close();
    }
  }

  Result invoke(Pin callable, Call arguments) {
    ensureOwner(callable);
    arguments.ensureOpen();
    int count = arguments.size() + arguments.named.size();
    try (NativeCall target = vm.call(1);
         NativeCall frame = vm.call(count)) {
      callable.value.copyTo(0, target, 0);
      arguments.copyTo(this, frame);
      ValueSpan results;
      if (arguments.named.isEmpty()) {
        results = frame.invoke(target, 0);
      } else {
        results = ((CallFrame) frame).invokeNamed(target, 0, arguments.named.keySet().stream().toList());
      }
      return new Result(capture(results));
    }
  }

  ValueCells capture(ValueSpan source) {
    return capture(source, 0);
  }

  private ValueCells capture(ValueSpan source, int skip) {
    ValueCells values = new ValueCells(this, source.size() - skip);
    try {
      for (int i = 0; i < values.size; i++) {
        Slot.write(runtime().memory(), values.address(i), source.type(i + skip), source.bits(i + skip));
      }
      return values;
    } catch (RuntimeException | Error failure) {
      values.close();
      throw failure;
    }
  }

  ValueCells capture(@Nullable Object[] source) {
    ValueCells values = new ValueCells(this, source.length);
    try {
      for (int i = 0; i < source.length; i++) values.write(i, source[i]);
      return values;
    } catch (RuntimeException | Error failure) {
      values.close();
      throw failure;
    }
  }

  Pin pin(ValueSpan source, int index) {
    ValueCells values = new ValueCells(this, 1);
    try {
      Slot.write(runtime().memory(), values.address(0), source.type(index), source.bits(index));
      return new Pin(values);
    } catch (RuntimeException | Error failure) {
      values.close();
      throw failure;
    }
  }

  void writeKey(ValueSpan destination, int index, @Nullable Object key) {
    if (!(key instanceof String name) || name.length() > MAX_KEY_LENGTH) {
      write(destination, index, key);
      return;
    }
    int slot = name.hashCode() & (KEY_CACHE_SIZE - 1);
    HeapRoot root = keyRoots[slot];
    if (root == null || !name.equals(keys[slot])) {
      HeapRoot replacement = heap.pin(heap.importString(name), PinMode.STRONG);
      if (root != null) root.close();
      keyRoots[slot] = replacement;
      keys[slot] = name;
      root = replacement;
    }
    destination.set(index, Type.STRING, root.address());
  }

  void write(ValueSpan destination, int index, @Nullable Object value) {
    write(CallFrame.address(destination, index), value);
  }

  void write(long destination, @Nullable Object value) {
    if (value instanceof Pin pin) {
      ensureOwner(pin);
      Slot.copy(runtime().memory(), destination, pin.value.address(0), 1);
    } else if (value == VoidValue.INSTANCE) {
      Slot.write(runtime().memory(), destination, Type.VOID, 0);
    } else if (value instanceof HostFunction function) {
      runtime().external().importJava(destination,
          adapters.get(function, () -> new FunctionAdapter(this, function)));
    } else if (value instanceof HostObject object) {
      runtime().external().importJava(destination,
          adapters.get(object, () -> new ObjectAdapter(this, object)));
    } else {
      runtime().external().importJava(destination, value);
    }
  }

  @Nullable Object exportHost(@Nullable Object value) {
    if (value instanceof FunctionAdapter function) return function.function;
    if (value instanceof ObjectAdapter object) return object.object;
    return value;
  }

  void dispatch(HostFunction function, NativeCall incoming) {
    dispatch(function, incoming, 0);
  }

  void dispatch(HostFunction function, NativeCall incoming, int skip) {
    try (Call call = Call.incoming(capture(incoming, skip))) {
      function.invoke(call);
      ValueCells returned = call.returned();
      if (returned != null) {
        for (int i = 0; i < returned.size; i++) {
          long address = returned.address(i);
          incoming.r(Slot.type(runtime().memory(), address), Slot.bits(runtime().memory(), address));
        }
      }
    }
  }

  void ensureOwner(Pin pin) {
    ensureOpen();
    if (pin.value.owner != this) throw new IllegalArgumentException("Pin belongs to another ELX Context");
    pin.value.ensureOpen();
  }

  void ensureOpen() {
    if (closed) throw new IllegalStateException("ELX Context is closed");
  }

  boolean isOpen() {
    return !closed;
  }

  VM runtime() {
    ensureOpen();
    return vm;
  }

  @Override
  public void close() {
    if (closed) return;
    vm.close();
    while (!spareCells.isEmpty()) spareCells.pop().close();
    for (HeapRoot root : keyRoots) {
      if (root != null) root.close();
    }
    external.close();
    registers.close();
    heap.close();
    memory.close();
    closed = true;
  }
}
