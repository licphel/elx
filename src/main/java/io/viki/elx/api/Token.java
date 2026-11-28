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

package io.viki.elx.api;

import org.jspecify.annotations.Nullable;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * ELX token kinds and their fixed spellings. The enum also publishes immutable
 * lookup maps used by the tokenizer and a prefix matcher for punctuation and
 * operators. Lookup tables are constructed once during class initialization.
 */
public enum Token {
  /** No fixed spelling matched; not a source token. */
  NONE("<none>", false),
  /** User or native symbol name before binding resolution. */
  IDENTIFIER("<identifier>", false),
  /** Numeric literal classified as ubyte before payload decoding. */
  UBYTE_LITERAL("<ubyte>", false),
  /** Numeric literal classified as int before payload decoding. */
  INT_LITERAL("<int>", false),
  /** Numeric literal classified as uint before payload decoding. */
  UINT_LITERAL("<uint>", false),
  /** Numeric literal classified as short before payload decoding. */
  SHORT_LITERAL("<short>", false),
  /** Numeric literal classified as ushort before payload decoding. */
  USHORT_LITERAL("<ushort>", false),
  /** Numeric literal classified as long before payload decoding. */
  LONG_LITERAL("<long>", false),
  /** Numeric literal classified as ulong before payload decoding. */
  ULONG_LITERAL("<ulong>", false),
  /** Numeric literal classified as float before payload decoding. */
  FLOAT_LITERAL("<float>", false),
  /** Numeric literal classified as double before payload decoding. */
  DOUBLE_LITERAL("<double>", false),
  /** Quoted string literal; its span includes the delimiters. */
  STRING("<string>", false),
  /** Source token {@code (} for left paren. */
  LEFT_PAREN("(", true),
  /** Source token {@code )} for right paren. */
  RIGHT_PAREN(")", true),
  /** Source token {@code [} for left bracket. */
  LEFT_BRACKET("[", true),
  /** Source token {@code ]} for right bracket. */
  RIGHT_BRACKET("]", true),
  /** Opens a table literal or a statement block, according to parser context. */
  LEFT_BRACE("{", true),
  /** Closes a table literal or a statement block. */
  RIGHT_BRACE("}", true),
  /** Source token {@code ,} for comma. */
  COMMA(",", true),
  /** Source token {@code .} for dot. */
  DOT(".", true),
  /** Source token {@code ...} for ellipsis. */
  ELLIPSIS("...", true),
  /** Source token {@code :} for colon. */
  COLON(":", true),
  /** Source token {@code ->} for arrow. */
  ARROW("->", true),
  /** Source token {@code ?} for question. */
  QUESTION("?", true),
  /** Source token {@code @} for at. */
  AT("@", true),
  /** Statement separator: semicolon, or a physical newline when preservation is enabled. */
  SEP("<separator>", false),
  /** Source token {@code +} for plus. */
  PLUS("+", true),
  /** Source token {@code ++} for increment. */
  INCREMENT("++", true),
  /** Source token {@code --} for decrement. */
  DECREMENT("--", true),
  /** Source token {@code -} for minus. */
  MINUS("-", true),
  /** Source token {@code *} for star. */
  STAR("*", true),
  /** Source token {@code **} for star star. */
  STAR_STAR("**", true),
  /** Source token {@code /} for slash. */
  SLASH("/", true),
  /** Source token {@code %} for percent. */
  PERCENT("%", true),
  /** Source token {@code &} for amp. */
  AMP("&", true),
  /** Source token {@code |} for pipe. */
  PIPE("|", true),
  /** Source token {@code ^} for caret. */
  CARET("^", true),
  /** Source token {@code ~} for tilde. */
  TILDE("~", true),
  /** Source token {@code !} for bang. */
  BANG("!", true),
  /** Source token {@code <<} for shift left. */
  SHIFT_LEFT("<<", true),
  /** Source token {@code >>} for shift right. */
  SHIFT_RIGHT(">>", true),
  /** Source token {@code >>>} for shift unsigned right. */
  SHIFT_UNSIGNED_RIGHT(">>>", true),
  /** Source token {@code =} for equal. */
  EQUAL("=", true),
  /** Source token {@code ==} for equal equal. */
  EQUAL_EQUAL("==", true),
  /** Source token {@code !=} for bang equal. */
  BANG_EQUAL("!=", true),
  /** Source token {@code <} for less. */
  LESS("<", true),
  /** Source token {@code <=} for less equal. */
  LESS_EQUAL("<=", true),
  /** Source token {@code >} for greater. */
  GREATER(">", true),
  /** Source token {@code >=} for greater equal. */
  GREATER_EQUAL(">=", true),
  /** Source token {@code &&} for and and. */
  AND_AND("&&", true),
  /** Source token {@code ||} for or or. */
  OR_OR("||", true),
  /** Source token {@code &&=} for and and equal. */
  AND_AND_EQUAL("&&=", true),
  /** Source token {@code ||=} for or or equal. */
  OR_OR_EQUAL("||=", true),
  /** Source token {@code +=} for plus equal. */
  PLUS_EQUAL("+=", true),
  /** Source token {@code -=} for minus equal. */
  MINUS_EQUAL("-=", true),
  /** Source token {@code *=} for star equal. */
  STAR_EQUAL("*=", true),
  /** Source token {@code /=} for slash equal. */
  SLASH_EQUAL("/=", true),
  /** Source token {@code %=} for percent equal. */
  PERCENT_EQUAL("%=", true),
  /** Source token {@code &=} for amp equal. */
  AMP_EQUAL("&=", true),
  /** Source token {@code |=} for pipe equal. */
  PIPE_EQUAL("|=", true),
  /** Source token {@code ^=} for caret equal. */
  CARET_EQUAL("^=", true),
  /** Source token {@code ~=} for tilde equal. */
  TILDE_EQUAL("~=", true),
  /** Source token {@code <<=} for shift left equal. */
  SHIFT_LEFT_EQUAL("<<=", true),
  /** Source token {@code >>=} for shift right equal. */
  SHIFT_RIGHT_EQUAL(">>=", true),
  /** Source token {@code >>>=} for shift unsigned right equal. */
  SHIFT_UNSIGNED_RIGHT_EQUAL(">>>=", true),
  /** Declares a lexically scoped binding. */
  LOCAL("local", true, true),
  /** Declares a compile-time host binding. */
  NATIVE("native", true, true),
  /** Begins a function declaration or expression. */
  FUNCTION("function", true, true),
  /** Returns zero or more values. */
  RETURN("return", true, true),
  /** Begins a conditional branch. */
  IF("if", true, true),
  /** Introduces an alternative conditional branch. */
  ELSE("else", true, true),
  /** Begins a condition-controlled loop. */
  WHILE("while", true, true),
  /** Begins a counted or function-iterator loop. */
  FOR("for", true, true),
  /** Separates loop variables from the iterable function. */
  IN("in", true, true),
  /** Exits the current loop. */
  BREAK("break", true, true),
  /** Advances to the current loop step. */
  CONTINUE("continue", true, true),
  /** Boolean true literal. */
  TRUE("true", true, true),
  /** Boolean false literal. */
  FALSE("false", true, true),
  /** Explicit null literal. */
  NULL("null", true, true),
  /** Void sentinel literal. */
  VOID("void", true, true),
  /** Selects the live global environment table. */
  ENV("env", true, true),
  /** Convenient print statement or callable built-in. */
  PRINT("print", true, true),
  /** End of source; repeated reads continue to return EOF. */
  EOF("<eof>", false),
  /** Scanner error marker used by source tooling. */
  ERROR("<error>", false);

