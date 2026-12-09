"use client";

import { useCallback, useEffect, useState } from "react";
import { Icon } from "@/components/Icon";
import { Shell, Toast, useShell } from "@/components/Shell";
import { api, post, put } from "@/lib/api";
import { dateTime, num } from "@/lib/format";
import type { TrackSummary } from "@/lib/types";

type Issue = { id: number; severity: "ERROR" | "WARNING" | "CONFLICT"; entity: string | null; sourceRef: string | null; message: string; path: string | null };
type Run = { id: number; status: string; startedAt: string; finishedAt: string | null; filesScanned: number; added: number; updated: number; hidden: number; conflicts: number; errors: number; issues: Issue[] };
type Latest = { run: Run | null; counts: { tracks: number; lessons: number; entries: number; files: number; questions: Record<string, number> } };
type VocabRow = { id: number; headword: string; ipa: string | null; posRaw: string | null; entryType: string; meaning: string; example: string | null; note: string | null; edited: boolean; trackTitle: string | null; lessonTitle: string | null };
type Settings = { cardRatingLevels: number; newCardsPerDay: number; countUnconfirmed: boolean };

const TABS = ["Duyệt đáp án", "Từ vựng", "Cài đặt"] as const;
type Tab = (typeof TABS)[number];

export default function ContentPage() {
  return (
    <Shell active="content">
      <Content />
    </Shell>
  );
}

function Content() {
  const { refreshNav } = useShell();
  const [latest, setLatest] = useState<Latest | null>(null);
  const [tab, setTab] = useState<Tab>("Duyệt đáp án");
  const [running, setRunning] = useState(false);
  const [showIssues, setShowIssues] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    api<Latest>("/admin/import/latest").then(setLatest).catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  async function runImport(force: boolean) {
    setRunning(true);
    setError(null);
    try {
      const run = await post<Run>(`/admin/import${force ? "?force=true" : ""}`);
      setToast(`Đã nhập xong: thêm ${num(run.added)}, cập nhật ${num(run.updated)}, ẩn ${num(run.hidden)}`);
      if (run.issues.length) setShowIssues(true);
      load();
      refreshNav();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Nhập kho lỗi");
    } finally {
      setRunning(false);
    }
  }

  const run = latest?.run;
  const warn = run?.issues.filter((i) => i.severity === "WARNING").length ?? 0;
  return (
    <main className="page">
      <div className="page-head">
        <div>
          <h1>Quản lý nội dung</h1>
          <p>Nội dung nhập từ kho Ielts2026. Câu chưa xác nhận vẫn làm được nhưng không tính điểm.</p>
        </div>
      </div>

      {error && <p className="err-box" style={{ marginBottom: 16 }}>{error}</p>}

      <section className="sheet import-bar" aria-label="Lần nhập gần nhất">
        <Icon name="refresh" size="sm" />
        {run ? (
          <>
            <b>Lần nhập gần nhất {dateTime(run.startedAt)}{run.status === "FAILED" ? " (thất bại)" : ""}</b>
            <div className="facts">
              <span>{run.filesScanned} file</span>
              <span>thêm {num(run.added)}</span>
              <span>cập nhật {num(run.updated)}</span>
              <span>ẩn {num(run.hidden)}</span>
              {run.conflicts > 0 && <span className="warn">{run.conflicts} xung đột</span>}
              {warn > 0 && <span className="warn">{warn} cảnh báo</span>}
              {run.errors > 0 && <span className="err">{run.errors} lỗi</span>}
            </div>
          </>
        ) : (
          <b>Chưa nhập lần nào. Bấm nhập để đọc các file bảng từ trong materials/Ielts2026.</b>
        )}
        <span className="spacer" />
        {run && run.issues.length > 0 && (
          <button className="btn btn-ghost btn-sm" onClick={() => setShowIssues((v) => !v)}>
            {showIssues ? "Ẩn danh sách" : `Xem ${run.issues.length} mục cần xem`}
          </button>
        )}
        <button className="btn btn-line btn-sm" onClick={() => runImport(false)} disabled={running}>
          {running ? "Đang nhập…" : "Nhập lại kho học liệu"}
        </button>
        {run && (
          <button className="btn btn-ghost btn-sm" onClick={() => runImport(true)} disabled={running}
            title="Đọc lại cả file không đổi, dùng khi importer vừa được cập nhật">
            Đọc lại toàn bộ
          </button>
        )}
      </section>

      {showIssues && run && run.issues.length > 0 && (
        <ul className="sheet issues" aria-label="Lỗi và cảnh báo">
          {run.issues.map((i) => (
            <li key={i.id}>
              <span className={`tag ${i.severity === "ERROR" ? "tag-pen" : i.severity === "CONFLICT" ? "tag-marker" : "tag-plain"}`}>
                {i.severity === "ERROR" ? "Lỗi" : i.severity === "CONFLICT" ? "Xung đột" : "Cảnh báo"}
              </span>
              <span>{i.message}{i.sourceRef ? ` (${i.sourceRef})` : ""}</span>
              {i.path && <span className="path">{i.path}</span>}
            </li>
          ))}
        </ul>
      )}

      <div className="tabs" role="tablist">
        {TABS.map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} onClick={() => setTab(t)}>{t}</button>
        ))}
      </div>

      {tab === "Duyệt đáp án" && latest && <AnswerReview counts={latest.counts} />}
      {tab === "Từ vựng" && <VocabTable onSaved={(m) => setToast(m)} />}
      {tab === "Cài đặt" && <SettingsForm onSaved={(m) => { setToast(m); refreshNav(); }} />}
      <Toast text={toast} onDone={() => setToast(null)} />
    </main>
  );
}

