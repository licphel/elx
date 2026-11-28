package io.viki.elx.lib.std;

import io.viki.elx.api.Type;
import io.viki.elx.lib.NativeCall;
import io.viki.elx.lib.SymbolLibrary;
import io.viki.elx.lib.SymbolTable;
import io.viki.elx.vm.VM;
import org.jspecify.annotations.Nullable;

import java.math.BigInteger;
import java.util.Locale;

/** Locale-independent printf formatting; callbacks run on the owning VM thread. */
public final class FmtStd {
  private FmtStd() {
  }

  /**
   * Builds the internal native definitions for locale-independent formatting and VM output.
   * The returned frozen symbol library is linked into this VM's standard module source.
   *
   * @param vm owning interpreter; callbacks execute on its thread
   * @return frozen native definitions for module linkage
   */
  public static SymbolLibrary create(VM vm) {
    SymbolTable library = new SymbolTable();
    library.function("format", args -> args.rs(format(args)));
    library.function("printf", args -> vm.output().accept(format(args)));
    return library.freeze();
  }

  private static String format(NativeCall args) {
    if (args.size() == 0) {
      throw new IllegalArgumentException("fmt.format expects a format string");
    }
    @Nullable Object[] values = new Object[args.size() - 1];
    for (int i = 1; i < args.size(); i++) {
      Type type = args.type(i);
      values[i - 1] = switch (type) {
        case STRING -> args.s(i);
        case BOOL -> args.b(i);
        case BYTE, UBYTE, SHORT, USHORT, INT -> Math.toIntExact(args.i(i));
        case UINT, LONG -> args.i(i);
        case ULONG -> new BigInteger(Long.toUnsignedString(args.bits(i)));
        case FLOAT, DOUBLE -> args.d(i);
        case NULL -> null;
        default -> args.operations().format(args, i);
      };
    }
    return String.format(Locale.ROOT, args.s(0), values);
  }
}
