package com.wordpractice.learn;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class LearnController {
  private final RoadmapService roadmap;
  private final PracticeService practice;

  public LearnController(RoadmapService roadmap, PracticeService practice) {
    this.roadmap = roadmap;
    this.practice = practice;
  }

  public record LearnedRequest(int cardsSeen, int seconds) {}

  public record AnswerRequest(long questionId, JsonNode given, Integer timeMs) {}

  public record FinishRequest(int seconds) {}

  @GetMapping("/roadmap/vocab")
  List<Map<String, Object>> tracks(@RequestParam(defaultValue = "MINE") String collection) {
    return roadmap.vocabTracks("ALL".equals(collection) ? null : collection);
  }

  @GetMapping("/roadmap/vocab/{trackId}")
  Map<String, Object> track(@PathVariable long trackId) {
    return roadmap.trackDetail(trackId);
  }

  @GetMapping("/tracks/{trackId}/cards")
  Map<String, Object> trackCards(@PathVariable long trackId) {
    return roadmap.trackCards(trackId);
  }

  @GetMapping("/lessons/{lessonId}/cards")
  Map<String, Object> lessonCards(@PathVariable long lessonId) {
    return roadmap.lessonCards(lessonId);
  }

  @PostMapping("/lessons/{lessonId}/learned")
  ResponseEntity<Void> learned(@PathVariable long lessonId, @RequestBody LearnedRequest body) {
    roadmap.learned(lessonId, body.cardsSeen(), body.seconds());
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/lessons/{lessonId}/practice")
  Map<String, Object> startPractice(@PathVariable long lessonId,
                                    @RequestParam(defaultValue = "false") boolean fresh) {
    return practice.start(lessonId, fresh);
  }

  @PostMapping("/attempts/{attemptId}/answer")
  Map<String, Object> answer(@PathVariable long attemptId, @RequestBody AnswerRequest body) {
    return practice.answer(attemptId, body.questionId(), body.given(), body.timeMs());
  }

  @PostMapping("/attempts/{attemptId}/finish")
  Map<String, Object> finish(@PathVariable long attemptId, @RequestBody FinishRequest body) {
    return practice.finish(attemptId, body.seconds());
  }
}
