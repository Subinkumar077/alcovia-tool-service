package com.alcovia.tools;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Atomically replaces the small JSONL file with its previous contents plus one event. This avoids a
 * partially appended line on failure. Single service instance only.
 */
final class FileActionJournal implements ActionJournal {
  private final ObjectMapper mapper;
  private final Path path;

  FileActionJournal(ObjectMapper mapper, Path path) {
    this.mapper = mapper;
    this.path = path.toAbsolutePath();
  }

  @Override
  public List<Map<String, Object>> read() {
    if (!Files.exists(path)) return List.of();
    try {
      var events = new ArrayList<Map<String, Object>>();
      for (String line : Files.readAllLines(path, StandardCharsets.UTF_8))
        if (!line.isBlank())
          events.add(mapper.readValue(line, new TypeReference<Map<String, Object>>() {}));
      return events;
    } catch (IOException e) {
      throw new IllegalStateException("Could not read action journal", e);
    }
  }

  @Override
  public void append(Map<String, Object> event) {
    try {
      String old = Files.exists(path) ? Files.readString(path) : "";
      replace(
          old
              + (old.isEmpty() || old.endsWith("\n") ? "" : "\n")
              + mapper.writeValueAsString(event)
              + "\n");
    } catch (IOException e) {
      throw new IllegalStateException("Could not commit action journal", e);
    }
  }

  @Override
  public void clear() {
    try {
      replace("");
    } catch (IOException e) {
      throw new IllegalStateException("Could not reset action journal", e);
    }
  }

  private void replace(String content) throws IOException {
    Files.createDirectories(path.getParent());
    Path temp = Files.createTempFile(path.getParent(), "actions-", ".tmp");
    try {
      Files.writeString(temp, content, StandardCharsets.UTF_8);
      try (var channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
        channel.force(true);
      }
      Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
  }
}
