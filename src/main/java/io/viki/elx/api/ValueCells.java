package io.viki.elx.api;

import io.viki.elx.lib.ValueSpan;
import io.viki.elx.memory.ElxHeap;
import io.viki.elx.memory.PinMode;
import io.viki.elx.memory.HeapRoot;
import io.viki.elx.memory.Slot;
import io.viki.elx.vm.VM;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One independently rooted snapshot vector owned by a Context.
 * Each export of an internal value creates another vector/root; scalar and host exports are
 * ordinary Java values. The zero-element case still owns a valid allocation so close and GC
 * follow the same lifetime rules. No borrowed register window escapes an API method.
 * All reads and writes are confined to the Context thread; close releases the root once.
 */
final class ValueCells implements AutoCloseable {
  final Context owner;
  final int size;
  private final HeapRoot root;
  private boolean closed;

  ValueCells(Context owner, int size) {
    this.owner = owner;
    this.size = size;
    VM vm = owner.runtime();
    long address = vm.heap().allocate(ElxHeap.Layout.VALUES, Math.max(1, size));
    root = vm.heap().pin(address, PinMode.STRONG);
  }

  long address(int index) {
    ensureOpen();
    return Slot.address(root.address(), Objects.checkIndex(index, size));
  }

  Type type(int index) {
    return Slot.type(owner.runtime().memory(), address(index));
  }

  void ensureOpen() {
    owner.ensureOpen();
    if (closed) throw new IllegalStateException("ELX value handle is closed");
  }

  void write(int index, @Nullable Object value) {
    owner.write(address(index), value);
  }

  void copyTo(int index, ValueSpan destination, int at) {
    long source = address(index);
    VM vm = owner.runtime();
    destination.set(at, Slot.type(vm.memory(), source), Slot.bits(vm.memory(), source));
  }

  Pin pin(int index) {
    ValueCells copy = new ValueCells(owner, 1);
    try {
      Slot.copy(owner.runtime().memory(), copy.address(0), address(index), 1);
      return new Pin(copy);
    } catch (RuntimeException | Error failure) {
      copy.close();
      throw failure;
    }
  }

  /**
   * Exports one cell without exposing its managed address.
   * Internal objects receive an independent strong root. External adapters unwrap to the original
   * Java callback/object so repeated import/export preserves host identity. Null and void keep
   * separate Java representations.
   *
   * @param index zero-based cell index
   * @return Java value, null, VoidValue, or a new caller-owned Pin
   */
  @Nullable Object export(int index) {
    VM vm = owner.runtime();
    long address = address(index);
    Type type = Slot.type(vm.memory(), address);
    long bits = Slot.bits(vm.memory(), address);
    return switch (type) {
      case VOID -> VoidValue.INSTANCE;
      case NULL -> null;
      case BYTE -> (byte) bits;
      case SHORT -> (short) bits;
      case INT -> (int) bits;
      case UBYTE, USHORT -> (int) Type.normalize(bits, type);
      case UINT -> Type.normalize(bits, type);
      case LONG, ULONG -> bits;
      case BOOL -> bits != 0;
      case FLOAT -> Float.intBitsToFloat((int) bits);
      case DOUBLE -> Double.longBitsToDouble(bits);
      case STRING -> vm.heap().exportString(bits);
      case EXTERNAL -> owner.exportHost(vm.external().exportValue(address));
      default -> pin(index);
    };
  }

  @Override
  public void close() {
    if (closed) return;
    root.close();
    closed = true;
  }
}
