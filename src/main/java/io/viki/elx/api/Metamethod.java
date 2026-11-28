package io.viki.elx.api;

/**
 * Named operations shared by script metatables and {@link HostObject#elxHandle(Metamethod, Call)}.
 * Each lowercase enum name is the corresponding metatable key. Binary operands are supplied
 * in source order, unary hooks receive the operand, and indexed/call hooks begin with self.
 * Predicate hooks require a boolean result; scalar hooks use an empty result list to decline.
 *
 * <p>The enum is immutable and thread-safe. Ordinals identify transient runtime hook slots and
 * must not be persisted as stable identifiers. Instruction decoding and heap lookup stay inside
 * the implementation packages.</p>
 */
public enum Metamethod {
  /** Binary addition: left and right operands. */
  ADD,
  /** Binary subtraction: left minus right. */
  SUB,
  /** Binary multiplication. */
  MUL,
  /** Binary division. */
  DIV,
  /** Binary remainder. */
  MOD,
  /** Bitwise conjunction, separate from short-circuit boolean evaluation. */
  AND,
  /** Bitwise disjunction, separate from short-circuit boolean evaluation. */
  OR,
  /** Bitwise exclusive-or. */
  XOR,
  /** Left shift: value followed by shift distance. */
  SHL,
  /** Arithmetic right shift. */
  SHR,
  /** Logical right shift. */
  USHR,
  /** Unary positive operator, distinct from binary addition. */
  POS,
  /** Unary negation, distinct from binary subtraction. */
  NEG,
  /** Unary bitwise complement. */
  INV,
  /** Unary logical negation; must return a boolean. */
  NOT,
  /** Explicit boolean conversion; must return a boolean. */
  BOOL,
  /** Equality comparison; must return a boolean. */
  EQ,
  /** Inequality comparison; an unavailable hook may fall back to inverted EQ. */
  NE,
  /** Less-than comparison; must return a boolean. */
  LT,
  /** Less-than-or-equal comparison; must return a boolean. */
  LE,
  /** Greater-than comparison; must return a boolean. */
  GT,
  /** Greater-than-or-equal comparison; must return a boolean. */
  GE,
  /** Indexed read: self followed by key; return the selected value. */
  GET,
  /** Indexed write: self, key, and assigned value; no result required. */
  SET,
  /** Callable-object invocation: self followed by explicit arguments; up to sixteen results. */
  CALL,
  /** Initialization hook name reserved for explicit construction protocols; no automatic constructor invocation. */
  INIT,
  /** String formatting: self; a handled result must be a string. */
  STR,
  /** Increment of a language value; receives the original operand. */
  INC,
  /** Decrement of a language value; receives the original operand. */
  DEC,
  /** External handle collection: self; notification is not Java garbage collection or deterministic resource cleanup. */
  GC,
  /** Explicit semantic hash operation; raw table key hashing does not invoke this hook. */
  HASH;

  private static final Metamethod[] ALL = values();

  /**
   * Returns the number of defined metamethods.
   *
   * @return metamethod count
   */
  public static int count() {
    return ALL.length;
  }

  /**
   * Returns a metamethod by its runtime ordinal.
   *
   * @param index ordinal in the range {@code 0 <= index < count()}
   * @return selected metamethod
   * @throws ArrayIndexOutOfBoundsException if the ordinal is outside the enum range
   */
  public static Metamethod at(int index) {
    return ALL[index];
  }

  /**
   * Reports whether this hook is required to produce a boolean value.
   *
   * @return {@code true} for predicates and boolean conversion
   */
  public boolean booleanResult() {
    return this == NOT || this == BOOL || this == EQ || this == NE || this == LT || this == LE || this == GT || this == GE;
  }
}
