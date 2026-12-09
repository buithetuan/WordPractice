"use client";

import Link from "next/link";
import { useParams } from "next/navigation";
import { useEffect, useState } from "react";
import { Icon } from "@/components/Icon";
import { Shell } from "@/components/Shell";
import { api, post } from "@/lib/api";
import { dateTime, minutes } from "@/lib/format";
import { band1 } from "@/lib/speaking";
import { imageUrl, markErrors, type WSubmission } from "@/lib/writing";

export default function ResultPage() {
  const { subId } = useParams<{ subId: string }>();
  return (
    <Shell active="roadmap">
      <Result subId={subId} />
    </Shell>
  );
}

function Result({ subId }: { subId: string }) {
  const [s, setS] = useState<WSubmission | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [active, setActive] = useState<number | null>(null);
  const [showRewrite, setShowRewrite] = useState(false);

  useEffect(() => {
    api<WSubmission>(`/writing/submissions/${subId}`).then(setS).catch((e) => setError(e.message));
  }, [subId]);

  async function regrade() {
    setBusy(true);
    try {
      setS(await post<WSubmission>(`/writing/submissions/${subId}/grade`));
    } catch (e) {
      setError((e as Error).message);
    } finally {
      setBusy(false);
    }
  }

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!s) return <div className="loading">Đang tải bài…</div>;
  const f = s.feedback ?? {};
  const errors = f.errors ?? [];
  const parts = markErrors(s.body, errors);
  const t1 = s.task === "T1";
  const crit: [string, number | null, string | undefined][] = [
    [t1 ? "Task Achievement" : "Task Response", s.bandTa, f.task?.comment_vi],
    ["Coherence & Cohesion", s.bandCc, f.coherence?.comment_vi],
    ["Lexical Resource", s.bandLr, f.lexical?.comment_vi],
    ["Grammatical Range & Accuracy", s.bandGra, f.grammar?.comment_vi],
  ];

  return (
    <main className="page">
      <nav className="crumb" aria-label="Đường dẫn">
        <Link href="/writing">Writing</Link><Icon name="chevron" size="sm" />
        <Link href={`/writing/${s.promptId}`}>Đề</Link><Icon name="chevron" size="sm" /><span>Bài nộp {dateTime(s.at)}</span>
      </nav>
      <div className="t-head">
        <div>
          <h1>Kết quả {t1 ? "Task 1" : "Task 2"}</h1>
          <p>{s.words} từ{s.timeSpentSec ? `, viết trong ${minutes(s.timeSpentSec)}` : ""}.
            {s.previousBand != null && s.band != null && <> Lần trước band {band1(s.previousBand)}, lần này {band1(s.band)}.</>}</p>
        </div>
        <span className="spacer" style={{ flex: 1 }} />
        <Link className="btn btn-primary" href={`/writing/${s.promptId}`}><Icon name="edit" size="sm" />Viết lại đề này</Link>
      </div>

      <div className="w-layout" style={{ padding: 0, marginTop: 16 }}>
        <section className="sheet sheet-pad">
          <details style={{ marginBottom: 14 }}>
            <summary className="small muted" style={{ cursor: "pointer" }}>Đề bài</summary>
            <p className="read" style={{ whiteSpace: "pre-line", marginTop: 8 }}>{s.prompt}</p>
            {s.imageId && <img src={imageUrl(s.imageId)} alt="Biểu đồ của đề" style={{ width: "100%", borderRadius: 12, marginTop: 10 }} />}
          </details>
          <h3 style={{ marginTop: 0 }}>Bài của bạn{errors.length > 0 ? ", chỗ gạch sóng là lỗi" : ""}</h3>
          <div className="marked">
            {parts.map((x, k) => x.i == null ? <span key={k}>{x.text}</span> : (
              <mark key={k} title={`${errors[x.i].fix}: ${errors[x.i].explain_vi}`} onClick={() => setActive(x.i)}
                style={active === x.i ? { background: "#FBE3DC" } : undefined}>{x.text}<sup>{x.i + 1}</sup></mark>
            ))}
          </div>
          {f.rewrite && (
            <div style={{ marginTop: 20 }}>
              {showRewrite ? (
                <>
                  <h3>Bản viết lại mức band 8 (giữ ý của bạn)</h3>
                  <p className="marked">{f.rewrite}</p>
                  <button className="btn btn-ghost btn-sm" onClick={() => setShowRewrite(false)}>Ẩn bản viết lại</button>
                </>
              ) : <button className="btn btn-line" onClick={() => setShowRewrite(true)}><Icon name="sparkle" size="sm" />Xem bản viết lại band 8</button>}
            </div>
          )}
        </section>

        <section className="sheet grade">
          {s.status === "GRADED" ? (
            <>
              <div className="bands">
                <div className="band main"><b>{band1(s.band)}</b><span>Ước lượng</span></div>
                <div className="band"><b>{band1(s.bandTa)}</b><span>{t1 ? "TA" : "TR"}</span></div>
                <div className="band"><b>{band1(s.bandCc)}</b><span>CC</span></div>
                <div className="band"><b>{band1(s.bandLr)}</b><span>LR</span></div>
                <div className="band"><b>{band1(s.bandGra)}</b><span>GRA</span></div>
              </div>
              {f.summary_vi && <p className="read">{f.summary_vi}</p>}
              {crit.map(([name, b, c]) => c && (
                <div key={name} style={{ marginTop: 12 }}>
                  <h3 style={{ margin: 0 }}>{name} <span className="muted">{band1(b)}</span></h3>
                  <p className="small" style={{ marginTop: 4 }}>{c}</p>
                </div>
              ))}
              {errors.length > 0 && (
                <><h3>Lỗi cần sửa</h3><div className="fixes">{errors.map((e, i) => (
                  <div className="fix" key={i} onMouseEnter={() => setActive(i)} style={active === i ? { outline: "2px solid var(--pen)" } : undefined}>
                    <sup>{i + 1}</sup> <span className="from">{e.original}</span> → <span className="to">{e.fix.trim() || "(bỏ đi)"}</span>
                    <span className="why">{e.criterion ? `${e.criterion}: ` : ""}{e.explain_vi}</span>
                  </div>
                ))}</div></>
              )}
              {f.upgrades && f.upgrades.length > 0 && (
                <><h3>Từ vựng nâng cấp</h3><div className="fixes">{f.upgrades.map((e, i) => (
                  <div className="fix" key={i}><span className="from" style={{ textDecoration: "none", color: "var(--muted)" }}>{e.original}</span> → <span className="to">{e.better}</span><span className="why">{e.explain_vi}</span></div>
                ))}</div></>
              )}
              <p className="ai-note">Điểm do AI ước lượng theo band descriptors, chỉ để tham khảo.</p>
            </>
          ) : (
            <>
              <h3 style={{ marginTop: 0 }}>Bài đã lưu, chưa chấm được</h3>
              <p className="read">{f.error ?? "AI chưa trả kết quả."}</p>
              <button className="btn btn-primary" style={{ marginTop: 12 }} disabled={busy} onClick={regrade}>{busy ? "Đang chấm…" : "Chấm lại"}</button>
            </>
          )}
        </section>
      </div>
    </main>
  );
}
