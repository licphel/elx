package io.viki.elx.lib.std;

import io.viki.elx.lib.SymbolLibrary;
import io.viki.elx.lib.SymbolTable;
import io.viki.elx.vm.CallFrame;
import io.viki.elx.vm.VM;

/**
 * The {@code sys} module: module unloading and raw value identity. The
 * environment export is installed separately by the module loader as a rooted
 * value; table operations belong to the {@code table} module.
 */
public final class SysStd {
  private SysStd() {
  }

  /**
   * Builds the {@code sys} module.
   *
   * @param vm owning VM, used for module cache and heap access
   * @return frozen module library
   */
  public static SymbolLibrary create(VM vm) {
    SymbolTable library = new SymbolTable();
    library.function("unload", args -> {
      args.arity(1);
      CallFrame.vm(args).modules().unload(args.s(0));
    });
    library.function("identity", args -> {
      args.arity(1);
      args.rl(args.bits(0));
    });
    return library.freeze();
  }
}
