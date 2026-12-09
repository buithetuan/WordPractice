"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useMemo, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { AuthGate } from "@/components/Shell";
import { ApiError, api, post } from "@/lib/api";
import { speak } from "@/lib/format";
import { band1, clock, useAnswerRecorder, type SQuestion, type STopic, type Submission } from "@/lib/speaking";

export default function SpeakingPracticePage() {
  const { topicId } = useParams<{ topicId: string }>();
  return <AuthGate>{() => <Practice topicId={topicId} />}</AuthGate>;
}

type Phase = "setup" | "prep" | "answer" | "result" | "done";

function Practice({ topicId }: { topicId: string }) {
  const [topic, setTopic] = useState<STopic | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [withExtras, setWithExtras] = useState(false);
  const [practiceId, setPracticeId] = useState<number | null>(null);
  const [idx, setIdx] = useState(0);
  const [phase, setPhase] = useState<Phase>("setup");
  const [results, setResults] = useState<Record<number, Submission>>({});
  const startedAt = useRef(Date.now());

  useEffect(() => {
    api<STopic>(`/speaking/topics/${topicId}`).then(setTopic).catch((e) => setError(e.message));
  }, [topicId]);

  const list = useMemo(() => {
    if (!topic) return [];
    return topic.questions.filter((q) => q.origin === "SOURCE" || withExtras);
  }, [topic, withExtras]);
  const q = list[idx];
  const exit = `/speaking/${topicId}`;

  async function begin() {
    const r = await post<{ id: number }>(`/speaking/topics/${topicId}/practice`, { mode: "QA" });
    setPracticeId(r.id);
    startedAt.current = Date.now();
    setIdx(0);
    setPhase(list[0]?.part === "P2" ? "prep" : "answer");
  }
  function next() {
    if (idx + 1 >= list.length) {
      setPhase("done");
      if (practiceId) void post(`/speaking/practice/${practiceId}/finish`, { activeSeconds: Math.round((Date.now() - startedAt.current) / 1000) });
      return;
    }
    setIdx(idx + 1);
    setPhase(list[idx + 1].part === "P2" ? "prep" : "answer");
  }

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!topic) return <div className="loading">Đang mở…</div>;
  const title = topic.kind === "P2" ? `Đề ${topic.no}: ${topic.title}` : `${topic.no}. ${topic.title}`;

  return (
    <div className="focus-page">
      <header className="focusbar">
        <Link className="btn btn-ghost btn-sm" href={exit}><Icon name="x" size="sm" /><span className="hide-m">Thoát</span></Link>
        <div className="title"><b>{title}</b><span>Luyện hỏi đáp{phase !== "setup" && phase !== "done" ? `, câu ${idx + 1} trên ${list.length}` : ""}</span></div>
        {phase !== "setup" && phase !== "done" && (
          <div className="progress hide-m" style={{ width: 240 }}><div className="bar"><span style={{ width: `${(idx * 100) / list.length}%` }} /></div></div>
        )}
      </header>

      {phase === "setup" && (
        <main className="page" style={{ maxWidth: 720 }}>
          <section className="sheet done-card">
            <h1>Luyện hỏi đáp</h1>
            <p>
              Mỗi lượt hiện một câu hỏi. Bấm <b>Bắt đầu nói</b> và trả lời như trong phòng thi; Chrome chuyển giọng nói thành chữ,
              bạn sửa lại chữ nếu nhận sai rồi bấm <b>Nộp và chấm</b>. AI chấm 3 tiêu chí (phát âm không chấm, bạn nghe lại bản ghi âm).
              Câu mẫu chỉ mở sau khi nộp.
            </p>
            <label className="row" style={{ justifyContent: "center", gap: 8 }}>
              <input type="checkbox" checked={withExtras} onChange={(e) => setWithExtras(e.target.checked)} />
              Gồm cả câu mở rộng ({topic.questions.length - topic.questions.filter((x) => x.origin === "SOURCE").length} câu)
            </label>
            <div className="row">
              <Link className="btn btn-line" href={exit}>Về chủ đề</Link>
              <button className="btn btn-primary" disabled={list.length === 0} onClick={begin}>Bắt đầu ({list.length} câu)</button>
            </div>
          </section>
        </main>
      )}

      {q && (phase === "prep" || phase === "answer" || phase === "result") && (
        <Turn key={q.id} q={q} topic={topic} phase={phase} practiceId={practiceId}
          onSpeak={() => setPhase("answer")}
          onResult={(s) => { setResults((r) => ({ ...r, [q.id]: s })); setPhase("result"); }}
          onNext={next} last={idx + 1 >= list.length} />
      )}

      {phase === "done" && (
        <main className="page" style={{ maxWidth: 820 }}>
          <section className="sheet done-card">
            <h1>Xong {Object.keys(results).length}/{list.length} câu</h1>
            <p>Band trung bình ước lượng: <b>{avg(Object.values(results))}</b>. Điểm do AI ước lượng, chỉ để tham khảo.</p>
            <div className="row">
              <Link className="btn btn-line" href={exit}>Về chủ đề</Link>
              <button className="btn btn-primary" onClick={() => { setResults({}); setPhase("setup"); }}>Luyện lại</button>
            </div>
          </section>
          <section className="sheet" style={{ marginTop: 16, padding: 8 }}>
            {list.map((x, i) => (
              <div key={x.id} className="tp" style={{ gridTemplateColumns: "34px minmax(0,1fr) 90px" }}>
                <span className="no">{i + 1}</span>
                <span className="name"><b style={{ fontWeight: 500 }}>{x.prompt}</b></span>
                <span className="state">{results[x.id] ? <span className="tag tag-ok">band {band1(results[x.id].band)}</span> : <span className="tag tag-plain">Bỏ qua</span>}</span>
              </div>
            ))}
          </section>
        </main>
      )}
    </div>
  );
}

