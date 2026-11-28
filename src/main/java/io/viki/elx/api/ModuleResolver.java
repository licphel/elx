package io.viki.elx.api;

import org.jspecify.annotations.Nullable;

/** Resolves source text; null delegates to the next resolver or standard/filesystem lookup. */
@FunctionalInterface
/**
 * Supplies source for nonstandard modules required by one Context.
 * Resolvers are consulted synchronously in registration order after bundled standard-library
 * selection and before ordinary filesystem lookup. Return null to delegate. Module values are
 * cached by name, so changing external source does not affect an already loaded module.
 * Implementations run on the owning Context thread and may propagate source-loading failures.
 */
public interface ModuleResolver {
  /**
   * Finds source text for the requested module, without compiling or executing it.
   * An empty string is a valid empty module; null means that this resolver does not handle it.
   *
   * @param name exact module name passed to require
   * @return complete source text, or null to continue lookup
   */
  @Nullable String resolve(String name);
}
