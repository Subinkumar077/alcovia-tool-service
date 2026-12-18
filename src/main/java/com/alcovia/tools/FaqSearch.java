package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import java.util.*;

final class FaqSearch {
  private static final Set<String> STOP =
      Set.of(
          "a", "an", "the", "is", "are", "was", "were", "do", "does", "did", "i", "we", "my", "our",
          "you", "your", "can", "could", "would", "should", "what", "when", "where", "how", "who",
          "which", "to", "of", "for", "in", "on", "at", "with", "about", "me", "tell", "please",
          "get", "it", "be", "if", "and", "or", "any", "much", "many", "there", "have", "has");
  private static final Map<String, String> SYN =
      Map.ofEntries(
          Map.entry("rescheduling", "reschedule"),
          Map.entry("rescheduled", "reschedule"),
          Map.entry("rebook", "reschedule"),
          Map.entry("rebooking", "reschedule"),
          Map.entry("move", "reschedule"),
          Map.entry("refunds", "refund"),
          Map.entry("reimbursement", "refund"),
          Map.entry("duration", "long"),
          Map.entry("length", "long"),
          Map.entry("minutes", "minute"),
          Map.entry("sessions", "session"),
          Map.entry("mentors", "mentor"),
          Map.entry("coaches", "coach"),
          Map.entry("programme", "program"),
          Map.entry("programmes", "program"),
          Map.entry("programs", "program"),
          Map.entry("workshops", "workshop"),
          Map.entry("payments", "payment"),
          Map.entry("fees", "fee"),
          Map.entry("reports", "report"),
          Map.entry("parents", "parent"),
          Map.entry("students", "student"),
          Map.entry("certificates", "certificate"),
          Map.entry("siblings", "sibling"),
          Map.entry("discounts", "discount"),
          Map.entry("applications", "application"),
          Map.entry("missed", "miss"),
          Map.entry("missing", "miss"),
          Map.entry("skipped", "miss"),
          Map.entry("skip", "miss"),
          Map.entry("paused", "pause"),
          Map.entry("pausing", "pause"),
          Map.entry("holidays", "break"),
          Map.entry("holiday", "break"),
          Map.entry("contacting", "contact"),
          Map.entry("tracking", "tracked"),
          Map.entry("track", "tracked"),
          Map.entry("methods", "method"),
          Map.entry("pay", "payment"),
          Map.entry("hours", "hour"),
          Map.entry("timings", "hour"),
          Map.entry("times", "hour"),
          Map.entry("security", "protected"),
          Map.entry("privacy", "protected"),
          Map.entry("escalations", "escalation"));

  private static Set<String> tokens(String s) {
    var t = new LinkedHashSet<String>();
    for (String word : norm(s).replaceAll("[^\\p{L}\\p{N}]+", " ").split(" "))
      if (!word.isEmpty() && !STOP.contains(word)) t.add(SYN.getOrDefault(word, word));
    return t;
  }

  private static int overlap(Set<String> a, Set<String> b) {
    return (int) a.stream().filter(b::contains).count();
  }

  private record Hit(Map<String, Object> faq, double score) {}

  static List<Map<String, Object>> search(
      List<Map<String, Object>> faqs,
      AccessPolicy policy,
      AccessPolicy.Caller caller,
      String query) {
    // Select latest version before scoring, after audience filtering.
    var latest = new LinkedHashMap<String, Map<String, Object>>();
    for (var f : faqs)
      if (policy.faqVisible(caller, f)) {
        latest.merge(
            norm(text(f, "question")).replaceAll("[^\\p{L}\\p{N} ]", ""),
            f,
            (a, b) ->
                sourceDate(text(a, "updated_at")).isBefore(sourceDate(text(b, "updated_at")))
                    ? b
                    : a);
      }
    var q = tokens(query);
    if (q.isEmpty()) return List.of();
    var hits = new ArrayList<Hit>();
    for (var f : latest.values()) {
      var question = tokens(text(f, "question"));
      var answer = tokens(text(f, "answer"));
      int match = overlap(q, question), ans = overlap(q, answer);
      // A generic term alone is not enough; do not answer unrelated questions.
      var distinctive = new HashSet<>(q);
      distinctive.removeAll(
          Set.of(
              "session", "student", "program", "coach", "mentor", "parent", "alcovia", "policy",
              "data", "time", "day", "hour"));
      int strong = overlap(distinctive, question);
      boolean exact = q.equals(question);
      if (!exact
          && (match == 0
              || (strong == 0 && !(match >= 2 && match == q.size()))
              || (q.size() > 2 && match + ans < Math.ceil(q.size() * 0.65)))) continue;
      if (!exact && q.size() == 2 && match + ans < 2) continue;
      double score =
          (exact ? 100 : 0)
              + 10.0 * match / q.size()
              + 5.0 * match / Math.max(1, question.size())
              + strong * 2
              + 0.4 * ans;
      hits.add(new Hit(f, score));
    }
    hits.sort(
        Comparator.comparingDouble(Hit::score)
            .reversed()
            .thenComparing(h -> text(h.faq(), "faq_id")));
    if (hits.isEmpty()) return List.of();
    double best = hits.getFirst().score();
    return hits.stream()
        .filter(h -> h.score() >= best * 0.8)
        .limit(3)
        .map(h -> pick(h.faq(), "faq_id", "question", "answer", "updated_at"))
        .toList();
  }
}
