package io.viki.elx.value;

import io.viki.elx.api.Metamethod;
import io.viki.elx.asm.Instr;
import io.viki.elx.asm.Op;
import io.viki.elx.memory.Memory;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Internal instruction and cached UTF-8 hook lookup; immutable and safe to share. */
public final class MetamethodLookup {
  private static final Metamethod[] ALL = Metamethod.values();
  private static final byte[][] KEYS = new byte[ALL.length][];

  static {
    for (Metamethod method : ALL) {
      KEYS[method.ordinal()] = method.name().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
    }
  }

  private MetamethodLookup() {
  }

  /**
   * Resolves an instruction operation and comparison relation to a hook ordinal.
   *
   * @param operation bytecode operation
   * @param relation  encoded comparison relation, used by {@link Op#COMPARE}
   * @return hook ordinal, or {@code -1} when the operation has no metamethod
   */
  public static int operator(Op operation, int relation) {
    return switch (operation) {
      case ADD, ADDK, ADDI -> Metamethod.ADD.ordinal();
      case SUB, SUBK -> Metamethod.SUB.ordinal();
      case MUL -> Metamethod.MUL.ordinal();
      case DIV -> Metamethod.DIV.ordinal();
      case MOD -> Metamethod.MOD.ordinal();
      case BAND -> Metamethod.AND.ordinal();
      case BOR -> Metamethod.OR.ordinal();
      case BXOR -> Metamethod.XOR.ordinal();
      case SHL -> Metamethod.SHL.ordinal();
      case SHR -> Metamethod.SHR.ordinal();
      case USHR -> Metamethod.USHR.ordinal();
      case POS -> Metamethod.POS.ordinal();
      case NEG -> Metamethod.NEG.ordinal();
      case BNOT -> Metamethod.INV.ordinal();
      case NOT -> Metamethod.NOT.ordinal();
      case INC -> Metamethod.INC.ordinal();
      case DEC -> Metamethod.DEC.ordinal();
      case HASH -> Metamethod.HASH.ordinal();
      case COMPARE -> switch (Instr.relation(relation)) {
        case EQ -> Metamethod.EQ.ordinal();
        case NE -> Metamethod.NE.ordinal();
        case LT -> Metamethod.LT.ordinal();
        case LE -> Metamethod.LE.ordinal();
        case GT -> Metamethod.GT.ordinal();
        case GE -> Metamethod.GE.ordinal();
      };
      default -> -1;
    };
  }

  static int name(Memory memory, long string) {
    int length = memory.load32(string);
    for (Metamethod method : ALL) {
      if (KEYS[method.ordinal()].length != length) {
        continue;
      }
      int i = 0;
      while (i < length && KEYS[method.ordinal()][i] == memory.load8(string + Integer.BYTES + i)) {
        i++;
      }
      if (i == length) {
        return method.ordinal();
      }
    }
    return -1;
  }

}
