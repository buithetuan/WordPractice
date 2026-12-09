"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Icon, type IconName } from "@/components/Icon";
import { Shell } from "@/components/Shell";
import { api } from "@/lib/api";
import { longDate, minutes, num } from "@/lib/format";

type Home = {
  today: string;
  reviewDue: number;
  reviewNew: number;
  reviewDecks: string[];
  inProgress: { attemptId: number; lessonId: number; lessonTitle: string; trackTitle: string; total: number; answered: number } | null;
  nextLesson: { lessonId: number; lessonTitle: string; trackId: number; trackTitle: string; cardsSeen: number; words: number } | null;
  streak: { current: number; best: number; studiedToday: boolean; week: { date: string; label: string; day: number; done: boolean; today: boolean }[] };
  vocab: { done: number; total: number; tracks: number; wordsLearned: number; wordsTotal: number };
  todayStats: { activeSeconds: number; lessonsDone: number; cardsReviewed: number };
  writing: { prompts: number; written: number; lastBand: number | null; draft: { promptId: number; task: string; prompt: string; words: number } | null };
  speaking: { topics: number; practiced: number; lastBand: number | null };
};

type Todo = { title: string; sub: string; href: string; action: string };

export default function HomePage() {
  return (
    <Shell active="home">
      <HomeContent />
    </Shell>
  );
}

