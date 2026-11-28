/*
 * MIT License
 *
 * Copyright (c) 2026 Licphel
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package io.viki.elx.lib.std;

import io.viki.elx.lib.NativeCall;
import io.viki.elx.lib.SymbolTable;

import java.util.function.DoubleUnaryOperator;

/**
 * Shared helpers for the standard host libraries. Every method is stateless and
 * safe to call from any module builder; the class is not instantiable.
 * <p>
 * The helpers keep module implementations free of repeated argument-count
 * checks, numeric coercion, and return-value plumbing, so each module class
 * only describes its operations.
 */
public final class StdUtil {
  private StdUtil() {
  }

  /**
   * Registers a unary {@code double -> double} math function.
   *
   * @param library   target module library
   * @param name      function name
   * @param operation operation applied to the single argument
   */
  public static void unaryDouble(SymbolTable library, String name, DoubleUnaryOperator operation) {
    library.function(name, args -> {
      args.arity(1);
      args.rd(operation.applyAsDouble(args.d(0)));
    });
  }

  /**
   * Computes the minimum or maximum over all numeric arguments.
   *
   * @param args    invocation arguments; at least one is required
   * @param minimum {@code true} for minimum, {@code false} for maximum
   * @throws IllegalArgumentException when no arguments are supplied
   */
  public static void extreme(NativeCall args, boolean minimum) {
    if (args.size() == 0) {
      throw new IllegalArgumentException("min/max expects at least one number");
    }
    double result = args.d(0);
    for (int i = 1; i < args.size(); i++) {
      if (minimum) {
        result = Math.min(result, args.d(i));
      } else {
        result = Math.max(result, args.d(i));
      }
    }
    args.rd(result);
  }
}
