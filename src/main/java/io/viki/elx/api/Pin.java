package io.viki.elx.api;

import io.viki.elx.lib.NativeCall;

import io.viki.elx.memory.Slot;
import org.jspecify.annotations.Nullable;

/**
 * Independently owned strong root for one ELX value in a Context.
 * A Pin can hold every language type, including primitives, null, and void. Closing it releases
 * only its retention; other Pins, results, globals, and script references remain valid.
 * {@link #retain()} creates another independently closable root for the same value.
 *
 * <p>Container reads and writes follow language hooks unless explicitly raw. Exporting an
 * internal value creates a new Pin rather than exposing an address or copying its contents.
 * Pins and all operations on them are confined to their owning Context's thread; after Context
 * close, reads fail and closing the Pin remains harmless.</p>
 */
public final class Pin implements AutoCloseable {
  final ValueCells value;

  Pin(ValueCells value) {
    this.value = value;
  }

  /**
   * Creates another independently retained handle to the same language value.
   * Neither handle takes ownership of the other, and no container contents are copied.
   *
   * @return caller-owned Pin
   */
  public Pin retain() {
    return value.pin(0);
  }

  /**
   * Reports the original language type before Java boundary conversion.
   *
   * @return ELX value type
   */
  public Type type() {
    return value.type(0);
  }

  /**
   * Compares the language type and payload without invoking equality hooks.
   * For reference values this is identity, not structural equality; scalar values compare their
   * stored representation. Both Pins must belong to the same Context.
   *
   * @param other open same-Context Pin
   * @return true when both handles contain the same type and payload
   * @throws IllegalArgumentException if the other Pin belongs to another Context
   */
  public boolean isSame(Pin other) {
    value.owner.ensureOwner(other);
    return type() == other.type() && Slot.bits(value.owner.runtime().memory(), value.address(0))
        == Slot.bits(value.owner.runtime().memory(), other.value.address(0));
  }

  /**
   * Creates a raw table iterator with its own retention of the table.
   * The cursor survives this Pin's close and must itself be closed. Structural edits invalidate it.
   *
   * @return caller-owned table cursor
   * @throws IllegalArgumentException if this value is not a table
   */
  public Cursor cursor() {
    return new Cursor(this);
  }

  /**
   * Formats the value using ELX string conversion, including STR hooks and cycle handling.
   * This operation can synchronously invoke host or script code.
   *
   * @return formatted language text
   */
  public String format() {
    try (NativeCall frame = value.owner.runtime().call(1)) {
      value.copyTo(0, frame, 0);
      return frame.operations().format(frame, 0);
    }
  }

  /**
   * Exports this value to Java without transferring this Pin's ownership.
   * Internal tables, lists, functions, and pointers produce another caller-owned Pin. Null and
   * void export as null and {@link VoidValue#INSTANCE}, respectively.
   *
   * @return Java scalar, string, original host object, null, void sentinel, or new owned Pin
   */
  public @Nullable Object get() {
    return value.export(0);
  }

  /**
   * Invokes this value through normal language call semantics, including a CALL hook.
   * The supplied argument packet and Pins remain caller-owned. Script function defaults and
   * named-argument binding follow the same rules as calls written in ELX.
   *
   * @param arguments open argument packet containing Java values or same-Context Pins
   * @return caller-owned snapshot of the returned values
   * @throws IllegalArgumentException if arguments are invalid or contain foreign-Context Pins
   */
  public Result call(Call arguments) {
    return value.owner.invoke(this, arguments);
  }

  /**
   * Reads an indexed value using language GET semantics, including table and host hooks.
   * List indices are zero-based. An internal returned object is an independently owned Pin.
   *
   * @param key Java-exportable key or same-Context Pin, possibly null
   * @return exported value, null, void sentinel, or caller-owned Pin
   */
  public @Nullable Object get(@Nullable Object key) {
    try (Pin field = pin(key)) {
      return field.get();
    }
  }

  /**
   * Reads an indexed value through language GET and retains it independently.
   * The result may hold any language type, including void for a missing table entry.
   *
   * @param key Java-exportable key or same-Context Pin, possibly null
   * @return caller-owned Pin to the indexed value
   */
  public Pin pin(@Nullable Object key) {
    return read(key, false);
  }

  /**
   * Reads a table entry without invoking GET hooks.
   * An absent key exports {@link VoidValue#INSTANCE}; an explicitly stored null exports null.
   *
   * @param key table key or same-Context Pin, possibly null
   * @return exported entry, null, void sentinel, or caller-owned Pin
   * @throws IllegalArgumentException if this value is not a table
   */
  public @Nullable Object rawGet(@Nullable Object key) {
    try (Pin field = read(key, true)) {
      return field.get();
    }
  }