  /**
   * Immutable lookup of canonical spellings, including diagnostic placeholders, to token kinds.
   */
  public static final Map<String, Token> BY_SPELLING;
  /**
   * Immutable reverse lookup of token kinds to canonical spellings or placeholders.
   */
  public static final Map<Token, String> SPELLINGS;
  /**
   * Immutable source spellings for punctuation, operators, and reserved keywords only.
   */
  public static final Map<String, Token> FIXED;
  private static final FixedTokenMatcher MATCHER;

  static {
    var names = new LinkedHashMap<String, Token>();
    var reverse = new EnumMap<Token, String>(Token.class);
    var fixed = new LinkedHashMap<String, Token>();
    for (Token token : values()) {
      if (names.put(token.spelling, token) != null) {
        throw new ExceptionInInitializerError("Duplicate spelling: " + token.spelling);
      }
      reverse.put(token, token.spelling);
      if (token.fixed) {
        fixed.put(token.spelling, token);
      }
    }
    BY_SPELLING = Map.copyOf(names);
    SPELLINGS = Map.copyOf(reverse);
    FIXED = Map.copyOf(fixed);
    MATCHER = new FixedTokenMatcher(FIXED);
  }

  private final String spelling;
  private final boolean fixed;
  private final boolean keyword;

  Token(String spelling, boolean fixed) {
    this(spelling, fixed, false);
  }

