package io.viki.elx.bench;

import io.viki.elx.api.Call;
import io.viki.elx.api.CompiledScript;
import io.viki.elx.api.CompileException;
import io.viki.elx.api.Context;
import io.viki.elx.api.HostFunction;
import io.viki.elx.api.HostObject;
import io.viki.elx.api.Library;
import io.viki.elx.api.VoidValue;
import io.viki.elx.api.ModuleResolver;
import io.viki.elx.api.Pin;
import io.viki.elx.api.Result;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Edit the resource script or individual scenarios, then run main directly. No game dependencies. */
public final class InteropBench {
  private static final int DEFAULT_ITERATIONS = 2_000;
  private static final int WARMUP = 2;
  private static final int ROUNDS = 3;
  private static int checks;
  private static long sink;

  public static void main(String[] args) throws IOException {
    int iterations = args.length == 0 ? DEFAULT_ITERATIONS : Integer.parseInt(args[0]);
    if (iterations < 1) throw new IllegalArgumentException("Iterations must be positive");
    try (Context context = Context.open()) {
      List<String> output = new ArrayList<>();
      context.output(output::add);
      context.budget(1_000_000);
      installHosts(context);
      try (var resource = InteropBench.class.getResourceAsStream("/elx/interop-bench.elx")) {
        if (resource == null) throw new IOException("Missing /elx/interop-bench.elx");
        String source = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        try (Result ignored = context.execute(context.compile("interop-bench.elx", source))) {
        }
      }

      argumentsAndReturns(context);
      tablesAndLists(context);
      callbacksAndObjects(context);
      ownershipAndFailures(context);
      modulesAndOutput(context, output);
      reusableCompilation();
      verifyApiSignatures();
      System.out.println("Interop checks: " + checks + " passed");

      try (Pin identity = context.pin("identity"); Pin table = context.pin("settings")) {
        Call argument = Call.of(42);
        measure("Java -> ELX scalar", iterations, () -> {
          try (Result result = identity.call(argument)) {
            sink += result.getInt(0);
          }
        });
        measure("Java -> table field", iterations, () -> sink += table.getInt("count"));
        measure("ELX -> Java -> ELX", iterations, () -> {
          try (Result result = context.call("bounce", Call.of(21))) {
            sink += result.getInt(0);
          }
        });
      }
      context.collect();
      System.out.println("Checksum: " + sink);
    }
  }

  private static void installHosts(Context context) {
    Library library = Library.create()
        .function("hostBounce", call -> {
          // Script -> Java -> script, without touching registers or raw addresses.
          try (Result result = context.call("doubleValue", Call.of(call.getInt(0)))) {
            call.returns(result.getInt(0));
          }
        })
        .function("hostReturns", call -> call.returns(7, "host", null))
        .function("hostFails", call -> { throw new IllegalStateException("expected-host-failure"); })
        .function("hostEcho", call -> {
          // returns() captures now, so a temporary Pin can close before the callback returns.
          try (Pin value = call.pin(0)) {
            call.returns(value);
          }
        })
        .function("hostForward", call -> {
          try (Result result = context.call("doubleValue", call)) {
            call.returns(result.getInt(0));
          }
        });
    context.install(library);
  }

