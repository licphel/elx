package io.viki.elx.api;

import io.viki.elx.lib.NativeCall;
import io.viki.elx.lib.NativeFunction;

import io.viki.elx.vm.CallFrame;

/**
 * Compiled native definition retaining a Java callback rather than a particular runtime.
 * At execution it obtains the active Context from the borrowed internal frame and dispatches
 * through that Context's public value boundary. This allows compiled code to outlive its
 * compiling Context and execute in an independent one. Shared callback state is host-owned;
 * the binding itself is immutable after construction.
 */
final class NativeBinding implements NativeFunction {
  private final HostFunction function;

  NativeBinding(HostFunction function) {
    this.function = function;
  }

  @Override
  public void invoke(NativeCall call) {
    CallFrame.vm(call).hostContext().dispatch(function, call);
  }
}
