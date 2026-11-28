package io.viki.elx.api;

import io.viki.elx.asm.Prototype;

/**
 * Immutable code compiled for repeated execution, containing no live ELX heap values.
 * It may be safely published to independent Contexts and remains usable after the compiling
 * Context closes. Each execution uses the receiving Context's globals and managed heap.
 * Host functions resolved by native declarations retain their Java callback identity;
 * shared callbacks must coordinate their own mutable state.
 *
 * <p>This type owns no runtime resources and does not need to be closed. Its internal code
 * image is deliberately hidden from application integrations.</p>
 */
public final class CompiledScript {
  final Prototype image;

  CompiledScript(Prototype image) {
    this.image = image;
  }
}
