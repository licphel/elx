package io.viki.elx.api;

import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Public interop contract, including operations that used to stop at ObjectAdapter. */
public final class HostObjectTests {
  private static int checks;

  public static void main(String[] args) {
    tokenizerCopies();
    try (Context context = Context.open()) {
      EnumSet<Metamethod> seen = EnumSet.noneOf(Metamethod.class);
      HostObject target = new HostObject() {
        @Override
        public void elxHandle(Metamethod method, Call call) {
          seen.add(method);
          check(call.size() >= 1, method + " receives operands/self");
          if (method == Metamethod.GC) {
            check(call.get(0) == this, "GC preserves original Java identity");
          } else if (method == Metamethod.STR) {
            check(call.get(0) == this, "STR receives self");
            call.returns("host-value");
          } else if (method.booleanResult()) {
            call.returns(true);
          } else if (method == Metamethod.SET || method == Metamethod.INIT) {
            // Side-effect-only hooks have no results.
          } else {
            call.returns(41);
          }
        }
      };
      context.set("target", target);
      Map<Metamethod, String> operations = Map.ofEntries(
          Map.entry(Metamethod.ADD, "target+2"), Map.entry(Metamethod.SUB, "target-2"),
          Map.entry(Metamethod.MUL, "target*2"), Map.entry(Metamethod.DIV, "target/2"),
          Map.entry(Metamethod.MOD, "target%2"), Map.entry(Metamethod.AND, "target&2"),
          Map.entry(Metamethod.OR, "target|2"), Map.entry(Metamethod.XOR, "target^2"),
          Map.entry(Metamethod.SHL, "target<<2"), Map.entry(Metamethod.SHR, "target>>2"),
          Map.entry(Metamethod.USHR, "target>>>2"), Map.entry(Metamethod.POS, "+target"),
          Map.entry(Metamethod.NEG, "-target"), Map.entry(Metamethod.INV, "~target"),
          Map.entry(Metamethod.NOT, "!target"), Map.entry(Metamethod.BOOL, "bool(target)"),
          Map.entry(Metamethod.EQ, "target==2"), Map.entry(Metamethod.NE, "target!=2"),
          Map.entry(Metamethod.LT, "target<2"), Map.entry(Metamethod.LE, "target<=2"),
          Map.entry(Metamethod.GT, "target>2"), Map.entry(Metamethod.GE, "target>=2"),
          Map.entry(Metamethod.GET, "target.field"), Map.entry(Metamethod.CALL, "target(2)"),
          Map.entry(Metamethod.STR, "str(target)"), Map.entry(Metamethod.HASH, "hash(target)"));
      operations.forEach((method, expression) -> {
        try (Result result = context.eval("return " + expression)) {
          check(seen.contains(method), method + " reached HostObject");
          if (method.booleanResult()) {
            check(result.getBoolean(0), method + " returns predicate");
          } else if (method == Metamethod.STR) {
            check(result.getString(0).equals("host-value"), "STR result");
          } else {
            check(result.getInt(0) == 41, method + " result");
          }
        }
      });
      for (Metamethod method : new Metamethod[]{Metamethod.INC, Metamethod.DEC}) {
        context.set("target", target);
        try (Result ignored = context.eval(method == Metamethod.INC ? "target++" : "target--")) {
          check(seen.contains(method), method + " reached HostObject");
        }
      }
      context.set("target", target);
      try (Result ignored = context.eval("target.field=2")) {
        check(seen.contains(Metamethod.SET), "SET reaches HostObject");
      }
      // INIT is an explicit protocol hook; no implicit object construction syntax exists.
      context.install(Library.create().function("initialize", call -> target.elxHandle(Metamethod.INIT, call)));
      try (Result ignored = context.call("initialize", Call.of(target))) {
        check(seen.contains(Metamethod.INIT), "Explicit INIT protocol");
      }
      context.set("target", VoidValue.INSTANCE);
      context.collect();
      check(seen.equals(EnumSet.allOf(Metamethod.class)), "All hooks, including GC, were delivered: " + seen);
      defaults(context);
      rightOperandAndFallback(context);
      voidAndNull(context);
      reusedStorage(context);
    }
    System.out.println("Public host object checks: " + checks + " passed");
  }

