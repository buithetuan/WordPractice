export type Preview = { rating: number; label: string };

export type Gloss = { term: string; meaning: string };

export type CardView = {
  cardId: number | null;
  entryId: number | null;
  deckId: number | null;
  deckName: string | null;
  headword: string;
  ipa: string | null;
  pos: string | null;
  posRaw: string | null;
  entryType: string | null;
  meaning: string;
  example: string | null;
  glosses: Gloss[] | null;
  note: string | null;
  usage: string | null;
  state: string;
  inReview: boolean;
  previews: Preview[];
};

export type LessonMeta = {
  id?: number;
  title: string;
  trackId: number;
  trackTitle: string;
  groupTitle?: string | null;
  words?: number;
  prevId?: number | null;
  nextId?: number | null;
};

export type TrackSummary = {
  id: number;
  slug: string;
  title: string;
  collection: "MINE" | "FORUM";
  description: string | null;
  sourcePath: string | null;
  words: number;
  collocations: number;
  hasIpa: boolean;
  lessons: number;
  done: number;
  stars: number;
  due: number;
};

export type LessonRow = {
  id: number;
  no: number;
  title: string;
  groupId: number | null;
  groupTitle: string | null;
  words: number;
  preview: string | null;
  status: "NOT_STARTED" | "IN_PROGRESS" | "DONE";
  bestStars: number;
  lastScorePct: number | null;
  cardsSeen: number;
  openAttemptId: number | null;
};

export type TrackDetail = TrackSummary & {
  groups: { id: number | null; title: string | null; lessons: LessonRow[] }[];
  nextLessonId: number | null;
  starsMax: number;
};

export type Question = {
  id: number;
  qtype: string;
  instruction: string;
  prompt: string;
  options: { key: string; text: string }[] | null;
  answerKind: "CHOICE" | "TEXT" | string;
  entryId: number | null;
  unconfirmed: boolean;
  hint?: { first: string; length: number; words: number };
  answered?: { given: { choice?: string; text?: string } | null; correct: boolean | null };
};

export type AnswerResult = {
  correct: boolean | null;
  counted: boolean;
  correctKey: string | null;
  correctText: string | null;
  givenText: string | null;
  givenInfo?: string;
  entry?: { id: number; headword: string; ipa: string | null; pos: string | null; posRaw: string | null; meaning: string; example: string | null };
};
