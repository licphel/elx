package io.viki.momentum.elx;

import io.viki.elx.api.Call;
import io.viki.elx.api.Context;
import io.viki.elx.api.Type;
import io.viki.elx.api.Result;
import io.viki.elx.api.Pin;
import io.viki.elx.api.Library;

/** Application-facing calls, roots, nested host callbacks and exceptional cleanup. */
public final class HostInvocationTests {
  private static int checks;

  public static void main(String[] args) {
    try (Context context = Context.open()) {
      context.install(Library.create().function("nested", call -> {
        try (Result result = context.call("doubleValue", Call.of(call.getInt(0)))) {
          context.collect();
          call.returns(result.getInt(0));
        }
      }));
      try (var ignored = context.eval(
          "function doubleValue(x) { return x*2; } "
              + "function run(x) { return {value=nested(x)}; } "
              + "function empty() {} function fail() { throw('expected'); }")) {
      }
      Result expired;
      try (Result result = context.call("run", Call.of(21))) {
        check(result.size() == 1 && result.type(0) == Type.TABLE, "Named call returns a table");
        context.collect();
        try (Pin table = result.pin(0)) {
          check(table.contains("value"), "Returned table survives forced GC");
          check(table.getInt("value") == 42, "Nested calls preserve results");
        }
        expired = result;
      }
      failure(() -> expired.type(0));
      for (int i = 0; i < 20; i++) {
        failure(() -> {
          try (Result ignored = context.call("fail", Call.of())) { }
        });
        try (Result result = context.call("doubleValue", Call.of(i))) {
          check(result.getInt(0) == i * 2, "Failed calls release all nested state");
        }
      }
      try (Result result = context.call("empty", Call.of())) {
        check(result.size() == 0, "Empty results are not an explicit null");
        failure(() -> {
          try (Result ignored = context.call("unknown_function", Call.of())) { }
        });
      }
    }
    System.out.println("HostInvocationTests: " + checks + " assertions passed");
  }

  private static void failure(Runnable action) {
    try {
      action.run();
    } catch (RuntimeException expected) {
      checks++;
      return;
    }
    throw new AssertionError("Expected invalid/expired call to fail");
  }

  private static void check(boolean passed, String message) {
    checks++;
    if (!passed) throw new AssertionError(message);
  }
}
