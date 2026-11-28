package io.viki.elx.bench;

import io.viki.elx.api.CompileException;
import io.viki.elx.asm.Optimizer;
import io.viki.elx.asm.Prototype;
import io.viki.elx.compile.Compiler;
import io.viki.elx.lib.SymbolLibrary;
import io.viki.elx.memory.Slot;

public final class CaptureTests {
  private CaptureTests() {}

  public static void main(String[] args) {
    run();
  }

  public static void run() {
    Compiler compiler = new Compiler();
    for (String modification : new String[]{"x=2", "x+=2", "x-=2", "x*=2", "x/=2", "x%=2",
        "x&=2", "x|=2", "x^=2", "x<<=2", "x>>=2", "++x", "--x", "x++", "x--", "local p=&x"}) {
      rejects(compiler, "local x=1;return function(){" + modification + ";}");
      rejects(compiler, "local function outer(x){return function(){" + modification + ";}};return outer(1);");
      rejects(compiler, "local x=1;return function(){return function(){" + modification + ";};};");
    }
    String[] programs = {
        "local x=3;local f=function(){local y=x;y++;return y;};return f()+f()+x;",
        "local x=3;local f=function(){return x;};x=9;return f();",
        "local state={n=0};local f=function(){state.n++;};f();f();return state.n;",
        "local state=[0];local f=function(){state[0]++;};f();f();return state[0];",
        "local x=0;local p=&x;local f=function(){(*p)++;};f();f();return x;",
        "local function d(fn,rep){return function(args...){local remaining=rep;while(bool(remaining--)){fn(*args);}};}"
            + "local state={n=0};@d(3) @d(2) local function f(n){state.n+=n;}f(1);f(1);return state.n;"
    };
    long[] expected = {11, 3, 2, 2, 2, 12};
    for (boolean nativeMemory : new boolean[]{false,true}) {
      for (int i = 0; i < programs.length; i++) {
        var raw = compiler.compileRaw("captures.elx", programs[i], SymbolLibrary.EMPTY);
        for (var image : new Prototype[]{raw, Optimizer.optimize(raw)}) {
          try (Bench.Runtime runtime = new Bench.Runtime(nativeMemory)) {
            if (runtime.vm.execute(image) != 1 || Slot.bits(runtime.memory, runtime.vm.results()) != expected[i]) {
              throw new AssertionError("Read-only capture case " + i);
            }
          }
        }
      }
    }
    System.out.println("ELX captures: read-only bindings, per-call locals, mutable containers and explicit pointers passed");
  }

  private static void rejects(Compiler compiler, String source) {
    try {
      compiler.compile(source);
    } catch (CompileException expected) {
      if (!expected.getMessage().contains("captured variable") && !expected.getMessage().contains("Captured variables")) {
        throw new AssertionError("Unexpected capture diagnostic: " + source, expected);
      }
      return;
    }
    throw new AssertionError("Accepted modification of captured binding: " + source);
  }
}
