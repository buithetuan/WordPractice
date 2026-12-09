"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { CardStudy } from "@/components/CardStudy";
import { AuthGate } from "@/components/Shell";
import { api } from "@/lib/api";
import type { CardView, LessonMeta } from "@/lib/types";

type Data = { lesson: LessonMeta; cards: CardView[]; ratingLevels: number };

/** "Xem cả … thẻ": duyệt toàn bộ thẻ của một chủ đề. */
export default function TrackCardsPage() {
  const { trackId } = useParams<{ trackId: string }>();
  return <AuthGate>{() => <TrackCards trackId={trackId} />}</AuthGate>;
}

function TrackCards({ trackId }: { trackId: string }) {
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api<Data>(`/tracks/${trackId}/cards`).then(setData).catch((e) => setError(e.message));
  }, [trackId]);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải thẻ…</div>;
  const back = `/lo-trinh?track=${trackId}`;
  return (
    <CardStudy
      mode="learn"
      title={data.lesson.trackTitle}
      subtitle={`Toàn bộ ${data.cards.length} thẻ`}
      exitHref={back}
      cards={data.cards}
      ratingLevels={data.ratingLevels}
      done={(s) => (
        <section className="sheet done-card">
          <h1>Đã xem {s.seen} thẻ</h1>
          <p>{s.rated > 0 ? `${s.rated} thẻ đã vào lịch ôn.` : "Bấm + Ôn tập hoặc đánh giá thẻ để đưa từ vào lịch ôn."}</p>
          <div className="row"><Link className="btn btn-primary" href={back}>Về lộ trình</Link></div>
        </section>
      )}
    />
  );
}
