package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import java.time.*;
import java.util.*;

record Dataset(
    List<Map<String, Object>> students,
    List<Map<String, Object>> parents,
    List<Map<String, Object>> coaches,
    List<Map<String, Object>> roadmaps,
    List<Map<String, Object>> sessions,
    List<Map<String, Object>> progress,
    List<Map<String, Object>> faqs,
    OffsetDateTime now,
    ZoneId zone) {
  static Map<String, Map<String, Object>> index(List<Map<String, Object>> rows, String key) {
    var result = new LinkedHashMap<String, Map<String, Object>>();
    for (var row : rows) {
      String k = id(row, key);
      if (k.isEmpty()) throw new IllegalStateException("Missing identifier in dataset: " + key);
      var prior = result.putIfAbsent(k, new LinkedHashMap<>(row));
      if (prior != null && !prior.equals(row))
        throw new IllegalStateException("Conflicting duplicate in dataset: " + key);
    }
    return result;
  }
}
