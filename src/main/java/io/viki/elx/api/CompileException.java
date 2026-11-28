package io.viki.elx.api;

import java.io.Serial;

/**
 * Compilation diagnostic with an original-source span, including preprocessor origin mapping.
 * The message contains the source name when available and one-based line/column coordinates.
 * The exception is an immutable diagnostic suitable for transfer to editor or reporting threads;
 * it retains source coordinates, not a live Context.
 */
public final class CompileException extends RuntimeException {
  @Serial
  private static final long serialVersionUID = 2026112800L;
  /**
   * Original-source location retained independently of compiler or Context lifetime.
   */
  private final Token.Span span;

  /**
   * Creates a diagnostic for a source span and formats its location into the message.
   *
   * @param message explanation without the location prefix
   * @param span token or source range identifying the failing input
   */
  public CompileException(String message, Token.Span span) {
    super((span.sourceName() == null ? "" : span.sourceName() + ":")
        + "Line " + span.line() + ", column " + span.column() + ": " + message);
    this.span = span;
  }

  /**
   * Returns the original source range associated with the diagnostic.
   *
   * @return immutable token span
   */
  public Token.Span span() {
    return span;
  }

  /**
   * Returns the one-based original source line.
   *
   * @return line number
   */
  public int line() {
    return span.line();
  }

  /**
   * Returns the one-based original source column measured in UTF-16 code units.
   *
   * @return column number
   */
  public int column() {
    return span.column();
  }
}