  Token(String spelling, boolean fixed, boolean keyword) {
    this.spelling = spelling;
    this.fixed = fixed;
    this.keyword = keyword;
  }

  /**
   * Matches the longest fixed token beginning at {@code start}.
   *
   * @param source source sequence to inspect
   * @param start  UTF-16 offset at which matching begins
   * @return matched token kind, or {@link #NONE} when the position starts a
   * variable token
   * @throws IndexOutOfBoundsException if {@code start} is outside the source
   */
  public static Token matchFixed(CharSequence source, int start) {
    return MATCHER.match(source, start);
  }

  /**
   * Returns the canonical source spelling or diagnostic placeholder.
   *
   * @return token spelling
   */
  public String spelling() {
    return spelling;
  }

  /**
   * Tests whether the token has a fixed spelling recognized by the scanner.
   *
   * @return {@code true} for punctuation, operators, and keywords
   */
  public boolean fixed() {
    return fixed;
  }

  /**
   * Tests whether this fixed token is a language keyword rather than punctuation
   * or an operator.
   *
   * @return {@code true} for reserved language words
   */
  public boolean keyword() {
    return keyword;
  }

  /**
   * Immutable source range with half-open UTF-16 offsets and one-based line/column coordinates.
   * The optional source name carries diagnostic origin information after preprocessing.
   * Instances contain no scanner state and are safe to share between threads.
   *
   * @param kind token kind
   * @param start inclusive UTF-16 offset
   * @param end exclusive UTF-16 offset
   * @param line one-based source line
   * @param column one-based UTF-16 source column
   * @param sourceName diagnostic source name, or null if supplied by the owning compilation
   */
  public record Span(Token kind, int start, int end, int line, int column,
                     @Nullable String sourceName) {
    /**
     * Validates a token kind and half-open source coordinates.
     *
     * @param kind token kind
     * @param start inclusive UTF-16 offset
     * @param end exclusive UTF-16 offset
     * @param line positive one-based line
     * @param column positive one-based UTF-16 column
     * @param sourceName optional diagnostic source name
     * @throws IllegalArgumentException if offsets or line/column coordinates are invalid
     */
    public Span {
      Objects.requireNonNull(kind, "kind");
      if (start < 0 || end < start || line < 1 || column < 1) {
        throw new IllegalArgumentException("Invalid token span " + start + ".." + end
            + " at " + line + ":" + column);
      }
    }

    /**
     * Creates a span whose source name will be supplied by the owning compilation.
     *
     * @param kind token kind
     * @param start inclusive UTF-16 offset
     * @param end exclusive UTF-16 offset
     * @param line positive one-based line
     * @param column positive one-based UTF-16 column
     * @throws IllegalArgumentException if offsets or line/column coordinates are invalid
     */
    public Span(Token kind, int start, int end, int line, int column) {
      this(kind, start, end, line, column, null);
    }
  }
}