  private static void argumentsAndReturns(Context context) {
    try (Pin function = context.pin("add");
         Result result = function.call(Call.of(1).named("c", 5).named("b", 2))) {
      check(result.getInt(0) == 8, "Named arguments can be reordered");
    }
    try (Result result = context.call("add", Call.of(1, 2))) {
      check(result.getInt(0) == 6, "Script default arguments");
    }
    try (Result result = context.call("scalars", Call.of())) {
      check(result.size() == 9, "Multiple scalar returns");
      check(result.get(0) instanceof Integer, "Unsigned-byte exports without truncation");
      check(result.get(1) instanceof Short, "Short exports as Short");
      check(result.get(2) instanceof Integer, "Int exports as Integer");
      check(result.get(3) instanceof Long, "Long exports as Long");
      check(result.get(4) instanceof Float, "Float exports as Float");
      check(result.get(5) instanceof Double, "Double exports as Double");
      check(result.getBoolean(6), "Boolean return");
      check(result.getString(7).equals("hello"), "String return");
      check(result.get(8) == null, "Explicit null return");
      failure(() -> result.getBoolean(2), "No numeric truthiness");
      failure(() -> result.getInt(4), "No implicit decimal narrowing");
    }
    try (Result empty = context.call("empty", Call.of());
         Result oneNull = context.call("explicitNull", Call.of())) {
      check(empty.size() == 0 && oneNull.size() == 1, "No results differs from explicit null");
    }
    try (Result result = context.call("identity", Call.of("中文 🌲"))) {
      check(result.getString(0).equals("中文 🌲"), "Unicode boundary");
    }
    Object object = new Object();
    try (Result result = context.call("identity", Call.of(object))) {
      check(result.get(0) == object, "Ordinary Java object identity round trip");
    }
    for (Object value : List.of((byte) -128, (short) -32768, Integer.MIN_VALUE,
        Long.MIN_VALUE, Float.NaN, Double.POSITIVE_INFINITY, false, "")) {
      try (Result result = context.call("identity", Call.of(value))) {
        check(value.equals(result.get(0)), "Boundary scalar retains value and Java type: " + value);
      }
    }
    failure(() -> {
      try (Result ignored = context.call("add", Call.of(1).named("a", 2))) { }
    }, "Duplicate positional/named argument rejected");
    failure(() -> {
      try (Result ignored = context.call("add", Call.of(1).named("unknown", 2))) { }
    }, "Unknown named argument rejected");
  }

  private static void tablesAndLists(Context context) {
    Pin table;
    try (Result result = context.call("configuration", Call.of())) {
      table = result.pin(0);
    }
    try (table) {
      context.collect();
      check(table.getString("name").equals("demo"), "Pin survives Result.close and GC");
      context.set("settings", table);
      table.set("count", 11);
      check(table.getInt("count") == 11, "Java writes ELX fields");
      check(table.contains("nullable") && table.get("nullable") == null, "Present null");
      check(!table.contains("absent") && table.rawGet("absent") == VoidValue.INSTANCE, "Missing is not null");
      try (Pin child = table.pin("child")) {
        check(child.getBoolean("enabled"), "Nested table pin");
      }
      failure(() -> table.getInt("child"), "Typed field read rejects internal objects without leaking its Pin");
      try (Pin items = table.pin("items")) {
        check(items.size() == 3 && items.getInt(0) == 10, "List indexing is zero-based");
        items.append(40);
        items.set(0, 12);
        check(items.size() == 4 && items.getInt(0) == 12, "List append and replace");
      }
      table.set("cycle", table);
      context.collect();
      try (Pin cycle = table.pin("cycle")) {
        check(cycle.getInt("count") == 11, "Cyclic containers remain references, not recursive Java copies");
      }
      check(table.remove("cycle"), "Remove raw table entry");
      try (Result result = context.call("identity", Call.of(table)); Pin returned = result.pin(0)) {
        returned.set("count", 13);
        check(table.getInt("count") == 13, "Pin arguments preserve object identity");
      }
    }
    try (Result result = context.call("metadata", Call.of()); Pin tableWithHooks = result.pin(0)) {
      check(tableWithHooks.getInt("unknown") == 99, "Language GET uses metatable hook");
      check(tableWithHooks.rawGet("unknown") == VoidValue.INSTANCE, "Raw GET bypasses hook");
      tableWithHooks.set("unknown", 5);
      check(tableWithHooks.getInt("stored") == 10, "Language SET uses metatable hook");
      tableWithHooks.rawSet("stored", 6);
      check(tableWithHooks.getInt("stored") == 6, "Raw SET bypasses hook");
    }
  }