function HomeContent() {
  const [data, setData] = useState<Home | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => {
    api<Home>("/home").then(setData).catch((e) => setError(e.message));
  }, []);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải…</div>;

  const todos: Todo[] = [];
  const reviewCount = data.reviewDue + data.reviewNew;
  if (reviewCount > 0) {
    todos.push({
      title: `Ôn ${reviewCount} thẻ${data.reviewNew > 0 && data.reviewDue === 0 ? " mới" : " đến hạn"}`,
      sub: data.reviewDecks.length ? data.reviewDecks.join(", ") : "Thẻ mới thêm vào bộ ôn",
      href: "/on-tap/phien",
      action: "Ôn ngay",
    });
  }
  if (data.inProgress) {
    todos.push({
      title: `Làm tiếp bài luyện ${data.inProgress.trackTitle}, ${data.inProgress.lessonTitle}`,
      sub: `Đang ở câu ${Math.min(data.inProgress.answered + 1, data.inProgress.total)} trên ${data.inProgress.total}`,
      href: `/luyen/${data.inProgress.lessonId}`,
      action: "Làm tiếp",
    });
  }
  if (data.nextLesson && data.nextLesson.lessonId !== data.inProgress?.lessonId) {
    const started = data.nextLesson.cardsSeen > 0;
    todos.push({
      title: `${started ? "Luyện" : "Học"} ${data.nextLesson.trackTitle}, ${data.nextLesson.lessonTitle}`,
      sub: started ? `Đã học ${data.nextLesson.cardsSeen} thẻ, còn bài luyện` : `${data.nextLesson.words} từ, bài kế tiếp trong lộ trình`,
      href: started ? `/luyen/${data.nextLesson.lessonId}` : `/hoc/${data.nextLesson.lessonId}`,
      action: started ? "Luyện" : "Bắt đầu",
    });
  }
  if (data.writing.draft) {
    todos.push({
      title: `Viết tiếp bài nháp ${data.writing.draft.task === "T1" ? "Task 1" : "Task 2"}`,
      sub: `${data.writing.draft.words} từ: ${data.writing.draft.prompt}…`,
      href: `/writing/${data.writing.draft.promptId}`,
      action: "Viết tiếp",
    });
  }
  const est = Math.max(5, Math.round(reviewCount * 0.3 + (data.inProgress ? 5 : 0) + (data.nextLesson ? 10 : 0)));

  const vocabPct = data.vocab.total ? Math.round((data.vocab.done * 100) / data.vocab.total) : 0;
  const w = data.writing;
  const sp = data.speaking;
  const band = (b: number | null) => (b == null ? null : Number(b).toFixed(1));
  const skills: { icon: IconName; name: string; on: boolean; href?: string; frac?: string; pct?: number; next: React.ReactNode }[] = [
    {
      icon: "book", name: "Từ vựng", on: data.vocab.total > 0, href: "/lo-trinh", frac: `${data.vocab.done}/${data.vocab.total}`, pct: vocabPct,
      next: data.nextLesson ? <>Tiếp theo: <b>{data.nextLesson.trackTitle}, {data.nextLesson.lessonTitle}</b></>
        : data.vocab.total ? <>Đã xong cả lộ trình</> : <>Chưa có bài. Vào Quản lý nội dung để nhập kho.</>,
    },
    { icon: "grammar", name: "Ngữ pháp", on: false, next: <>Có ở đợt sau</> },
    { icon: "reading", name: "Reading", on: false, next: <>Có ở đợt sau</> },
    {
      icon: "writing", name: "Writing", on: w.prompts > 0, href: "/writing", frac: `${w.written}/${w.prompts}`,
      pct: w.prompts ? Math.round((w.written * 100) / w.prompts) : 0,
      next: w.lastBand != null ? <>Band gần nhất <b>{band(w.lastBand)}</b></> : <>Chọn một đề Task 2 hoặc thêm đề Task 1</>,
    },
    { icon: "listening", name: "Listening", on: false, next: <>Có ở đợt sau</> },
    {
      icon: "mic", name: "Speaking", on: sp.topics > 0, href: "/speaking", frac: `${sp.practiced}/${sp.topics}`,
      pct: sp.topics ? Math.round((sp.practiced * 100) / sp.topics) : 0,
      next: sp.lastBand != null ? <>Band gần nhất <b>{band(sp.lastBand)}</b></> : <>Mở một chủ đề và luyện hỏi đáp</>,
    },
  ];

  return (
    <main className="page">
      <div className="home">
        <section className="today" aria-labelledby="today-h">
          <p className="sub" style={{ margin: "0 0 8px" }}>{longDate(data.today)}</p>
          <h1 id="today-h">{todos.length ? `Hôm nay còn ${todos.length} việc` : "Hôm nay đã xong việc"}</h1>
          <p className="sub">
            {todos.length ? `Khoảng ${est} phút nếu làm hết.` : "Không còn thẻ đến hạn. Có thể học trước bài mới trong Lộ trình."}
          </p>
          {todos.length > 0 && (
            <ul className="todo">
              {todos.map((t, i) => (
                <li key={t.href} className={i === 0 ? "first" : undefined}>
                  <span className="box" />
                  <div><b>{t.title}</b><span>{t.sub}</span></div>
                  <Link className={`btn btn-sm ${i === 0 ? "btn-primary" : "btn-line"}`} href={t.href}>{t.action}</Link>
                </li>
              ))}
            </ul>
          )}
        </section>

        <aside className="side">
          <section className="sheet sheet-pad" aria-labelledby="streak-h">
            <h2 id="streak-h" className="sr-only">Chuỗi ngày học</h2>
            <div className="streak-big">
              <strong>{data.streak.current} ngày</strong>
              <span className="muted">
                {data.streak.current ? "học liên tiếp" : "chưa có chuỗi"}{data.streak.best > 0 ? `, kỷ lục ${data.streak.best}` : ""}
              </span>
            </div>
            <div className="week">
              {data.streak.week.map((d) => (
                <div key={d.date} className={`day${d.done ? " done" : ""}${d.today ? " is-today" : ""}`}>
                  <i>{d.done ? <Icon name="check" size="sm" /> : d.day}</i>{d.label}
                </div>
              ))}
            </div>
          </section>

          <section className="sheet sheet-pad" aria-labelledby="stat-h">
            <div className="row"><h2 id="stat-h" style={{ fontSize: "1.125rem" }}>Hôm nay</h2></div>
            <ul className="stat-list">
              <li><span>Thời gian học</span><b>{minutes(data.todayStats.activeSeconds)}</b></li>
              <li><span>Thẻ đã ôn</span><b>{num(data.todayStats.cardsReviewed)}</b></li>
              <li><span>Bài đã xong</span><b>{num(data.todayStats.lessonsDone)}</b></li>
              <li><span>Từ đã đưa vào ôn tập</span><b>{num(data.vocab.wordsLearned)}/{num(data.vocab.wordsTotal)}</b></li>
            </ul>
          </section>
        </aside>
      </div>

      <div className="skills-head"><h2>Lộ trình</h2><span className="muted small">Từ vựng: bài đã xong. Writing: đề đã viết. Speaking: chủ đề đã luyện.</span></div>
      <div className="skills">
        {skills.map((s) => {
          const inner = (
            <>
              <div className="skill-top">
                <span className="skill-ic"><Icon name={s.icon} /></span>
                <h3>{s.name}</h3>
                {s.frac && <span className="frac">{s.frac}</span>}
              </div>
              <div className="bar"><span style={{ width: `${s.pct ?? 0}%` }} /></div>
              <p className="next">{s.next}</p>
            </>
          );
          return s.href && (s.on || s.name === "Từ vựng") ? (
            <Link key={s.name} className="skill" href={s.href}>{inner}</Link>
          ) : (
            <div key={s.name} className="skill is-off">{inner}</div>
          );
        })}
      </div>
    </main>
  );
}
