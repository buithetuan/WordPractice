"use client";

import Link from "next/link";
import { Suspense, useEffect, useMemo, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Icon } from "@/components/Icon";
import { Shell } from "@/components/Shell";
import { SkillTabs } from "@/components/SkillTabs";
import { api } from "@/lib/api";
import { dateTime } from "@/lib/format";

type TopicRow = {
  id: number; kind: "P1_FRAME" | "P1_TOPIC" | "P2"; no: number; title: string;
  questions: number; extras: number; samples: number; review: number; practicedAt: string | null; answers: number;
};
type SetRow = { id: number; title: string; from: string | null; to: string | null };
type Data = { sets: SetRow[]; setId?: number; topics: TopicRow[]; aiReady?: boolean };
type Filter = "all" | "missing" | "review" | "fresh";

export default function SpeakingPage() {
  return (
    <Shell active="roadmap">
      <Suspense fallback={<div className="loading">Đang tải…</div>}>
        <SpeakingTopics />
      </Suspense>
    </Shell>
  );
}

function SpeakingTopics() {
  const router = useRouter();
  const params = useSearchParams();
  const part = params.get("part") === "2" ? "P2" : "P1";
  const setParam = params.get("set");
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState<Filter>("all");
  const [q, setQ] = useState("");

  useEffect(() => {
    api<Data>(`/speaking/topics${setParam ? `?set=${setParam}` : ""}`).then(setData).catch((e) => setError(e.message));
  }, [setParam]);

  const inPart = useMemo(
    () => (data?.topics ?? []).filter((t) => (part === "P2" ? t.kind === "P2" : t.kind !== "P2")),
    [data, part],
  );
  const total = (t: TopicRow) => t.questions + t.extras;
  const counts = {
    missing: inPart.filter((t) => t.samples < total(t)).length,
    review: inPart.filter((t) => t.review > 0).length,
    fresh: inPart.filter((t) => t.answers === 0).length,
  };
  const shown = inPart.filter((t) => {
    if (filter === "missing" && t.samples >= total(t)) return false;
    if (filter === "review" && t.review === 0) return false;
    if (filter === "fresh" && t.answers > 0) return false;
    return !q || t.title.toLowerCase().includes(q.toLowerCase()) || String(t.no) === q.trim();
  });
  const all = data?.topics ?? [];
  const qTotal = all.reduce((s, t) => s + total(t), 0);
  const sTotal = all.reduce((s, t) => s + t.samples, 0);
  const reviewTotal = all.reduce((s, t) => s + t.review, 0);
  const setHref = (p: string) => `/speaking?${new URLSearchParams({ ...(setParam ? { set: setParam } : {}), ...(p === "P2" ? { part: "2" } : {}) })}`;

  if (error) return <main className="page"><SkillTabs active="speaking" /><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải chủ đề…</div>;

  return (
    <main className="page">
      <SkillTabs active="speaking" />
      <div className="sp-head">
        <div>
          <h1>Speaking</h1>
          <p>Chọn một chủ đề để xem câu hỏi, câu trả lời mẫu của bạn và luyện nói.</p>
        </div>
        <span className="spacer" />
        {data.sets.length > 1 ? (
          <select className="set-pick" aria-label="Bộ đề" value={data.setId}
            onChange={(e) => router.replace(`/speaking?set=${e.target.value}`)}>
            {data.sets.map((s) => <option key={s.id} value={s.id}>{s.title}</option>)}
          </select>
        ) : data.sets[0] ? <span className="set-pick" style={{ display: "inline-flex", alignItems: "center" }}>{data.sets[0].title}</span> : null}
      </div>

      {data.sets.length === 0 ? (
        <section className="sheet empty">
          <h2>Chưa có bộ đề Speaking</h2>
          <p>Đặt file bộ đề dự đoán (PDF) vào <code>materials/Ielts2026/Speaking/</code> rồi bấm <b>Nhập lại kho học liệu</b> ở màn Nội dung.</p>
          <Link className="btn btn-primary" href="/noi-dung">Mở màn Nội dung</Link>
        </section>
      ) : (
        <div className="sp-layout">
          <section>
            <div className="sp-filters">
              <div className="tabs" role="tablist" aria-label="Phần thi">
                <Link role="tab" href={setHref("P1")} aria-selected={part === "P1"} replace>Part 1</Link>
                <Link role="tab" href={setHref("P2")} aria-selected={part === "P2"} replace>Part 2 và 3</Link>
              </div>
              <button className="chip" aria-pressed={filter === "all"} onClick={() => setFilter("all")}>Tất cả</button>
              <button className="chip" aria-pressed={filter === "missing"} onClick={() => setFilter("missing")}>Chưa đủ mẫu <b>{counts.missing}</b></button>
              <button className="chip" aria-pressed={filter === "review"} onClick={() => setFilter("review")}>Cần xác nhận <b>{counts.review}</b></button>
              <button className="chip" aria-pressed={filter === "fresh"} onClick={() => setFilter("fresh")}>Chưa luyện <b>{counts.fresh}</b></button>
              <label className="sp-search"><Icon name="search" size="sm" />
                <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Tìm chủ đề hoặc số đề" aria-label="Tìm chủ đề" />
              </label>
            </div>

            {part === "P1" ? (
              <>
                <Group title="Khung bắt buộc" note="Luôn được hỏi đầu tiên" rows={shown.filter((t) => t.kind === "P1_FRAME")} />
                <Group title="Chủ đề" note={`${inPart.filter((t) => t.kind === "P1_TOPIC").length} chủ đề, giám khảo chọn 2–3`} rows={shown.filter((t) => t.kind === "P1_TOPIC")} />
              </>
            ) : (
              <Group title="Đề Part 2" note="Mỗi đề kèm câu hỏi Part 3" rows={shown} />
            )}
            {shown.length === 0 && <p className="muted" style={{ marginTop: 16 }}>Không có chủ đề nào khớp bộ lọc.</p>}
          </section>

          <aside className="sp-aside">
            <section className="sheet">
              <h3>Câu mẫu đã có</h3>
              <div className="sp-stat"><b>{sTotal}</b><span>trên {qTotal} câu hỏi</span></div>
              <div className="bar"><span style={{ width: `${qTotal ? (sTotal * 100) / qTotal : 0}%` }} /></div>
              <p className="hint">Câu chưa có mẫu: mở chủ đề và bấm <b>Viết mẫu bằng AI</b>.{data.aiReady ? "" : " Cần thêm khoá Gemini vào .env trước."}</p>
            </section>
            <section className="sheet sp-profile">
              <h3>Hồ sơ trả lời</h3>
              <p>Câu mẫu viết theo hồ sơ của bạn: Hà Nội, sống cùng gia đình ở nhà riêng, developer, đã tốt nghiệp ngành AI ở FPT University.</p>
              {reviewTotal > 0 && (
                <div className="sp-warn"><Icon name="note" size="sm" />{reviewTotal} câu mẫu có chi tiết AI tự thêm, cần bạn xác nhận.</div>
              )}
              <Link className="btn btn-line" href="/speaking/ho-so">Xem hồ sơ và nguyên tắc</Link>
            </section>
          </aside>
        </div>
      )}
    </main>
  );
}

