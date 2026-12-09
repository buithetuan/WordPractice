export type WTask = "T1" | "T2";

export type WPromptRow = {
  id: number; task: WTask; type: string | null; prompt: string; hasOutline: boolean; topic: string | null;
  imageId: number | null; mine: boolean; submissions: number; best: number | null; lastAt: string | null; draft: boolean;
};

export type WPrompt = {
  id: number; task: WTask; type: string | null; prompt: string; outline: string | null; topic: string | null;
  imageId: number | null; minWords: number | null; timeMinutes: number | null; mine: boolean;
  draft: { id: number; body: string; timeSpentSec: number | null } | null;
  history: { id: number; words: number; status: string; band: number | null; at: string }[];
  aiReady: boolean;
};

type Crit = { band: number; comment_vi: string };
export type WFeedback = {
  task?: Crit; coherence?: Crit; lexical?: Crit; grammar?: Crit;
  summary_vi?: string;
  errors?: { original: string; fix: string; explain_vi: string; criterion: string }[];
  upgrades?: { original: string; better: string; explain_vi: string }[];
  rewrite?: string;
  error?: string;
};

export type WSubmission = {
  id: number; promptId: number; body: string; words: number; timeSpentSec: number | null;
  status: "DRAFT" | "SUBMITTED" | "GRADED" | "GRADE_FAILED";
  band: number | null; bandTa: number | null; bandCc: number | null; bandLr: number | null; bandGra: number | null;
  feedback: WFeedback | null; at: string; task: WTask; prompt: string; imageId: number | null;
  previousId: number | null; previousBand: number | null;
};

export const TYPE_LABEL: Record<string, string> = {
  AGREE: "Agree / disagree",
  POS_NEG: "Positive / negative",
  DISCUSS: "Discuss both views",
  ADV_OUTWEIGH: "Advantages outweigh",
  ADV_DIS: "Advantages / disadvantages",
  OTHER: "Khác",
};

export const imageUrl = (id: number) => `/api/writing/images/${id}`;

export function countWords(s: string) {
  const t = s.trim();
  return t ? t.split(/\s+/).length : 0;
}

/** Tách bài viết thành các đoạn thường và đoạn bị AI bắt lỗi (khớp nguyên văn, lần xuất hiện đầu tiên). */
export function markErrors(body: string, errors: { original: string; fix: string; explain_vi: string }[]) {
  const spans: { start: number; end: number; i: number }[] = [];
  errors.forEach((e, i) => {
    if (!e.original) return;
    let from = 0;
    while (from <= body.length) {
      const at = body.indexOf(e.original, from);
      if (at < 0) return;
      const end = at + e.original.length;
      if (!spans.some((s) => at < s.end && end > s.start)) {
        spans.push({ start: at, end, i });
        return;
      }
      from = at + 1;
    }
  });
  spans.sort((a, b) => a.start - b.start);
  const out: { text: string; i: number | null }[] = [];
  let pos = 0;
  for (const s of spans) {
    if (s.start > pos) out.push({ text: body.slice(pos, s.start), i: null });
    out.push({ text: body.slice(s.start, s.end), i: s.i });
    pos = s.end;
  }
  if (pos < body.length) out.push({ text: body.slice(pos), i: null });
  return out;
}