  private static void callbacksAndObjects(Context context) {
    HostFunction twice = call -> call.returns(call.getInt(0) * 2);
    try (Result result = context.call("callback", Call.of(twice, 10))) {
      check(result.getInt(0) == 21, "Java callback passed as an argument");
    }
    try (Result result = context.call("bounce", Call.of(21))) {
      check(result.getInt(0) == 42, "Reentrant script-host-script call");
    }
    try (Result result = context.call("hostForward", Call.of(21))) {
      check(result.getInt(0) == 42, "Forward a borrowed host Call without Java reboxing");
    }
    try (Result result = context.call("callableTable", Call.of()); Pin table = result.pin(0);
         Result called = table.call(Call.of(7))) {
      check(called.getInt(0) == 17, "Table CALL metamethod through Pin.call");
    }
    try (Result result = context.call("closure", Call.of(10)); Pin closure = result.pin(0)) {
      context.collect();
      try (Result called = closure.call(Call.of(7))) {
        check(called.getInt(0) == 17, "Returned closure remains callable");
      }
    }
    Counter counter = new Counter();
    try (Result result = context.call("hostFields", Call.of(counter))) {
      check(counter.value == 8 && result.getInt(1) == 8, "HostObject field reads and writes");
      check(result.get(0) == counter, "HostObject exports original Java instance");
    }
    try (Result result = context.call("hostCall", Call.of(counter))) {
      check(result.getInt(0) == 15, "HostObject CALL sees self and explicit arguments");
    }
    context.set("counterA", counter);
    context.set("counterB", counter);
    try (Result result = context.eval("return counterA == counterB;")) {
      check(result.getBoolean(0), "Repeated imports preserve host identity");
    }
    try (Result result = context.call("hostMulti", Call.of())) {
      check(result.size() == 3 && result.getInt(0) == 7 && result.get(2) == null, "Host multiple results");
    }
    try (Result result = context.call("hostReturns", Call.of())) {
      check(result.size() == 3 && result.getString(1).equals("host"), "Java invokes host multiple-result function");
    }
    try (Result source = context.call("configuration", Call.of()); Pin table = source.pin(0);
         Result echoed = context.call("hostEcho", Call.of(table)); Pin returned = echoed.pin(0)) {
      context.collect();
      check(returned.getString("name").equals("demo"), "Host return captured before temporary Pin closes");
    }
  }

  private static void ownershipAndFailures(Context context) {
    try (Context other = Context.open(); Pin table = context.pin("settings")) {
      failure(() -> other.set("foreign", table), "Reject cross-Context Pins");
    }
    Pin closed = context.pin("settings");
    closed.close();
    closed.close();
    failure(closed::get, "Closed Pin rejects reads");
    failure(() -> context.set("closed", closed), "Closed Pin rejects imports");
    Pin exported;
    try (Result result = context.call("configuration", Call.of())) {
      Object value = result.get(0);
      check(value instanceof Pin, "Result.get wraps internal objects as Pins");
      exported = (Pin) value;
    }
    Pin child = exported.pin("child");
    exported.close();
    context.collect();
    try (child) {
      check(child.getBoolean("enabled"), "Child Pin survives parent Pin close");
    }
    Result first = context.call("identity", Call.of(1));
    try (Result second = context.call("identity", Call.of(2))) {
      first.close();
      check(second.getInt(0) == 2, "Results close in arbitrary order, not register-stack order");
      failure(() -> first.get(0), "Closed Result rejects reads");
    }
    context.set("temporary", 7);
    try (Pin retained = context.pin("temporary"); Pin globals = context.globals()) {
      check(globals.remove("temporary"), "Global table supports explicit unset");
      context.collect();
      check(retained.get().equals(7), "Independent Pin survives global unset");
    }
    for (int i = 0; i < 3; i++) {
      failure(() -> {
        try (Result ignored = context.call("fail", Call.of())) { }
      }, "Script errors propagate");
      failure(() -> {
        try (Result ignored = context.call("failHost", Call.of())) { }
      }, "Host errors propagate");
    }
    try (Result recovered = context.call("doubleValue", Call.of(2))) {
      check(recovered.getInt(0) == 4, "Failed calls do not corrupt subsequent calls");
    }
    try {
      context.compile("broken.elx", "function broken( {");
      throw new AssertionError("Expected a compile error");
    } catch (CompileException expected) {
      check(expected.line() == 1 && expected.column() > 0, "Public compile diagnostic preserves location");
    }
    Context ended = Context.open();
    ended.set("value", 2);
    Pin expired = ended.pin("value");
    ended.close();
    failure(expired::get, "Context.close invalidates dependent Pins");
    expired.close();
    context.budget(100);
    failure(() -> {
      try (Result ignored = context.eval("while (true) {}")) { }
    }, "Instruction budget stops runaway script");
    context.budget(1_000_000);
  }

