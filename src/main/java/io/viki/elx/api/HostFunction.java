package io.viki.elx.api;

/** Invoked synchronously on the owning Context thread. Do not retain the borrowed Call. */
@FunctionalInterface
/**
 * Java callback invoked by an ELX call or a compile-time native declaration.
 * Arguments are explicit parameters only; unlike HostObject CALL, no self argument is inserted.
 * Set the complete result list through {@link Call#returns(Object...)}. Omitting it returns
 * zero values. Callback exceptions propagate through the script call path.
 *
 * <p>Invoked synchronously on the executing Context thread and may reenter that Context.
 * The Call is borrowed and must not be retained or closed. A callback installed in multiple
 * Contexts must coordinate any shared mutable Java state.</p>
 */
public interface HostFunction {
  /**
   * Performs the host operation and optionally supplies zero to sixteen results.
   * Pins acquired from arguments are independently owned and must be closed or retained explicitly.
   *
   * @param call borrowed positional arguments and replaceable results for this invocation
   */
  void invoke(Call call);
}
