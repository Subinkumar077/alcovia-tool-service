package com.alcovia.tools;

import static com.alcovia.tools.Values.*;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

final class DatasetLoader {
  private static final String BASE =
      "https://raw.githubusercontent.com/gaurav-alcovia/sde-intern-take-home/main/data/";
  private static final List<String> FILES =
      List.of(
          "students.json",
          "parents.json",
          "coaches.json",
          "roadmaps.json",
          "sessions.json",
          "progress_logs.json",
          "faqs.json",
          "meta.json",
          "sample_calls.json");

  private DatasetLoader() {}

  static Dataset load(ObjectMapper mapper, Path dir) {
    try {
      Files.createDirectories(dir);
      // A clean checkout is runnable without manually copying the source data. Never overwrite
      // supplied fixtures.
      for (String name : FILES)
        if (!Files.isRegularFile(dir.resolve(name))) fetch(dir, name, mapper);
      var meta =
          mapper.readValue(
              dir.resolve("meta.json").toFile(), new TypeReference<Map<String, Object>>() {});
      return new Dataset(
          rows(mapper, dir, "students.json"),
          rows(mapper, dir, "parents.json"),
          rows(mapper, dir, "coaches.json"),
          rows(mapper, dir, "roadmaps.json"),
          rows(mapper, dir, "sessions.json"),
          rows(mapper, dir, "progress_logs.json"),
          rows(mapper, dir, "faqs.json"),
          timestamp(text(meta, "now")),
          ZoneId.of(text(meta, "timezone")));
    } catch (IOException e) {
      throw new IllegalStateException(
          "Could not load official JSON files. Copy the assignment data folder into "
              + dir.toAbsolutePath()
              + " or allow access to GitHub.",
          e);
    }
  }

  private static List<Map<String, Object>> rows(ObjectMapper mapper, Path dir, String name)
      throws IOException {
    return mapper.readValue(
        dir.resolve(name).toFile(), new TypeReference<List<Map<String, Object>>>() {});
  }

  private static void fetch(Path dir, String name, ObjectMapper mapper) throws IOException {
    try {
      var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
      var response =
          client.send(
              HttpRequest.newBuilder(URI.create(BASE + name))
                  .timeout(Duration.ofSeconds(20))
                  .GET()
                  .build(),
              HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200)
        throw new IOException("GitHub returned " + response.statusCode() + " for " + name);
      mapper.readTree(response.body()); // validate JSON before committing to disk
      Path tmp = Files.createTempFile(dir, "dataset-", ".tmp");
      try {
        Files.write(tmp, response.body());
        Files.move(tmp, dir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(tmp);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("Dataset download interrupted", e);
    }
  }
}
