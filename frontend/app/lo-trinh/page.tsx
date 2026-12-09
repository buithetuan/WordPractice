"use client";

import Link from "next/link";
import { Suspense, useEffect, useState } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { Icon } from "@/components/Icon";
import { SkillTabs } from "@/components/SkillTabs";
import { Shell, Stars } from "@/components/Shell";
import { api } from "@/lib/api";
import type { LessonRow, TrackDetail, TrackSummary } from "@/lib/types";


export default function RoadmapPage() {
  return (
    <Shell active="roadmap">
      <Suspense fallback={<div className="loading">Đang tải…</div>}>
        <Roadmap />
      </Suspense>
    </Shell>
  );
}

type Collection = "MINE" | "FORUM";
const COLLECTIONS: [Collection, string][] = [["MINE", "Của tôi"], ["FORUM", "Bộ Forum"]];

function trackNote(t: TrackSummary) {
  const parts = [`${t.words} từ`];
  if (t.collocations) parts.push(`${t.collocations} collocation`);
  return parts.join(", ") + (t.hasIpa ? "" : ", chưa có phiên âm");
}

function Roadmap() {
  const router = useRouter();
  const params = useSearchParams();
  const [all, setAll] = useState<TrackSummary[] | null>(null);
  const [detail, setDetail] = useState<TrackDetail | null>(null);
  const [error, setError] = useState<string | null>(null);
  const trackParam = Number(params.get("track")) || null;
  // Bộ đang xem: theo ?bo=, nếu không có thì theo chủ đề được chọn, mặc định Của tôi.
  const bo: Collection = params.get("bo") === "forum" ? "FORUM" : params.get("bo") === "toi" ? "MINE"
    : all?.find((t) => t.id === trackParam)?.collection ?? "MINE";
  const tracks = all?.filter((t) => t.collection === bo) ?? null;
  const selected = (trackParam && tracks?.some((t) => t.id === trackParam) ? trackParam : null) ?? tracks?.[0]?.id;
  const boParam = bo === "FORUM" ? "forum" : "toi";

  useEffect(() => {
    api<TrackSummary[]>("/roadmap/vocab?collection=ALL").then(setAll).catch((e) => setError(e.message));
  }, []);
  useEffect(() => {
    if (!selected) return;
    setDetail(null);
    api<TrackDetail>(`/roadmap/vocab/${selected}`).then(setDetail).catch((e) => setError(e.message));
  }, [selected]);

  return (
    <main className="page">
      <SkillTabs active="vocab" />

      <nav className="subtabs" aria-label="Bộ từ vựng">
        {COLLECTIONS.map(([c, name]) => {
          const n = all?.filter((t) => t.collection === c).length;
          return (
            <a key={c} href={`/lo-trinh?bo=${c === "FORUM" ? "forum" : "toi"}`} aria-current={bo === c ? "page" : undefined}
              onClick={(e) => { e.preventDefault(); router.replace(`/lo-trinh?bo=${c === "FORUM" ? "forum" : "toi"}`, { scroll: false }); }}>
              {name}{n ? <span>{n} chủ đề</span> : null}
            </a>
          );
        })}
      </nav>

      {error && <p className="err-box" style={{ marginTop: 20 }}>{error}</p>}
      {tracks && tracks.length === 0 && (
        <section className="sheet empty" style={{ marginTop: 24 }}>
          <h2>{bo === "FORUM" ? "Bộ Forum chưa có chủ đề nào" : "Chưa có chủ đề từ vựng nào"}</h2>
          <p>
            {bo === "FORUM"
              ? "Đặt các file CSV tải từ ForumFlash vào materials/Ielts2026/Vocab/Forum/, mỗi file một chủ đề, rồi nhập lại kho học liệu."
              : "Nhập kho học liệu Ielts2026 để tạo lộ trình từ các file bảng từ."}
          </p>
          <Link className="btn btn-primary" href="/noi-dung">Mở Quản lý nội dung</Link>
        </section>
      )}

      {tracks && tracks.length > 0 && (
        <div className="road">
          <nav className="sheet topics" aria-label="Chủ đề">
            {tracks.map((t) => (
              <a key={t.id} className="topic" href={`/lo-trinh?bo=${boParam}&track=${t.id}`} aria-current={t.id === selected ? "true" : undefined}
                onClick={(e) => { e.preventDefault(); router.replace(`/lo-trinh?bo=${boParam}&track=${t.id}`, { scroll: false }); }}>
                <div className="topic-top"><b>{t.title}</b><span className="pct">{t.done}/{t.lessons}</span></div>
                <div className="bar"><span style={{ width: `${t.lessons ? (t.done * 100) / t.lessons : 0}%` }} /></div>
                <span className="xs muted">{trackNote(t)}</span>
              </a>
            ))}
          </nav>

          <section className="sheet">
            {!detail ? <div className="loading">Đang tải…</div> : <TrackView d={detail} />}
          </section>
        </div>
      )}
    </main>
  );
}

