package com.wordpractice.writing;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/writing")
public class WritingController {
  private final WritingService writing;

  public WritingController(WritingService writing) {
    this.writing = writing;
  }

  @GetMapping("/prompts")
  Map<String, Object> prompts() {
    return writing.prompts();
  }

  @PostMapping(value = "/prompts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  Map<String, Object> create(@RequestParam String task, @RequestParam String prompt,
                             @RequestParam(required = false) MultipartFile image) {
    return writing.createPrompt(task, prompt, image);
  }

  @GetMapping("/prompts/{id}")
  Map<String, Object> prompt(@PathVariable long id) {
    return writing.prompt(id);
  }

  @DeleteMapping("/prompts/{id}")
  ResponseEntity<Void> hide(@PathVariable long id) {
    writing.hidePrompt(id);
    return ResponseEntity.noContent().build();
  }

  public record Body(String body, Integer timeSpentSec) {}

  @PutMapping("/prompts/{id}/draft")
  Map<String, Object> draft(@PathVariable long id, @RequestBody Body b) {
    return writing.saveDraft(id, b.body(), b.timeSpentSec());
  }

  @PostMapping("/prompts/{id}/submit")
  Map<String, Object> submit(@PathVariable long id, @RequestBody Body b) {
    return writing.submit(id, b.body(), b.timeSpentSec());
  }

  @GetMapping("/submissions/{id}")
  Map<String, Object> submission(@PathVariable long id) {
    return writing.submission(id);
  }

  @PostMapping("/submissions/{id}/grade")
  Map<String, Object> regrade(@PathVariable long id) {
    return writing.grade(id);
  }

  @GetMapping("/images/{id}")
  ResponseEntity<Resource> image(@PathVariable long id) throws IOException {
    var m = writing.image(id);
    return ResponseEntity.ok().contentType(MediaType.parseMediaType(m.mime()))
        .cacheControl(CacheControl.maxAge(java.time.Duration.ofDays(30)).cachePrivate())
        .contentLength(Files.size(m.path())).body(new FileSystemResource(m.path()));
  }
}
