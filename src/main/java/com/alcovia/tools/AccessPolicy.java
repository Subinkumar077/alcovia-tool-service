package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import java.util.*;

final class AccessPolicy {
  record Caller(String id, String role, Set<String> students) {}

  private final Map<String, Map<String, Object>> students, parents, coaches;

  AccessPolicy(Dataset d) {
    students = Dataset.index(d.students(), "student_id");
    parents = Dataset.index(d.parents(), "parent_id");
    coaches = Dataset.index(d.coaches(), "coach_id");
  }

  Caller authenticate(String callerId, String role) {
    String caller = id(callerId);
    Map<String, Object> identity =
        switch (role) {
          case "teen" -> students.get(caller);
          case "parent" -> parents.get(caller);
          case "coach" -> coaches.get(caller);
          default -> throw ToolError.invalid("role must be teen, parent or coach.");
        };
    if (identity == null) throw ToolError.forbidden();
    var allowed = new LinkedHashSet<String>();
    for (var student : students.values()) {
      String sid = id(student, "student_id");
      boolean linked =
          switch (role) {
            case "teen" -> sid.equals(caller);
            case "parent" ->
                containsId(identity.get("student_ids"), sid)
                    && containsId(student.get("parent_ids"), caller);
            case "coach" ->
                containsId(identity.get("student_ids"), sid)
                    && id(student, "coach_id").equals(caller);
            default -> false;
          };
      if (linked) allowed.add(sid);
    }
    return new Caller(caller, role, Collections.unmodifiableSet(allowed));
  }

  Map<String, Object> student(Caller c, String requested) {
    String sid = id(requested);
    var row = students.get(sid);
    if (row == null) throw ToolError.missing("Student not found.");
    if (!c.students().contains(sid)) throw ToolError.forbidden();
    return row;
  }

  List<Map<String, Object>> list(Caller c) {
    return c.students().stream().map(students::get).toList();
  }

  boolean faqVisible(Caller c, Map<String, Object> faq) {
    String audience = text(faq, "audience");
    return audience.equals("all") || (audience.equals("internal") && c.role().equals("coach"));
  }
}
