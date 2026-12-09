"use client";

import Link from "next/link";
import { Suspense, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Icon } from "@/components/Icon";
import { Shell } from "@/components/Shell";
import { SkillTabs } from "@/components/SkillTabs";
import { api } from "@/lib/api";
import { dateTime } from "@/lib/format";
import { band1 } from "@/lib/speaking";
import { TYPE_LABEL, type WPrompt, type WPromptRow, type WTask } from "@/lib/writing";

type Data = { prompts: WPromptRow[]; aiReady: boolean };

export default function WritingPage() {
  return (
    <Shell active="roadmap">
      <Suspense fallback={<div className="loading">Đang tải…</div>}>
        <WritingPrompts />
      </Suspense>
    </Shell>
  );
}

function WritingPrompts() {
  const router = useRouter();
  const params = useSearchParams();
  const task: WTask = params.get("task") === "1" ? "T1" : "T2";
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const [q, setQ] = useState("");

  useEffect(() => {
    api<Data>("/writing/prompts").then(setData).catch((e) => setError(e.message));
  }, []);

  const rows = useMemo(() => (data?.prompts ?? []).filter((p) => p.task === task
    && (!q || p.prompt.toLowerCase().includes(q.toLowerCase()) || (p.topic ?? "").toLowerCase().includes(q.toLowerCase()))), [data, task, q]);
  const groups = useMemo(() => {
    const m = new Map<string, WPromptRow[]>();
    for (const p of rows) {
      const k = p.mine ? "Đề bạn thêm" : p.topic ?? "Khác";
      m.set(k, [...(m.get(k) ?? []), p]);
    }
    return [...m.entries()];
  }, [rows]);

  if (error) return <main className="page"><SkillTabs active="writing" /><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải đề…</div>;
  const all = data.prompts;
  const done = all.filter((p) => p.submissions > 0);
  const best = done.map((p) => Number(p.best)).filter((b) => b > 0);

  return (
    <main className="page">
      <SkillTabs active="writing" />
      <div className="sp-head">
        <div>
          <h1>Writing</h1>
          <p>Chọn một đề, viết bài có đồng hồ và lưu nháp tự động, nộp để AI chấm theo band descriptors.</p>
        </div>
        <span className="spacer" />
        <button className="btn btn-primary" onClick={() => setAdding((v) => !v)}><Icon name="plus" size="sm" />Thêm đề</button>
      </div>

      {adding && <NewPrompt task={task} onCreated={(p) => router.push(`/writing/${p.id}`)} onCancel={() => setAdding(false)} />}

      <div className="sp-layout">
        <section>
          <div className="sp-filters">
            <div className="tabs" role="tablist" aria-label="Task">
              <Link role="tab" href="/writing" aria-selected={task === "T2"} replace>Task 2</Link>
              <Link role="tab" href="/writing?task=1" aria-selected={task === "T1"} replace>Task 1</Link>
            </div>
            <label className="sp-search"><Icon name="search" size="sm" />
              <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Tìm trong đề" aria-label="Tìm đề" />
            </label>
          </div>

          {groups.map(([title, list]) => (
            <div key={title} className="sp-group">
              <div className="sp-group-h"><h2>{title}</h2><span>{list.length} đề</span></div>
              <div className="sheet w-list" style={{ padding: 6 }}>
                {list.map((p) => (
                  <Link key={p.id} href={`/writing/${p.id}`} className="wp">
                    <span className="tag tag-plain" style={{ justifySelf: "start" }}>{p.task === "T1" ? "Task 1" : "Task 2"}</span>
                    <span>
                      <p>{p.prompt}</p>
                      <small>
                        {[p.type ? TYPE_LABEL[p.type] ?? p.type : null, p.hasOutline ? "có dàn ý tham khảo" : null, p.imageId ? "có hình" : null,
                          p.draft ? "đang có bản nháp" : null].filter(Boolean).join(", ")}
                      </small>
                    </span>
                    <span className="hide-m" style={{ textAlign: "right" }}>
                      {p.submissions > 0 ? <><span className="tag tag-ok">band {band1(p.best)}</span><small>{p.submissions} bài, {p.lastAt ? dateTime(p.lastAt) : ""}</small></>
                        : <small>Chưa viết</small>}
                    </span>
                    <Icon name="chevron" size="sm" />
                  </Link>
                ))}
              </div>
            </div>
          ))}
          {rows.length === 0 && (
            <section className="sheet empty" style={{ marginTop: 18 }}>
              <h2>{task === "T1" ? "Chưa có đề Task 1" : "Không có đề nào khớp"}</h2>
              <p>{task === "T1" ? "Bấm Thêm đề, dán đề bài và tải ảnh biểu đồ lên." : "Thử từ khoá khác, hoặc bấm Thêm đề để dán đề của bạn."}</p>
            </section>
          )}
        </section>

        <aside className="sp-aside">
          <section className="sheet">
            <h3>Bài đã viết</h3>
            <div className="sp-stat"><b>{done.reduce((s, p) => s + p.submissions, 0)}</b><span>bài trên {done.length} đề</span></div>
            {best.length > 0 && <p className="hint">Band cao nhất: <b>{band1(Math.max(...best))}</b></p>}
            <p className="hint">{data.aiReady ? "AI chấm 4 tiêu chí theo band descriptors chính thức." : "Chưa có khoá Gemini trong .env nên chưa chấm được; bài vẫn được lưu."}</p>
          </section>
          <section className="sheet">
            <h3>Nguồn đề</h3>
            <p className="hint">Đề Task 2 lấy từ ngân hàng ý tưởng (Writing/Task 2/Topic). Đề Task 1 bạn tự thêm kèm ảnh biểu đồ.</p>
          </section>
        </aside>
      </div>
    </main>
  );
}

