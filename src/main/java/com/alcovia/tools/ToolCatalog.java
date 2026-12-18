package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import java.util.*;

final class ToolCatalog {
  private ToolCatalog() {}

  private static Map<String, Object> str(String description) {
    return map("type", "string", "minLength", 1, "maxLength", 10000, "description", description);
  }

  private static Map<String, Object> format(String description, String format) {
    var p = str(description);
    p.put("format", format);
    return p;
  }

  private static Map<String, Object> tool(
      String name, String description, Map<String, Object> properties, String... required) {
    return map(
        "name",
        name,
        "description",
        description,
        "parameters",
        map(
            "type",
            "object",
            "properties",
            properties,
            "required",
            List.of(required),
            "additionalProperties",
            false));
  }

  private static Map<String, Object> student() {
    return str("Exact student_id from list_students, never a guessed name.");
  }

  static List<Map<String, Object>> definitions() {
    return List.of(
        tool(
            "list_students",
            "Discover only students in the caller's authorized scope. Optional case-insensitive partial name; ambiguous matches require clarification. Empty list means no visible match.",
            map("name", str("Optional name or part of name."))),
        tool(
            "get_roadmap",
            "Read recorded goals and milestones for an authorized student. Missing data returns not_found; contradictory evidence returns needs_clarification. Never infer completion.",
            map("student_id", student()),
            "student_id"),
        tool(
            "list_sessions",
            "Read authorized sessions, sorted by actual start instant. Upcoming means future scheduled sessions; past means start before the dataset clock. Omit status for all. Family-safe summary only; never expose private notes.",
            map(
                "student_id",
                student(),
                "status",
                map(
                    "type",
                    "string",
                    "enum",
                    List.of("upcoming", "past"),
                    "description",
                    "Optional time filter.")),
            "student_id"),
        tool(
            "get_progress",
            "Read dated progress entries, earliest first, with inclusive optional bounds. Empty entries are not evidence of progress or lack thereof.",
            map(
                "student_id",
                student(),
                "from",
                format("Inclusive first day, YYYY-MM-DD.", "date"),
                "to",
                format("Inclusive last day, YYYY-MM-DD.", "date")),
            "student_id"),
        tool(
            "search_faqs",
            "Find supported answers from current audience-appropriate programme FAQs. Never invent a policy. No relevant answer returns not_found. Older versions of the same question are suppressed.",
            map("query", str("Specific programme or policy question.")),
            "query"),
        tool(
            "reschedule_session",
            "Mutating tool: only call after the caller explicitly requests a specific session and offset-aware new start. Enforces ownership, active student, future scheduled state, notice, monthly quota, winter closure and conflicts. Refusal makes no change. No messages are sent.",
            map(
                "session_id",
                str("Exact session_id from list_sessions."),
                "new_datetime",
                format(
                    "Explicit ISO-8601 date and time with UTC offset, e.g. 2026-12-28T17:30:00+05:30.",
                    "date-time")),
            "session_id",
            "new_datetime"),
        tool(
            "escalate_to_coach",
            "Mutating tool: create a task for the student's assigned coach only on explicit request. Use a concise reason and factual summary; no messages are sent.",
            map(
                "student_id",
                student(),
                "reason",
                str("Reason such as mentor_change; do not invent details."),
                "summary",
                str("Caller-provided factual issue summary.")),
            "student_id",
            "reason",
            "summary"),
        tool(
            "log_feedback",
            "Mutating tool: record feedback for an authorized student when explicitly requested. Preserve the caller's text; do not claim a message was sent.",
            map("student_id", student(), "text", str("Actual feedback or complaint.")),
            "student_id",
            "text"));
  }

  @SuppressWarnings("unchecked")
  static void validate(String tool, Map<String, Object> args) {
    var definition =
        definitions().stream()
            .filter(d -> d.get("name").equals(tool))
            .findFirst()
            .orElseThrow(() -> ToolError.missing("Tool not found."));
    var schema = (Map<String, Object>) definition.get("parameters");
    var props = (Map<String, Object>) schema.get("properties");
    for (String k : args.keySet())
      if (!props.containsKey(k)) throw ToolError.invalid("Unexpected argument: " + k);
    for (Object k : (List<?>) schema.get("required")) arg(args, (String) k, true);
    for (String k : args.keySet()) arg(args, k, false);
  }
}
