"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { Suspense, useEffect, useState } from "react";
import { CardStudy } from "@/components/CardStudy";
import { AuthGate } from "@/components/Shell";
import { api } from "@/lib/api";
import type { CardView } from "@/lib/types";

type Data = { cards: CardView[]; ratingLevels: number; deckName?: string };

export default function ReviewSessionPage() {
  return (
    <AuthGate>
      {() => (
        <Suspense fallback={<div className="loading">Đang tải thẻ…</div>}>
          <Session />
        </Suspense>
      )}
    </AuthGate>
  );
}

function Session() {
  const deck = useSearchParams().get("deck");
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api<Data>(`/review/session${deck ? `?deckId=${deck}` : ""}`).then(setData).catch((e) => setError(e.message));
  }, [deck]);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải thẻ…</div>;
  return (
    <CardStudy
      mode="review"
      title={data.deckName ? `Ôn ${data.deckName}` : "Ôn tập"}
      subtitle={`${data.cards.length} thẻ đến hạn và thẻ mới hôm nay`}
      exitHref="/on-tap"
      cards={data.cards}
      ratingLevels={data.ratingLevels}
      done={(s) => (
        <section className="sheet done-card">
          <h1>Xong phiên ôn</h1>
          <p>Đã ôn {s.seen} thẻ trong {Math.max(1, Math.round(s.seconds / 60))} phút. Lịch ôn đã cập nhật.</p>
          <div className="row">
            <Link className="btn btn-line" href="/on-tap">Về Ôn tập</Link>
            <Link className="btn btn-primary" href="/">Về Trang chủ</Link>
          </div>
        </section>
      )}
    />
  );
}