  private Pin read(@Nullable Object key, boolean raw) {
    value.ensureOpen();
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(3)) {
      value.copyTo(0, frame, 0);
      owner.writeKey(frame, 1, key);
      if (raw) {
        frame.containers().tableGet(frame, 0, frame, 1, frame, 2);
      } else {
        frame.operations().get(frame, 0, frame, 1, frame, 2);
      }
      return owner.pin(frame, 2);
    }
  }

  /**
   * Writes an indexed value through language SET, including table and host hooks.
   * Lists require an existing zero-based index; use append to extend a list.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @param entry imported entry or same-Context Pin, possibly null
   */
  public void set(@Nullable Object key, @Nullable Object entry) {
    write(key, entry, false);
  }

  /**
   * Stores a table entry without invoking SET hooks.
   * Null and void are stored values; use remove to remove a key entirely.
   *
   * @param key imported table key or same-Context Pin, possibly null
   * @param entry imported value or same-Context Pin, possibly null
   * @throws IllegalArgumentException if this value is not a table
   */
  public void rawSet(@Nullable Object key, @Nullable Object entry) {
    write(key, entry, true);
  }

  private void write(@Nullable Object key, @Nullable Object entry, boolean raw) {
    value.ensureOpen();
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(3)) {
      value.copyTo(0, frame, 0);
      owner.writeKey(frame, 1, key);
      owner.write(frame, 2, entry);
      if (raw) {
        frame.containers().tableSet(frame, 0, frame, 1, frame, 2);
      } else {
        frame.operations().set(frame, 0, frame, 1, frame, 2);
      }
    }
  }

  /**
   * Checks raw table key presence without invoking GET.
   * A key mapped to explicit null or void is present.
   *
   * @param key imported table key or same-Context Pin, possibly null
   * @return true if a stored entry exists
   * @throws IllegalArgumentException if this value is not a table
   */
  public boolean contains(@Nullable Object key) {
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(2)) {
      value.copyTo(0, frame, 0);
      owner.writeKey(frame, 1, key);
      return frame.containers().tableContains(frame, 0, frame, 1);
    }
  }

  /**
   * Removes a raw table entry without invoking SET.
   * Removing an existing key invalidates active cursors over the table.
   *
   * @param key imported table key or same-Context Pin, possibly null
   * @return true if an entry was removed
   * @throws IllegalArgumentException if this value is not a table
   */
  public boolean remove(@Nullable Object key) {
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(2)) {
      value.copyTo(0, frame, 0);
      owner.writeKey(frame, 1, key);
      return frame.containers().tableRemove(frame, 0, frame, 1);
    }
  }

  /**
   * Returns the raw list length or number of stored table entries.
   * This operation does not run language hooks and does not inspect nested values.
   *
   * @return list length or table entry count
   * @throws IllegalArgumentException if this value is neither a list nor a table
   */
  public int size() {
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(1)) {
      value.copyTo(0, frame, 0);
      return frame.type(0) == Type.LIST
          ? frame.containers().listSize(frame, 0) : frame.containers().tableSize(frame, 0);
    }
  }

  /**
   * Adds one element to the end of a list, preserving imported object identity.
   * This operation does not invoke table or host SET hooks.
   *
   * @param entry Java value or same-Context Pin, possibly null
   * @throws IllegalArgumentException if this value is not a list
   */
  public void append(@Nullable Object entry) {
    Context owner = value.owner;
    try (NativeCall frame = owner.runtime().call(2)) {
      value.copyTo(0, frame, 0);
      owner.write(frame, 1, entry);
      frame.containers().listAppend(frame, 0, frame, 1);
    }
  }

  /**
   * Reads an indexed value through GET and converts it to Java long.
   * Requires an integer; unsigned long is represented by its signed Java bit pattern.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not an integer
   */
  public long getLong(@Nullable Object key) {
    return JavaValues.integer(get(key));
  }

  /**
   * Reads an indexed value through GET and converts it to Java int.
   * Requires an integer that fits in a signed Java int.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not an integer
   * @throws ArithmeticException if the integer is outside the signed int range
   */
  public int getInt(@Nullable Object key) {
    return Math.toIntExact(getLong(key));
  }

  /**
   * Reads an indexed value through GET and converts it to Java double.
   * Accepts numeric values, including floating-point values.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not numeric
   */
  public double getDouble(@Nullable Object key) {
    return JavaValues.number(get(key));
  }

  /**
   * Reads an indexed value through GET and converts it to Java float.
   * Narrows a numeric value according to Java float conversion rules.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not numeric
   */
  public float getFloat(@Nullable Object key) {
    return (float) getDouble(key);
  }

  /**
   * Reads an indexed value through GET and converts it to Java boolean.
   * Requires a boolean; language truthiness is not applied.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not boolean
   */
  public boolean getBoolean(@Nullable Object key) {
    return JavaValues.bool(get(key));
  }

  /**
   * Reads an indexed value through GET and converts it to Java String.
   * Requires a string; formatting hooks are not invoked.
   *
   * @param key imported key or same-Context Pin, possibly null
   * @return converted value
   * @throws IllegalArgumentException if the indexed value is not a string
   */
  public String getString(@Nullable Object key) {
    return JavaValues.string(get(key));
  }

  @Override
  public void close() {
    value.close();
  }
}
