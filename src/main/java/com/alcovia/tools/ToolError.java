package com.alcovia.tools;

final class ToolError extends RuntimeException {
  final String code;

  private ToolError(String code, String message) {
    super(message);
    this.code = code;
  }

  static ToolError invalid(String m) {
    return new ToolError("invalid_request", m);
  }

  static ToolError forbidden() {
    return new ToolError(
        "forbidden", "You are not authorized to access this resource or perform this action.");
  }

  static ToolError missing(String m) {
    return new ToolError("not_found", m);
  }

  static ToolError clarify(String m) {
    return new ToolError("needs_clarification", m);
  }
}
