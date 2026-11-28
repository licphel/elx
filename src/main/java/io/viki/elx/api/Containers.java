package io.viki.elx.api;

/**
 * Factory for empty managed containers in one Context, without compiling constructor scripts.
 * Each allocation returns a strong, caller-owned Pin. Store Java values through that Pin;
 * Java collection objects are otherwise imported as external objects, not recursively copied.
 * The factory and returned values are confined to their Context's thread.
 */
public final class Containers {
  private final Context owner;

  Containers(Context owner) {
    this.owner = owner;
  }

  /**
   * Creates an empty table without a metatable.
   * Keys and values can subsequently be assigned through {@link Pin#set(Object, Object)}.
   *
   * @return independently owned Pin to the new table
   */
  public Pin table() {
    try (var frame = owner.runtime().call(1)) {
      frame.containers().newTable(frame, 0, 0);
      return owner.pin(frame, 0);
    }
  }

  /**
   * Creates an empty zero-based list.
   * Use {@link Pin#append(Object)} to add elements before assigning existing indices.
   *
   * @return independently owned Pin to the new list
   */
  public Pin list() {
    try (var frame = owner.runtime().call(1)) {
      frame.containers().newList(frame, 0, 0);
      return owner.pin(frame, 0);
    }
  }
}
