package com.wordpractice.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Ngày học theo giờ Việt Nam và ghi nhận vào study_day. */
@Component
public class StudyClock {
  private final ZoneId zone;
  private final JdbcClient db;

  public StudyClock(AppProperties props, JdbcClient db) {
    this.zone = props.zone();
    this.db = db;
  }

  public ZoneId zone() {
    return zone;
  }

  public LocalDate today() {
    return LocalDate.now(zone);
  }

  public Instant startOfToday() {
    return today().atStartOfDay(zone).toInstant();
  }

  public void record(int activeSeconds, int lessonsDone, int cardsReviewed) {
    db.sql("""
        insert into study_day (day, active_seconds, lessons_done, cards_reviewed)
        values (:day, :sec, :lessons, :cards)
        on conflict (day) do update set
          active_seconds = study_day.active_seconds + excluded.active_seconds,
          lessons_done   = study_day.lessons_done + excluded.lessons_done,
          cards_reviewed = study_day.cards_reviewed + excluded.cards_reviewed
        """)
        .param("day", today())
        .param("sec", Math.max(0, activeSeconds))
        .param("lessons", lessonsDone)
        .param("cards", cardsReviewed)
        .update();
  }
}