function Group({ title, note, rows }: { title: string; note: string; rows: TopicRow[] }) {
  if (rows.length === 0) return null;
  return (
    <div className="sp-group">
      <div className="sp-group-h"><h2>{title}</h2><span>{note}</span></div>
      <div className="sheet sp-topics">
        {rows.map((t) => {
          const total = t.questions + t.extras;
          return (
            <Link key={t.id} className={`tp${t.samples > 0 ? " has" : ""}`} href={`/speaking/${t.id}`}>
              <span className="no">{t.no}</span>
              <span className="name">
                <b>{t.title}</b>
                <span>{t.practicedAt ? `Luyện lúc ${dateTime(t.practicedAt)}` : t.answers > 0 ? `${t.answers} lần trả lời` : "Chưa luyện"}</span>
              </span>
              <span className="cov">
                <span><b>{t.samples}/{total}</b> câu có mẫu{t.extras ? `, gồm ${t.extras} mở rộng` : ""}</span>
                <span className="bar"><span style={{ width: `${total ? (t.samples * 100) / total : 0}%` }} /></span>
              </span>
              <span className="state">
                {t.review > 0 && <span className="tag tag-pen">{t.review} cần xác nhận</span>}
                {t.samples === 0 && <span className="tag tag-plain">Chưa có mẫu</span>}
              </span>
              <Icon name="chevron" className="go" />
            </Link>
          );
        })}
      </div>
    </div>
  );
}
