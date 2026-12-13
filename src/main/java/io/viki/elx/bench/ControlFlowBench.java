package io.viki.elx.bench;

/** Single-threaded call and branch benchmarks with checked results and warmup. */
final class ControlFlowBench {
  private static final int ITERATIONS = 500_000;
  private static final int WARMUP = 6;
  private static final int ROUNDS = 9;
  private static final String CALLS = """
      function step(x) { return x + 1 }
      local total = 0
      for i=0, i<$N, i++ {
        total = step(total)
      }
      return total
      """;
  private static final String BRANCHES = """
      local total = 0
      for i=0, i<$N, i++ {
        if i < $HALF { continue }
        total++
      }
      return total
      """;

  private ControlFlowBench() {
  }

  private static int step(int x) {
    return x + 1;
  }

  private static long calls() {
    int total = 0;
    for (int i = 0; i < ITERATIONS; i++) {
      total = step(total);
    }
    return total;
  }

  private static long branches() {
    int total = 0;
    for (int i = 0; i < ITERATIONS; i++) {
      if (i < ITERATIONS / 2) continue;
      total++;
    }
    return total;
  }

  public static void main(String[] args) {
    String limit = Integer.toString(ITERATIONS);
    Bench.run("calls", CALLS.replace("$N", limit), ControlFlowBench::calls, WARMUP, ROUNDS);
    Bench.run("branches", BRANCHES.replace("$N", limit).replace("$HALF", Integer.toString(ITERATIONS / 2)),
        ControlFlowBench::branches, WARMUP, ROUNDS);
    Bench.run("recursive calls", Fib28Bench.CODE.replace("$N", Integer.toString(Fib28Bench.N)),
        () -> Fib28Bench.javaRun(Fib28Bench.N), WARMUP, ROUNDS);
  }
}
