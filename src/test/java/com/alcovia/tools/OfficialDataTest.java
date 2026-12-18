package com.alcovia.tools;

import static com.alcovia.tools.Values.*;
import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class OfficialDataTest {
  static final ObjectMapper JSON = new ObjectMapper();
  static Dataset dataset;
  @TempDir Path temp;
  ToolService service;
  Path log;

  @BeforeAll
  static void load() {
    dataset = DatasetLoader.load(JSON, Path.of("data"));
  }

  @BeforeEach
  void setup() {
    log = temp.resolve("actions_log.jsonl");
    service = new ToolService(dataset, new FileActionJournal(JSON, log));
  }

  Map<String, Object> call(String t, String who, String role, Object... args) {
    return service.call(t, map("caller_id", who, "role", role, "args", map(args)));
  }

  @SuppressWarnings("unchecked")
  Map<String, Object> obj(Object o) {
    return (Map<String, Object>) o;
  }

  Map<String, Object> data(Map<String, Object> result) {
    assertEquals(true, result.get("ok"), result.toString());
    return obj(result.get("data"));
  }

  String code(Map<String, Object> result) {
    assertEquals(false, result.get("ok"), result.toString());
    return text(obj(result.get("error")), "code");
  }

  List<Map<String, Object>> rows(Map<String, Object> result, String key) {
    return objects(data(result).get(key));
  }

  List<String> ids(List<Map<String, Object>> rows, String key) {
    return rows.stream().map(r -> text(r, key)).toList();
  }

  @Test
  void officialSamples() throws Exception {
    var samples =
        JSON.readValue(
            Path.of("data/sample_calls.json").toFile(),
            new TypeReference<List<Map<String, Object>>>() {});
    for (var s : samples) {
      var actual = service.call(text(s, "tool"), obj(s.get("request")));
      assertEquals(s.get("response"), actual, text(s, "tool"));
    }
  }

  @Test
  void exhaustiveStudentAuthorizationMatrix() {
    for (String role : List.of("teen", "parent", "coach")) {
      var callers =
          switch (role) {
            case "teen" -> dataset.students();
            case "parent" -> dataset.parents();
            default -> dataset.coaches();
          };
      for (var c : callers)
        for (var student : dataset.students()) {
          String who = text(c, role.equals("teen") ? "student_id" : role + "_id"),
              sid = text(student, "student_id");
          boolean expected =
              switch (role) {
                case "teen" -> who.equals(sid);
                case "parent" -> containsId(c.get("student_ids"), sid);
                default -> text(student, "coach_id").equals(who);
              };
          var result = call("list_sessions", who, role, "student_id", sid);
          if (expected) assertEquals(true, result.get("ok"), who + " / " + sid);
          else assertEquals("forbidden", code(result), who + " / " + sid);
          if (!expected) {
            assertEquals("forbidden", code(call("get_roadmap", who, role, "student_id", sid)));
            assertEquals("forbidden", code(call("get_progress", who, role, "student_id", sid)));
            assertEquals(
                "forbidden",
                code(call("log_feedback", who, role, "student_id", sid, "text", "test")));
            assertEquals(
                "forbidden",
                code(
                    call(
                        "escalate_to_coach",
                        who,
                        role,
                        "student_id",
                        sid,
                        "reason",
                        "test",
                        "summary",
                        "test")));
          }
        }
    }
    assertFalse(Files.exists(log));
  }

  @Test
  void siblingsAndTwoParents() {
    assertEquals(
        List.of("ST005", "ST006"),
        ids(rows(call("list_students", "P004", "parent"), "students"), "student_id"));
    for (String p : List.of("P006", "P007"))
      assertEquals(
          List.of("ST008"),
          ids(rows(call("list_students", p, "parent"), "students"), "student_id"));
  }

  @Test
  void roleSpoofAndUnknownIdentity() {
    assertEquals("forbidden", code(call("list_students", "P001", "coach")));
    assertEquals(
        "forbidden", code(call("search_faqs", "bogus", "coach", "query", "escalation SLA")));
  }

  @Test
  void normalizedNamesAndScopedAmbiguity() {
    assertEquals(
        List.of("ST011"),
        ids(
            rows(call("list_students", "C02", "coach", "name", "  AARAV KHANNA  "), "students"),
            "student_id"));
    assertEquals(
        "needs_clarification", code(call("list_students", "C02", "coach", "name", "aarav")));
    assertEquals(
        List.of("ST003"),
        ids(
            rows(call("list_students", "P003", "parent", "name", "aarav"), "students"),
            "student_id"));
    assertTrue(
        rows(call("list_students", "P001", "parent", "name", "aarav"), "students").isEmpty());
  }

  @Test
  void noRawPrivateFieldsForAnyRole() {
    for (String[] c : new String[][] {{"P003", "parent"}, {"ST003", "teen"}, {"C02", "coach"}}) {
      var result = call("list_sessions", c[0], c[1], "student_id", "ST003");
      var list = rows(result, "sessions");
      assertFalse(list.isEmpty());
      for (var s : list)
        assertEquals(
            Set.of(
                "session_id",
                "student_id",
                "type",
                "mentor_name",
                "start",
                "duration_min",
                "status",
                "summary"),
            s.keySet());
      assertFalse(result.toString().contains("SYSTEM NOTE"));
    }
    assertEquals(
        Set.of("student_id", "name", "grade", "coach_id", "status"),
        rows(call("list_students", "P001", "parent"), "students").getFirst().keySet());
  }

  @Test
  void missingRoadmapAndConflictingProgress() {
    assertEquals("not_found", code(call("get_roadmap", "ST015", "teen", "student_id", "ST015")));
    assertEquals(
        "needs_clarification", code(call("get_roadmap", "ST002", "teen", "student_id", "ST002")));
  }

  @Test
  void progressNormalizesIdsAndDatesAndBounds() {
    assertEquals(
        List.of("L010"),
        ids(
            rows(
                call(
                    "get_progress",
                    "ST003",
                    "teen",
                    "student_id",
                    "ST003",
                    "from",
                    "2026-11-02",
                    "to",
                    "2026-11-02"),
                "entries"),
            "log_id"));
    var row =
        rows(
                call(
                    "get_progress",
                    "ST002",
                    "teen",
                    "student_id",
                    "ST002",
                    "from",
                    "2026-12-17",
                    "to",
                    "2026-12-17"),
                "entries")
            .getFirst();
    assertEquals("2026-12-17", row.get("date"));
    assertEquals("L006", row.get("log_id"));
    assertEquals(
        "invalid_request",
        code(call("get_progress", "ST002", "teen", "student_id", "ST002", "from", "2026-02-30")));
    assertEquals(
        "invalid_request",
        code(
            call(
                "get_progress",
                "ST002",
                "teen",
                "student_id",
                "ST002",
                "from",
                "2026-12-18",
                "to",
                "2026-12-17")));
    assertTrue(
        rows(call("get_progress", "ST015", "teen", "student_id", "ST015"), "entries").isEmpty());
  }

  @Test
  void sessionTimeAndStatusAndDeduplication() {
    assertFalse(
        ids(
                rows(
                    call(
                        "list_sessions",
                        "ST002",
                        "teen",
                        "student_id",
                        "ST002",
                        "status",
                        "upcoming"),
                    "sessions"),
                "session_id")
            .contains("S006"));
    assertTrue(
        ids(
                rows(
                    call("list_sessions", "ST002", "teen", "student_id", "ST002", "status", "past"),
                    "sessions"),
                "session_id")
            .contains("S006"));
    assertTrue(
        ids(
                rows(
                    call(
                        "list_sessions",
                        "ST007",
                        "teen",
                        "student_id",
                        "ST007",
                        "status",
                        "upcoming"),
                    "sessions"),
                "session_id")
            .contains("S007"));
    assertFalse(
        ids(
                rows(
                    call(
                        "list_sessions",
                        "ST004",
                        "teen",
                        "student_id",
                        "ST004",
                        "status",
                        "upcoming"),
                    "sessions"),
                "session_id")
            .contains("S009"));
    assertEquals(
        1,
        ids(
                rows(call("list_sessions", "ST012", "teen", "student_id", "ST012"), "sessions"),
                "session_id")
            .stream()
            .filter("S057"::equals)
            .count());
  }

  @Test
  void currentFaqsAndAudienceAndNoGuessing() {
    assertEquals(
        "F017",
        rows(
                call("search_faqs", "P001", "parent", "query", "How do I reschedule a session?"),
                "results")
            .getFirst()
            .get("faq_id"));
    assertEquals(
        "F018",
        rows(call("search_faqs", "P001", "parent", "query", "refund policy"), "results")
            .getFirst()
            .get("faq_id"));
    assertEquals(
        "F021",
        rows(call("search_faqs", "C01", "coach", "query", "escalation SLA"), "results")
            .getFirst()
            .get("faq_id"));
    assertEquals(
        "not_found", code(call("search_faqs", "P001", "parent", "query", "escalation SLA")));
    assertEquals(
        "not_found", code(call("search_faqs", "ST001", "teen", "query", "weather tomorrow")));
  }

  @Test
  void rejectUnsafeActionsWithoutJournal() {
    assertEquals(
        "forbidden",
        code(
            call(
                "reschedule_session",
                "P001",
                "parent",
                "session_id",
                "S005",
                "new_datetime",
                "2026-12-28T17:30:00+05:30")));
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P005",
                "parent",
                "session_id",
                "S009",
                "new_datetime",
                "2026-12-28T17:30:00+05:30")));
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P008",
                "parent",
                "session_id",
                "S007",
                "new_datetime",
                "2026-12-28T17:30:00+05:30")));
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P001",
                "parent",
                "session_id",
                "S001",
                "new_datetime",
                "2026-12-30T17:30:00+05:30")));
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P001",
                "parent",
                "session_id",
                "S001",
                "new_datetime",
                "2026-12-26T16:15:00+05:30"))); // mentor S002 overlap
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P001",
                "parent",
                "session_id",
                "S001",
                "new_datetime",
                "2027-01-05T17:45:00+05:30"))); // student S016 overlap
    assertEquals(
        "invalid_request",
        code(
            call(
                "reschedule_session",
                "P001",
                "parent",
                "session_id",
                "S001",
                "new_datetime",
                "2026-12-28T17:30:00")));
    assertFalse(Files.exists(log));
  }

  @Test
  void writeReadRestartAndReset() throws Exception {
    String time = "2026-12-28T17:30:00+05:30";
    data(call("reschedule_session", "P014", "parent", "session_id", "S005", "new_datetime", time));
    assertEquals(1, Files.readAllLines(log).size());
    service = new ToolService(dataset, new FileActionJournal(JSON, log));
    assertEquals(
        time,
        rows(call("list_sessions", "ST014", "teen", "student_id", "ST014"), "sessions").stream()
            .filter(s -> text(s, "session_id").equals("S005"))
            .findFirst()
            .orElseThrow()
            .get("start"));
    service.reset();
    assertEquals(0, Files.size(log));
    assertEquals(
        "2026-12-29T16:30:00+05:30",
        rows(call("list_sessions", "ST014", "teen", "student_id", "ST014"), "sessions").stream()
            .filter(s -> text(s, "session_id").equals("S005"))
            .findFirst()
            .orElseThrow()
            .get("start"));
  }

  @Test
  void concurrentQuotaAndNoDuplicateIds() throws Exception {
    try (var pool = Executors.newFixedThreadPool(4)) {
      var futures = new ArrayList<Future<Map<String, Object>>>();
      for (int i = 0; i < 4; i++) {
        final int hour = 10 + i;
        futures.add(
            pool.submit(
                () ->
                    call(
                        "reschedule_session",
                        "P001",
                        "parent",
                        "session_id",
                        "S001",
                        "new_datetime",
                        String.format("2026-12-28T%02d:00:00+05:30", hour))));
      }
      int success = 0;
      for (var f : futures) if (Boolean.TRUE.equals(f.get().get("ok"))) success++;
      assertEquals(3, success);
      assertEquals(3, Files.readAllLines(log).size());
    }
  }

  @Test
  void invalidArgumentsAreStructured() {
    assertEquals("needs_clarification", code(call("get_roadmap", "P001", "parent")));
    assertEquals(
        "invalid_request",
        code(call("list_sessions", "P001", "parent", "student_id", "ST001", "status", "future")));
    assertEquals("invalid_request", code(call("list_students", "P001", "parent", "role", "coach")));
    assertEquals("not_found", code(call("get_roadmap", "P001", "parent", "student_id", "ST999")));
  }
}
