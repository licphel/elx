package io.viki.elx.api;

import io.viki.elx.lib.NativeCall;

import io.viki.elx.memory.HostAccess;

/**
 * Internal HostAccess bridge forwarding every VM hook to the public HostObject contract.
 * Input order and self are preserved, and returned Java values are captured through the same
 * Context as ordinary callbacks. Export restores the original Java object identity.
 * No reflective field lookup or extra hook-specific policy belongs in this adapter.
 * Invocation and object behavior run on the owning Context thread.
 */
final class ObjectAdapter implements HostAccess {
  final Context context;
  final HostObject object;

  ObjectAdapter(Context context, HostObject object) {
    this.context = context;
    this.object = object;
  }

  @Override
  public void elx_handle(Metamethod method, NativeCall incoming) {
    context.dispatch(call -> object.elxHandle(method, call), incoming);
  }
}