function NewPrompt({ task, onCreated, onCancel }: { task: WTask; onCreated: (p: WPrompt) => void; onCancel: () => void }) {
  const [t, setT] = useState<WTask>(task);
  const [text, setText] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<string | null>(null);
  const preview = useMemo(() => (file ? URL.createObjectURL(file) : null), [file]);
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview); }, [preview]);

  async function save() {
    setBusy(true);
    setErr(null);
    const fd = new FormData();
    fd.set("task", t);
    fd.set("prompt", text.trim());
    if (t === "T1" && file) fd.set("image", file);
    try {
      const res = await fetch("/api/writing/prompts", { method: "POST", body: fd, credentials: "same-origin" });
      const body = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(body?.message ?? `Lỗi ${res.status}`);
      onCreated(body as WPrompt);
    } catch (e) {
      setErr((e as Error).message);
      setBusy(false);
    }
  }

  return (
    <section className="sheet w-form" style={{ marginBottom: 18 }}>
      <div className="tabs" role="tablist" aria-label="Loại đề" style={{ justifySelf: "start" }}>
        <button role="tab" aria-selected={t === "T2"} onClick={() => setT("T2")}>Task 2</button>
        <button role="tab" aria-selected={t === "T1"} onClick={() => setT("T1")}>Task 1</button>
      </div>
      <label>Đề bài
        <textarea className="textarea" value={text} onChange={(e) => setText(e.target.value)} autoFocus
          placeholder={t === "T1" ? "The chart below shows… Summarise the information by selecting and reporting the main features, and make comparisons where relevant."
            : "Some people believe that… To what extent do you agree or disagree?"} />
      </label>
      {t === "T1" && (
        <label>Ảnh biểu đồ, bảng hoặc quy trình (PNG, JPG, tối đa 20 MB)
          <input type="file" accept="image/png,image/jpeg,image/webp,image/gif" onChange={(e) => setFile(e.target.files?.[0] ?? null)} />
          {preview && <img src={preview} alt="Ảnh đề đã chọn" style={{ maxWidth: 420, borderRadius: 12, border: "1px solid var(--line)" }} />}
        </label>
      )}
      {err && <p className="err-box">{err}</p>}
      <div className="row">
        <button className="btn btn-primary" disabled={busy || text.trim().length < 20 || (t === "T1" && !file)} onClick={save}>
          {busy ? "Đang lưu…" : "Lưu đề và bắt đầu viết"}
        </button>
        <button className="btn btn-ghost" onClick={onCancel}>Huỷ</button>
      </div>
    </section>
  );
}
