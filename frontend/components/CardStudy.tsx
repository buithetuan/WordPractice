"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { post } from "@/lib/api";
import { markWord, posLabel, speak } from "@/lib/format";
import type { CardView, Preview } from "@/lib/types";
import { Icon } from "./Icon";
import { Toast } from "./Shell";

type Mode = "learn" | "review";
type RateResult = { cardId: number; againSoon: boolean; intervalLabel: string; previews: Preview[] };

const RATES = [
  { r: 1, label: "Chưa nhớ", cls: "again" },
  { r: 2, label: "Khó", cls: "" },
  { r: 3, label: "Nhớ", cls: "good" },
  { r: 4, label: "Dễ", cls: "" },
];

export type StudyDone = { seen: number; rated: number; seconds: number };

export function CardStudy(props: {
  mode: Mode;
  title: string;
  subtitle: string;
  exitHref: string;
  cards: CardView[];
  ratingLevels: number;
  groupTag?: string | null;
  onFinish?: (s: StudyDone) => void;
  done: (s: StudyDone) => React.ReactNode;
}) {
  const { mode, cards: initial, ratingLevels } = props;
  const [queue, setQueue] = useState<CardView[]>(initial);
  const [idx, setIdx] = useState(0);
  const [flipped, setFlipped] = useState(false);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const [finished, setFinished] = useState<StudyDone | null>(null);
  const seen = useRef(new Set<number>());
  const rated = useRef(0);
  const started = useRef(Date.now());
  const shownAt = useRef(Date.now());
  const total = initial.length;
  const card = queue[idx];

  const finish = useCallback(() => {
    const s = { seen: seen.current.size, rated: rated.current, seconds: Math.round((Date.now() - started.current) / 1000) };
    setFinished(s);
    props.onFinish?.(s);
  }, [props]);

  useEffect(() => {
    if (card) {
      seen.current.add(card.entryId ?? -(card.cardId ?? 0));
      shownAt.current = Date.now();
    }
  }, [card]);

  const go = useCallback((delta: number) => {
    setFlipped(false);
    setIdx((i) => {
      const n = i + delta;
      if (n < 0) return 0;
      if (n >= queue.length) {
        setTimeout(finish, 0);
        return i;
      }
      return n;
    });
  }, [queue.length, finish]);

  const rate = useCallback(async (r: number) => {
    if (!card || busy || !flipped) return;
    if (ratingLevels === 2 && r !== 1 && r !== 3) return;
    setBusy(true);
    try {
      const durationMs = Date.now() - shownAt.current;
      const res = mode === "review" || card.cardId
        ? await post<RateResult>(`/review/cards/${card.cardId}/rate`, { rating: r, durationMs })
        : await post<RateResult>(`/review/entries/${card.entryId}/rate`, { rating: r, durationMs });
      rated.current++;
      const updated: CardView = { ...card, cardId: res.cardId, inReview: true, previews: res.previews };
      setQueue((q) => {
        const next = q.slice();
        next[idx] = updated;
        if (res.againSoon) next.push(updated);
        return next;
      });
      setFlipped(false);
      if (idx + 1 >= queue.length + (res.againSoon ? 1 : 0)) {
        finish();
      } else {
        setIdx(idx + 1);
      }
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Không lưu được");
    } finally {
      setBusy(false);
    }
  }, [card, busy, flipped, ratingLevels, mode, idx, queue.length, finish]);

  const addToReview = useCallback(async () => {
    if (!card?.entryId || card.inReview) return;
    try {
      await post("/review/entries", { entryIds: [card.entryId] });
      setQueue((q) => q.map((c) => (c.entryId === card.entryId ? { ...c, inReview: true } : c)));
      setToast("Đã thêm vào bộ ôn của chủ đề");
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Không thêm được");
    }
  }, [card]);

  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      if (finished || e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement) return;
      if (e.key === " ") { e.preventDefault(); setFlipped((f) => !f); }
      else if (e.key === "a" || e.key === "A") { if (card) speak(card.headword); }
      else if (e.key === "s" || e.key === "S") { void addToReview(); }
      else if (e.key === "ArrowRight") go(1);
      else if (e.key === "ArrowLeft") go(-1);
      else if (/^[1-4]$/.test(e.key) && flipped) void rate(Number(e.key));
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [card, flipped, finished, go, rate, addToReview]);

  if (finished) {
    return (
      <div className="focus-page">
        <Focusbar {...props} position={null} />
        <main className="stage">{props.done(finished)}</main>
      </div>
    );
  }
  if (!card) {
    return (
      <div className="focus-page">
        <Focusbar {...props} position={null} />
        <main className="stage">
          <section className="sheet done-card">
            <h1>Không có thẻ nào</h1>
            <p>{mode === "review" ? "Hiện không có thẻ đến hạn. Quay lại sau nhé." : "Bài này chưa có từ."}</p>
            <div className="row"><Link className="btn btn-primary" href={props.exitHref}>Quay lại</Link></div>
          </section>
        </main>
      </div>
    );
  }

  const pos = posLabel(card.pos, card.posRaw, card.entryType);
  const isPhrase = card.headword.length > 18;
  const previews = new Map(card.previews.map((p) => [p.rating, p.label]));
  const rates = RATES.filter((x) => ratingLevels === 4 || x.r === 1 || x.r === 3);
  const position = Math.min(idx + 1, queue.length);

  return (
    <div className="focus-page">
      <Focusbar {...props} position={{ idx, total: queue.length, base: total }} />
      <main className="stage">
        <article className="card" aria-label={flipped ? "Mặt nghĩa của thẻ" : "Mặt từ của thẻ"}
          onClick={(e) => { if ((e.target as HTMLElement).closest("button")) return; setFlipped((f) => !f); }}>
          <div className="card-top">
            {pos && <span className="tag">{pos}</span>}
            {(props.groupTag || card.deckName) && mode === "review" && <span className="tag tag-plain">{card.deckName}</span>}
            {props.groupTag && mode === "learn" && <span className="tag tag-plain">{props.groupTag}</span>}
            {card.state !== "NEW" && mode === "review" && card.state === "RELEARNING" && <span className="tag tag-pen">Đang học lại</span>}
            <span className="spacer" />
            <button className="btn btn-line btn-sm btn-icon" aria-label="Nghe phát âm" onClick={() => speak(card.headword)}>
              <Icon name="volume" size="sm" />
            </button>
            {mode === "learn" && card.entryId && (
              card.inReview
                ? <span className="tag tag-ok"><Icon name="check" size="sm" />Trong ôn tập</span>
                : <button className="btn btn-line btn-sm" onClick={addToReview}><Icon name="plus" size="sm" />Ôn tập</button>
            )}
          </div>
          <p className={`word${isPhrase ? " is-phrase" : ""}`}>{card.headword}</p>
          {card.ipa && <p className="ipa">{card.ipa}</p>}
          {flipped ? (
            <>
              <p className="meaning">{card.meaning}</p>
              {card.note && <p className="muted" style={{ marginTop: 6 }}>{card.note}</p>}
              {card.usage && <p className="usage"><b>Cách dùng</b>{card.usage}</p>}
              {card.example?.split("\n").filter(Boolean).map((ex, j) => (
                <p key={j} className="example">
                  {markWord(ex, card.headword).map((p, i) => p.hl ? <span key={i} className="hl">{p.text}</span> : <span key={i}>{p.text}</span>)}
                </p>
              ))}
              {card.glosses && card.glosses.length > 0 && (
                <div className="gloss">
                  {card.glosses.map((g, i) => <span key={i} className="tag tag-plain">{g.term}: {g.meaning}</span>)}
                </div>
              )}
            </>
          ) : (
            <p className="flip-hint"><Icon name="replay" size="sm" />Nhớ nghĩa trong đầu rồi chạm thẻ hoặc bấm Space để lật.</p>
          )}
        </article>

        {flipped ? (
          <div className={`rate${rates.length === 2 ? " two" : ""}`} role="group" aria-label="Bạn nhớ từ này thế nào?">
            {rates.map((x) => (
              <button key={x.r} className={x.cls} disabled={busy} onClick={() => rate(x.r)}>
                <b>{x.label}</b>
                <span>{previews.get(x.r)?.match(/phút|giờ/) ? "gặp lại sau " : "sau "}{previews.get(x.r)}</span>
                <span className="kbd">{x.r}</span>
              </button>
            ))}
          </div>
        ) : (
          <div className="flipbar">
            {mode === "learn" && <button className="btn btn-line" onClick={() => go(-1)} disabled={idx === 0}><Icon name="chevronLeft" size="sm" />Thẻ trước</button>}
            <button className="btn btn-primary" onClick={() => setFlipped(true)}>Lật thẻ <span className="kbd">Space</span></button>
            {mode === "learn" && <button className="btn btn-line" onClick={() => go(1)}>{position >= queue.length ? "Xong" : "Bỏ qua"}<Icon name="chevron" size="sm" /></button>}
          </div>
        )}

        <div className="hints">
          <span><span className="kbd">Space</span> lật thẻ</span>
          <span><span className="kbd">A</span> nghe phát âm</span>
          {mode === "learn" && <span><span className="kbd">←</span><span className="kbd">→</span> thẻ trước, thẻ sau</span>}
          {mode === "learn" && <span><span className="kbd">S</span> thêm vào ôn tập</span>}
          <span><span className="kbd">1</span>…<span className="kbd">{ratingLevels === 4 ? 4 : 3}</span> đánh giá sau khi lật</span>
        </div>
      </main>
      <Toast text={toast} onDone={() => setToast(null)} />
    </div>
  );
}

function Focusbar({ title, subtitle, exitHref, position }: {
  title: string; subtitle: string; exitHref: string; position: { idx: number; total: number; base: number } | null;
}) {
  const segs = position && position.total <= 30 ? position.total : 0;
  return (
    <header className="focusbar">
      <Link className="btn btn-ghost btn-sm" href={exitHref}><Icon name="x" size="sm" /><span className="hide-m">Thoát</span></Link>
      <div className="title"><b>{title}</b><span>{subtitle}</span></div>
      {position && (segs > 0 ? (
        <div className="segs" aria-label={`Thẻ ${position.idx + 1} trên ${position.total}`}>
          {Array.from({ length: segs }, (_, i) => <i key={i} className={i < position.idx ? "on" : i === position.idx ? "now" : undefined} />)}
        </div>
      ) : (
        <div className="progress hide-m" style={{ width: 240 }}><div className="bar"><span style={{ width: `${(position.idx * 100) / position.total}%` }} /></div></div>
      ))}
      {position && <b className="num">{Math.min(position.idx + 1, position.total)}/{position.total}</b>}
    </header>
  );
}
