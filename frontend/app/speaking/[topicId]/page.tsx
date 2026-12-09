"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import { Icon } from "@/components/Icon";
import { Shell, Toast } from "@/components/Shell";
import { api, post, put } from "@/lib/api";
import { speak } from "@/lib/format";
import { KIND_LABEL, band1, markSample, type SQuestion, type STopic, type Sample } from "@/lib/speaking";

export default function SpeakingTopicPage() {
  const { topicId } = useParams<{ topicId: string }>();
  return (
    <Shell active="roadmap">
      <TopicView id={topicId} />
    </Shell>
  );
}

type Reveal = 0 | 1 | 2; // 0: ẩn, 1: trả lời chính, 2: cả Why

function TopicView({ id }: { id: string }) {
  const [t, setT] = useState<STopic | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [showAll, setShowAll] = useState(false);
  const [busy, setBusy] = useState(false);
  const [toast, setToast] = useState<string | null>(null);

  const load = useCallback(() => api<STopic>(`/speaking/topics/${id}`).then(setT).catch((e) => setError(e.message)), [id]);
  useEffect(() => { void load(); }, [load]);

  const replaceSample = useCallback((qid: number, s: Sample | null) => {
    setT((cur) => cur && { ...cur, questions: cur.questions.map((q) => (q.id === qid ? { ...q, sample: s } : q)) });
    // Câu mẫu mới có thể thêm dữ kiện cần xác nhận: tải lại cột bên phải.
    void load();
  }, [load]);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!t) return <div className="loading">Đang tải chủ đề…</div>;

  const missing = t.questions.filter((q) => !q.sample).length;
  const src = t.questions.filter((q) => q.origin === "SOURCE");
  const extrasOf = (qid: number) => t.questions.filter((q) => q.origin === "EXTRA" && q.parentId === qid);
  const loose = t.questions.filter((q) => q.origin === "EXTRA" && q.parentId == null);
  const p2 = t.questions.find((q) => q.part === "P2");
  const p1 = src.filter((q) => q.part === "P1");
  const p3 = src.filter((q) => q.part === "P3");
  const extraCount = t.questions.length - src.length;

  async function generateAll() {
    setBusy(true);
    try {
      const r = await post<STopic & { generated: number; error?: string }>(`/speaking/topics/${id}/samples/ai`);
      setT(r);
      setToast(r.error ? `Đã viết ${r.generated} câu, dừng vì: ${r.error}` : `AI đã viết ${r.generated} câu mẫu. Đọc lại và bấm Duyệt.`);
    } catch (e) {
      setToast((e as Error).message);
    } finally {
      setBusy(false);
    }
  }

  async function confirmFact(fid: number, value?: string) {
    await put(`/speaking/profile/facts/${fid}`, { value, status: "CONFIRMED" });
    await load();
    setToast(value ? "Đã sửa dữ kiện. Các câu mẫu dùng dữ kiện này cần đọc lại." : "Đã xác nhận.");
  }

  let n = 0;
  const card = (q: SQuestion, label?: string) => (
    <QuestionCard key={q.id} q={q} label={label ?? String(++n)} showAll={showAll} aiReady={t.aiReady}
      onSample={(s) => replaceSample(q.id, s)} onToast={setToast}>
      {extrasOf(q.id).length > 0 && (
        <div className="extras" aria-label="Câu hỏi thêm">
          {extrasOf(q.id).map((x) => (
            <QuestionCard key={x.id} q={x} label="+" showAll={showAll} aiReady={t.aiReady} nested
              onSample={(s) => replaceSample(x.id, s)} onToast={setToast} />
          ))}
        </div>
      )}
    </QuestionCard>
  );

  return (
    <main className="page">
      <nav className="crumb" aria-label="Đường dẫn">
        <Link href="/speaking">Speaking</Link><Icon name="chevron" size="sm" />
        <span>{t.set.title}</span><Icon name="chevron" size="sm" />
        <Link href={t.kind === "P2" ? "/speaking?part=2" : "/speaking"}>{KIND_LABEL[t.kind]}</Link>
      </nav>

      <div className="t-head">
        <div>
          <h1><small>{t.no}.</small>{t.kind === "P2" ? `Đề ${t.no}` : t.title}</h1>
          <p>
            {src.length} câu trong đề{extraCount ? ` và ${extraCount} câu giám khảo có thể hỏi thêm` : ""}.
            {" "}{showAll ? "Đang hiện mọi câu mẫu." : "Mẫu đang ẩn, hãy tự trả lời trước."}
          </p>
        </div>
        <div className="t-actions">
          {missing > 0 && (
            <button className="btn btn-line" disabled={busy || !t.aiReady} onClick={generateAll}
              title={t.aiReady ? undefined : "Thêm GEMINI_API_KEY vào .env để dùng AI"}>
              <Icon name="sparkle" size="sm" />{busy ? "AI đang viết…" : `Viết mẫu bằng AI (${missing} câu)`}
            </button>
          )}
          <button className="btn btn-line" onClick={() => setShowAll((v) => !v)}>
            <Icon name="note" size="sm" />{showAll ? "Ẩn mẫu" : "Hiện tất cả mẫu"}
          </button>
          <Link className="btn btn-primary" href={`/speaking/${t.id}/luyen`}><Icon name="mic" size="sm" />Luyện hỏi đáp</Link>
        </div>
      </div>

      <div className="sp-layout">
        <section>
          {t.kind === "P2" && (
            <div className="cue-card">
              <span className="lbl">Part 2, đề {t.no}</span>
              <h2>{t.title}</h2>
              {t.cue.length > 0 ? (
                <>
                  <p className="say">You should say:</p>
                  <ul>{t.cue.map((c) => <li key={c}>{c}</li>)}</ul>
                </>
              ) : <p className="say muted">Tài liệu gốc thiếu phần &quot;You should say&quot;.</p>}
            </div>
          )}
          {t.intro && <p className="muted" style={{ margin: "0 4px 12px", fontFamily: "var(--font-read)" }}>{t.intro}</p>}

          {p2 && <><h2 className="part-h">Bài nói Part 2<small>1 phút chuẩn bị, 2 phút nói</small></h2>{card(p2, "P2")}</>}
          {p1.length > 0 && t.kind === "P1_FRAME" && p1.some((q) => q.branch) ? (
            <>
              {p1.filter((q) => !q.branch).map((q) => card(q))}
              <h2 className="part-h">Nếu bạn đi làm</h2>
              {p1.filter((q) => q.branch === "WORK").map((q) => card(q))}
              <h2 className="part-h">Nếu bạn đang đi học<small>bạn đã tốt nghiệp, trả lời ở thì quá khứ</small></h2>
              {p1.filter((q) => q.branch === "STUDY").map((q) => card(q))}
            </>
          ) : p1.map((q) => card(q))}
          {p3.length > 0 && <><h2 className="part-h">Part 3<small>{p3.length} câu thảo luận</small></h2>{p3.map((q) => card(q))}</>}
          {t.kind === "P2" && p3.length === 0 && <p className="muted" style={{ marginTop: 16 }}>Tài liệu gốc không có câu Part 3 cho đề này.</p>}
          {loose.length > 0 && (
            <>
              <h2 className="part-h">Câu mở rộng của chủ đề<small>không có trong đề, đến từ các câu hỏi tiếp</small></h2>
              {loose.map((q) => card(q, "+"))}
            </>
          )}
        </section>

        <aside className="sp-aside">
          {t.pendingFacts.length > 0 && <PendingFacts facts={t.pendingFacts} questions={t.questions} onConfirm={confirmFact} />}
          <section className="sheet">
            <h3>Nguyên tắc trả lời</h3>
            <p className="hint">Câu mẫu AI viết theo các nguyên tắc này và hồ sơ của bạn.</p>
            <RulesPreview part={t.kind === "P2" ? "P2" : "P1"} />
            <Link className="btn btn-ghost btn-sm" style={{ marginTop: 10 }} href="/speaking/ho-so">Sửa hồ sơ và nguyên tắc</Link>
          </section>
        </aside>
      </div>
      <Toast text={toast} onDone={() => setToast(null)} />
    </main>
  );
}

