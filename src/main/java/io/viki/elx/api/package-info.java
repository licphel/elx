/**
 * Supported Java embedding contract: Context owns execution, Result captures returned values,
 * and Pin retains individual managed values. Calls expose Java-facing values and borrowed
 * callback invocations without slot addresses. HostObject provides explicit language hooks.
 * Mutable runtimes and handles are thread-confined; immutable code and metadata may be shared.
 * Compiler, bytecode, and heap packages remain implementation details.
 */
@org.jspecify.annotations.NullMarked
package io.viki.elx.api;