function avg(list: Submission[]) {
  const b = list.map((s) => s.band).filter((x): x is number => x != null).map(Number);
  if (!b.length) return "–";
  return (Math.round((b.reduce((a, c) => a + c, 0) / b.length) * 2) / 2).toFixed(1);
}

function Turn({ q, topic, phase, practiceId, onSpeak, onResult, onNext, last }: {
  q: SQuestion; topic: STopic; phase: Phase; practiceId: number | null;
  onSpeak: () => void; onResult: (s: Submission) => void; onNext: () => void; last: boolean;
}) {
  const r = useAnswerRecorder();
  const [prepLeft, setPrepLeft] = useState(q.prepSec);
  const [notes, setNotes] = useState("");
  const [sending, setSending] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const [result, setResult] = useState<Submission | null>(null);
  const [showSample, setShowSample] = useState(false);
  const audioUrl = useMemo(() => (r.audio ? URL.createObjectURL(r.audio) : null), [r.audio]);
  useEffect(() => () => { if (audioUrl) URL.revokeObjectURL(audioUrl); }, [audioUrl]);

  // Đọc câu hỏi khi mở lượt.
  useEffect(() => { speak(q.part === "P2" ? "Here is your topic. You have one minute to prepare." : q.prompt); }, [q]);

  // Đếm ngược 1 phút chuẩn bị Part 2.
  useEffect(() => {
    if (phase !== "prep") return;
    if (prepLeft <= 0) { onSpeak(); return; }
    const t = setTimeout(() => setPrepLeft((s) => s - 1), 1000);
    return () => clearTimeout(t);
  }, [phase, prepLeft, onSpeak]);

  // Part 2 dừng ghi ở 2 phút như trong phòng thi.
  useEffect(() => {
    if (r.recording && q.part === "P2" && r.seconds >= q.speakSec) r.stop();
  }, [r, q]);

  const answer = (r.text + (r.interim ? " " + r.interim : "")).trim();

  async function submit() {
    if (r.recording) r.stop();
    setSending(true);
    setErr(null);
    const fd = new FormData();
    fd.set("text", r.text.trim());
    if (practiceId) fd.set("practiceId", String(practiceId));
    if (r.seconds) fd.set("durationSec", String(r.seconds));
    if (r.audio) fd.set("audio", r.audio, "answer.webm");
    try {
      const res = await fetch(`/api/speaking/questions/${q.id}/submissions`, { method: "POST", body: fd, credentials: "same-origin" });
      const body = await res.json().catch(() => ({}));
      if (!res.ok) throw new ApiError(res.status, body?.message ?? `Lỗi ${res.status}`);
      setResult(body as Submission);
      onResult(body as Submission);
    } catch (e) {
      setErr((e as Error).message);
    } finally {
      setSending(false);
    }
  }

  async function regrade() {
    if (!result) return;
    setSending(true);
    try {
      const s = await post<Submission>(`/speaking/submissions/${result.id}/grade`);
      setResult(s);
      onResult(s);
    } finally {
      setSending(false);
    }
  }

  const limit = q.speakSec;
  const over = r.seconds > limit;

  return (
    <div className="sp-wrap">
      <section>
        {q.part === "P2" ? (
          <div className="cue-card">
            <span className="lbl">Part 2, đề {topic.no}</span>
            <h1>{q.prompt}</h1>
            {topic.cue.length > 0 && <><p className="say">You should say:</p><ul>{topic.cue.map((c) => <li key={c}>{c}</li>)}</ul></>}
          </div>
        ) : (
          <div className="sheet sheet-pad qcard">
            <span className="tag tag-plain">{q.part === "P3" ? "Part 3" : q.origin === "EXTRA" ? "Câu mở rộng" : "Part 1"}</span>
            <h1 className="serif" style={{ marginTop: 10 }}>{q.prompt}</h1>
            <button className="btn btn-ghost btn-sm" style={{ marginTop: 10 }} onClick={() => speak(q.prompt)}><Icon name="volume" size="sm" />Nghe lại câu hỏi</button>
          </div>
        )}
        {q.part === "P2" && (
          <div className="notes-box">
            <h2>Ghi chú (không gửi đi chấm)</h2>
            <textarea value={notes} onChange={(e) => setNotes(e.target.value)} aria-label="Ghi chú chuẩn bị" />
          </div>
        )}

        {phase === "result" && result && (
          <div style={{ marginTop: 16 }}>
            {q.sample && (showSample ? (
              <div className="sheet grade">
                <h3 style={{ marginTop: 0 }}>Câu mẫu của bạn</h3>
                <p className="read">{q.sample.main}</p>
                {q.sample.why && <p className="read" style={{ color: "var(--muted)" }}>{q.sample.why}</p>}
              </div>
            ) : <button className="btn btn-line" onClick={() => setShowSample(true)}><Icon name="note" size="sm" />Xem câu mẫu để so</button>)}
          </div>
        )}
      </section>

      <section>
        {phase === "prep" ? (
          <div className="rec">
            <div className="rec-top"><span className="live idle"><span className="dot" />Chuẩn bị</span><span className="rec-time">{clock(prepLeft)}</span></div>
            <div className="bar"><span style={{ width: `${((q.prepSec - prepLeft) * 100) / q.prepSec}%` }} /></div>
            <p className="rec-hint">Ghi vài từ khoá cho từng ý ở bên trái. Hết 1 phút sẽ chuyển sang phần nói.</p>
            <div className="rec-actions"><button className="btn btn-marker" onClick={onSpeak}>Nói luôn</button></div>
          </div>
        ) : phase === "answer" ? (
          <div className="rec">
            <div className="rec-top">
              <span className={`live${r.recording ? "" : " idle"}`}><span className="dot" />{r.recording ? "Đang ghi" : "Chưa ghi"}</span>
              <span className="rec-time" style={over ? { color: "#FFB4A8" } : undefined}>{clock(r.seconds)} <span>/ {clock(limit)}</span></span>
            </div>
            <div className="bar"><span style={{ width: `${Math.min(100, (r.seconds * 100) / limit)}%` }} /></div>
            <textarea value={r.recording ? answer : r.text} onChange={(e) => r.setText(e.target.value)} readOnly={r.recording}
              placeholder={r.sttSupported ? "Bấm Bắt đầu nói, chữ sẽ hiện ở đây. Hoặc gõ câu trả lời." : "Trình duyệt này không chuyển giọng nói thành chữ. Gõ câu trả lời vào đây."}
              aria-label="Câu trả lời" />
            {audioUrl && !r.recording && <audio controls src={audioUrl} />}
            <div className="rec-actions">
              {r.recording ? (
                <button className="btn btn-marker" onClick={r.stop}>Dừng</button>
              ) : (
                <button className="btn btn-marker" onClick={r.start}><Icon name="mic" size="sm" />{r.text ? "Nói thêm" : "Bắt đầu nói"}</button>
              )}
              <button className="btn btn-line" disabled={sending || r.recording || !r.text.trim()} onClick={submit}>{sending ? "AI đang chấm…" : "Nộp và chấm"}</button>
              <button className="btn btn-line" disabled={sending || r.recording} onClick={r.reset}>Làm lại</button>
              <button className="btn btn-line" disabled={sending} onClick={onNext} style={{ marginLeft: "auto" }}>Bỏ qua</button>
            </div>
            <p className="rec-hint">
              {r.error ?? err ?? (q.part === "P1" ? "Part 1: 2–3 câu, khoảng 20–30 giây." : q.part === "P3" ? "Part 3: nêu ý kiến, giải thích, có ví dụ; khoảng 40–60 giây." : "Part 2: nói đủ các ý, tối đa 2 phút.")}
            </p>
          </div>
        ) : result ? (
          <GradeCard s={result} audioUrl={audioUrl} busy={sending} onRegrade={regrade} onNext={onNext} last={last} />
        ) : null}
      </section>
    </div>
  );
}

