package io.viki.elx.memory;

/**
 * VM-owned immutable STRING storage, independent of EXTERNAL objects.
 * String references are opaque outside this boundary. The first backend stores
 * UTF-8, including linked-image strings. Length/slices use Unicode code points;
 * comparison uses Unicode scalar order, not Java UTF-16 code-unit order.
 * Hash and code-point length can be cached because strings are immutable.
 * Thread-confined; VM slot roots govern string lifetime.
 */
public interface StringStore {
  /**
   * Copies Java text into immutable managed string storage.
   * The caller must establish a slot/root before any subsequent collection safe point.
   *
   * @param value Java text
   * @return managed string reference
   */
  long importJava(String value);

  /**
   * Exports an immutable Java text snapshot independent of managed string lifetime.
   *
   * @param string live string reference
   * @return decoded Java text
   */
  String text(long string);

  /**
   * Counts Unicode code points rather than UTF-16 units or encoded bytes.
   *
   * @param string live string reference
   * @return code-point count
   */
  int codePointLength(long string);

  /**
   * Measures the string's encoded UTF-8 payload without a Java text conversion.
   *
   * @param string live string reference
   * @return number of UTF-8 bytes
   */
  int utf8Length(long string);

  /**
   * Compares immutable text content, without object or language metamethod dispatch.
   *
   * @param left live left string
   * @param right live right string
   * @return true if the text is identical
   */
  boolean equal(long left, long right);

  /**
   * Orders text by Unicode scalar value rather than Java UTF-16 code-unit order.
   *
   * @param left live left string
   * @param right live right string
   * @return negative, zero, or positive according to lexical ordering
   */
  int compare(long left, long right);

  /**
   * Returns a content hash compatible with raw string equality.
   * Immutable strings permit caching without mutation invalidation.
   *
   * @param string live string reference
   * @return raw text hash
   */
  long hash(long string);

  /**
   * Creates the text concatenation of two live strings.
   * The caller owns rooting of the returned managed reference.
   *
   * @param left first string
   * @param right second string
   * @return managed reference to the combined text
   */
  long concat(long left, long right);

  /**
   * Creates a half-open slice indexed by Unicode code points.
   *
   * @param string live source string
   * @param fromCodePoint inclusive starting index
   * @param toCodePoint exclusive ending index
   * @return managed reference to the selected text
   * @throws IndexOutOfBoundsException if bounds are outside the code-point range
   */
  long slice(long string, int fromCodePoint, int toCodePoint);
}
