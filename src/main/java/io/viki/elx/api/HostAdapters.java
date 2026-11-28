package io.viki.elx.api;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Context-local identity bridge cache for imported Java callbacks and HostObjects.
 * Both keys and adapters are weakly referenced so the cache alone cannot keep a Java object
 * or Context-bound adapter alive. Reimport of a still-live adapter preserves host identity.
 * Identity comparisons deliberately avoid application equals/hashCode behavior.
 * The cache is mutable and confined to its owning Context thread.
 */
final class HostAdapters {
  private final ReferenceQueue<Object> collected = new ReferenceQueue<>();
  private final Map<Identity, WeakReference<Object>> adapters = new HashMap<>();

  /**
   * Finds a live adapter by Java identity, draining stale keys before installing a replacement.
   * The caller must establish runtime ownership of the returned adapter when importing it.
   *
   * @param host original Java object
   * @param create factory used only when no live adapter remains
   * @return existing or newly created Context-bound adapter
   */
  Object get(Object host, Supplier<Object> create) {
    for (var reference = collected.poll(); reference != null; reference = collected.poll()) {
      adapters.remove(reference);
    }
    Identity key = new Identity(host, collected);
    WeakReference<Object> reference = adapters.get(key);
    Object adapter = reference == null ? null : reference.get();
    if (adapter == null) {
      adapter = create.get();
      adapters.put(key, new WeakReference<>(adapter));
    }
    return adapter;
  }

  private static final class Identity extends WeakReference<Object> {
    private final int hash;

    Identity(Object object, ReferenceQueue<Object> queue) {
      super(object, queue);
      hash = System.identityHashCode(object);
    }

    @Override
    public int hashCode() {
      return hash;
    }

    @Override
    public boolean equals(Object other) {
      return this == other || other instanceof Identity identity && get() != null && get() == identity.get();
    }
  }
}
