# Java API migration

The current integration reference is [Embedding ELX in Java](java-api.md). It replaces the former root `API.md`, and the language manual links directly to it. This report records the Java contract changes and the migration from the older raw-value embedding APIs.

## Public contract

Applications import `io.viki.elx.api`. The current public types are Context, CompiledScript, Call, Result, Pin, Containers, Cursor, Library, HostFunction, HostObject, ModuleResolver, VoidValue, Metamethod, CompileException, Type, Token, and Tokenizer. Their public signatures contain no interpreter, memory, slot, register-frame, or bytecode types.

ELX remains a normal classpath jar. There is no module descriptor, package export restriction, or reflective access barrier. Implementation classes may need public visibility to cooperate across internal packages; they are outside the supported integration contract.

## Changes in this revision

| Previous contract | Current contract | Impact |
| --- | --- | --- |
| `io.viki.elx.api.Missing.INSTANCE` | `io.viki.elx.api.VoidValue.INSTANCE` | Breaking Java name change; update imports and comparisons |
| `io.viki.elx.value.Metamethod` | `io.viki.elx.api.Metamethod` | Breaking Java package change; update imports |
| HostObject adapter dispatches GET, SET, CALL only | `HostObject.elxHandle(Metamethod, Call)` receives every requested hook | New default extension point; existing convenience overrides continue working |
| Instruction mapping on `Metamethod.operator(Op, int)` | Internal `value.MetamethodLookup.operator(Op, int)` | Implementation-only mapping removed from the public enum |
| Internal external-object STR callback receives no operands | STR receives self at argument zero | Host string hooks now follow the same argument convention as table STR |
| Tokenizer restart constructor used across package move | `Tokenizer(Tokenizer)` copies the actual scanner state; Lexer copies its lookahead tokens | New public copy constructor, preserving position, newline mode, and block-comment state without rescanning |

VoidValue is the sole Java representation of the language's void sentinel. Explicit null remains Java null. Missing entries and explicitly stored void both export the sentinel; table presence distinguishes them. Neither is a zero-result return list. No second sentinel or compatibility alias remains.

HostObject keeps `get(Object)`, `set(Object, Object)`, and `call(Call)` as convenience overrides. Its default `elxHandle` delegates those three operations and leaves other hooks empty. Override `elxHandle` for arithmetic, comparison, conversions, formatting, hashing, collection notifications, or explicit protocols, and delegate remaining cases to `HostObject.super.elxHandle` when desired. HostFunction remains a separate explicit-argument callback. INIT remains an explicit protocol name rather than an implicit constructor feature.

All public object hooks use the same Context-owned bridge and borrowed Call lifetime. Returned internal objects are owned Pins. Callback reads can acquire owned Pins; implementations must close or deliberately retain those handles. GC notifications do not transfer Java resource ownership or add a Java object-graph tracer.

The interpreter still maps the same enum ordering into its runtime hook slots. Moving Metamethod does not reorder hooks or change bytecode encodings. No script syntax, persistent data, or network format changes are introduced. Java binaries compiled against the removed sentinel or old Metamethod package must be recompiled.

## Migration from the older embedding path

| Older Java integration | Current usage |
| --- | --- |
| `io.viki.elx.Context` with exposed heaps or VM | `api.Context.open()` owns the runtime |
| `Context.call(int)` returning a borrowed frame | `Call.of(values...)`, then `Context.call(name, packet)` or `Pin.call(packet)` |
| Span-based input/output windows | Java keys and values; typed getters and `Call.returns(values...)` |
| `Context.execute(...): Results` | `Context.execute(CompiledScript): Result` |
| Generic heap `Pin<T>` | Non-generic `api.Pin` with explicit Java export |
| Raw addresses returned for script containers/functions | Owned Pins returned by get/pin operations |
| HostAccess or ExtHeap subclasses | HostFunction or HostObject |
| `elx_handle(Metamethod, NativeCall)` for application objects | `HostObject.elxHandle(Metamethod, api.Call)` |
| SyntaxException / implementation token imports | `api.CompileException`, `Token`, `Tokenizer`, and `Type` |

NativeCall, ValueSpan, NativeFunction, SymbolLibrary, SymbolTable, and low-level HostAccess remain internal execution contracts. They preserve the unboxed VM path without exposing borrowed storage in application signatures. Their presence is not a parallel application-facing API.

Context, handles, and callback Calls are thread-confined. CompiledScript contains immutable code and can be published to another Context. A Result owns a snapshot, and each acquired Pin owns separate retention. Closing a Result or unloading a module leaves independent Pins alive. Closing the Context invalidates them all. Host callbacks and imported Java objects remain original Java instances whose mutable state is owned by the application.

## Caller and documentation updates

CommandRuntime's void export handling uses VoidValue. Internal host adapters, external import/export, VM hook dispatch, and existing tests use the API Metamethod type and the single sentinel. There is no old-name adapter. Existing game-facing HostObject get/set/call implementations use default dispatch unchanged.

The language manual now describes the current Call/Result/Pin boundary, CompileException diagnostics, HostObject hooks, and VoidValue. The Java reference covers scalar conversion, unsigned values, null/void/absence, retention, table/list access, cursor invalidation, named calls, callbacks, native binding, module lookup, and execution controls. Historical animation-call notes link to the current contract rather than presenting removed raw spans as current APIs.

## Verification

The `elxApiTest` task is included in `:elx:check`. It executes all automatically triggered host hooks, explicit INIT protocol dispatch, default GET/SET/CALL delegation, right-operand ordering, NE-to-EQ fallback, null/void export, and Tokenizer copying. InteropBench additionally exercises result ownership, cross-Context rejection, Java object identity, modules, native bindings, and synchronous reentry. Javadoc is checked with doclint across module sources. Verification passed: `:elx:clean :elx:check`, all 127 public host checks, all 372 InteropBench checks, and correctness on both Java/native backends. Full-source Javadoc doclint reports no missing documentation or malformed tags; only the JDK incubator-module notices remain. All core Java sources subsequently compiled successfully with the migrated ELX API.
