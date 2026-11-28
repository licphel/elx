package io.viki.elx.api;

import io.viki.elx.value.ContOp;
import org.jspecify.annotations.Nullable;

/**
 * Owned raw table iterator, retaining its table independently of the Pin that created it.
 * Advance with {@link #next()} before reading an entry; iteration order is unspecified.
 * Key insertion or removal invalidates the cursor. Reads bypass GET hooks.
 *
 * <p>The cursor is thread-confined and must be closed. Exported internal keys and values are
 * independent Pins, so each such export also needs to be closed. Closing the cursor does not
 * close those exports or the original table Pin.</p>
 */
public final class Cursor implements AutoCloseable {
  private final Context owner;
  private final ContOp.TableCursor cursor;
  private boolean closed;

  Cursor(Pin table) {
    owner = table.value.owner;
    try (var frame = owner.runtime().call(1)) {
      table.value.copyTo(0, frame, 0);
      cursor = frame.containers().tableCursor(frame, 0);
    }
  }

  /**
   * Advances to the next raw table entry.
   * The current key and value are available only after a successful advance.
   *
   * @return true if positioned on an entry, false at the end
   * @throws java.util.ConcurrentModificationException if the table was structurally modified
   */
  public boolean next() {
    ensureOpen();
    return cursor.next();
  }

  /**
   * Exports the current key as a Java value or an independently owned Pin.
   *
   * @return current key, including null, or a caller-owned Pin
   * @throws IllegalStateException if there is no current entry or this cursor is closed
   */
  public @Nullable Object key() {
    try (Pin key = read(true)) {
      return key.get();
    }
  }

  /**
   * Exports the current value as a Java value or an independently owned Pin.
   * Stored null remains distinct from absent entries.
   *
   * @return current value, possibly null or an independently owned Pin
   * @throws IllegalStateException if there is no current entry or this cursor is closed
   */
  public @Nullable Object value() {
    try (Pin value = pinValue()) {
      return value.get();
    }
  }

  /**
   * Retains the current value independently of the cursor, including scalars and null.
   *
   * @return caller-owned Pin
   * @throws IllegalStateException if there is no current entry or this cursor is closed
   */
  public Pin pinValue() {
    return read(false);
  }

  private Pin read(boolean key) {
    ensureOpen();
    try (var frame = owner.runtime().call(1)) {
      if (key) cursor.key(frame, 0);
      else cursor.value(frame, 0);
      return owner.pin(frame, 0);
    }
  }

  private void ensureOpen() {
    owner.ensureOpen();
    if (closed) throw new IllegalStateException("Table cursor is closed");
  }

  @Override
  public void close() {
    if (closed) return;
    if (owner.isOpen()) cursor.close();
    closed = true;
  }
}
