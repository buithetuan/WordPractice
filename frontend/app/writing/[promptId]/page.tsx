"use client";

import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { useCallback, useEffect, useRef, useState } from "react";
import { Icon } from "@/components/Icon";
import { AuthGate } from "@/components/Shell";
import { api, post, put } from "@/lib/api";
import { dateTime } from "@/lib/format";
import { band1, clock } from "@/lib/speaking";
import { TYPE_LABEL, countWords, imageUrl, type WPrompt, type WSubmission } from "@/lib/writing";

export default function WritePage() {
  const { promptId } = useParams<{ promptId: string }>();
  return <AuthGate>{() => <Editor promptId={promptId} />}</AuthGate>;
}

type SaveState = "idle" | "dirty" | "saving" | "saved" | "error";

function Editor({ promptId }: { promptId: string }) {
  const router = useRouter();
  const [p, setP] = useState<WPrompt | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [body, setBody] = useState("");
  const [secs, setSecs] = useState(0);
  const [running, setRunning] = useState(false);
  const [save, setSave] = useState<SaveState>("idle");
  const [showOutline, setShowOutline] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [submitErr, setSubmitErr] = useState<string | null>(null);
  const secsRef = useRef(0);
  const bodyRef = useRef("");
  secsRef.current = secs;
  bodyRef.current = body;

  useEffect(() => {
    api<WPrompt>(`/writing/prompts/${promptId}`).then((r) => {
      setP(r);
      if (r.draft) {
        setBody(r.draft.body);
        setSecs(r.draft.timeSpentSec ?? 0);
        setSave("saved");
      }
    }).catch((e) => setError(e.message));
  }, [promptId]);

  // Đồng hồ chỉ chạy khi đang viết và tab đang mở.
  useEffect(() => {
    if (!running) return;
    const t = setInterval(() => { if (document.visibilityState === "visible") setSecs((s) => s + 1); }, 1000);
    return () => clearInterval(t);
  }, [running]);

  const saveDraft = useCallback(async () => {
    setSave("saving");
    try {
      await put(`/writing/prompts/${promptId}/draft`, { body: bodyRef.current, timeSpentSec: secsRef.current });
      setSave((s) => (s === "saving" ? "saved" : s));
    } catch {
      setSave("error");
    }
  }, [promptId]);

  // Lưu nháp 2 giây sau lần gõ cuối.
  useEffect(() => {
    if (save !== "dirty") return;
    const t = setTimeout(saveDraft, 2000);
    return () => clearTimeout(t);
  }, [body, save, saveDraft]);

  function change(v: string) {
    setBody(v);
    setSave("dirty");
    if (!running) setRunning(true);
  }

  async function submit() {
    if (!p) return;
    const words = countWords(body);
    const min = p.minWords ?? (p.task === "T1" ? 150 : 250);
    if (words < min && !window.confirm(`Bài mới có ${words} từ, dưới mức tối thiểu ${min} từ nên sẽ bị trừ điểm Task. Vẫn nộp?`)) return;
    setRunning(false);
    setSubmitting(true);
    setSubmitErr(null);
    try {
      const s = await post<WSubmission>(`/writing/prompts/${promptId}/submit`, { body, timeSpentSec: secs });
      router.push(`/writing/bai/${s.id}`);
    } catch (e) {
      setSubmitErr((e as Error).message);
      setSubmitting(false);
    }
  }

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!p) return <div className="loading">Đang mở đề…</div>;
  const words = countWords(body);
  const min = p.minWords ?? (p.task === "T1" ? 150 : 250);
  const limit = (p.timeMinutes ?? (p.task === "T1" ? 20 : 40)) * 60;
  const saveText = { idle: "Chưa có nháp", dirty: "Đang gõ…", saving: "Đang lưu nháp…", saved: "Đã lưu nháp", error: "Lưu nháp lỗi, sẽ thử lại khi bạn gõ tiếp" }[save];

  return (
    <div className="focus-page">
      <header className="focusbar">
        <Link className="btn btn-ghost btn-sm" href="/writing" onClick={() => { if (save === "dirty") void saveDraft(); }}>
          <Icon name="x" size="sm" /><span className="hide-m">Thoát</span>
        </Link>
        <div className="title"><b>{p.task === "T1" ? "Task 1" : "Task 2"}{p.topic ? `, ${p.topic}` : ""}</b><span>{saveText}</span></div>
        <span className="tag tag-plain" style={secs > limit ? { color: "var(--pen)" } : undefined}>
          <Icon name="clock" size="sm" />{clock(secs)} / {clock(limit)}
        </span>
        <button className="btn btn-ghost btn-sm" onClick={() => setRunning((r) => !r)}>{running ? "Tạm dừng" : "Chạy giờ"}</button>
      </header>

      <div className="w-layout">
        <section className="sheet w-prompt">
          <span className="tag tag-plain">{p.task === "T1" ? "Academic Task 1" : `Task 2${p.type ? `, ${TYPE_LABEL[p.type] ?? p.type}` : ""}`}</span>
          <p className="read">{p.prompt}</p>
          {p.imageId && <img src={imageUrl(p.imageId)} alt="Biểu đồ của đề" />}
          <p className="muted small" style={{ marginTop: 12 }}>Viết ít nhất {min} từ, nên xong trong {limit / 60} phút.</p>

          {p.outline && (
            <div style={{ marginTop: 16 }}>
              {showOutline ? (
                <>
                  <h3 style={{ fontSize: ".9375rem" }}>Dàn ý tham khảo trong ngân hàng ý tưởng</h3>
                  <p className="read" style={{ fontSize: ".9375rem", color: "var(--muted)" }}>{p.outline}</p>
                  <button className="btn btn-ghost btn-sm" onClick={() => setShowOutline(false)}>Ẩn dàn ý</button>
                </>
              ) : (
                <button className="btn btn-line btn-sm" onClick={() => setShowOutline(true)}><Icon name="note" size="sm" />Xem dàn ý tham khảo</button>
              )}
            </div>
          )}

          {p.history.length > 0 && (
            <div style={{ marginTop: 20 }}>
              <h3 style={{ fontSize: ".9375rem" }}>Bài đã nộp cho đề này</h3>
              {p.history.map((h) => (
                <Link key={h.id} href={`/writing/bai/${h.id}`} className="row" style={{ justifyContent: "space-between", padding: "8px 0", borderTop: "1px dashed var(--line)" }}>
                  <span className="small">{dateTime(h.at)}, {h.words} từ</span>
                  {h.status === "GRADED" ? <span className="tag tag-ok">band {band1(h.band)}</span> : <span className="tag tag-pen">Chưa chấm</span>}
                </Link>
              ))}
            </div>
          )}
        </section>

        <section className="sheet w-editor">
          <textarea value={body} onChange={(e) => change(e.target.value)} spellCheck={false} aria-label="Bài viết"
            placeholder={p.task === "T1" ? "The chart illustrates…" : "It is often argued that…"} />
          <div className="w-foot">
            <span className={`w-count${words < min ? " low" : ""}`}>{words} / {min} từ</span>
            {submitErr && <span className="small" style={{ color: "var(--pen)" }}>{submitErr}</span>}
            <span className="spacer" style={{ flex: 1 }} />
            <button className="btn btn-line btn-sm" disabled={save === "saving" || !body.trim()} onClick={saveDraft}>Lưu nháp</button>
            <button className="btn btn-primary" disabled={submitting || words < 20} onClick={submit}>
              {submitting ? "AI đang chấm, khoảng 30 giây…" : p.aiReady ? "Nộp và chấm" : "Nộp bài"}
            </button>
          </div>
        </section>
      </div>
    </div>
  );
}
