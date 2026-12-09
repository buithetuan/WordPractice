"use client";

import Link from "next/link";
import { useCallback, useEffect, useState, type FormEvent } from "react";
import { Icon } from "@/components/Icon";
import { Shell, Toast, useShell } from "@/components/Shell";
import { api, post } from "@/lib/api";
import { shortDay } from "@/lib/format";

type Deck = { id: number; name: string; kind: string; collection: string | null; total: number; due: number; fresh: number; knownPct: number };
type Summary = { due: number; newToday: number; ratingLevels: number; forecast: { date: string; count: number }[]; decks: Deck[] };

const KIND: Record<string, [string, string]> = {
  TRACK: ["Chủ đề từ vựng", "tag"],
  LESSON: ["Bài nghe", "tag tag-marker"],
  PASSAGE: ["Bài đọc", "tag tag-marker"],
  MANUAL: ["Tự tạo", "tag tag-plain"],
  IMPORT: ["Nhập file", "tag tag-plain"],
};

export default function ReviewPage() {
  return (
    <Shell active="review">
      <Review />
    </Shell>
  );
}

function Review() {
  const { refreshNav } = useShell();
  const [data, setData] = useState<Summary | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [menu, setMenu] = useState(false);
  const [form, setForm] = useState<null | "manual" | "paste">(null);
  const [toast, setToast] = useState<string | null>(null);

  const load = useCallback(() => {
    api<Summary>("/review/summary").then(setData).catch((e) => setError(e.message));
  }, []);
  useEffect(load, [load]);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải…</div>;

  const today = data.due + data.newToday;
  const maxF = Math.max(1, ...data.forecast.map((f) => f.count));
  const totalCards = data.decks.reduce((s, d) => s + d.total, 0);

  return (
    <main className="page">
      <section className="due" aria-label="Thẻ đến hạn">
        <div>
          <h2>{today > 0 ? `${today} thẻ cần ôn hôm nay` : "Hôm nay không còn thẻ cần ôn"}</h2>
          <p>
            {today > 0
              ? `${data.due} thẻ đến hạn${data.newToday ? ` và ${data.newToday} thẻ mới` : ""}. Mất khoảng ${Math.max(1, Math.round(today * 0.3))} phút.`
              : totalCards ? "Ôn đúng hẹn giúp nhớ lâu hơn. Quay lại khi có thẻ đến hạn." : "Thêm từ vào ôn tập từ màn học thẻ hoặc bài luyện."}
          </p>
          {today > 0 && <Link className="btn btn-marker" href="/on-tap/phien">Ôn ngay {today} thẻ</Link>}
        </div>
        <div className="forecast">
          <h3>Số thẻ đến hạn 7 ngày tới</h3>
          <div className="cols">
            {data.forecast.map((f, i) => (
              <div key={f.date} className={`col${i === 0 ? " now" : ""}`}>
                <b>{f.count}</b>
                <i style={{ height: `${Math.round((f.count / maxF) * 96)}px` }} />
                <span>{i === 0 ? "Hôm nay" : shortDay(f.date)}</span>
              </div>
            ))}
          </div>
        </div>
      </section>

      <div className="decks-head">
        <h2>Bộ thẻ</h2>
        <span className="muted small">{data.decks.length} bộ, {totalCards} thẻ</span>
        <span className="spacer" />
        <div className="menu">
          <button className="btn btn-primary" aria-expanded={menu} onClick={() => setMenu((v) => !v)}>
            <Icon name="plus" size="sm" />Tạo bộ thẻ
          </button>
          {menu && (
            <div className="menu-pop" role="menu">
              <button role="menuitem" onClick={() => { setForm("manual"); setMenu(false); }}>
                <Icon name="edit" size="sm" /><b>Nhập tay</b><span>Mỗi dòng một từ, Tab rồi nghĩa</span>
              </button>
              <button role="menuitem" onClick={() => { setForm("paste"); setMenu(false); }}>
                <Icon name="note" size="sm" /><b>Dán danh sách</b><span>Chọn ký tự ngăn cách từ và nghĩa</span>
              </button>
            </div>
          )}
        </div>
      </div>

      {form && (
        <DeckForm paste={form === "paste"} onCancel={() => setForm(null)}
          onDone={(msg) => { setForm(null); setToast(msg); load(); refreshNav(); }} />
      )}

      <section className="sheet" aria-label="Danh sách bộ thẻ">
        {data.decks.length === 0 ? (
          <div className="empty">
            <h2>Chưa có bộ thẻ</h2>
            <p>Khi học thẻ, bấm Nhớ, Khó hoặc + Ôn tập: từ sẽ vào bộ ôn của chủ đề đó.</p>
            <Link className="btn btn-primary" href="/lo-trinh">Mở lộ trình từ vựng</Link>
          </div>
        ) : (
          <table className="dtable">
            <thead><tr><th>Bộ thẻ</th><th>Nguồn</th><th>Đến hạn</th><th>Đã thuộc</th><th /></tr></thead>
            <tbody>
              {data.decks.map((d) => {
                const [label, cls] = d.kind === "TRACK" && d.collection === "FORUM" ? ["Bộ Forum", "tag tag-plain"] : KIND[d.kind] ?? [d.kind, "tag"];
                return (
                  <tr key={d.id}>
                    <td className="dname"><b>{d.name}</b><span>{d.total} thẻ{d.fresh ? `, ${d.fresh} thẻ mới` : ""}</span></td>
                    <td><span className={cls}>{label}</span></td>
                    <td className={`duecell${d.due ? "" : " zero"}`}>{d.due}</td>
                    <td><div className="known"><div className="bar"><span style={{ width: `${d.knownPct}%` }} /></div><span className="small num">{d.knownPct}%</span></div></td>
                    <td>
                      {d.due + d.fresh > 0
                        ? <Link className="btn btn-line btn-sm" href={`/on-tap/phien?deck=${d.id}`}>Ôn bộ này</Link>
                        : <span className="small muted">Chưa đến hạn</span>}
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </section>
      <p className="small muted" style={{ marginTop: 12 }}>
        &ldquo;Đã thuộc&rdquo; là thẻ có khoảng ôn từ 3 tuần trở lên. Lịch ôn tính theo thuật toán FSRS.
      </p>
      <Toast text={toast} onDone={() => setToast(null)} />
    </main>
  );
}

function DeckForm({ paste, onCancel, onDone }: { paste: boolean; onCancel: () => void; onDone: (msg: string) => void }) {
  const [name, setName] = useState("");
  const [text, setText] = useState("");
  const [sep, setSep] = useState(paste ? " - " : "\\t");
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      const r = await post<{ added: number; skipped: string[] }>("/review/decks", { name, text, separator: sep });
      onDone(`Đã tạo bộ "${name}" với ${r.added} thẻ${r.skipped.length ? `, bỏ qua ${r.skipped.length} dòng sai dạng` : ""}`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Không tạo được bộ thẻ");
      setBusy(false);
    }
  }

  return (
    <form className="sheet deck-form" onSubmit={submit}>
      <h3>{paste ? "Dán danh sách" : "Nhập tay"}</h3>
      <div className="field">
        <label htmlFor="deck-name">Tên bộ thẻ</label>
        <input id="deck-name" className="input" required value={name} onChange={(e) => setName(e.target.value)} placeholder="Collocations hay dùng trong Task 2" />
      </div>
      {paste && (
        <div className="field">
          <label htmlFor="deck-sep">Ký tự ngăn cách từ và nghĩa</label>
          <select id="deck-sep" className="select" value={sep} onChange={(e) => setSep(e.target.value)}>
            <option value=" - ">Gạch ngang ( - )</option>
            <option value=":">Dấu hai chấm (:)</option>
            <option value=",">Dấu phẩy (,)</option>
            <option value=";">Dấu chấm phẩy (;)</option>
            <option value="\t">Tab</option>
          </select>
        </div>
      )}
      <div className="field">
        <label htmlFor="deck-text">Danh sách, mỗi dòng một thẻ</label>
        <textarea id="deck-text" className="textarea" required value={text} onChange={(e) => setText(e.target.value)}
          placeholder={paste ? "tackle - giải quyết\nurban sprawl - sự mở rộng đô thị" : "tackle\tgiải quyết\nurban sprawl\tsự mở rộng đô thị"}
          onKeyDown={(e) => {
            if (!paste && e.key === "Tab") {
              e.preventDefault();
              const t = e.currentTarget;
              const s = t.selectionStart;
              setText(text.slice(0, s) + "\t" + text.slice(t.selectionEnd));
              requestAnimationFrame(() => { t.selectionStart = t.selectionEnd = s + 1; });
            }
          }} />
        <span className="xs muted">Có thể thêm câu ví dụ sau ký tự ngăn cách thứ hai.</span>
      </div>
      {error && <p className="err-box">{error}</p>}
      <div className="row">
        <button type="button" className="btn btn-ghost" onClick={onCancel}>Huỷ</button>
        <button className="btn btn-primary" disabled={busy}>{busy ? "Đang tạo…" : "Tạo bộ thẻ"}</button>
      </div>
    </form>
  );
}