function AnswerReview({ counts }: { counts: Latest["counts"] }) {
  const q = counts.questions;
  const pending = (q.MISSING ?? 0) + (q.STUDENT ?? 0) + (q.AI_SUGGESTED ?? 0);
  return (
    <>
      <div className="filters" role="group" aria-label="Trạng thái đáp án">
        <button aria-pressed="true">Cần duyệt <b>{num(pending)}</b></button>
        <button><span className="dot" style={{ color: "var(--line-strong)" }} />Chưa có đáp án <b>{num(q.MISSING ?? 0)}</b></button>
        <button><span className="dot" style={{ color: "var(--pen)" }} />Bài làm trong vở <b>{num(q.STUDENT ?? 0)}</b></button>
        <button><span className="dot" style={{ color: "#C99A00" }} />AI đề xuất <b>{num(q.AI_SUGGESTED ?? 0)}</b></button>
        <button><span className="dot" style={{ color: "var(--ok)" }} />Suy ra từ bảng từ <b>{num(q.DERIVED ?? 0)}</b></button>
        <button><span className="dot" style={{ color: "var(--ok)" }} />Đã xác nhận <b>{num(q.CONFIRMED ?? 0)}</b></button>
      </div>
      <section className="sheet empty">
        <h2>{pending ? `${pending} câu cần duyệt` : "Chưa có câu nào cần duyệt"}</h2>
        <p>
          Kho hiện có {num(counts.tracks)} chủ đề, {num(counts.lessons)} bài, {num(counts.entries)} mục từ vựng
          và {num(q.DERIVED ?? 0)} câu luyện sinh từ bảng từ (đáp án suy ra, luôn tính điểm).
          Câu Reading, Listening, Ngữ pháp cần duyệt sẽ xuất hiện ở đây khi nhập các mảng đó ở đợt sau.
        </p>
      </section>
    </>
  );
}

