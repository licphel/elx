package io.viki.elx.memory;

/** Internal, generation-checked GC hold. Carries no Java conversion or value semantics. Thread-confined. */
public final class HeapRoot implements AutoCloseable {
  private final ManagedHeap owner;
  private final int index;
  private final long generation;
  private final long address;
  private final PinMode mode;
  private boolean closed;

  HeapRoot(ManagedHeap owner, int index, long generation, long address, PinMode mode) {
    this.owner = owner;
    this.index = index;
    this.generation = generation;
    this.address = address;
    this.mode = mode;
  }

  /**
   * Returns the retained allocation's current valid address.
   * This address is an internal heap reference, not an exported language value.
   *
   * @return live allocation address
   * @throws IllegalStateException if this root is closed or its allocation was reclaimed
   */
  public long address() {
    if (!isAlive()) throw new IllegalStateException("Heap root is closed or its allocation was collected");
    return address;
  }

  /**
   * Checks that this handle still belongs to the same live allocation generation.
   * A weak root can become dead during pressure collection even before close.
   *
   * @return true if this root is open and its allocation remains alive
   */
  public boolean isAlive() {
    return !closed && owner.alive(index, generation);
  }

  @Override
  public void close() {
    if (closed) return;
    owner.unpin(index, generation, mode);
    closed = true;
  }
}
