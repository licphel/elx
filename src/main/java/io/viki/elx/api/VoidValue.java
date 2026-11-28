package io.viki.elx.api;

/**
 * Java representation of the ELX void value, distinct from Java null and from zero return values.
 * Missing globals and missing table entries export this singleton. Passing it back into a
 * Context restores a VOID value rather than importing an external Java object. Typed Java
 * getters reject it; explicit language casts determine the requested type's default value.
 * This immutable singleton is safe to share across Contexts and threads.
 */
public enum VoidValue {
  /**
   * The sole Java sentinel for an ELX void value.
   */
  INSTANCE
}