function VocabTable({ onSaved }: { onSaved: (m: string) => void }) {
  const [tracks, setTracks] = useState<TrackSummary[]>([]);
  const [q, setQ] = useState("");
  const [trackId, setTrackId] = useState("");
  const [collection, setCollection] = useState("");
  const [edited, setEdited] = useState(false);
  const [page, setPage] = useState(0);
  const [data, setData] = useState<{ total: number; size: number; rows: VocabRow[] } | null>(null);
  const [editing, setEditing] = useState<number | null>(null);

  useEffect(() => { api<TrackSummary[]>("/roadmap/vocab?collection=ALL").then(setTracks).catch(() => {}); }, []);
  const load = useCallback(() => {
    const p = new URLSearchParams({ page: String(page) });
    if (q.trim()) p.set("q", q.trim());
    if (trackId) p.set("trackId", trackId);
    if (collection) p.set("collection", collection);
    if (edited) p.set("editedOnly", "true");
    api<{ total: number; size: number; rows: VocabRow[] }>(`/admin/vocab?${p}`).then(setData).catch(() => {});
  }, [q, trackId, collection, edited, page]);
  useEffect(() => {
    const t = setTimeout(load, 250);
    return () => clearTimeout(t);
  }, [load]);

  const pages = data ? Math.max(1, Math.ceil(data.total / data.size)) : 1;
  return (
    <>
      <div className="vocab-tools">
        <input className="input" placeholder="Tìm từ hoặc nghĩa" value={q} onChange={(e) => { setQ(e.target.value); setPage(0); }} aria-label="Tìm từ" />
        <select className="select" value={collection} aria-label="Bộ"
          onChange={(e) => { setCollection(e.target.value); setTrackId(""); setPage(0); }}>
          <option value="">Mọi bộ</option>
          <option value="MINE">Của tôi</option>
          <option value="FORUM">Bộ Forum</option>
        </select>
        <select className="select" value={trackId} onChange={(e) => { setTrackId(e.target.value); setPage(0); }} aria-label="Chủ đề">
          <option value="">Mọi chủ đề</option>
          {tracks.filter((t) => !collection || t.collection === collection).map((t) => <option key={t.id} value={t.id}>{t.title}</option>)}
        </select>
        <label className="row small" style={{ gap: 8 }}>
          <input type="checkbox" checked={edited} onChange={(e) => { setEdited(e.target.checked); setPage(0); }} />
          Chỉ mục đã sửa tay
        </label>
        <span className="spacer" />
        {data && <span className="small muted">{num(data.total)} mục</span>}
      </div>
      <section className="sheet">
        {!data ? <div className="loading">Đang tải…</div> : data.rows.length === 0 ? (
          <div className="empty"><h2>Không có mục nào</h2><p>Đổi từ khoá hoặc bộ lọc, hoặc nhập kho học liệu trước.</p></div>
        ) : (
          <table className="dtable vtable">
            <thead><tr><th>Từ</th><th>Nghĩa</th><th>Ví dụ</th><th>Bài</th><th /></tr></thead>
            <tbody>
              {data.rows.map((r) => editing === r.id ? (
                <tr key={r.id}><td colSpan={5} style={{ padding: 0 }}>
                  <EditRow row={r} onCancel={() => setEditing(null)} onSaved={() => { setEditing(null); onSaved(`Đã lưu "${r.headword}". Nhập lại kho sẽ không ghi đè mục này.`); load(); }} />
                </td></tr>
              ) : (
                <tr key={r.id}>
                  <td className="hw"><b>{r.headword}</b><span>{[r.ipa, r.posRaw].filter(Boolean).join(" ")}</span>{r.edited && <span className="tag tag-marker" style={{ marginTop: 4 }}>Đã sửa tay</span>}</td>
                  <td>{r.meaning}{r.note && <div className="small muted">{r.note}</div>}</td>
                  <td className="ex" style={{ whiteSpace: "pre-line" }}>{r.example}</td>
                  <td className="small muted">{r.trackTitle}<br />{r.lessonTitle}</td>
                  <td><button className="btn btn-ghost btn-sm" onClick={() => setEditing(r.id)}><Icon name="edit" size="sm" />Sửa</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {data && pages > 1 && (
          <div className="pager">
            <button className="btn btn-line btn-sm" disabled={page === 0} onClick={() => setPage(page - 1)}>Trang trước</button>
            <span className="small muted">Trang {page + 1}/{pages}</span>
            <button className="btn btn-line btn-sm" disabled={page + 1 >= pages} onClick={() => setPage(page + 1)}>Trang sau</button>
          </div>
        )}
      </section>
    </>
  );
}

function EditRow({ row, onCancel, onSaved }: { row: VocabRow; onCancel: () => void; onSaved: () => void }) {
  const [f, setF] = useState({ headword: row.headword, ipa: row.ipa ?? "", posRaw: row.posRaw ?? "", meaning: row.meaning, example: row.example ?? "", note: row.note ?? "" });
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLTextAreaElement>) => setF({ ...f, [k]: e.target.value });
  async function save() {
    setBusy(true);
    try {
      await put(`/admin/vocab/${row.id}`, f);
      onSaved();
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không lưu được");
      setBusy(false);
    }
  }
  return (
    <div className="edit-grid">
      <div className="field"><label>Từ</label><input className="input" value={f.headword} onChange={set("headword")} /></div>
      <div className="field"><label>Phiên âm</label><input className="input" value={f.ipa} onChange={set("ipa")} /></div>
      <div className="field"><label>Từ loại</label><input className="input" value={f.posRaw} onChange={set("posRaw")} /></div>
      <div className="field"><label>Ghi chú</label><input className="input" value={f.note} onChange={set("note")} placeholder="= contaminant" /></div>
      <div className="field wide"><label>Nghĩa tiếng Việt</label><input className="input" value={f.meaning} onChange={set("meaning")} /></div>
      <div className="field wide"><label>Câu ví dụ</label><textarea className="textarea" style={{ minHeight: 80 }} value={f.example} onChange={set("example")} /></div>
      {error && <p className="err-box wide">{error}</p>}
      <div className="row">
        <button className="btn btn-ghost" onClick={onCancel}>Huỷ</button>
        <button className="btn btn-primary" onClick={save} disabled={busy}>{busy ? "Đang lưu…" : "Lưu"}</button>
      </div>
    </div>
  );
}

function SettingsForm({ onSaved }: { onSaved: (m: string) => void }) {
  const [s, setS] = useState<Settings | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { api<Settings>("/admin/settings").then(setS).catch((e) => setError(e.message)); }, []);
  if (error) return <p className="err-box" style={{ marginTop: 16 }}>{error}</p>;
  if (!s) return <div className="loading">Đang tải…</div>;
  async function save() {
    try {
      setS(await put<Settings>("/admin/settings", s));
      onSaved("Đã lưu cài đặt");
    } catch (e) {
      setError(e instanceof Error ? e.message : "Không lưu được");
    }
  }
  return (
    <section className="sheet settings-grid" style={{ marginTop: 18 }}>
      <div className="field">
        <label htmlFor="levels">Mức đánh giá thẻ</label>
        <select id="levels" className="select" value={s.cardRatingLevels} onChange={(e) => setS({ ...s, cardRatingLevels: Number(e.target.value) })}>
          <option value={4}>4 mức: Chưa nhớ, Khó, Nhớ, Dễ</option>
          <option value={2}>2 mức: Chưa nhớ, Nhớ</option>
        </select>
      </div>
      <div className="field">
        <label htmlFor="newcards">Số thẻ mới mỗi ngày trong phiên ôn</label>
        <input id="newcards" className="input" type="number" min={0} max={500} value={s.newCardsPerDay}
          onChange={(e) => setS({ ...s, newCardsPerDay: Number(e.target.value) })} />
      </div>
      <label className="row small">
        <input type="checkbox" checked={s.countUnconfirmed} onChange={(e) => setS({ ...s, countUnconfirmed: e.target.checked })} />
        Tính điểm cả câu có đáp án chưa xác nhận
      </label>
      <div><button className="btn btn-primary" onClick={save}>Lưu cài đặt</button></div>
    </section>
  );
}
