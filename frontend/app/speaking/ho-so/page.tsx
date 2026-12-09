"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Icon } from "@/components/Icon";
import { Shell, Toast } from "@/components/Shell";
import { api, post, put } from "@/lib/api";

type Fact = { id: number; key: string; category: string; label: string; value: string; status: "CONFIRMED" | "AI_GUESS"; used: number };
type Profile = { facts: Fact[]; rules: Record<"P1" | "P2" | "P3", string>; aiReady: boolean };

const CATS: [string, string][] = [
  ["PLACE", "Nơi ở"], ["HOME", "Nhà"], ["FAMILY", "Gia đình"], ["WORK", "Công việc"], ["STUDY", "Học tập"],
  ["ROUTINE", "Sinh hoạt"], ["HOBBY", "Sở thích"], ["EXPERIENCE", "Trải nghiệm"], ["PREFERENCE", "Thích, không thích"], ["OTHER", "Khác"],
];

export default function ProfilePage() {
  return (
    <Shell active="roadmap">
      <ProfileView />
    </Shell>
  );
}

function ProfileView() {
  const [p, setP] = useState<Profile | null>(null);
  const [rules, setRules] = useState<Profile["rules"] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [adding, setAdding] = useState({ category: "OTHER", label: "", value: "" });

  useEffect(() => {
    api<Profile>("/speaking/profile").then((r) => { setP(r); setRules(r.rules); }).catch((e) => setError(e.message));
  }, []);

  async function update(f: Fact, value: string | undefined, status: Fact["status"]) {
    const r = await put<Profile>(`/speaking/profile/facts/${f.id}`, { value, status });
    setP(r);
    setToast(value && value !== f.value ? "Đã sửa. Câu mẫu dùng dữ kiện này được đánh dấu cần đọc lại." : "Đã xác nhận.");
  }
  async function remove(f: Fact) {
    if (!window.confirm(`Xoá dữ kiện "${f.label}"? Câu mẫu đang dùng nó sẽ được đánh dấu cần đọc lại.`)) return;
    setP(await api<Profile>(`/speaking/profile/facts/${f.id}`, { method: "DELETE" }));
  }
  async function add() {
    setP(await post<Profile>("/speaking/profile/facts", adding));
    setAdding({ category: "OTHER", label: "", value: "" });
    setToast("Đã thêm dữ kiện.");
  }
  async function saveRules() {
    if (!rules) return;
    setRules(await put<Profile["rules"]>("/speaking/profile/rules", rules));
    setToast("Đã lưu nguyên tắc. Câu mẫu AI viết từ giờ theo nguyên tắc mới.");
  }

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!p || !rules) return <div className="loading">Đang tải hồ sơ…</div>;
  const guess = p.facts.filter((f) => f.status === "AI_GUESS");
  const sure = p.facts.filter((f) => f.status === "CONFIRMED");

  return (
    <main className="page">
      <nav className="crumb" aria-label="Đường dẫn"><Link href="/speaking">Speaking</Link><Icon name="chevron" size="sm" /><span>Hồ sơ</span></nav>
      <div className="t-head">
        <div>
          <h1>Hồ sơ trả lời</h1>
          <p>Dữ kiện về bạn mà câu mẫu được phép dùng. AI chỉ viết theo những gì ở đây; chi tiết nó tự thêm sẽ nằm ở mục cần xác nhận.</p>
        </div>
      </div>

      <div className="prof-grid">
        <section>
          {guess.length > 0 && (
            <div className="sheet sheet-pad">
              <h2 style={{ fontSize: "1.0625rem" }}>Cần xác nhận <span className="tag tag-pen">{guess.length}</span></h2>
              <p className="muted small" style={{ marginTop: 4 }}>Chi tiết AI đoán khi viết câu mẫu. Bấm Đúng nếu khớp thực tế, hoặc sửa lại.</p>
              {guess.map((f) => <FactRow key={f.id} f={f} onSave={update} onDelete={remove} />)}
            </div>
          )}
          <div className="sheet sheet-pad" style={{ marginTop: 16 }}>
            <h2 style={{ fontSize: "1.0625rem" }}>Đã xác nhận</h2>
            {sure.map((f) => <FactRow key={f.id} f={f} onSave={update} onDelete={remove} />)}
            <div className="fact-row" style={{ alignItems: "end" }}>
              <label className="field">Loại
                <select className="input" value={adding.category} onChange={(e) => setAdding({ ...adding, category: e.target.value })}>
                  {CATS.map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
              </label>
              <div style={{ display: "grid", gap: 8 }}>
                <input className="input" placeholder="Tên, vd: Thú cưng" value={adding.label} onChange={(e) => setAdding({ ...adding, label: e.target.value })} />
                <input className="input" placeholder="Nội dung, vd: Nuôi một con mèo tên Mướp" value={adding.value} onChange={(e) => setAdding({ ...adding, value: e.target.value })} />
              </div>
              <button className="btn btn-primary btn-sm" disabled={!adding.label.trim() || !adding.value.trim()} onClick={add}><Icon name="plus" size="sm" />Thêm</button>
            </div>
          </div>
        </section>

        <aside className="sheet sheet-pad rule-box">
          <h2 style={{ fontSize: "1.0625rem" }}>Nguyên tắc trả lời</h2>
          <p className="muted small" style={{ marginTop: 4 }}>Dùng khi AI viết câu mẫu và khi nhận xét độ dài câu trả lời của bạn.</p>
          {(["P1", "P2", "P3"] as const).map((k) => (
            <label key={k} className="field" style={{ marginTop: 14 }}>Part {k.slice(1)}
              <textarea className="textarea" value={rules[k]} onChange={(e) => setRules({ ...rules, [k]: e.target.value })} />
            </label>
          ))}
          <button className="btn btn-primary" style={{ marginTop: 14 }} onClick={saveRules}>Lưu nguyên tắc</button>
        </aside>
      </div>
      <Toast text={toast} onDone={() => setToast(null)} />
    </main>
  );
}

function FactRow({ f, onSave, onDelete }: {
  f: Fact; onSave: (f: Fact, value: string | undefined, status: Fact["status"]) => Promise<void>; onDelete: (f: Fact) => Promise<void>;
}) {
  const [edit, setEdit] = useState(false);
  const [value, setValue] = useState(f.value);
  return (
    <div className={`fact-row${f.status === "AI_GUESS" ? " guess" : ""}`}>
      <div><b>{f.label}</b>{f.used > 0 && <div className="muted xs">dùng ở {f.used} câu mẫu</div>}</div>
      {edit ? <input className="input" value={value} onChange={(e) => setValue(e.target.value)} autoFocus aria-label={`Sửa ${f.label}`} />
        : <span className="val">{f.value}</span>}
      <div className="acts">
        {edit ? (
          <>
            <button className="btn btn-primary btn-sm" onClick={async () => { await onSave(f, value, "CONFIRMED"); setEdit(false); }}>Lưu</button>
            <button className="btn btn-ghost btn-sm" onClick={() => { setEdit(false); setValue(f.value); }}>Huỷ</button>
          </>
        ) : (
          <>
            {f.status === "AI_GUESS" && <button className="btn btn-line btn-sm" onClick={() => onSave(f, undefined, "CONFIRMED")}>Đúng</button>}
            <button className="btn btn-ghost btn-sm" onClick={() => setEdit(true)}>Sửa</button>
            <button className="btn btn-ghost btn-sm btn-icon" aria-label={`Xoá ${f.label}`} onClick={() => onDelete(f)}><Icon name="x" size="sm" /></button>
          </>
        )}
      </div>
    </div>
  );
}
