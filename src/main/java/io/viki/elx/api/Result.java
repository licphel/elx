package io.viki.elx.api;

import org.jspecify.annotations.Nullable;

/**
 * Owned snapshot of zero to sixteen returned values, retained across subsequent script calls.
 * Close it after reading the results to release its managed roots. Pins obtained through
 * {@link #pin(int)} or returned by {@link #get(int)} own independent roots and survive its close.
 * An empty snapshot, a single null result, and a single void result are distinct.
 *
 * <p>Results and Pins are confined to their Context's thread and become unreadable when that
 * Context closes. Closing an already closed Result is harmless.</p>
 */
public final class Result implements AutoCloseable {
  private final ValueCells values;

  Result(ValueCells values) {
    this.values = values;
  }

  /**
   * Returns the number of values actually returned, including explicit null and void values.
   *
   * @return return count, zero through {@link Call#MAX_RESULTS}
   */
  public int size() {
    values.ensureOpen();
    return values.size;
  }

  /**
   * Exports a return value without recursively copying internal containers.
   * Scalars, strings, and original host objects become Java values; internal objects become
   * independently owned Pins. Close any returned Pin after use.
   *
   * @param index zero-based return index
   * @return exported value, including null or {@link VoidValue#INSTANCE}, or a caller-owned Pin
   * @throws IndexOutOfBoundsException if the return index is absent
   */
  public @Nullable Object get(int index) {
    return values.export(index);
  }

  /**
   * Retains one returned value independently of this snapshot, including scalar and null values.
   *
   * @param index zero-based return index
   * @return caller-owned Pin that survives this Result's close
   * @throws IndexOutOfBoundsException if the return index is absent
   */
  public Pin pin(int index) {
    return values.pin(index);
  }

  /**
   * Reports the language type before Java boundary conversion.
   * This distinguishes unsigned values even when they share a Java wrapper type.
   *
   * @param index zero-based return index
   * @return original ELX type
   * @throws IndexOutOfBoundsException if the return index is absent
   */
  public Type type(int index) {
    return values.type(index);
  }

  /**
   * Formats a returned value using ELX string semantics, including its string hook.
   * Unlike typed getters, this method may execute script or host code.
   *
   * @param index zero-based return index
   * @return language-formatted text
   * @throws IndexOutOfBoundsException if the return index is absent
   */
  public String format(int index) {
    try (Pin value = pin(index)) {
      return value.format();
    }
  }

  /**
   * Reads one return value as a Java long. Accepts integer wrappers only; unsigned long retains its signed Java bit pattern.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not an integer
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public long getLong(int index) {
    return JavaValues.integer(get(index));
  }

  /**
   * Reads one return value as a Java int. Accepts integers only and checks that the value fits a signed Java int.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not an integer
   * @throws ArithmeticException if the integer is outside the signed int range
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public int getInt(int index) {
    return Math.toIntExact(getLong(index));
  }

  /**
   * Reads one return value as a Java double. Accepts a numeric Java value, including floating-point values.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not numeric
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public double getDouble(int index) {
    return JavaValues.number(get(index));
  }

  /**
   * Reads one return value as a Java float. Accepts numeric values and narrows to float using Java conversion rules.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not numeric
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public float getFloat(int index) {
    return (float) getDouble(index);
  }

  /**
   * Reads one return value as a Java boolean. Requires a boolean value rather than applying language truthiness.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not boolean
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public boolean getBoolean(int index) {
    return JavaValues.bool(get(index));
  }

  /**
   * Reads one return value as a Java String. Requires a string value rather than invoking formatting hooks.
   *
   * @param index zero-based return value index
   * @return converted value
   * @throws IllegalArgumentException if the value is not a string
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public String getString(int index) {
    return JavaValues.string(get(index));
  }

  @Override
  public void close() {
    values.close();
  }
}
