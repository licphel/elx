package io.viki.elx;

import io.viki.elx.api.Call;
import io.viki.elx.api.CompiledScript;
import io.viki.elx.api.Context;
import io.viki.elx.api.HostObject;
import io.viki.elx.api.Library;
import io.viki.elx.api.VoidValue;
import io.viki.elx.api.Pin;
import io.viki.elx.api.Result;
import io.viki.elx.api.Type;
import io.viki.elx.memory.HostAccess;
import io.viki.elx.api.Metamethod;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** Owned snapshots, independent pins, nullable host fields and runtime-bound native definitions. */
public final class ResultsTests {
  private static int checks;

  public static void main(String[] args) {
    try (Context context = Context.open()) {
      Result first = context.eval("return 42, 'hello', [7], null");
      equal(first.size(), 4);
      equal(first.type(0), Type.INT);
      equal(first.type(3), Type.NULL);
      try (Result later = context.eval("return 99")) {
        context.collect();
        equal(first.getInt(0), 42);
        equal(first.getString(1), "hello");
        equal(first.get(3), null);
      }
      Pin list = first.pin(2);
      first.close();
      first.close();
      expect(IllegalStateException.class, () -> first.get(0));
      context.collect();
      equal(list.size(), 1);
      equal(list.getInt(0), 7);
      list.close();
      expect(IllegalStateException.class, list::get);
      try (Result empty = context.eval("return")) {
        equal(empty.size(), 0);
        expect(IndexOutOfBoundsException.class, () -> empty.get(0));
      }
      try (Result values = context.eval("return 1.5f, 2d, true")) {
        equal(values.get(0), 1.5f);
        equal(values.get(1), 2.0);
        equal(values.get(2), true);
        expect(IndexOutOfBoundsException.class, () -> values.get(-1));
        expect(IndexOutOfBoundsException.class, () -> values.get(3));
      }
      Object host = new Object();
      context.install(Library.create().function("host", a -> a.returns(host))
          .function("nested", a -> {
            try (Result nested = context.eval("return 'nested'")) {
              a.returns(nested.getString(0));
            }
          }));
      Pin external;
      try (Result values = context.eval("return host()")) {
        external = values.pin(0);
      }
      try (external) {
        context.collect();
        equal(external.get() == host, true);
      }
      try (Result values = context.eval("return nested(), 8")) {
        equal(values.getString(0), "nested");
        equal(values.getInt(1), 8);
      }
      context.set("empty", null);
      try (Pin empty = context.pin("empty"); Pin absent = context.pin("unknown")) {
        equal(empty.get(), null);
        equal(absent.get(), VoidValue.INSTANCE);
      }
      Box box = new Box();
      context.set("box", box);
      try (Result values = context.eval("box.value=42; box.value=null; return box.value")) {
        equal(box.value, null);
        equal(values.type(0), Type.NULL);
        equal(values.get(0), null);
      }
      Settings settings = new Settings();
      context.set("settings", settings);
      try (Result values = context.eval("settings.value=42; return settings.value")) {
        equal(values.getInt(0), 42);
      }
      try (Result values = context.eval("return settings + settings")) {
        equal(values.getLong(0), 42L);
      }
      context.set("settings", null);
      context.collect();
      equal(settings.collections, 1);
    }
    Context context = Context.open();
    Result result = context.eval("return 'held'");
    Pin pin = result.pin(0);
    context.close();
    expect(IllegalStateException.class, pin::get);
    expect(IllegalStateException.class, () -> result.get(0));
    result.close();
    pin.close();

    CompiledScript compiled;
    try (Context first = Context.open()) {
      first.install(Library.create().function("message", call -> call.returns("runtime-owned")));
      compiled = first.compile("native function message(); return message();");
    }
    try (Context second = Context.open(); Result value = second.execute(compiled)) {
      second.collect();
      equal(value.getString(0), "runtime-owned");
    }
    System.out.println("ELX Results: " + checks + " checks passed");
  }

  private static final class Box implements HostObject {
    private @Nullable Object value;

    @Override
    public @Nullable Object get(@Nullable Object key) {
      if (!"value".equals(key)) throw new IllegalArgumentException("Unknown field: " + key);
      return value;
    }

    @Override
    public void set(@Nullable Object key, @Nullable Object value) {
      if (!"value".equals(key)) throw new IllegalArgumentException("Unknown field: " + key);
      this.value = value;
    }
  }

  // Low-level dispatch coverage stays internal; it is not a second Java integration API.
  private static final class Settings implements HostAccess {
    private @Nullable Object value;
    private int collections;

    @Override
    public void elx_handle(Metamethod method, io.viki.elx.lib.NativeCall args) {
      switch (method) {
        case GET -> args.ro(value);
        case SET -> value = args.o(2);
        case ADD -> args.rl(42);
        case GC -> collections++;
        default -> { }
      }
    }
  }

  private static void equal(@Nullable Object actual, @Nullable Object expected) {
    checks++;
    if (!Objects.equals(actual, expected)) throw new AssertionError(actual + " != " + expected);
  }

  private static void expect(Class<? extends Throwable> type, Runnable action) {
    checks++;
    try {
      action.run();
    } catch (Throwable failure) {
      if (type.isInstance(failure)) return;
      throw new AssertionError(failure);
    }
    throw new AssertionError("Expected " + type.getSimpleName());
  }
}
