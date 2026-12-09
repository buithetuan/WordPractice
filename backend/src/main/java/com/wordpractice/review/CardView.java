package com.wordpractice.review;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** Một thẻ hiển thị trên màn học thẻ / ôn tập. */
public record CardView(
    Long cardId,
    Long entryId,
    Long deckId,
    String deckName,
    String headword,
    String ipa,
    String pos,
    String posRaw,
    String entryType,
    String meaning,
    String example,
    JsonNode glosses,
    String note,
    String usage,
    String state,
    boolean inReview,
    List<Preview> previews) {

  public record Preview(int rating, String label) {}
}
