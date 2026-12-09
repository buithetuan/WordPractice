"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { AuthGate, Toast } from "@/components/Shell";
import { post } from "@/lib/api";
import { posLabel, speak } from "@/lib/format";
import type { AnswerResult, LessonMeta, Question } from "@/lib/types";

type Start = { attemptId: number; lesson: LessonMeta; questions: Question[] };
type Finish = { correct: number; total: number; scorePct: number; stars: number; wrongCount: number; lesson: LessonMeta };

const SECONDS = 30;
const BLANK = "_____";

export default function PracticePage() {
  const { lessonId } = useParams<{ lessonId: string }>();
  return <AuthGate>{() => <Practice lessonId={lessonId} />}</AuthGate>;
}

function Practice({ lessonId }: { lessonId: string }) {
  const [data, setData] = useState<Start | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [idx, setIdx] = useState(0);
  const [results, setResults] = useState<Record<number, AnswerResult>>({});
  const [picked, setPicked] = useState<string | null>(null);
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [left, setLeft] = useState(SECONDS);
  const [summary, setSummary] = useState<Finish | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const started = useRef(Date.now());
  const shownAt = useRef(Date.now());
  const inputRef = useRef<HTMLInputElement>(null);

  const load = useCallback((fresh: boolean) => {
    setData(null);
    setSummary(null);
    setResults({});
    setError(null);
    post<Start>(`/lessons/${lessonId}/practice${fresh ? "?fresh=true" : ""}`)
      .then((d) => {
        setData(d);
        const firstOpen = d.questions.findIndex((q) => !q.answered);
        setIdx(firstOpen < 0 ? d.questions.length - 1 : firstOpen);
        started.current = Date.now();
      })
      .catch((e) => setError(e.message));
  }, [lessonId]);
  useEffect(() => load(false), [load]);

  const q = data?.questions[idx];
  const result = q ? results[q.id] : undefined;
  const answeredBefore = q?.answered && !result;

  useEffect(() => {
    setPicked(null);
    setTyped("");
    setLeft(SECONDS);
    shownAt.current = Date.now();
    if (q?.answerKind === "TEXT") setTimeout(() => inputRef.current?.focus(), 30);
  }, [q?.id, q?.answerKind]);

  useEffect(() => {
    if (!q || result || answeredBefore) return;
    const t = setInterval(() => setLeft((s) => Math.max(0, s - 1)), 1000);
    return () => clearInterval(t);
  }, [q, result, answeredBefore]);

  const submit = useCallback(async (given: { choice?: string; text?: string }) => {
    if (!data || !q || busy || result) return;
    setBusy(true);
    try {
      const r = await post<AnswerResult>(`/attempts/${data.attemptId}/answer`, {
        questionId: q.id, given, timeMs: Date.now() - shownAt.current,
      });
      setResults((m) => ({ ...m, [q.id]: r }));
      if (r.entry) speak(r.entry.headword);
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Không lưu được câu trả lời");
    } finally {
      setBusy(false);
    }
  }, [data, q, busy, result]);

  const next = useCallback(async () => {
    if (!data) return;
    if (idx + 1 < data.questions.length) {
      setIdx(idx + 1);
      return;
    }
    setBusy(true);
    try {
      const f = await post<Finish>(`/attempts/${data.attemptId}/finish`, {
        seconds: Math.round((Date.now() - started.current) / 1000),
      });
      setSummary(f);
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Không nộp được bài");
    } finally {
      setBusy(false);
    }
  }, [data, idx]);

  useEffect(() => {
    function onKey(e: KeyboardEvent) {
      if (!q || summary) return;
      if (e.key === "Enter" && (result || answeredBefore)) { e.preventDefault(); void next(); return; }
      if (e.target instanceof HTMLInputElement) return;
      if (q.answerKind === "CHOICE" && !result && q.options) {
        const k = e.key.toUpperCase();
        const byNum = /^[1-4]$/.test(k) ? q.options[Number(k) - 1]?.key : null;
        const key = q.options.some((o) => o.key === k) ? k : byNum;
        if (key) { setPicked(key); void submit({ choice: key }); }
      }
    }
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [q, result, answeredBefore, summary, next, submit]);

  async function addToReview(entryId: number) {
    try {
      await post("/review/entries", { entryIds: [entryId] });
      setToast("Đã thêm vào bộ ôn của chủ đề");
    } catch (e) {
      setToast(e instanceof Error ? e.message : "Không thêm được");
    }
  }

  if (error) {
    return (
      <main className="page">
        <p className="err-box">{error}</p>
        <p style={{ marginTop: 16 }}><Link className="btn btn-line" href="/lo-trinh">Về lộ trình</Link></p>
      </main>
    );
  }
  if (!data) return <div className="loading">Đang chuẩn bị bài luyện…</div>;
  const l = data.lesson;
  const back = `/lo-trinh?track=${l.trackId}`;
  const total = data.questions.length;

  if (summary) {
    return (
      <div className="focus-page">
        <header className="focusbar">
          <Link className="btn btn-ghost btn-sm" href={back}><Icon name="x" size="sm" /><span className="hide-m">Thoát</span></Link>
          <div className="title"><b>{l.trackTitle}, {l.title}</b><span>Kết quả bài luyện</span></div>
        </header>
        <main className="stage">
          <section className="sheet done-card">
            <h1>{summary.correct}/{summary.total} câu đúng</h1>
            <div className="big-stars" aria-label={`${summary.stars} sao`}>
              {"★".repeat(summary.stars)}<span className="off">{"★".repeat(3 - summary.stars)}</span>
            </div>
            <p>
              {summary.stars === 3 ? "Đúng hết. Bài này đã xong." : summary.stars > 0
                ? `Đạt ${Math.round(summary.scorePct)}%. Làm lại để lấy đủ 3 sao.`
                : `Đạt ${Math.round(summary.scorePct)}%. Nên học lại thẻ rồi luyện thêm.`}
            </p>
            <div className="row">
              <button className="btn btn-line" onClick={() => load(true)}><Icon name="replay" size="sm" />Luyện lại</button>
              {summary.stars < 2 && <Link className="btn btn-line" href={`/hoc/${lessonId}`}>Học lại thẻ</Link>}
              {l.nextId ? <Link className="btn btn-primary" href={`/hoc/${l.nextId}`}>Bài kế tiếp</Link>
                : <Link className="btn btn-primary" href={back}>Về lộ trình</Link>}
            </div>
          </section>
        </main>
        <Toast text={toast} onDone={() => setToast(null)} />
      </div>
    );
  }
  if (!q) return null;

  const ok = result?.correct === true;
  const pct = (idx * 100) / total;
  const ringLen = 119.4;
  const prior = answeredBefore ? q.answered : null;

  return (
    <div className="focus-page">
      <header className="focusbar">
        <Link className="btn btn-ghost btn-sm" href={back}><Icon name="x" size="sm" /><span className="hide-m">Thoát</span></Link>
        <div className="title"><b>{l.trackTitle}, {l.title}</b><span>Bài luyện, bước 2 trên 2</span></div>
        <div className="progress"><div className="bar"><span style={{ width: `${pct}%` }} /></div></div>
        <b className="num">{idx + 1}/{total}</b>
        <div className="ring" aria-label={`Còn ${left} giây gợi ý`}>
          <svg viewBox="0 0 44 44">
            <circle cx="22" cy="22" r="19" stroke="var(--line)" />
            <circle cx="22" cy="22" r="19" stroke={left > 0 ? "var(--marker)" : "var(--pen)"} strokeDasharray={ringLen}
              strokeDashoffset={ringLen * (1 - left / SECONDS)} strokeLinecap="round" />
          </svg>
          <b>0:{String(left).padStart(2, "0")}</b>
        </div>
      </header>

      <main className="q">
        <p className="q-type">
          {q.instruction}
          {q.unconfirmed && <span className="tag tag-marker">Đáp án chưa xác nhận</span>}
        </p>
        <Prompt q={q} result={result} picked={picked} />

        {q.answerKind === "CHOICE" && q.options && (
          <div className="choices" role="radiogroup" aria-label="Phương án">
            {q.options.map((o) => {
              let cls = "choice";
              const isPicked = picked === o.key || prior?.given?.choice === o.key;
              if (result) {
                if (o.key === result.correctKey) cls += " is-right";
                else if (isPicked) cls += " is-wrong";
              } else if (prior) {
                if (isPicked) cls += prior.correct ? " is-right" : " is-wrong";
              } else if (isPicked) cls += " is-picked";
              return (
                <button key={o.key} className={cls} role="radio" aria-checked={isPicked} disabled={!!result || !!prior || busy}
                  onClick={() => { setPicked(o.key); void submit({ choice: o.key }); }}>
                  <span className="key">{o.key}</span>{o.text}
                  {result && o.key === result.correctKey && <Icon name="check" className="mark" />}
                  {result && isPicked && o.key !== result.correctKey && <Icon name="x" className="mark" />}
                </button>
              );
            })}
          </div>
        )}

        {q.answerKind === "TEXT" && (
          <>
            <form className="spell" onSubmit={(e) => { e.preventDefault(); if (!result && typed.trim()) void submit({ text: typed }); }}>
              <input ref={inputRef} className={`input${result ? (ok ? " is-right" : " is-wrong") : ""}`} value={prior?.given?.text ?? typed}
                onChange={(e) => setTyped(e.target.value)} disabled={!!result || !!prior} placeholder="Gõ từ tiếng Anh"
                autoComplete="off" autoCapitalize="off" spellCheck={false} aria-label="Câu trả lời" />
              {!result && !prior && <button className="btn btn-primary" style={{ height: 56 }} disabled={!typed.trim() || busy}>Kiểm tra</button>}
            </form>
            {q.hint && !result && !prior && (
              <p className="spell-hint">
                {left > 0 ? `Gợi ý hiện sau ${left} giây.` : <>Gợi ý: bắt đầu bằng <b>{q.hint.first}</b>, {q.hint.length} ký tự{q.hint.words > 1 ? `, ${q.hint.words} từ` : ""}</>}
              </p>
            )}
          </>
        )}
      </main>

      {(result || prior) && (
        <section className={`feedback${ok || prior?.correct ? " is-ok" : ""}`} aria-live="polite">
          <div className="feedback-in">
            <div>
              {result ? (
                <>
                  <h2><Icon name={ok ? "check" : "x"} />{ok ? "Chính xác" : `Chưa đúng, đáp án là ${result.correctText}`}</h2>
                  {result.entry && (
                    <p>
                      <b>{result.entry.headword}</b>{" "}
                      <span className="muted">{[result.entry.ipa, posLabel(result.entry.pos, result.entry.posRaw)].filter(Boolean).join(", ")}:</span>{" "}
                      {result.entry.meaning}.
                      {result.givenInfo && <> <span className="muted">{result.givenInfo}.</span></>}
                    </p>
                  )}
                  {result.entry?.example && <p className="ex" style={{ whiteSpace: "pre-line" }}>{result.entry.example}</p>}
                </>
              ) : (
                <h2><Icon name={prior?.correct ? "check" : "x"} />Câu này đã trả lời ở lần mở trước</h2>
              )}
            </div>
            <div className="actions">
              {result?.entry && <button className="btn btn-line" onClick={() => addToReview(result.entry!.id)}><Icon name="plus" size="sm" />Ôn tập</button>}
              <button className="btn btn-primary" onClick={() => void next()} disabled={busy}>
                {idx + 1 < total ? "Câu tiếp" : "Nộp bài"} <span className="kbd">Enter</span>
              </button>
            </div>
          </div>
        </section>
      )}
      <Toast text={toast} onDone={() => setToast(null)} />
    </div>
  );
}

function Prompt({ q, result, picked }: { q: Question; result?: AnswerResult; picked: string | null }) {
  if (q.qtype === "VOCAB_GAP" && q.prompt.includes(BLANK)) {
    const [a, b] = q.prompt.split(BLANK);
    let fill: React.ReactNode = " ";
    if (result) {
      const given = q.options?.find((o) => o.key === picked)?.text;
      fill = result.correct ? inSentence(result.entry?.example?.split("\n")[0], a, b) ?? result.correctText : <s>{given}</s>;
    }
    return (
      <p className="prompt">
        {a}<span className={`blank${result?.correct ? " ok" : ""}`}>{fill}</span>{b}
      </p>
    );
  }
  if (q.qtype === "VOCAB_MEANING") {
    return (
      <p className="prompt is-word">
        {q.prompt}{" "}
        <button className="btn btn-line btn-sm btn-icon" aria-label="Nghe phát âm" onClick={() => speak(q.prompt)} style={{ verticalAlign: "middle" }}>
          <Icon name="volume" size="sm" />
        </button>
      </p>
    );
  }
  return <p className="prompt">{q.prompt}</p>;
}

/** Lấy đúng dạng từ trong câu gốc (vd "ecosystems") để điền vào chỗ trống. */
function inSentence(example: string | null | undefined, before: string, after: string) {
  if (!example || !example.startsWith(before) || !example.endsWith(after)) return null;
  const mid = example.slice(before.length, example.length - after.length);
  return mid.trim() ? mid : null;
}
