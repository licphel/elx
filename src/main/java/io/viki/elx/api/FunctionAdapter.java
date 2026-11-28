package io.viki.elx.api;

import io.viki.elx.lib.NativeCall;

import io.viki.elx.memory.HostAccess;

/**
 * Internal HostAccess bridge for a public HostFunction imported as an external callable.
 * CALL's inserted self is removed before invoking the callback, preserving the same explicit
 * argument layout as native declarations. Export unwraps the adapter to the original function.
 * The bridge and borrowed invocation are confined to the owning Context thread.
 */
final class FunctionAdapter implements HostAccess {
  final Context context;
  final HostFunction function;

  FunctionAdapter(Context context, HostFunction function) {
    this.context = context;
    this.function = function;
  }

  @Override
  public void elx_handle(Metamethod method, NativeCall call) {
    if (method == Metamethod.CALL) context.dispatch(function, call, 1);
  }
}
