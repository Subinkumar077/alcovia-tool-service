package com.alcovia.tools;

import static com.alcovia.tools.Values.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class HttpContractTest {
  @Test
  void routesAndMalformedJson() throws Exception {
    var empty = List.<Map<String, Object>>of();
    var d =
        new Dataset(
            List.of(
                map(
                    "student_id",
                    "ST001",
                    "name",
                    "Test",
                    "grade",
                    8,
                    "coach_id",
                    "C01",
                    "status",
                    "active")),
            empty,
            empty,
            empty,
            empty,
            empty,
            empty,
            OffsetDateTime.parse("2026-12-21T10:00:00+05:30"),
            ZoneId.of("Asia/Kolkata"));
    var journal =
        new ActionJournal() {
          public List<Map<String, Object>> read() {
            return List.of();
          }

          public void append(Map<String, Object> e) {}

          public void clear() {}
        };
    var mvc =
        MockMvcBuilders.standaloneSetup(new ToolController(new ToolService(d, journal))).build();
    mvc.perform(get("/tools"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(8))
        .andExpect(jsonPath("$[0].parameters.type").value("object"));
    mvc.perform(
            post("/tools/list_students")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"caller_id\":\"ST001\",\"role\":\"teen\",\"args\":{}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ok").value(true))
        .andExpect(jsonPath("$.data.students[0].student_id").value("ST001"));
    mvc.perform(
            post("/tools/list_students").contentType(MediaType.APPLICATION_JSON).content("{oops"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.error.code").value("invalid_request"));
    mvc.perform(post("/reset")).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true));
  }
}
