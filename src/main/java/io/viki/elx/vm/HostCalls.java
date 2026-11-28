package io.viki.elx.vm;

import io.viki.elx.lib.NativeFunction;
import io.viki.elx.memory.*;
import io.viki.elx.api.Metamethod;

import java.util.ArrayDeque;

/** Internal native bridge. Each reentrant call borrows its own input/result state. */
public final class HostCalls {
  private HostCalls() {
  }

  /**
   * Creates a runtime-owned native bridge with independent frames for synchronous reentry.
   * Borrowed frames are reset after each callback and must never escape the callback.
   *
   * @param vm owning interpreter
   * @param function native function to invoke
   * @return thread-confined bridge bound to this VM
   */
  public static ExtHeap.BoundCall bind(VM vm, NativeFunction function) {
    return new ExtHeap.BoundCall() {
      private final ArrayDeque<CallFrame> pool = new ArrayDeque<>();

      @Override
      public int invoke(Memory memory, long inputs, int count, long outputs, int capacity) {
        CallFrame call = pool.pollFirst();
        if (call == null) {
          call = new CallFrame(vm);
        }
        call.reset(inputs, count, outputs, capacity);
        try {
          function.invoke(call);
          return Math.min(call.returnedCount(), capacity);
        } finally {
          call.close();
          pool.addFirst(call);
        }
      }

      @Override
      public void trace(HeapVisitor visitor) {
        function.trace(visitor);
      }
    };
  }

  /**
   * Dispatches an external-object hook using the same frame abstraction as native functions.
   * Inputs and outputs remain borrowed from the owning VM for this call only.
   *
   * @param vm owning interpreter
   * @param host object behavior provider
   * @param method requested language hook
   * @param inputs input-window base, or zero for no inputs
   * @param count input slot count
   * @param outputs result-window base
   * @param capacity caller result capacity
   * @return number of logical results produced by the hook
   */
  public static int dispatch(VM vm, HostAccess host, Metamethod method,
                             long inputs, int count, long outputs, int capacity) {
    CallFrame call = new CallFrame(vm);
    call.reset(inputs, count, outputs, capacity);
    try {
      host.elx_handle(method, call);
      return call.returnedCount();
    } finally {
      call.close();
    }
  }

}
