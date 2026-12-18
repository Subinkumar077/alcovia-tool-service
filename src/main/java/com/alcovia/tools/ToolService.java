package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Domain rules are independent of HTTP and JSON serialization. A single monitor makes validation,
 * journal commit, mutations, reads and reset linearizable in one process.
 */
final class ToolService {
  private final Dataset dataset;
  private final AccessPolicy access;
  private final ActionJournal journal;
  private final Map<String, Map<String, Object>> roadmaps;
  private Map<String, Map<String, Object>> sessions;
  private final List<Map<String, Object>> events = new ArrayList<>();

  ToolService(Dataset dataset, ActionJournal journal) {
    this.dataset = dataset;
    this.access = new AccessPolicy(dataset);
    this.journal = journal;
    this.roadmaps = Dataset.index(dataset.roadmaps(), "student_id");
    sessions = Dataset.index(dataset.sessions(), "session_id");
    for (var event : journal.read()) {
      events.add(event);
      if (text(event, "tool").equals("reschedule_session")) {
        var data = object(event.get("data"));
        var session = object(data.get("session"));
        var row = sessions.get(id(session, "session_id"));
        if (row == null) throw new IllegalStateException("Journal references a missing session");
        row.put("start", text(session, "start"));
      }
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> object(Object value) {
    if (!(value instanceof Map<?, ?> m)
        || m.keySet().stream().anyMatch(k -> !(k instanceof String)))
      throw ToolError.invalid("Expected a JSON object.");
    return (Map<String, Object>) m;
  }

  synchronized Map<String, Object> call(String tool, Map<String, Object> request) {
    try {
      if (request == null) throw ToolError.invalid("Request must be a JSON object.");
      if (request.keySet().stream().anyMatch(k -> !Set.of("caller_id", "role", "args").contains(k)))
        throw ToolError.invalid("Unexpected request field.");
      if (!request.containsKey("caller_id")
          || !request.containsKey("role")
          || !request.containsKey("args"))
        throw ToolError.invalid("caller_id, role and args are required.");
      var caller = access.authenticate(arg(request, "caller_id", true), arg(request, "role", true));
      var a = object(request.get("args"));
      ToolCatalog.validate(tool, a);
      var data =
          switch (tool) {
            case "list_students" -> listStudents(caller, a);
            case "get_roadmap" -> roadmap(caller, a);
            case "list_sessions" -> listSessions(caller, a);
            case "get_progress" -> progress(caller, a);
            case "search_faqs" -> faqs(caller, a);
            case "reschedule_session" -> reschedule(caller, a);
            case "escalate_to_coach" -> escalate(caller, a);
            case "log_feedback" -> feedback(caller, a);
            default -> throw ToolError.missing("Tool not found.");
          };
      return map("ok", true, "data", data);
    } catch (ToolError e) {
      return error(e.code, e.getMessage());
    } catch (DateTimeException e) {
      return error(
          "invalid_request", "Use a valid ISO date or timestamp with an explicit UTC offset.");
    }
  }

  static Map<String, Object> error(String code, String message) {
    return map("ok", false, "error", map("code", code, "message", message));
  }

  synchronized void reset() {
    var original = Dataset.index(dataset.sessions(), "session_id");
    journal.clear();
    sessions = original;
    events.clear();
  }

  private Map<String, Object> student(AccessPolicy.Caller c, Map<String, Object> a) {
    return access.student(c, arg(a, "student_id", true));
  }

  private Map<String, Object> listStudents(AccessPolicy.Caller c, Map<String, Object> a) {
    String name = arg(a, "name", false);
    var matches =
        access.list(c).stream()
            .filter(s -> name == null || norm(text(s, "name")).contains(norm(name)))
            .toList();
    if (name != null && matches.size() > 1)
      throw ToolError.clarify(
          "Multiple authorized students match; provide the full name or call list_students without a filter.");
    var result =
        matches.stream()
            .map(
                s -> {
                  var r = pick(s, "student_id", "name", "grade", "coach_id", "status");
                  r.put("name", text(s, "name").strip());
                  return r;
                })
            .toList();
    return map("students", result);
  }

  private Map<String, Object> roadmap(AccessPolicy.Caller c, Map<String, Object> a) {
    var student = student(c, a);
    String sid = id(student, "student_id");
    var row = roadmaps.get(sid);
    if (row == null) throw ToolError.missing("No roadmap is recorded for this student.");
    // A later, explicit contradiction is not resolved by guessing which source is right.
    LocalDate updated = sourceDate(text(row, "updated_at"));
    var goals = new ArrayList<Map<String, Object>>();
    for (var g : objects(row.get("goals"))) {
      var milestones = new ArrayList<Map<String, Object>>();
      for (var m : objects(g.get("milestones"))) {
        String title = norm(text(m, "title"));
        if (text(m, "status").equals("done") && !title.isEmpty()) {
          boolean contradiction =
              dataset.progress().stream()
                  .filter(p -> id(p, "student_id").equals(sid))
                  .filter(p -> !sourceDate(text(p, "date")).isBefore(updated))
                  .map(p -> norm(text(p, "text")))
                  .anyMatch(
                      t ->
                          t.contains(title)
                              && Pattern.compile(
                                      "\\b(pending|not submitted|not completed|not done|incomplete|unfinished)\\b")
                                  .matcher(t)
                                  .find());
          if (contradiction)
            throw ToolError.clarify(
                "Roadmap and later progress entries disagree about milestone completion; confirm with the assigned coach.");
        }
        milestones.add(pick(m, "milestone_id", "title", "status", "due_date"));
      }
      goals.add(
          map("goal_id", g.get("goal_id"), "title", g.get("title"), "milestones", milestones));
    }
    return map("student_id", sid, "updated_at", row.get("updated_at"), "goals", goals);
  }

  private Instant start(Map<String, Object> s) {
    return timestamp(text(s, "start")).toInstant();
  }

  private boolean future(Map<String, Object> s) {
    return start(s).isAfter(dataset.now().toInstant());
  }

  private boolean scheduled(Map<String, Object> s) {
    return text(s, "status").equals("scheduled");
  }

  private Map<String, Object> sessionView(Map<String, Object> s) {
    var r =
        pick(
            s,
            "session_id",
            "student_id",
            "type",
            "mentor_name",
            "start",
            "duration_min",
            "status");
    String summary = text(s, "summary_for_family");
    r.put("summary", summary.isBlank() ? null : summary);
    // Preserve the stored offset; compare instants instead of timestamp strings.
    return r;
  }

  private Map<String, Object> listSessions(AccessPolicy.Caller c, Map<String, Object> a) {
    String sid = id(student(c, a), "student_id");
    String status = arg(a, "status", false);
    if (status != null && !Set.of("upcoming", "past").contains(status))
      throw ToolError.invalid("status must be upcoming or past; omit it for all sessions.");
    var result =
        sessions.values().stream()
            .filter(s -> id(s, "student_id").equals(sid))
            .filter(
                s ->
                    status == null
                        || (status.equals("upcoming") ? future(s) && scheduled(s) : !future(s)))
            .sorted(Comparator.comparing(this::start).thenComparing(s -> text(s, "session_id")))
            .map(this::sessionView)
            .toList();
    return map("sessions", result);
  }

  private Map<String, Object> progress(AccessPolicy.Caller c, Map<String, Object> a) {
    String sid = id(student(c, a), "student_id"),
        from = arg(a, "from", false),
        to = arg(a, "to", false);
    LocalDate first = from == null ? LocalDate.MIN : date(from),
        last = to == null ? LocalDate.MAX : date(to);
    if (first.isAfter(last)) throw ToolError.invalid("from must not be after to.");
    var entries =
        Dataset.index(dataset.progress(), "log_id").values().stream()
            .filter(p -> id(p, "student_id").equals(sid))
            .filter(
                p -> {
                  var day = sourceDate(text(p, "date"));
                  return !day.isBefore(first) && !day.isAfter(last);
                })
            .sorted(
                Comparator.<Map<String, Object>, LocalDate>comparing(
                        p -> sourceDate(text(p, "date")))
                    .thenComparing(p -> text(p, "log_id")))
            .map(
                p ->
                    map(
                        "log_id",
                        p.get("log_id"),
                        "student_id",
                        sid,
                        "date",
                        sourceDate(text(p, "date")).toString(),
                        "text",
                        p.get("text")))
            .toList();
    return map("entries", entries);
  }

  private Map<String, Object> faqs(AccessPolicy.Caller c, Map<String, Object> a) {
    var results = FaqSearch.search(dataset.faqs(), access, c, arg(a, "query", true));
    if (results.isEmpty()) throw ToolError.missing("No accessible FAQ supports that question.");
    return map("results", results);
  }

  private void active(Map<String, Object> student) {
    if (!text(student, "status").equals("active"))
      throw ToolError.invalid(
          "This action is unavailable while the student's programme is not active.");
  }

  private Map<String, Object> reschedule(AccessPolicy.Caller c, Map<String, Object> a) {
    var row = sessions.get(id(arg(a, "session_id", true)));
    if (row == null) throw ToolError.missing("Session not found.");
    String sid = id(row, "student_id");
    active(access.student(c, sid));
    if (!scheduled(row) || !future(row))
      throw ToolError.invalid("Only future scheduled sessions can be rescheduled.");
    Instant now = dataset.now().toInstant();
    var next = timestamp(arg(a, "new_datetime", true));
    Instant target = next.toInstant();
    if (!target.isAfter(now)) throw ToolError.invalid("The new start must be in the future.");
    if (target.equals(start(row)))
      throw ToolError.invalid("The new start must differ from the current start.");
    if (Duration.between(now, start(row)).compareTo(Duration.ofHours(12)) < 0)
      throw ToolError.invalid("At least 12 hours' notice is required for the existing session.");
    int duration = ((Number) row.get("duration_min")).intValue();
    Instant end = target.plus(Duration.ofMinutes(duration));
    var localStart = target.atZone(dataset.zone()).toLocalDate();
    var localEnd = end.minusNanos(1).atZone(dataset.zone()).toLocalDate();
    for (LocalDate day = localStart; !day.isAfter(localEnd); day = day.plusDays(1)) {
      if ((day.getMonthValue() == 12 && day.getDayOfMonth() >= 30)
          || (day.getMonthValue() == 1 && day.getDayOfMonth() <= 3))
        throw ToolError.invalid("Sessions cannot be scheduled during the winter break.");
    }
    YearMonth month = YearMonth.from(dataset.now().atZoneSameInstant(dataset.zone()));
    long count =
        events.stream()
            .filter(
                e ->
                    text(e, "tool").equals("reschedule_session") && id(e, "student_id").equals(sid))
            .filter(
                e ->
                    YearMonth.from(
                            timestamp(text(e, "timestamp")).atZoneSameInstant(dataset.zone()))
                        .equals(month))
            .count();
    if (count >= 3)
      throw ToolError.invalid("The student's monthly reschedule limit has been reached.");
    for (var other : sessions.values()) {
      if (other == row || !scheduled(other) || !future(other)) continue;
      if (!id(other, "student_id").equals(sid)
          && !id(other, "mentor_id").equals(id(row, "mentor_id"))) continue;
      Instant otherStart = start(other),
          otherEnd =
              otherStart.plus(Duration.ofMinutes(((Number) other.get("duration_min")).intValue()));
      if (target.isBefore(otherEnd) && otherStart.isBefore(end))
        throw ToolError.invalid("The proposed time is unavailable; choose another time.");
    }
    var changed = new LinkedHashMap<>(row);
    changed.put("start", DISPLAY.format(next.atZoneSameInstant(dataset.zone())));
    var result = map("session", sessionView(changed));
    commit(
        "reschedule_session",
        c,
        sid,
        a,
        result,
        map("old_datetime", row.get("start"), "new_datetime", changed.get("start")));
    sessions.put(id(row, "session_id"), changed);
    return result;
  }

  private String nextId(String tool, String prefix) {
    return prefix
        + String.format(
            Locale.ROOT,
            "%04d",
            events.stream().filter(e -> text(e, "tool").equals(tool)).count() + 1);
  }

  private Map<String, Object> escalate(AccessPolicy.Caller c, Map<String, Object> a) {
    var student = student(c, a);
    String sid = id(student, "student_id");
    String coach = id(student, "coach_id");
    if (coach.isEmpty()
        || dataset.coaches().stream()
            .noneMatch(
                x -> id(x, "coach_id").equals(coach) && containsId(x.get("student_ids"), sid)))
      throw ToolError.missing("No assigned coach can be verified.");
    var result =
        map(
            "task",
            map(
                "task_id",
                nextId("escalate_to_coach", "T-"),
                "student_id",
                sid,
                "coach_id",
                coach,
                "reason",
                arg(a, "reason", true)));
    commit("escalate_to_coach", c, sid, a, result, map());
    return result;
  }

  private Map<String, Object> feedback(AccessPolicy.Caller c, Map<String, Object> a) {
    String sid = id(student(c, a), "student_id");
    var result =
        map("feedback", map("feedback_id", nextId("log_feedback", "FB-"), "student_id", sid));
    commit("log_feedback", c, sid, a, result, map());
    return result;
  }

  private void commit(
      String tool,
      AccessPolicy.Caller c,
      String sid,
      Map<String, Object> args,
      Map<String, Object> result,
      Map<String, Object> detail) {
    var event =
        map(
            "tool",
            tool,
            "caller_id",
            c.id(),
            "role",
            c.role(),
            "student_id",
            sid,
            "timestamp",
            DISPLAY.format(dataset.now()),
            "args",
            new LinkedHashMap<>(args),
            "data",
            result,
            "detail",
            detail);
    journal.append(event);
    events.add(event);
  }
}
