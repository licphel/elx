package io.viki.elx.vm;

import io.viki.elx.api.Type;
import io.viki.elx.asm.Prototype;
import io.viki.elx.lib.NativeCall;
import io.viki.elx.lib.ValueSpan;
import io.viki.elx.memory.ElxHeap;
import io.viki.elx.memory.Memory;
import io.viki.elx.memory.Slot;
import io.viki.elx.value.ContOp;
import io.viki.elx.value.ValueOperations;
import java.util.ArrayList;
import java.util.List;
import io.viki.elx.asm.CallSite;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Internal invocation state. Owns temporary roots; all storage access uses Slot. Thread-confined. */
public final class CallFrame implements NativeCall {
  private final VM owner;
  private final ArrayList<CallFrame> scratch = new ArrayList<>();
  private long base;
  private long outputs;
  private int count;
  private int capacity;
  private int returned;
  private boolean ownsFrame;
  private boolean closed;
  private @Nullable CallFrame resultView;
  private @Nullable CallFrame parent;

  CallFrame(VM owner) {
    this.owner = owner;
  }

  static CallFrame open(VM owner, int count, int capacity) {
    if (count < 0) throw new IllegalArgumentException("Negative call argument count: " + count);
    CallFrame frame = new CallFrame(owner);
    long base = owner.enterCallFrame(Math.max(1, count) + capacity);
    frame.reset(base, count, base + Math.max(1, count) * (long) Slot.SIZE, capacity);
    frame.ownsFrame = true;
    return frame;
  }

  void reset(long base, int count, long outputs, int capacity) {
    this.base = base;
    this.count = count;
    this.outputs = outputs;
    this.capacity = capacity;
    returned = 0;
    closed = false;
  }

  private void ensureOpen() {
    if (closed || parent != null && parent.closed) throw new IllegalStateException("NativeCall frame is closed");
  }

  /**
   * Recovers the owning VM for an internal borrowed span and verifies its lifetime.
   *
   * @param span live ELX-supplied span
   * @return owning interpreter
   * @throws IllegalArgumentException if the span is not an ELX frame
   * @throws IllegalStateException if the frame is closed
   */
  public static VM vm(ValueSpan span) {
    if (!(span instanceof CallFrame frame)) throw new IllegalArgumentException("ValueSpan was not supplied by ELX");
    frame.ensureOpen();
    return frame.owner;
  }

  /**
   * Resolves a bounds-checked internal slot address while the borrowed frame is live.
   * The address must not outlive the frame or be exposed through the public Java API.
   *
   * @param span live ELX frame
   * @param index zero-based slot index
   * @return internal slot address
   * @throws IndexOutOfBoundsException if the index is outside the frame
   */
  public static long address(ValueSpan span, int index) {
    CallFrame frame = (CallFrame) span;
    frame.ensureOpen();
    return Slot.address(frame.base, Objects.checkIndex(index, frame.count));
  }

  /**
   * Obtains the memory backing a live internal frame.
   *
   * @param span live ELX frame
   * @return owning VM memory
   */
  public static Memory memory(ValueSpan span) { return vm(span).memory(); }
  /**
   * Obtains the managed heap associated with a live internal frame.
   *
   * @param span live ELX frame
   * @return owning VM heap
   */
  public static ElxHeap heap(ValueSpan span) { return vm(span).heap(); }

  /**
   * Rejects cross-VM slot operations before either payload can be interpreted.
   *
   * @param left first live span
   * @param right second live span
   * @throws IllegalArgumentException if the spans belong to different VMs
   */
  public static void same(ValueSpan left, ValueSpan right) {
    if (vm(left) != vm(right)) throw new IllegalArgumentException("Spans belong to different ELX VMs");
  }

  @Override public int size() { ensureOpen(); return count; }
  @Override public Type type(int index) { return Slot.type(owner.memory(), address(this, index)); }
  @Override public long bits(int index) { return Slot.bits(owner.memory(), address(this, index)); }
  @Override public void set(int index, Type type, long bits) { Slot.write(owner.memory(), address(this, index), type, bits); }
  @Override public @Nullable Object o(int index) { return owner.external().exportValue(address(this, index)); }
  @Override public void setObject(int index, @Nullable Object value) { owner.external().importJava(address(this, index), value); }
  @Override public ValueOperations operations() { ensureOpen(); return owner.operations(); }
  @Override public ContOp containers() { ensureOpen(); return owner.containers(); }

