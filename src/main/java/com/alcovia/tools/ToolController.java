package com.alcovia.tools;

import static com.alcovia.tools.Values.map;

import java.util.List;
import java.util.Map;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ToolController {

  private final ToolService service;

  ToolController(ToolService service) {
    this.service = service;
  }

  @GetMapping("/tools")
  public List<Map<String, Object>> tools() {
    return ToolCatalog.definitions();
  }

  @PostMapping("/tools/{name}")
  public Map<String, Object> call(
      @PathVariable("name") String name, @RequestBody Map<String, Object> request) {
    return service.call(name, request);
  }

  @PostMapping("/reset")
  public Map<String, Object> reset() {
    service.reset();
    return map("ok", true, "data", map());
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  public Map<String, Object> malformed() {
    return ToolService.error("invalid_request", "Request body must be a valid JSON object.");
  }

  @ExceptionHandler(IllegalStateException.class)
  public Map<String, Object> unavailable() {
    return ToolService.error(
        "invalid_request", "The operation could not be completed safely. No success is reported.");
  }
}
