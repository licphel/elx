package io.viki.elx.api;

import org.jspecify.annotations.Nullable;

/**
 * Explicit behavior of a Java object imported into ELX, without reflective member access.
 * Every language hook reaches {@link #elxHandle(Metamethod, Call)}. The default handler
 * delegates field access and invocation to {@link #get(Object)}, {@link #set(Object, Object)}
 * and {@link #call(Call)}; other hooks produce no result.
 *
 * <p>Callbacks run synchronously on the owning Context thread and may reenter that Context.
 * The supplied Call is borrowed for that callback. Independently acquired Pins must be closed
 * or retained explicitly. Sharing an object between Contexts requires the host to coordinate
 * its mutable state.</p>
 */
public interface HostObject {
  /**
   * Handles a language operation using the same argument order as an ELX metatable hook.
   * GET receives self/key; SET receives self/key/value; CALL and INIT receive self followed
   * by explicit arguments. Unary hooks receive the operand; binary hooks receive left/right
   * in expression order, even when the right operand supplies the hook. GC receives self.
   *
   * <p>Use {@link Call#returns(Object...)} to supply results. No result leaves scalar hooks
   * unavailable; returning null is a handled result. CALL may return zero to sixteen values.
   * Predicate hooks must return a boolean. The default GET/SET/CALL behavior calls the
   * corresponding convenience method; all remaining hooks are empty. An override can delegate
   * selected operations back to this default.</p>
   *
   * @param method requested operation
   * @param call borrowed arguments and replaceable result list, valid only during this callback
   */
  default void elxHandle(Metamethod method, Call call) {
    switch (method) {
      case GET -> call.returns(get(call.get(1)));
      case SET -> set(call.get(1), call.get(2));
      case CALL -> call(call);
      default -> { }
    }
  }

  /**
   * Reads an explicitly exposed member. Invoked by the default GET handler.
   *
   * @param key Java-exported key; may be null or an independently owned Pin
   * @return exposed value, including null or {@link VoidValue#INSTANCE} for absence
   * @throws UnsupportedOperationException if member reads are not implemented
   */
  default @Nullable Object get(@Nullable Object key) {
    throw new UnsupportedOperationException("Object does not support field reads");
  }

  /**
   * Writes an explicitly exposed member. Pin arguments acquired by the default handler belong
   * to this implementation; close them when they are no longer needed.
   *
   * @param key Java-exported member key, possibly null or a Pin
   * @param value Java-exported member value, possibly null or a Pin
   * @throws UnsupportedOperationException if member writes are not implemented
   */
  default void set(@Nullable Object key, @Nullable Object value) {
    throw new UnsupportedOperationException("Object does not support field writes");
  }

  /**
   * Invokes this object through the default CALL handler. Self is argument zero, followed
   * by explicit arguments. Omitting {@code returns} produces zero results.
   *
   * @param call borrowed invocation; do not retain or close it
   * @throws UnsupportedOperationException if this object is not callable
   */
  default void call(Call call) {
    throw new UnsupportedOperationException("Object is not callable");
  }
}