function RulesPreview({ part }: { part: "P1" | "P2" }) {
  const [rules, setRules] = useState<Record<string, string> | null>(null);
  useEffect(() => { api<{ rules: Record<string, string> }>("/speaking/profile").then((p) => setRules(p.rules)).catch(() => {}); }, []);
  if (!rules) return null;
  return (
    <div className="rules">
      {part === "P2" ? <><b>Part 2</b>{rules.P2}<b>Part 3</b>{rules.P3}</> : rules.P1}
    </div>
  );
}

function PendingFacts({ facts, questions, onConfirm }: {
  facts: STopic["pendingFacts"]; questions: SQuestion[]; onConfirm: (id: number, value?: string) => Promise<void>;
}) {
  const [editing, setEditing] = useState<number | null>(null);
  const [value, setValue] = useState("");
  const where = (sampleIds: number[]) => {
    const prompts = questions.filter((q) => q.sample && sampleIds.includes(q.sample.id)).map((q) => `"${q.prompt}"`);
    return prompts.length === 1 ? `dùng ở câu ${prompts[0]}` : `dùng ở ${prompts.length} câu`;
  };
  return (
    <section className="sheet">
      <h3>Chi tiết cần xác nhận</h3>
      <p className="hint">AI tự thêm vào câu mẫu (gạch chân đỏ). Sửa cho đúng thực tế trước khi học thuộc.</p>
      <div className="facts">
        {facts.map((f) => (
          <div className="fct" key={f.id}>
            <span>{f.label}, {where(f.sampleIds)}</span>
            {editing === f.id ? (
              <input className="input" value={value} onChange={(e) => setValue(e.target.value)} autoFocus aria-label={`Sửa ${f.label}`} />
            ) : <b>{f.value}</b>}
            <div className="row">
              {editing === f.id ? (
                <>
                  <button className="btn btn-primary btn-sm" onClick={async () => { await onConfirm(f.id, value); setEditing(null); }}>Lưu</button>
                  <button className="btn btn-ghost btn-sm" onClick={() => setEditing(null)}>Huỷ</button>
                </>
              ) : (
                <>
                  <button className="btn btn-line btn-sm" onClick={() => onConfirm(f.id)}>Đúng</button>
                  <button className="btn btn-ghost btn-sm" onClick={() => { setEditing(f.id); setValue(f.value); }}>Sửa</button>
                </>
              )}
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}

const ORIGIN: Record<Sample["origin"], string> = { IMPORTED: "Nhập từ buổi luyện 8–9/12", AI: "AI viết", OWNER: "Bạn viết" };

function QuestionCard({ q, label, showAll, aiReady, nested, onSample, onToast, children }: {
  q: SQuestion; label: string; showAll: boolean; aiReady: boolean; nested?: boolean;
  onSample: (s: Sample | null) => void; onToast: (t: string) => void; children?: React.ReactNode;
}) {
  const [reveal, setReveal] = useState<Reveal>(0);
  const [editing, setEditing] = useState(false);
  const [main, setMain] = useState("");
  const [why, setWhy] = useState("");
  const [busy, setBusy] = useState(false);
  const s = q.sample;
  const level: Reveal = showAll ? 2 : reveal;

  async function generate(replace: boolean) {
    setBusy(true);
    try {
      const r = await post<Sample>(`/speaking/questions/${q.id}/sample/ai?replace=${replace}`);
      onSample(r);
      setReveal(2);
    } catch (e) {
      onToast((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function save() {
    if (!s) return;
    setBusy(true);
    try {
      onSample(await put<Sample>(`/speaking/samples/${s.id}`, { main, why }));
      setEditing(false);
      onToast("Đã lưu câu mẫu. Lần nhập lại sau sẽ không ghi đè bản này.");
    } catch (e) {
      onToast((e as Error).message);
    } finally {
      setBusy(false);
    }
  }
  async function confirm() {
    if (!s) return;
    onSample(await post<Sample>(`/speaking/samples/${s.id}/confirm`));
  }

  const phrases = s?.phrases.map((p) => p.text) ?? [];
  const render = (text: string) => markSample(text, phrases, s?.facts ?? []).map((seg, i) =>
    seg.kind === "hl" ? <span key={i} className="hl" title={s?.phrases.find((p) => p.text.toLowerCase() === seg.text.toLowerCase())?.meaning_vi}>{seg.text}</span>
      : seg.kind === "fact" ? <span key={i} className="fact" title={seg.title}>{seg.text}</span>
        : <span key={i}>{seg.text}</span>);

  return (
    <article className={nested ? "sq" : "sheet sq"}>
      <div className="sq-top">
        {nested ? <span className="tag tag-plain">Mở rộng</span> : <span className="sq-no">{label}</span>}
        <h2>{q.prompt}</h2>
        <div className="sq-tools">
          <button className="btn btn-ghost btn-sm btn-icon" aria-label="Nghe câu hỏi" onClick={() => speak(q.prompt)}><Icon name="volume" size="sm" /></button>
          {s && !editing && (
            <button className="btn btn-ghost btn-sm btn-icon hide-m" aria-label="Sửa câu mẫu" title="Sửa câu mẫu"
              onClick={() => { setMain(s.main); setWhy(s.why ?? ""); setEditing(true); setReveal(2); }}><Icon name="edit" size="sm" /></button>
          )}
        </div>
      </div>

      {editing && s ? (
        <div className="sq-edit">
          <label className="field">Trả lời chính<textarea className="textarea" value={main} onChange={(e) => setMain(e.target.value)} /></label>
          {q.part === "P1" && <label className="field">Why? (để trống nếu không cần)<textarea className="textarea" value={why} onChange={(e) => setWhy(e.target.value)} /></label>}
          <div className="row">
            <button className="btn btn-primary btn-sm" disabled={busy} onClick={save}>Lưu câu mẫu</button>
            <button className="btn btn-ghost btn-sm" onClick={() => setEditing(false)}>Huỷ</button>
          </div>
        </div>
      ) : s ? (
        <>
          <div className="ans">
            {level >= 1 ? (
              <div className="layer"><span className="lbl">{q.part === "P1" ? "Trả lời chính" : "Bài mẫu"}</span>{render(s.main)}</div>
            ) : (
              <div className="reveal"><Icon name="mic" size="sm" /><span>Nói thử trước, rồi mở mẫu để so</span>
                <button className="btn btn-line btn-sm" onClick={() => setReveal(1)}>{q.part === "P1" ? "Xem trả lời chính" : "Xem bài mẫu"}</button></div>
            )}
            {s.why && level === 2 && <div className="layer why"><span className="lbl">Why?</span>{render(s.why.replace(/^Why\?\s*/, ""))}</div>}
            {s.why && level === 1 && (
              <div className="reveal"><span className="blur" aria-hidden="true" />
                <button className="btn btn-line btn-sm" onClick={() => setReveal(2)}>Mở phần Why?</button></div>
            )}
          </div>
          {level >= 1 && (
            <div className="sq-meta">
              <span className="tag tag-plain">{s.wordsMain}{s.wordsWhy ? ` + ${s.wordsWhy}` : ""} từ</span>
              <span className="tag tag-marker">{s.edited ? "Bạn đã sửa" : ORIGIN[s.origin]}</span>
              {s.status === "AI_SUGGESTED" && <><span className="tag tag-pen">AI đề xuất, chưa duyệt</span><button className="btn btn-line btn-sm" onClick={confirm}>Duyệt</button></>}
              {s.status === "NEEDS_REVIEW" && <><span className="tag tag-pen">Hồ sơ đã đổi, cần đọc lại</span><button className="btn btn-line btn-sm" onClick={confirm}>Đã đọc lại</button></>}
              {q.last && <span className="tag tag-ok">Lần nói gần nhất: band {band1(q.last.band)}</span>}
              {(s.origin === "AI" || s.status !== "CONFIRMED") && !s.edited && aiReady && (
                <button className="btn btn-ghost btn-sm" disabled={busy} onClick={() => generate(true)}>
                  <Icon name="refresh" size="sm" />{busy ? "Đang viết…" : "Viết lại"}</button>
              )}
            </div>
          )}
        </>
      ) : (
        <div className="ans">
          <div className="reveal">
            <Icon name="sparkle" size="sm" /><span>Chưa có câu mẫu.</span>
            <button className="btn btn-line btn-sm" disabled={busy || !aiReady} onClick={() => generate(false)}
              title={aiReady ? undefined : "Thêm GEMINI_API_KEY vào .env để dùng AI"}>{busy ? "AI đang viết…" : "Viết mẫu bằng AI"}</button>
          </div>
        </div>
      )}
      {children}
    </article>
  );
}
