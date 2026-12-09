"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { CardStudy } from "@/components/CardStudy";
import { AuthGate } from "@/components/Shell";
import { api, post } from "@/lib/api";
import type { CardView, LessonMeta } from "@/lib/types";

type Data = { lesson: LessonMeta; cards: CardView[]; ratingLevels: number };

export default function LearnLessonPage() {
  const { lessonId } = useParams<{ lessonId: string }>();
  return <AuthGate>{() => <LearnLesson lessonId={lessonId} />}</AuthGate>;
}

function LearnLesson({ lessonId }: { lessonId: string }) {
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api<Data>(`/lessons/${lessonId}/cards`).then(setData).catch((e) => setError(e.message));
  }, [lessonId]);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải thẻ…</div>;
  const l = data.lesson;
  const back = `/lo-trinh?track=${l.trackId}`;

  return (
    <CardStudy
      mode="learn"
      title={`${l.trackTitle}, ${l.title}`}
      subtitle="Học thẻ, bước 1 trên 2"
      exitHref={back}
      cards={data.cards}
      ratingLevels={data.ratingLevels}
      groupTag={l.groupTitle}
      onFinish={(s) => { void post(`/lessons/${lessonId}/learned`, { cardsSeen: s.seen, seconds: s.seconds }); }}
      done={(s) => (
        <section className="sheet done-card">
          <h1>Đã học {s.seen} thẻ</h1>
          <p>
            {s.rated > 0 ? `${s.rated} lượt đánh giá đã vào lịch ôn. ` : ""}
            Bước tiếp theo là bài luyện để kiểm tra lại.
          </p>
          <div className="row">
            <Link className="btn btn-line" href={back}>Về lộ trình</Link>
            <Link className="btn btn-primary" href={`/luyen/${lessonId}`}>Làm bài luyện</Link>
          </div>
        </section>
      )}
    />
  );
}
