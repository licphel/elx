package io.viki.elx.api;

import java.util.LinkedHashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import io.viki.elx.lib.ValueSpan;

/**
 * Argument packet for a Java-initiated call, or a borrowed invocation delivered to a host callback.
 * {@link #of(Object...)} copies Java argument references; it does not acquire ownership of passed
 * Pins. {@link #named(String, Object)} returns a new packet. A callback Call instead owns a rooted
 * snapshot of incoming values and a replaceable result list, both released after the callback.
 *
 * <p>Calls are thread-confined. Do not retain or close the callback's borrowed Call; acquire an
 * independent Pin with {@link #pin(int)} to keep a script value. Outgoing packets may be reused
 * until closed while all referenced Pins and their Context remain open.</p>
 */
public final class Call implements AutoCloseable {
  /** Shared language limit; Java and script functions use the same return capacity. */
  public static final int MAX_RESULTS = io.viki.elx.lib.NativeCall.MAX_RESULTS;
  final @Nullable Object[] positional;
  final Map<String, @Nullable Object> named;
  private final @Nullable ValueCells incoming;
  private @Nullable ValueCells returned;
  private boolean closed;

  private Call(@Nullable Object[] positional, Map<String, @Nullable Object> named,
               @Nullable ValueCells incoming) {
    this.positional = positional;
    this.named = named;
    this.incoming = incoming;
  }

  /**
   * Copies positional Java arguments into a new caller-owned packet.
   * For one null argument, pass an explicit null element rather than a null varargs array.
   * Pins remain caller-owned and are checked against the receiving Context when invoked.
   *
   * @param values positional values, whose elements may be null
   * @return reusable positional argument packet
   */
  public static Call of(@Nullable Object... values) {
    return new Call(values.clone(), Map.of(), null);
  }

  static Call incoming(ValueCells values) {
    return new Call(new Object[0], Map.of(), values);
  }

  /**
   * Adds a named argument to a new packet while preserving this packet unchanged.
   * Named arguments bind to script function parameter names; they do not become callback metadata.
   *
   * @param name nonempty script parameter name not already present in this packet
   * @param value Java value or same-Context Pin, possibly null
   * @return new packet sharing the positional argument references
   * @throws IllegalArgumentException if the name is empty or duplicated
   * @throws IllegalStateException if this is a callback invocation or a closed packet
   */
  public Call named(String name, @Nullable Object value) {
    ensureOpen();
    if (incoming != null) throw new IllegalStateException("Cannot rebind a host invocation");
    if (name.isEmpty() || named.containsKey(name)) {
      throw new IllegalArgumentException("Empty or duplicate argument name: " + name);
    }
    Map<String, @Nullable Object> arguments = new LinkedHashMap<>(named);
    arguments.put(name, value);
    return new Call(positional, arguments, null);
  }

  /**
   * Returns the number of positional arguments, excluding outgoing named bindings.
   * Callback invocations expose the complete incoming argument list positionally.
   *
   * @return positional argument count
   */
  public int size() {
    ensureOpen();
    return incoming == null ? positional.length : incoming.size;
  }

  /**
   * Exports a positional value using the Java boundary conversion rules.
   * Internal tables, lists, functions, and pointers produce independently owned Pins. Explicit
   * null produces Java null and void produces {@link VoidValue#INSTANCE}.
   *
   * @param index zero-based positional index
   * @return Java value, null, void sentinel, or caller-owned Pin
   * @throws IndexOutOfBoundsException if the index is outside the argument list
   */
  public @Nullable Object get(int index) {
    ensureOpen();
    if (incoming != null) return incoming.export(index);
    Object value = positional[index];
    return value instanceof Pin pin ? pin.get() : value;
  }

  /**
   * Retains a positional value independently of this Call.
   * Callback Calls can pin every value. An outgoing Java packet can only retain an argument
   * that is already a Pin because the packet itself has no owning Context.
   *
   * @param index zero-based positional index
   * @return caller-owned Pin that survives callback return or packet close
   * @throws IllegalStateException if an outgoing argument is not a Pin, or the Call is closed
   * @throws IndexOutOfBoundsException if the index is outside the argument list
   */
  public Pin pin(int index) {
    ensureOpen();
    if (incoming == null) {
      if (positional[index] instanceof Pin pin) return pin.retain();
      throw new IllegalStateException("Java argument packets have no owning Context");
    }
    return incoming.pin(index);
  }

  /**
   * Reads one positional argument as a Java long. Accepts integer wrappers only; unsigned long retains its signed Java bit pattern.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not an integer
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public long getLong(int index) {
    return JavaValues.integer(get(index));
  }

  /**
   * Reads one positional argument as a Java int. Accepts integers only and checks that the value fits a signed Java int.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not an integer
   * @throws ArithmeticException if the integer is outside the signed int range
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public int getInt(int index) {
    return Math.toIntExact(getLong(index));
  }

  /**
   * Reads one positional argument as a Java double. Accepts a numeric Java value, including floating-point values.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not numeric
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public double getDouble(int index) {
    return JavaValues.number(get(index));
  }

  /**
   * Reads one positional argument as a Java float. Accepts numeric values and narrows to float using Java conversion rules.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not numeric
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public float getFloat(int index) {
    return (float) getDouble(index);
  }

  /**
   * Reads one positional argument as a Java boolean. Requires a boolean value rather than applying language truthiness.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not boolean
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public boolean getBoolean(int index) {
    return JavaValues.bool(get(index));
  }

  /**
   * Reads one positional argument as a Java String. Requires a string value rather than invoking formatting hooks.
   *
   * @param index zero-based positional argument index
   * @return converted value
   * @throws IllegalArgumentException if the value is not a string
   * @throws IndexOutOfBoundsException if the index is outside the available values
   */
  public String getString(int index) {
    return JavaValues.string(get(index));
  }

  /**
   * Replaces the callback's complete result list and immediately retains its values.
   * Pins may be closed after this method returns. Calling again replaces earlier results;
   * no arguments means zero results, whereas one null element is an explicit null result.
   *
   * @param values zero to {@link #MAX_RESULTS} values, whose elements may be null
   * @throws IllegalArgumentException if too many results or foreign-Context Pins are supplied
   * @throws IllegalStateException if this is an outgoing argument packet or a closed Call
   */
  public void returns(@Nullable Object... values) {
    ensureOpen();
    if (incoming == null) throw new IllegalStateException("Only a host invocation can return values");
    if (values.length > MAX_RESULTS) throw new IllegalArgumentException("At most " + MAX_RESULTS + " return values are supported");
    ValueCells replacement = incoming.owner.capture(values);
    if (returned != null) returned.close();
    returned = replacement;
  }

  @Nullable ValueCells returned() {
    ensureOpen();
    return returned;
  }

  void ensureOpen() {
    if (closed) throw new IllegalStateException("Call is closed");
  }

  void copyTo(Context owner, ValueSpan destination) {
    ensureOpen();
    if (incoming != null) {
      if (incoming.owner != owner) throw new IllegalArgumentException("Call belongs to another ELX Context");
      for (int i = 0; i < incoming.size; i++) incoming.copyTo(i, destination, i);
    } else {
      for (int i = 0; i < positional.length; i++) owner.write(destination, i, positional[i]);
    }
    int index = size();
    for (Object value : named.values()) owner.write(destination, index++, value);
  }

  /** Does not close argument Pins or independently acquired result Pins. */
  @Override
  public void close() {
    if (closed) return;
    if (incoming != null) incoming.close();
    if (returned != null) returned.close();
    closed = true;
  }
}
