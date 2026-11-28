# Embedding ELX in Java

The Java integration API is `io.viki.elx.api`. A `Context` owns an independent runtime, including its globals, heap, module cache, and Java adapters. Compile source into a `CompiledScript`, execute it for a `Result`, and use `Pin` when a script value needs to survive beyond that result.

- [Setup and API boundary](#setup-and-api-boundary)
- [Compile and execute](#compile-and-execute)
- [Calls](#calls)
- [Values and ownership](#values-and-ownership)
- [Tables and lists](#tables-and-lists)
- [Java functions](#java-functions)
- [Java objects and metamethods](#java-objects-and-metamethods)
- [Libraries and native declarations](#libraries-and-native-declarations)
- [Modules](#modules)
- [Execution controls and failures](#execution-controls-and-failures)
- [Editor integration](#editor-integration)
- [Migration](java-api-migration.md)

## Setup and API boundary

ELX targets Java 17 and is distributed as a normal jar. Integrations use `io.viki.elx.api`. Compiler, bytecode, memory, native ABI, and interpreter packages remain implementation details whose public Java visibility enables cooperation inside ELX. There is no JPMS descriptor or runtime package-export restriction.

The public Context uses Java-backed storage. Internal tests of the native-memory backend use the Java 17 FFM incubator with `--add-modules=jdk.incubator.foreign --enable-native-access=ALL-UNNAMED`. Applications do not select heaps or allocate register frames through the embedding API. FastUtil is a runtime dependency; JSpecify supplies compile-time nullability annotations.

## Compile and execute

```java
import io.viki.elx.api.CompiledScript;
import io.viki.elx.api.Context;
import io.viki.elx.api.Result;

try (Context context = Context.open()) {
  CompiledScript script = context.compile("prices.elx", "return 6 * 7");
  try (Result result = context.execute(script)) {
    int total = result.getInt(0);
  }
}
```

`compile(sourceName, source)` uses the source name in diagnostics and script traces. Compilation does not execute the source. `execute` runs it in the Context's current global environment, so global assignments remain visible to subsequent executions. `eval(source)` combines compilation and execution.

`CompiledScript` contains code without live runtime values. It can be retained after its compiling Context closes, reused in another Context, and safely published between threads. Each executing Context supplies its own globals and heap. Native declarations bind Java callback definitions during compilation, so a compiled script may retain those callback objects. Shared callback state must be safe for the threads that execute it.

`compileHost(sourceName, source)` accepts reserved underscore-prefixed names for trusted generated glue. Ordinary application scripts use `compile`. Both paths execute with the same runtime capabilities.

A Context is thread-confined. Synchronous script → Java → script reentry on its owning thread is supported. Independent Contexts can execute on different threads. The runtime does not synchronize application callbacks or shared Java objects on their behalf.

## Calls

A named function declaration must execute before Java can find it in the Context's globals. Call its current global binding through `context.call(name, arguments)`, or retain a function Pin and invoke that exact value later.

```java
import io.viki.elx.api.Call;
import io.viki.elx.api.Pin;

try (Context context = Context.open()) {
  try (Result ignored = context.eval("function add(a, b, c=3) { return a+b+c }")) {
  }
  try (Pin add = context.pin("add");
       Call arguments = Call.of(1).named("c", 5).named("b", 2);
       Result result = add.call(arguments)) {
    int answer = result.getInt(0); // 8
  }
}
```

`Call.of(values...)` copies the argument array while retaining the Java object references. It leaves argument Pins owned by their caller. `named(name, value)` creates a new packet and leaves the original unchanged. An outgoing packet can be reused while it and its referenced Pins remain open. Named bindings are additional to `size()`, which counts positional arguments.

Named calls use script function parameter names and defaults. Duplicate assignments, unknown names, missing required parameters, and excess fixed-arity arguments raise binding errors. Named arguments require a script function signature; Java callbacks and top-level scripts accept positional arguments.

`Pin.call` uses language call semantics, including a table or host-object CALL hook. A function Pin keeps its original target if a later script replaces the global name. `context.call` resolves the current global each time.

## Values and ownership

### Conversion

| ELX value | Java export |
| --- | --- |
| `void` | `VoidValue.INSTANCE` |
| `null` | Java `null` |
| `bool` | `Boolean` |
| `byte`, `short`, `int`, `long` | `Byte`, `Short`, `Integer`, `Long` |
| `ubyte`, `ushort` | `Integer` |
| `uint` | `Long` with the unsigned magnitude |
| `ulong` | `Long` containing the original 64 bits |
| `float`, `double` | `Float`, `Double` |
| `string` | Java `String` |
| Imported Java object or callback | Original Java instance |
| Internal table, list, function, pointer | New independently owned `Pin` |

Importing Java null creates ELX null without allocating an external-object handle. Importing `VoidValue.INSTANCE` creates void. Java boxed primitives and strings use their corresponding language types. Passing a Pin copies its language value and preserves object identity. Ordinary Java collections remain external objects; use `context.containers()` to create ELX containers.

A missing global or table entry exports `VoidValue.INSTANCE`. A stored void value exports the same sentinel but still counts as a present table entry. `contains` distinguishes those cases. A Result with zero values, a Result containing one null, and a Result containing one void are three different outcomes.

`Result.type(index)` and `Pin.type()` report the original ELX type before Java conversion. This preserves information such as unsignedness when multiple language types share a Java wrapper.

### Typed reads

`getInt`, `getLong`, `getFloat`, `getDouble`, `getBoolean`, and `getString` perform strict Java boundary conversions:

- Integer getters accept integer wrappers. `getInt` additionally checks the signed 32-bit range. An exported ulong keeps its signed Java long bit pattern.
- Floating getters accept numeric values. `getFloat` follows Java's narrowing rules, including precision loss or overflow.
- Boolean and string getters require the corresponding type. They do not apply ELX truthiness or invoke a string hook.
- Null, void, and incompatible values raise `IllegalArgumentException`. Out-of-range integer narrowing raises `ArithmeticException`. Missing result indices raise `IndexOutOfBoundsException`.

Use `Result.format(index)` or `Pin.format()` for language formatting, including STR hooks. These operations can invoke script or host code.

### Retention and close

| Handle | Ownership |
| --- | --- |
| `Context` | Owns the runtime and invalidates dependent handles on close |
| `CompiledScript` | Immutable code; no close operation |
| `Result` | Owns roots for its complete returned-value snapshot |
| `Pin` | Owns a strong root for one value, including scalar/null/void values |
| `Cursor` | Owns table retention for a raw iteration |
| Outgoing `Call` | Owns its packet state; borrowed argument Pins remain caller-owned |
| Callback `Call` | Borrowed for the callback; the runtime closes it |

Use `result.pin(index)`, `context.pin(name)`, `context.value(javaValue)`, or `table.pin(key)` to acquire a Pin with explicit ownership. `Pin.retain()` creates another independently closable Pin. Closing a Result, a parent Pin, or a module-cache entry does not close Pins already acquired from it.

`Result.get(index)`, `Context.get(name)`, `Pin.get()`, `Pin.get(key)`, and cursor exports return a new Pin when the value is internal. That returned Pin needs closing. Prefer an explicit `pin` read when the result is known to be a managed object.

Closing a Pin releases its root, allowing collection when nothing else retains the value. It does not destroy shared script data or close an imported Java resource. Context close ends all value access. Handle close is idempotent, including after the Context has closed. Handles have no exposed scratch-window or LIFO close-order requirement.

A Pin belongs to one Context. Importing it into another Context is rejected before its payload is interpreted. To transfer data, explicitly export scalars or build a separate serialization/copy operation. Pinning a stack-location pointer retains its handle, while the pointed-to stack frame still obeys its own lifetime checks.

## Tables and lists

```java
try (Pin table = context.containers().table();
     Pin list = context.containers().list()) {
  table.set("name", "demo");
  table.set("nullable", null);
  list.append(10);
  list.append(20);
  table.set("items", list);
  context.set("settings", table);

  try (Pin items = table.pin("items")) {
    items.set(0, 12);
    int count = items.size();
  }
}
```

Tables use Java-exportable keys and values, including same-Context Pins. Lists use zero-based numeric indices. `set(index, value)` replaces an existing list element; `append(value)` extends the list. `size()` returns the list length or raw table entry count.

`get` and `set` follow language GET/SET semantics. `rawGet` and `rawSet` operate on tables while bypassing these hooks. `contains` and `remove` are also raw table operations. Assigning null or void stores an entry; `remove` removes its key.

`table.cursor()` returns a separately owned raw table iterator. Call `next()` before reading `key()`, `value()`, or `pinValue()`. Entry order is unspecified. Structural edits invalidate the iterator and raise `ConcurrentModificationException`. An internal key or value exported with `key()` or `value()` is another independently owned Pin. A cursor remains valid after the original table Pin closes, until it or its Context closes.

`Pin.isSame(other)` compares type and stored payload without calling EQ. Reference values compare identity, which is useful when traversing cycles. Both Pins must belong to the same Context.

## Java functions

```java
import io.viki.elx.api.Library;

Library library = Library.create().function("multiply", call -> {
  call.returns(call.getInt(0) * call.getInt(1));
});
context.install(library);
```

A `HostFunction` receives explicit positional arguments through a borrowed `Call`. It runs synchronously on the executing Context's thread. It may call back into that Context. Do not retain or close the Call.

`call.get(index)` follows the normal Java export rules. `call.pin(index)` retains any incoming value independently of the callback. Close acquired Pins after use, or retain them as explicitly owned application state.

`call.returns(values...)` replaces the entire result list and captures its values immediately. A temporary Pin can close after `returns` and before the Java callback exits. Calling `returns` twice leaves only the second list. Omitting `returns` yields zero results. Use `returns((Object) null)` for one explicit null and `returns(VoidValue.INSTANCE)` for one void. A callback can return at most `Call.MAX_RESULTS`, currently sixteen values.

A callback may pass its borrowed Call to another same-Context function as an argument packet. An outgoing `Call.of` packet has no Context; its `pin(index)` can only retain an argument that is already a Pin. Creating new Context-owned Pins instead uses `context.value`.

Java callback exceptions propagate through script execution. Script `pcall` may handle the exception according to the language's error rules.

## Java objects and metamethods

Implement `HostObject` to expose explicit behavior without reflection. The runtime sends every requested hook to `elxHandle(Metamethod, Call)`. The default implementation delegates GET to `get(key)`, SET to `set(key, value)`, and CALL to `call(call)`. Those convenience methods throw `UnsupportedOperationException` until implemented. Other default hooks produce no results.

```java
import io.viki.elx.api.HostObject;
import io.viki.elx.api.Metamethod;
import io.viki.elx.api.VoidValue;

final class Counter implements HostObject {
  private int value;

  @Override
  public Object get(Object key) {
    return "value".equals(key) ? value : VoidValue.INSTANCE;
  }

  @Override
  public void elxHandle(Metamethod method, Call call) {
    switch (method) {
      case ADD -> call.returns(value + call.getInt(1));
      case STR -> call.returns("Counter(" + value + ")");
      default -> HostObject.super.elxHandle(method, call);
    }
  }
}
```

Register an instance with `context.set("counter", new Counter())` or a Library value. The example supports `counter.value`, `counter + 2`, and `str(counter)`. Exporting the object returns that same Counter instance.

### Hook arguments and results

| Hooks | Inputs | Result contract |
| --- | --- | --- |
| ADD, SUB, MUL, DIV, MOD, AND, OR, XOR, SHL, SHR, USHR | left, right | One value when handled |
| POS, NEG, INV, INC, DEC, HASH | operand | One value when handled |
| NOT, BOOL | operand | Boolean when handled |
| EQ, NE, LT, LE, GT, GE | left, right | Boolean when handled |
| GET | self, key | Selected value |
| SET | self, key, assigned value | Side effect, no result required |
| CALL | self, followed by explicit arguments | Zero to sixteen values |
| STR | self | One string when handled |
| GC | self | Notification, no result |
| INIT | explicit protocol inputs, conventionally self then constructor arguments | Reserved hook name; no automatic constructor syntax |

Binary operands keep source order even when the right operand supplies the hook. Do not assume argument zero is always the implementing Java object. HostFunction calls omit an inserted self; HostObject CALL includes it at index zero.

An empty result list declines a scalar hook. Returning null is a handled result. Predicate hooks require a boolean. An unavailable NE may fall back to inverted EQ, and other unavailable operations follow the ordinary language fallback or error path. HASH implements explicit `hash(value)`; table key storage continues to use raw hashing and equality.

The GET/SET convenience methods receive Java-exported keys and values. Internal keys or assigned values therefore arrive as independently owned Pins. An implementation that consumes those Pins must close them. Override `elxHandle` to use explicit `call.pin` scopes when handling managed values directly.

GC reports that the runtime is releasing an external handle. It runs on the Context's thread and receives the original Java object as self. It is separate from Java garbage collection and should not be used as the sole mechanism for deterministic resource cleanup. The notification can occur even when application Java references still keep the Java object alive. The API does not expose heap tracing: a HostObject that retains script values must own Pins for them and release those Pins explicitly.

## Libraries and native declarations

`Library.create().function(name, callback)` adds a host function. `value(name, value)` adds a Java value. Names must be nonempty and unique within a builder. Null and `VoidValue.INSTANCE` are valid values; live Pins are rejected because they belong to a particular Context.

`context.install(library)` snapshots the builder's bindings into globals. Separate installs accumulate definitions, replacing matching global names. Later builder changes require reinstallation. Referenced Java objects and callback state are shared, so a Library reusable across Contexts should contain Context-independent definitions. Capturing a specific Context in a callback intentionally makes that callback specific to it.

Installed HostFunctions also satisfy compile-time `native function name(...)` declarations. The callback identity is captured when compiling, and its bridge dispatches through the Context executing that code. Install definitions before compiling code that declares them. Replacing a global later does not rewrite an already compiled native binding.

`Library.builtinNames()` returns an immutable set of standard global names for editors. It does not list custom installed globals or members of loaded module tables.

## Modules

`context.require(name)` returns a caller-owned Pin to the cached module value. A module's first returned value becomes its exported value; returning no values exports true. Other module return values are not exported. Repeated require calls reuse the cached value. Circular loads fail.

Bundled standard-library sources are selected first. For other modules, resolvers added through `moduleResolver` run in registration order. A resolver returns complete source text, including an empty string for an empty module, or null to delegate. Next come filesystem lookup under `moduleDirectory`, then ordinary bundled `/elx/` resource lookup. Filesystem names gain `.elx` when it is absent. The default directory is the Java working directory.

`unload(name)` removes the cache entry for that exact name. The next require reloads source. It does not revoke already exported values or acquired Pins. Resolver changes and directory changes affect future loads rather than rewriting existing cache entries.

Module resolution grants the capabilities of the configured filesystem and callbacks. Applications that execute untrusted source need their own capability and isolation policy.

## Execution controls and failures

`output(Consumer<String>)` sets the synchronous sink for script output. The consumer receives formatted fragments and any newlines requested by the printing operation. Configure it before executing scripts that print.

`budget(instructions)` sets a positive interpreter instruction limit for each outermost invocation. Nested synchronous calls share that invocation's accounting. The default is 100,000,000 instructions. Checks occur at interpreter safe points. The budget does not impose a time limit on Java callbacks, filesystem access, or arbitrary Java code.

`collect()` requests pressure collection of managed values. Open Results, Pins, and Cursors keep their values retained. Collection can run HostObject GC hooks on the current thread. It does not close Java resources or trigger Java's collector as a substitute for application cleanup.

Malformed source raises `CompileException`. Its `span()` provides the original source range and optional source name; `line()` and `column()` are one-based. Offsets and columns use UTF-16 code units. Preprocessing preserves origin locations so an expanded token can still refer to its original source.

Runtime errors propagate as their Java exceptions. Errors crossing script frames may contain a suppressed script trace describing source files, functions, and lines. Preserve suppressed exceptions when logging. `pcall` behavior is described in the [language manual](index.md#8-errors-and-protected-calls).

Close the Context after closing owned handles. Closing the Context invalidates its values; closing those handles afterward remains safe. Every runtime operation uses the same thread-confined lifetime contract.

## Editor integration

`Token`, `Token.Span`, `Tokenizer`, `Type`, and `CompileException` are public tooling types in the API package. `Tokenizer` scans source without compiling it and returns spans until EOF. Its optional `preserveNewlines` constructor exposes physical line breaks as SEP tokens; semicolons are separators in both modes. A copied Tokenizer preserves the exact unread position and block-comment state, allowing independent lookahead.

`Token.matchFixed` performs longest fixed-spelling matching. `Token.keyword`, `fixed`, and `spelling` let an editor distinguish identifiers, keywords, operators, and diagnostic placeholders. `Token.Span` uses half-open UTF-16 offsets and one-based line/column coordinates, with an optional diagnostic source name. Tokenizer spans do not contain decoded literal values.

Public metadata is immutable and safe to share. Tokenizers remain mutable and thread-confined. Construct copies while the original scanner is idle, then use each copy independently.

## Verification

`:elx:elxApiTest` covers public host-object dispatch and value conversion and runs as part of `:elx:check`. API package boundaries are an integration contract rather than JVM-enforced access restrictions.

`io.viki.elx.bench.InteropBench` in the test source set exercises the complete embedding path and reports boundary allocation/retention timings. Its source script is `src/test/resources/elx/interop-bench.elx`. Those timings measure Java interop rather than isolated interpreter throughput.