function GradeCard({ s, audioUrl, busy, onRegrade, onNext, last }: {
  s: Submission; audioUrl: string | null; busy: boolean; onRegrade: () => void; onNext: () => void; last: boolean;
}) {
  const f = s.feedback ?? {};
  return (
    <div className="sheet grade">
      {s.status === "GRADED" ? (
        <>
          <h3 style={{ marginTop: 0 }}>Kết quả ước lượng</h3>
          <div className="bands">
            <div className="band main"><b>{band1(s.band)}</b><span>Ước lượng</span></div>
            <div className="band"><b>{band1(s.bandFc)}</b><span>Fluency & Coherence</span></div>
            <div className="band"><b>{band1(s.bandLr)}</b><span>Lexical Resource</span></div>
            <div className="band"><b>{band1(s.bandGra)}</b><span>Grammar</span></div>
          </div>
          {f.summary_vi && <p className="read">{f.summary_vi}</p>}
          {f.length_vi && <p className="muted small" style={{ marginTop: 6 }}>{f.length_vi}</p>}
          {f.corrected && <><h3>Câu của bạn, đã sửa</h3><p className="read">{f.corrected}</p></>}
          {f.errors && f.errors.length > 0 && (
            <><h3>Lỗi cần sửa</h3><div className="fixes">{f.errors.map((e, i) => (
              <div className="fix" key={i}><span className="from">{e.original}</span> → <span className="to">{e.fix}</span><span className="why">{e.explain_vi}</span></div>
            ))}</div></>
          )}
          {f.upgrades && f.upgrades.length > 0 && (
            <><h3>Từ vựng nâng cấp</h3><div className="fixes">{f.upgrades.map((e, i) => (
              <div className="fix" key={i}><span className="from" style={{ textDecoration: "none", color: "var(--muted)" }}>{e.original}</span> → <span className="to">{e.better}</span><span className="why">{e.explain_vi}</span></div>
            ))}</div></>
          )}
        </>
      ) : (
        <>
          <h3 style={{ marginTop: 0 }}>Đã lưu câu trả lời, chưa chấm được</h3>
          <p className="read">{f.error ?? "AI chưa trả kết quả."}</p>
          <button className="btn btn-line" style={{ marginTop: 10 }} disabled={busy} onClick={onRegrade}>{busy ? "Đang chấm…" : "Chấm lại"}</button>
        </>
      )}
      <h3>Bạn đã nói</h3>
      <p className="read">{s.text}</p>
      {audioUrl && <audio controls src={audioUrl} style={{ width: "100%", marginTop: 10 }} />}
      <p className="ai-note">Điểm do AI ước lượng từ chữ, không chấm phát âm. Chỉ dùng để tham khảo.</p>
      <div className="row" style={{ marginTop: 14 }}>
        <button className="btn btn-primary" onClick={onNext}>{last ? "Xem tổng kết" : "Câu tiếp theo"}</button>
      </div>
    </div>
  );
}
