package io.viki.elx.lib.std;

import io.viki.elx.api.Type;
import io.viki.elx.lib.SymbolLibrary;
import io.viki.elx.lib.SymbolTable;
import io.viki.elx.value.Pointers;
import io.viki.elx.vm.CallFrame;
import io.viki.elx.vm.VM;

/**
 * The {@code gc} module: pressure collection and explicit pin/unpin of managed
 * pointer handles.
 * <p>
 * {@code pin} requires a live non-stack pointer handle and retains it; {@code
 * unpin} releases one such retention. Pair them when retaining script pointers
 * across executions.
 */
public final class GcStd {
  private GcStd() {
  }

  /**
   * Builds the {@code gc} module.
   *
   * @param vm owning VM, used for collection and heap retention
   * @return frozen module library
   */
  public static SymbolLibrary create(VM vm) {
    SymbolTable library = new SymbolTable();
    library.function("collect", args -> {
      args.arity(0);
      CallFrame.vm(args).collect(true);
    });
    library.function("pin", args -> {
      args.arity(1);
      if (args.type(0) != Type.PTR) {
        throw new IllegalArgumentException("gc.pin expects a managed pointer handle");
      }
      long pointer = args.bits(0);
      if (!Pointers.canPin(CallFrame.heap(args), pointer)) {
        throw new IllegalArgumentException("gc.pin requires a live non-stack pointer handle");
      }
      CallFrame.heap(args).retain(pointer);
      args.rarg(0);
    });
    library.function("unpin", args -> {
      args.arity(1);
      if (args.type(0) != Type.PTR) {
        throw new IllegalArgumentException("gc.unpin expects a managed pointer handle");
      }
      CallFrame.heap(args).release(args.bits(0));
    });
    return library.freeze();
  }
}