  private static void modulesAndOutput(Context context, List<String> output) {
    context.moduleResolver(name -> name.equals("example") ? "return {answer=42};" : null);
    try (Pin module = context.require("example")) {
      check(module.getInt("answer") == 42, "Custom module resolver");
      context.unload("example");
      context.collect();
      check(module.getInt("answer") == 42, "Pin survives module unload");
    }
    try (Pin math = context.require("math")) {
      try (Pin sqrt = math.pin("sqrt"); Result result = sqrt.call(Call.of(9.0))) {
        check(result.getDouble(0) == 3.0, "Standard library callable");
      }
    }
    try (Result ignored = context.eval("print('redirected');")) {
      check(output.stream().anyMatch(text -> text.contains("redirected")), "print output redirection");
    }
  }

  private static void reusableCompilation() {
    try (Context first = Context.open(); Context second = Context.open()) {
      CompiledScript code = first.compile("return value + 1;");
      first.set("value", 10);
      second.set("value", 20);
      try (Result a = first.execute(code); Result b = second.execute(code)) {
        check(a.getInt(0) == 11 && b.getInt(0) == 21, "CompiledScript reused across independent Contexts");
      }
    }
  }

  private static void verifyApiSignatures() {
    for (Class<?> api : List.of(Context.class, Call.class, Pin.class, Result.class,
        CompiledScript.class, Library.class, HostObject.class, HostFunction.class,
        ModuleResolver.class, CompileException.class, VoidValue.class)) {
      for (var method : api.getMethods()) {
        publicType(method.getReturnType());
        for (Class<?> parameter : method.getParameterTypes()) publicType(parameter);
      }
    }
  }

  private static void publicType(Class<?> type) {
    while (type.isArray()) type = type.componentType();
    check(!type.getName().startsWith("io.viki.elx.")
        || type.getPackageName().equals("io.viki.elx.api"), "No internal type in public signature: " + type);
  }

  private static void measure(String name, int iterations, Runnable action) {
    for (int round = -WARMUP; round < ROUNDS; round++) {
      long start = System.nanoTime();
      for (int i = 0; i < iterations; i++) action.run();
      long elapsed = System.nanoTime() - start;
      if (round >= 0) {
        System.out.printf("%-24s round %d: %.3f ms | %.1f ns/op%n", name,
            round + 1, elapsed / 1_000_000.0, (double) elapsed / iterations);
      }
    }
  }

  private static void check(boolean condition, String message) {
    if (!condition) throw new AssertionError(message);
    checks++;
  }

  private static void failure(Runnable action, String message) {
    try {
      action.run();
    } catch (RuntimeException expected) {
      checks++;
      return;
    }
    throw new AssertionError(message);
  }

  private static final class Counter implements HostObject {
    int value = 3;

    @Override
    public Object get(Object key) {
      if (!"value".equals(key)) throw new IllegalArgumentException("Unknown field: " + key);
      return value;
    }

    @Override
    public void set(Object key, Object value) {
      if (!"value".equals(key)) throw new IllegalArgumentException("Unknown field: " + key);
      this.value = ((Number) value).intValue();
    }

    @Override
    public void call(Call call) {
      call.returns(value + call.getInt(1));
    }
  }
}
