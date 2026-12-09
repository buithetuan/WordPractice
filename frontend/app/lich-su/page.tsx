"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import { Shell, Stars } from "@/components/Shell";
import { api } from "@/lib/api";
import { dateTime, minutes } from "@/lib/format";

type Attempt = {
  id: number; kind: "LEARN_CARDS" | "PRACTICE" | "TEST"; status: string; startedAt: string; timeSpentSec: number;
  correct: number | null; countedTotal: number | null; total: number | null; scorePct: number | null; stars: number | null;
  lessonId: number; lessonTitle: string; trackTitle: string;
};
type Day = { day: string; activeSeconds: number; lessonsDone: number; cardsReviewed: number };
type SkillWork = {
  kind: "WRITING" | "SPEAKING"; id: number; at: string; sub: string; title: string; band: number | null;
  status: string; count: number; timeSpentSec: number | null;
};
type Data = { attempts: Attempt[]; days: Day[]; skills: SkillWork[] };
const SUB: Record<string, string> = { T1: "Task 1", T2: "Task 2", P1_FRAME: "Part 1", P1_TOPIC: "Part 1", P2: "Part 2 và 3" };

const KIND = { LEARN_CARDS: "Học thẻ", PRACTICE: "Bài luyện", TEST: "Làm đề" } as const;

export default function HistoryPage() {
  return (
    <Shell active="history">
      <History />
    </Shell>
  );
}

function History() {
  const [data, setData] = useState<Data | null>(null);
  const [error, setError] = useState<string | null>(null);
  useEffect(() => { api<Data>("/history").then(setData).catch((e) => setError(e.message)); }, []);

  if (error) return <main className="page"><p className="err-box">{error}</p></main>;
  if (!data) return <div className="loading">Đang tải…</div>;
  return (
    <main className="page">
      <div className="page-head">
        <div><h1>Lịch sử</h1><p>Các lượt học thẻ, bài luyện, bài Writing và buổi luyện Speaking gần đây.</p></div>
      </div>
      {data.skills.length > 0 && (
        <section className="sheet" style={{ marginBottom: 20 }}>
          <table className="dtable htable">
            <thead><tr><th>Writing và Speaking</th><th>Loại</th><th>Kết quả</th><th>Thời gian</th><th>Lúc</th></tr></thead>
            <tbody>
              {data.skills.map((x) => (
                <tr key={`${x.kind}-${x.id}-${x.at}`}>
                  <td className="dname">
                    <Link href={x.kind === "WRITING" ? `/writing/bai/${x.id}` : `/speaking/${x.id}`}><b>{x.title}</b></Link>
                    <span>{x.kind === "WRITING" ? `${x.count} từ` : `${x.count} câu trả lời`}</span>
                  </td>
                  <td><span className="tag tag-plain">{x.kind === "WRITING" ? "Writing" : "Speaking"}, {SUB[x.sub] ?? x.sub}</span></td>
                  <td>{x.band != null ? <span className="tag tag-ok">band {Number(x.band).toFixed(1)}</span>
                    : <span className="tag tag-pen">{x.status === "GRADE_FAILED" || x.status === "SAVED" ? "Chưa chấm" : "Đang chấm"}</span>}</td>
                  <td className="small">{x.timeSpentSec ? minutes(x.timeSpentSec) : "—"}</td>
                  <td className="when">{dateTime(x.at)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </section>
      )}
      <section className="sheet">
        {data.attempts.length === 0 ? (
          <div className="empty">
            <h2>Chưa có lượt học nào</h2>
            <p>Lượt học thẻ và bài luyện sẽ hiện ở đây.</p>
            <Link className="btn btn-primary" href="/lo-trinh">Mở lộ trình</Link>
          </div>
        ) : (
          <table className="dtable htable">
            <thead><tr><th>Bài</th><th>Loại</th><th>Kết quả</th><th>Thời gian</th><th>Lúc</th></tr></thead>
            <tbody>
              {data.attempts.map((a) => (
                <tr key={a.id}>
                  <td className="dname"><b>{a.trackTitle}, {a.lessonTitle}</b>
                    <span>{a.status === "IN_PROGRESS" ? "Đang làm dở" : ""}</span></td>
                  <td><span className={a.kind === "PRACTICE" ? "tag" : "tag tag-plain"}>{KIND[a.kind]}</span></td>
                  <td>
                    {a.kind === "PRACTICE" && a.status === "SUBMITTED"
                      ? <>{a.correct}/{a.countedTotal} đúng <Stars n={a.stars ?? 0} /></>
                      : a.kind === "LEARN_CARDS" ? `${a.total ?? 0} thẻ` : <Link className="btn btn-line btn-sm" href={`/luyen/${a.lessonId}`}>Làm tiếp</Link>}
                  </td>
                  <td className="small">{a.timeSpentSec ? minutes(a.timeSpentSec) : "—"}</td>
                  <td className="when">{dateTime(a.startedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </main>
  );
}
