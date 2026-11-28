package io.viki.elx.api;

import org.jspecify.annotations.Nullable;

/**
 * Strict scalar conversion at the Java API boundary, with no script hooks or coercion.
 * Typed reads export first, so rejecting an internal object must close the temporary owned Pin
 * before throwing. This prevents failed getters from silently retaining script object graphs.
 * The utility has no mutable state and is safe to share; supplied handles remain thread-confined.
 */
final class JavaValues {
  private JavaValues() {
  }

  static long integer(@Nullable Object value) {
    if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
      return ((Number) value).longValue();
    }
    throw expected("integer", value);
  }

  static double number(@Nullable Object value) {
    if (value instanceof Number number) return number.doubleValue();
    throw expected("number", value);
  }

  static boolean bool(@Nullable Object value) {
    if (value instanceof Boolean bool) return bool;
    throw expected("boolean", value);
  }

  static String string(@Nullable Object value) {
    if (value instanceof String string) return string;
    throw expected("string", value);
  }

  private static IllegalArgumentException expected(String type, @Nullable Object value) {
    // A failed typed read must not leak an independently acquired internal-value Pin.
    if (value instanceof Pin pin) pin.close();
    return new IllegalArgumentException("Expected " + type + ", got "
        + (value == null ? "null" : value.getClass().getSimpleName()));
  }
}
