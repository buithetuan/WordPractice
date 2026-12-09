package com.wordpractice.review;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/review")
public class ReviewController {
  private final ReviewService review;

  public ReviewController(ReviewService review) {
    this.review = review;
  }

  public record RateRequest(@Min(1) @Max(4) int rating, Integer durationMs) {}

  public record AddRequest(@NotEmpty List<Long> entryIds) {}

  public record DeckRequest(String name, String text, String separator) {}

  @GetMapping("/summary")
  Map<String, Object> summary() {
    return review.summary();
  }

  @GetMapping("/session")
  Map<String, Object> session(@RequestParam(required = false) Long deckId) {
    return review.session(deckId);
  }

  @PostMapping("/cards/{cardId}/rate")
  Map<String, Object> rate(@PathVariable long cardId, @Validated @RequestBody RateRequest body) {
    return review.rate(cardId, body.rating(), body.durationMs());
  }

  @PostMapping("/entries/{entryId}/rate")
  Map<String, Object> rateEntry(@PathVariable long entryId, @Validated @RequestBody RateRequest body) {
    return review.rateEntry(entryId, body.rating(), body.durationMs());
  }

  @PostMapping("/entries")
  Map<String, Object> add(@Validated @RequestBody AddRequest body) {
    return review.addEntries(body.entryIds());
  }

  @PostMapping("/decks")
  Map<String, Object> createDeck(@RequestBody DeckRequest body) {
    return review.createManualDeck(body.name(), body.text(), body.separator());
  }

  @DeleteMapping("/decks/{deckId}")
  ResponseEntity<Void> archive(@PathVariable long deckId) {
    review.archiveDeck(deckId);
    return ResponseEntity.noContent().build();
  }
}