  @Override public String s(int index) {
    if (type(index) == Type.VOID) return "";
    if (type(index) != Type.STRING) throw new IllegalArgumentException("Argument " + index + " must be STRING");
    return owner.heap().strings().text(bits(index));
  }

  @Override public void setString(int index, String value) {
    set(index, Type.STRING, owner.heap().strings().importJava(value));
  }

  @Override public void copy(int index, ValueSpan source, int sourceIndex) {
    same(this, source);
    Slot.copy(owner.memory(), address(this, index), address(source, sourceIndex), 1);
  }

  @Override public void r(Type type, long bits) {
    ensureOpen();
    if (returned >= MAX_RESULTS) throw new IllegalStateException("An ELX function may return at most sixteen values");
    if (returned < capacity) Slot.write(owner.memory(), Slot.address(outputs, returned), type, bits);
    returned++;
  }

  @Override public void rs(String value) { r(Type.STRING, owner.heap().strings().importJava(value)); }

  @Override public void ro(@Nullable Object value) {
    ensureOpen();
    if (returned >= MAX_RESULTS) throw new IllegalStateException("An ELX function may return at most sixteen values");
    if (returned < capacity) owner.external().importJava(Slot.address(outputs, returned), value);
    returned++;
  }

  @Override public int returnedCount() { ensureOpen(); return returned; }

  @Override public ValueSpan scratch(int size) {
    ensureOpen();
    CallFrame child = open(owner, size, 0);
    scratch.add(child);
    return child;
  }

  @Override public void rvalue(ValueSpan source, int index) {
    same(this, source);
    r(source.type(index), source.bits(index));
  }

  @Override public ValueSpan invoke(String function) {
    ensureOpen();
    try (CallFrame callable = open(owner, 1, 0)) {
      owner.getGlobal(function, callable.base);
      return invoke(callable, 0);
    }
  }

  @Override public ValueSpan invoke(Prototype image) {
    ensureOpen();
    returned = Math.min(owner.execute(image, count == 0 ? 0 : base, count), capacity);
    Slot.copy(owner.memory(), outputs, owner.results(), returned);
    return results();
  }

  @Override public ValueSpan invoke(ValueSpan callable, int index) {
    ensureOpen();
    same(this, callable);
    returned = owner.callSynchronously(address(callable, index), count == 0 ? 0 : base, count, outputs, capacity);
    return results();
  }

  /**
   * Calls a script function through the ordinary signature binder using positional and named inputs.
   * The final inputs correspond to names in iteration order; preceding inputs are positional.
   *
   * @param callable same-VM span containing the target
   * @param index callable slot index
   * @param names names corresponding to the trailing input slots
   * @return borrowed results valid until frame reuse or close
   */
  public ValueSpan invokeNamed(ValueSpan callable, int index, List<String> names) {
    ensureOpen();
    same(this, callable);
    int positional = count - names.size();
    List<String> allNames = new ArrayList<>(count);
    List<CallSite.ArgumentKind> kinds = new ArrayList<>(count);
    for (int i = 0; i < positional; i++) {
      allNames.add("");
      kinds.add(CallSite.ArgumentKind.POSITIONAL);
    }
    for (String name : names) {
      allNames.add(name);
      kinds.add(CallSite.ArgumentKind.NAMED);
    }
    returned = owner.namedCall(outputs, address(callable, index), base,
        new CallSite(allNames, kinds, capacity));
    return results();
  }

  private ValueSpan results() {
    CallFrame view = resultView;
    if (view == null) {
      view = new CallFrame(owner);
      view.parent = this;
      resultView = view;
    }
    view.reset(outputs, returned, 0, 0);
    return view;
  }

  @Override public void close() {
    if (closed) return;
    for (int i = scratch.size() - 1; i >= 0; i--) scratch.get(i).close();
    scratch.clear();
    if (resultView != null) resultView.closed = true;
    if (ownsFrame) owner.leaveCallFrame(base);
    closed = true;
    base = 0;
    count = 0;
    outputs = 0;
  }
}
