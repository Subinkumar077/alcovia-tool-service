package com.alcovia.tools;

import java.time.*;
import java.time.format.*;
import java.util.*;

final class Values {
  private Values() {}

  static Map<String, Object> map(Object... pairs) {
    var result = new LinkedHashMap<String, Object>();
    for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
    return result;
  }

  static String text(Map<String, Object> m, String key) {
    return m.get(key) instanceof String s ? s : "";
  }

  static String norm(String s) {
    return s.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
  }

  static String id(String s) {
    return s.strip().toUpperCase(Locale.ROOT);
  }

  static String id(Map<String, Object> m, String key) {
    return id(text(m, key));
  }

  static Map<String, Object> pick(Map<String, Object> m, String... keys) {
    var r = map();
    for (var k : keys) r.put(k, m.get(k));
    return r;
  }

  @SuppressWarnings("unchecked")
  static List<Map<String, Object>> objects(Object o) {
    return o instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
  }

  static boolean containsId(Object o, String id) {
    return o instanceof List<?> l
        && l.stream().anyMatch(x -> x instanceof String s && id(s).equals(id));
  }

  static String arg(Map<String, Object> a, String key, boolean required) {
    if (!a.containsKey(key)) {
      if (required) throw ToolError.clarify("Provide " + key + " explicitly.");
      return null;
    }
    if (!(a.get(key) instanceof String s) || s.isBlank() || s.length() > 10000)
      throw ToolError.invalid(key + " must be a non-empty string (at most 10000 characters).");
    return s.strip();
  }

  static LocalDate date(String s) {
    return LocalDate.parse(s, DateTimeFormatter.ISO_LOCAL_DATE);
  }

  static LocalDate sourceDate(String s) {
    return s.contains("/")
        ? LocalDate.parse(
            s, DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT))
        : date(s);
  }

  static OffsetDateTime timestamp(String s) {
    return OffsetDateTime.parse(s, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
  }

  static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssXXX");
}
