package io.viki.momentum.elx;

import io.viki.elx.api.Context;
import io.viki.elx.api.Result;
import io.viki.elx.api.Type;
import io.viki.elx.api.VoidValue;

import io.viki.elx.api.Call;
import io.viki.elx.api.HostObject;
import io.viki.elx.api.Pin;



import java.util.Objects;

/** Executable checks for the built-in assertion, throwing, and protected-call contracts. */
public final class PcallTests {
  private static int checks;

  private PcallTests() { }

  public static void main(String[] args) {
    run();
  }

  public static void run() {
    try (Context context = Context.open()) {
      try (Result values = execute(context, "return assert(true), assert(true, 'unused')")) {
        equal(values.size(), 2);
        equal(values.type(0), Type.BOOL);
        equal(value(values, 0), true);
        equal(value(values, 1), true);
      }

      AssertionError defaultAssertion = expect(AssertionError.class,
          () -> execute(context, "assert(false)"));
      equal(defaultAssertion.getMessage(), "assertion failed");
      AssertionError voidAssertion = expect(AssertionError.class,
          () -> execute(context, "assert(bool(void))"));
      equal(voidAssertion.getMessage(), "assertion failed");
      AssertionError describedAssertion = expect(AssertionError.class,
          () -> execute(context, "assert(false, 'assert detail')"));
      equal(describedAssertion.getMessage(), "assert detail");
      RuntimeException thrown = expect(RuntimeException.class,
          () -> execute(context, "throw('throw detail')"));
      equal(thrown.getMessage(), "throw detail");
      expect(IllegalArgumentException.class,
          () -> execute(context, "pcall(function() { return 1 })"));
      expect(IllegalArgumentException.class,
          () -> execute(context, "pcall(function() {}, function() {}, function() {})"));
      IllegalArgumentException invalidHandler = expect(IllegalArgumentException.class,
          () -> execute(context, "pcall(function() { return 1 }, {})"));
      equal(invalidHandler.getMessage(), "pcall argument 1 must be callable");

      try (Result values = execute(context,
          "local handlerCalls=[0]; " +
              "local ok,value,calls=pcall(" +
              "function() { return 7 }, " +
              "function(error) { handlerCalls[0]+=1; return 8 }); " +
              "return ok,value,handlerCalls[0]")) {
        equal(values.size(), 3);
        equal(value(values, 0), true);
        equal(value(values, 1), 7L);
        equal(value(values, 2), 0L);
      }

      try (Result values = execute(context,
          "local ok,a,b,c,d,e,f,g,h,i,j,k,l,m,n,o=" +
              "pcall(function() { return 1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16 }, " +
              "function(error) { return -1 }); " +
              "return ok,a,b,c,d,e,f,g,h,i,j,k,l,m,n,o")) {
        equal(values.size(), 16);
        equal(value(values, 0), true);
        for (int index = 1; index < 16; index++) {
          equal(value(values, index), (long) index);
        }
      }

      try (Result values = execute(context,
          "local handlerCalls=[0]; " +
              "local ok,kind,cause,trace,calls=pcall(" +
              "function() { throw('target failure') }, " +
              "function(error) { handlerCalls[0]+=1; " +
              "return type(error),error.cause,type(error.stacktrace),handlerCalls[0] }); " +
              "return ok,kind,cause,trace,calls")) {
        equal(values.size(), 5);
        equal(value(values, 0), false);
        equal(value(values, 1), "table");
        equal(value(values, 2), "RuntimeException: target failure");
        equal(value(values, 3), "string");
        equal(value(values, 4), 1L);
      }

      try (Result values = execute(context,
          "local ok,cause=pcall(function() { assert(false,'assert from target') }, " +
              "function(error) { return error.cause }); return ok,cause")) {
        equal(values.size(), 2);
        equal(value(values, 0), false);
        equal(value(values, 1), "AssertionError: assert from target");
      }

      hostCallable(context);

      RuntimeException handlerFailure = expect(RuntimeException.class,
          () -> execute(context,
              "pcall(function() { throw('target failure') }, " +
                  "function(error) { throw('handler failure') })"));
      equal(handlerFailure.getMessage(), "handler failure");
    }
    System.out.println("ELX pcall/assert/throw: " + checks + " checks passed");
  }

  private static void hostCallable(Context context) {
    HostCallable callback = new HostCallable();
    context.set("callback", callback);
    try {
      try (Result values = execute(context,
          "local ok,value=pcall(callback,function(error) { return 0 }); return ok,value")) {
        equal(value(values, 0), true);
        equal(value(values, 1), 31L);
      }
      try (Result values = execute(context,
          "local ok,value=pcall(function() { throw('host target') },callback); return ok,value")) {
        equal(value(values, 0), false);
        equal(value(values, 1), "host handled");
      }
      equal(callback.calls, 1);
    } finally {
      context.set("callback", null);
      context.collect();
    }
  }

  private static Result execute(Context context, String source) {
    return context.eval(source);
  }

  private static final class HostCallable implements HostObject {
    private int calls;

    @Override
    public void call(Call args) {
      if (args.size() == 1) {
        args.returns(31l);
        return;
      }
      if (args.size() != 2) throw new AssertionError("Expected self and an error table");
      try (Pin error = args.pin(1)) {
        equal(error.type(), Type.TABLE);
      }
      calls++;
      args.returns("host handled");
    }
  }

  private static Object value(Result results, int index) {
    Object value = results.get(index);
    return value instanceof Integer integer ? integer.longValue() : value;
  }

  private static <T extends Throwable> T expect(Class<T> type, Runnable action) {
    checks++;
    try {
      action.run();
    } catch (Throwable failure) {
      if (type.isInstance(failure)) return type.cast(failure);
      throw new AssertionError("Expected " + type.getSimpleName() + ", got " + failure, failure);
    }
    throw new AssertionError("Expected " + type.getSimpleName());
  }

  private static void equal(Object actual, Object expected) {
    checks++;
    if (!Objects.equals(actual, expected)) {
      throw new AssertionError("Expected " + expected + ", got " + actual);
    }
  }
}
