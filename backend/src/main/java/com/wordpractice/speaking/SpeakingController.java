package com.wordpractice.speaking;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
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
@RequestMapping("/api/speaking")
public class SpeakingController {
  private final SpeakingService speaking;

  public SpeakingController(SpeakingService speaking) {
    this.speaking = speaking;
  }

  @GetMapping("/topics")
  Map<String, Object> topics(@RequestParam(required = false) Long set) {
    return speaking.topics(set);
  }

  @GetMapping("/topics/{id}")
  Map<String, Object> topic(@PathVariable long id) {
    return speaking.topic(id);
  }

  @PostMapping("/topics/{id}/samples/ai")
  Map<String, Object> generateTopic(@PathVariable long id) {
    return speaking.generateTopic(id);
  }

  @PostMapping("/questions/{id}/sample/ai")
  Map<String, Object> generateSample(@PathVariable long id, @RequestParam(defaultValue = "false") boolean replace) {
    return speaking.generateSample(id, replace);
  }

  public record SampleEdit(String main, String why) {}

  @PutMapping("/samples/{id}")
  Map<String, Object> updateSample(@PathVariable long id, @RequestBody SampleEdit body) {
    return speaking.updateSample(id, body.main(), body.why());
  }

  @PostMapping("/samples/{id}/confirm")
  Map<String, Object> confirmSample(@PathVariable long id) {
    return speaking.confirmSample(id);
  }

  // ----- Hồ sơ -----

  @GetMapping("/profile")
  Map<String, Object> profile() {
    return speaking.profile();
  }

  public record FactEdit(String category, String label, String value, String status) {}

  @PutMapping("/profile/facts/{id}")
  Map<String, Object> updateFact(@PathVariable long id, @RequestBody FactEdit body) {
    return speaking.updateFact(id, body.label(), body.value(), body.status());
  }

  @PostMapping("/profile/facts")
  Map<String, Object> addFact(@RequestBody FactEdit body) {
    return speaking.addFact(body.category(), body.label(), body.value());
  }

  @DeleteMapping("/profile/facts/{id}")
  Map<String, Object> deleteFact(@PathVariable long id) {
    return speaking.deleteFact(id);
  }

  @PutMapping("/profile/rules")
  Map<String, String> saveRules(@RequestBody Map<String, String> rules) {
    return speaking.saveRules(rules);
  }

  // ----- Luyện -----

  public record PracticeStart(String mode) {}

  @PostMapping("/topics/{id}/practice")
  Map<String, Object> start(@PathVariable long id, @RequestBody(required = false) PracticeStart body) {
    return speaking.startPractice(id, body == null ? "QA" : body.mode());
  }

  public record PracticeFinish(Integer activeSeconds) {}

  @PostMapping("/practice/{id}/finish")
  Map<String, Object> finish(@PathVariable long id, @RequestBody(required = false) PracticeFinish body) {
    return speaking.finishPractice(id, body == null || body.activeSeconds() == null ? 0 : body.activeSeconds());
  }

  @PostMapping(value = "/questions/{id}/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  Map<String, Object> submit(@PathVariable long id,
                             @RequestParam(required = false) Long practiceId,
                             @RequestParam String text,
                             @RequestParam(required = false) Integer durationSec,
                             @RequestParam(defaultValue = "false") boolean sampleSeen,
                             @RequestParam(required = false) MultipartFile audio) {
    return speaking.submit(id, practiceId, text, durationSec, sampleSeen, audio);
  }

  @GetMapping("/questions/{id}/submissions")
  List<Map<String, Object>> submissions(@PathVariable long id) {
    return speaking.submissions(id);
  }

  @PostMapping("/submissions/{id}/grade")
  Map<String, Object> regrade(@PathVariable long id) {
    return speaking.grade(id);
  }

  @GetMapping("/recordings/{id}")
  ResponseEntity<Resource> recording(@PathVariable long id) throws IOException {
    var m = speaking.media(id);
    return ResponseEntity.ok().contentType(MediaType.parseMediaType(m.mime()))
        .contentLength(Files.size(m.path())).body(new FileSystemResource(m.path()));
  }
}