  private static void defaults(Context context) {
    AtomicInteger field = new AtomicInteger(3);
    HostObject object = new HostObject() {
      @Override
      public Object get(Object key) {
        return field.get();
      }

      @Override
      public void set(Object key, Object value) {
        field.set((Integer) value);
      }

      @Override
      public void call(Call call) {
        check(call.get(0) == this, "Convenience CALL receives self");
        call.returns(call.getInt(1) + field.get());
      }
    };
    context.set("object", object);
    try (Result result = context.eval("object.field=7; return object.field, object(2)")) {
      check(result.getInt(0) == 7 && result.getInt(1) == 9, "GET/SET/CALL default delegation");
    }
    try (Result result = context.eval("return object")) {
      check(result.get(0) == object, "Host identity round trip");
    }
  }

  private static void rightOperandAndFallback(Context context) {
    HostObject object = new HostObject() {
      @Override
      public void elxHandle(Metamethod method, Call call) {
        if (method == Metamethod.ADD) {
          check(call.getInt(0) == 2 && call.get(1) == this, "Right-hand hook preserves operand order");
          call.returns(99);
        } else if (method == Metamethod.EQ) {
          call.returns(true);
        } else {
          HostObject.super.elxHandle(method, call);
        }
      }
    };
    context.set("right", object);
    try (Result result = context.eval("return 2+right, right!=2")) {
      check(result.getInt(0) == 99, "Right-hand ADD result");
      check(!result.getBoolean(1), "Unavailable NE falls back to inverted EQ");
    }
  }

  private static void tokenizerCopies() {
    Tokenizer scanner = new Tokenizer("local a=1\n/* block\ncomment */\nlocal b=2\r\n", true);
    Token.Span current;
    do {
      Tokenizer copy = new Tokenizer(scanner);
      Token.Span expected = scanner.next();
      current = copy.next();
      check(current.equals(expected), "Tokenizer copy preserves position and comment state");
      Tokenizer independent = new Tokenizer(copy);
      Token.Span next = independent.next();
      check(copy.next().equals(next), "Lookahead copy advances independently");
    } while (current.kind() != Token.EOF);
  }

  private static void reusedStorage(Context context) {
    // These distinct names have the same Java hash.
    try (Result result = context.eval("return {Aa=1, BB=2}"); Pin table = result.pin(0)) {
      Pin closed = table.pin("Aa");
      closed.close();
      try (Pin kept = table.pin("BB")) {
        closed.close();
        table.set("BB", 3);
        context.collect();
        check(table.getInt("Aa") == 1 && table.getInt("BB") == 3, "Colliding keys read live values");
        check(Integer.valueOf(2).equals(kept.get()), "A reused cell retains its own snapshot");
        try {
          closed.get();
          throw new AssertionError("Closed Pin became readable after reuse");
        } catch (IllegalStateException expected) {
          check(expected.getMessage().contains("closed"), "Closed Pin stays closed");
        }
      }
    }
  }

  private static void voidAndNull(Context context) {
    context.set("v", VoidValue.INSTANCE);
    context.set("n", null);
    try (Result result = context.eval("return v, n, {v=v, n=n}"); Pin table = result.pin(2)) {
      check(result.get(0) == VoidValue.INSTANCE && result.type(0) == Type.VOID, "Void import/export");
      check(result.get(1) == null && result.type(1) == Type.NULL, "Null import/export");
      check(table.contains("v") && table.contains("n") && !table.contains("absent"), "Stored void/null versus absence");
      check(table.rawGet("absent") == VoidValue.INSTANCE, "Missing entry exports void");
    }
    context.install(Library.create().function("hostVoid", call -> call.returns(VoidValue.INSTANCE)));
    try (Result result = context.call("hostVoid", Call.of())) {
      check(result.size() == 1 && result.get(0) == VoidValue.INSTANCE, "Callback void return");
    }
  }

  private static void check(boolean condition, String message) {
    checks++;
    if (!condition) {
      throw new AssertionError(message);
    }
  }
}
