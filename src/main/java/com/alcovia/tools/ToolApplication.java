package com.alcovia.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class ToolApplication {
  public static void main(String[] args) {
    SpringApplication.run(ToolApplication.class, args);
  }

  @Bean
  ToolService toolService(
      ObjectMapper mapper,
      @Value("${app.data-dir}") String dataDir,
      @Value("${app.action-log}") String actionLog) {
    var dataset = DatasetLoader.load(mapper, Path.of(dataDir));
    return new ToolService(dataset, new FileActionJournal(mapper, Path.of(actionLog)));
  }
}