function TrackView({ d }: { d: TrackDetail }) {
  const all = d.groups.flatMap((g) => g.lessons);
  const next = all.find((l) => l.id === d.nextLessonId);
  const file = d.sourcePath?.split("/").pop()?.replace(/\.docx$/i, "");
  const source = d.collection === "FORUM" ? "bộ thẻ ForumFlash" : file ? `lấy từ ${file}` : null;
  const split = d.groups.length > 1 ? `chia thành ${d.groups.length} nhóm, ${d.lessons} bài` : `chia thành ${d.lessons} bài`;
  return (
    <>
      <div className="main-head">
        <div>
          <h1>{d.title}</h1>
          <p className="muted" style={{ marginTop: 6 }}>
            {d.words + d.collocations} mục {split}{source ? `, ${source}` : ""}.
          </p>
          <div className="facts">
            <div><strong>{d.done}/{d.lessons}</strong><span>bài đã xong</span></div>
            <div><strong>{d.stars}/{d.starsMax}</strong><span>sao</span></div>
            <div><strong>{d.due}</strong><span>thẻ đến hạn ôn</span></div>
          </div>
        </div>
        <div className="head-actions">
          <Link className="btn btn-line" href={`/hoc/chu-de/${d.id}`}>Xem cả {d.words + d.collocations} thẻ</Link>
          {next && (
            <Link className="btn btn-primary" href={next.cardsSeen > 0 ? `/luyen/${next.id}` : `/hoc/${next.id}`}>
              {next.status === "NOT_STARTED" && d.done === 0 ? "Bắt đầu" : next.cardsSeen > 0 ? "Luyện" : "Học tiếp"} bài {next.no}
            </Link>
          )}
        </div>
      </div>
      <hr className="divider" />
      {d.groups.map((g) => {
        const words = g.lessons.reduce((s, l) => s + l.words, 0);
        const first = g.lessons[0]?.no;
        const last = g.lessons[g.lessons.length - 1]?.no;
        return (
          <div key={String(g.id)}>
            <div className="group-title">
              <h2>{g.title ?? "Bài học"}</h2>
              <span className="xs muted">{first === last ? `Bài ${first}` : `Bài ${first} đến ${last}`}, {words} mục</span>
            </div>
            <ol className="lessons">
              {g.lessons.map((l) => <LessonItem key={l.id} l={l} current={l.id === d.nextLessonId} />)}
            </ol>
          </div>
        );
      })}
    </>
  );
}

function LessonItem({ l, current }: { l: LessonRow; current: boolean }) {
  const done = l.status === "DONE";
  const cls = `lesson${done ? " done" : ""}${current ? " current" : ""}`;
  let score = "Chưa học";
  if (done && l.lastScorePct != null) score = `${Math.round(l.lastScorePct)}% lần cuối`;
  else if (l.cardsSeen > 0) score = `Đã học ${Math.min(l.cardsSeen, l.words)}/${l.words} thẻ`;
  return (
    <li className={cls}>
      <span className="n">{done ? <Icon name="check" size="sm" /> : l.no}</span>
      <div style={{ minWidth: 0 }}>
        <b>{l.title}</b>
        <span className="words">{l.preview}{l.words > 5 ? "…" : ""}</span>
      </div>
      <div className="lesson-actions">
        {current ? (
          <Link className="btn btn-primary btn-sm" href={l.cardsSeen > 0 || l.openAttemptId ? `/luyen/${l.id}` : `/hoc/${l.id}`}>
            {l.openAttemptId ? "Làm tiếp" : l.cardsSeen > 0 ? "Luyện" : "Học"}
          </Link>
        ) : (
          <>
            <Link className="btn btn-ghost btn-sm" href={`/hoc/${l.id}`}>Học thẻ</Link>
            <Link className="btn btn-line btn-sm" href={`/luyen/${l.id}`}>Luyện</Link>
          </>
        )}
      </div>
      <span className="score">{done ? <Stars n={l.bestStars} /> : null}<br />{score}</span>
    </li>
  );
}
