"use client";

// Kiểu dữ liệu Speaking và bộ ghi âm: MediaRecorder lưu tiếng, Web Speech API của Chrome chuyển thành chữ.

import { useCallback, useEffect, useRef, useState } from "react";

export type Fact = { id: number; label: string; value: string; status: "CONFIRMED" | "AI_GUESS"; quote: string };

export type Sample = {
  id: number;
  main: string;
  why: string | null;
  origin: "IMPORTED" | "AI" | "OWNER";
  status: "CONFIRMED" | "AI_SUGGESTED" | "NEEDS_REVIEW";
  edited: boolean;
  phrases: { text: string; meaning_vi: string }[];
  wordsMain: number;
  wordsWhy: number;
  facts: Fact[];
};

export type SQuestion = {
  id: number;
  part: "P1" | "P2" | "P3";
  branch: "WORK" | "STUDY" | null;
  prompt: string;
  origin: "SOURCE" | "EXTRA";
  parentId: number | null;
  prepSec: number;
  speakSec: number;
  sample: Sample | null;
  last: { id: number; band: number | null; at: string; status: string } | null;
};

export type STopic = {
  id: number;
  kind: "P1_FRAME" | "P1_TOPIC" | "P2";
  no: number;
  title: string;
  intro: string | null;
  cue: string[];
  set: { id: number; title: string };
  questions: SQuestion[];
  pendingFacts: { id: number; label: string; value: string; sampleIds: number[] }[];
  aiReady: boolean;
};

export type Feedback = {
  error?: string;
  summary_vi?: string;
  length_vi?: string;
  corrected?: string;
  errors?: { original: string; fix: string; explain_vi: string }[];
  upgrades?: { original: string; better: string; explain_vi: string }[];
};

export type Submission = {
  id: number;
  questionId: number;
  text: string;
  durationSec: number | null;
  recordingId: number | null;
  status: "SAVED" | "GRADED" | "GRADE_FAILED";
  band: number | null;
  bandFc: number | null;
  bandLr: number | null;
  bandGra: number | null;
  feedback: Feedback | null;
  at: string;
};

export const KIND_LABEL: Record<STopic["kind"], string> = {
  P1_FRAME: "Khung bắt buộc",
  P1_TOPIC: "Part 1",
  P2: "Part 2 và 3",
};

export const band1 = (b: number | null | undefined) => (b == null ? "–" : Number(b).toFixed(1));

/** Đoạn chữ câu mẫu có tô cụm hay (hl) và gạch chân chi tiết chưa xác nhận (fact). */
export function markSample(text: string, phrases: string[], facts: Fact[]) {
  type Mark = { start: number; end: number; kind: "hl" | "fact"; title?: string };
  const marks: Mark[] = [];
  const lower = text.toLowerCase();
  for (const f of facts) {
    if (f.status !== "AI_GUESS" || !f.quote) continue;
    const i = lower.indexOf(f.quote.toLowerCase());
    if (i >= 0) marks.push({ start: i, end: i + f.quote.length, kind: "fact", title: `${f.label}: ${f.value} (AI đoán, chưa xác nhận)` });
  }
  for (const p of phrases) {
    if (!p) continue;
    const i = lower.indexOf(p.toLowerCase());
    if (i >= 0 && !marks.some((m) => i < m.end && i + p.length > m.start)) marks.push({ start: i, end: i + p.length, kind: "hl" });
  }
  marks.sort((a, b) => a.start - b.start);
  const out: { text: string; kind?: "hl" | "fact"; title?: string }[] = [];
  let pos = 0;
  for (const m of marks) {
    if (m.start < pos) continue;
    if (m.start > pos) out.push({ text: text.slice(pos, m.start) });
    out.push({ text: text.slice(m.start, m.end), kind: m.kind, title: m.title });
    pos = m.end;
  }
  if (pos < text.length) out.push({ text: text.slice(pos) });
  return out;
}

// ----- Ghi âm và chuyển giọng nói thành chữ -----

type SR = {
  lang: string;
  continuous: boolean;
  interimResults: boolean;
  start: () => void;
  stop: () => void;
  abort: () => void;
  onresult: ((e: { resultIndex: number; results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void) | null;
  onend: (() => void) | null;
  onerror: ((e: { error: string }) => void) | null;
};

function speechCtor(): (new () => SR) | null {
  if (typeof window === "undefined") return null;
  const w = window as unknown as { SpeechRecognition?: new () => SR; webkitSpeechRecognition?: new () => SR };
  return w.SpeechRecognition ?? w.webkitSpeechRecognition ?? null;
}

export function useAnswerRecorder() {
  const [recording, setRecording] = useState(false);
  const [seconds, setSeconds] = useState(0);
  const [finalText, setFinalText] = useState("");
  const [interim, setInterim] = useState("");
  const [audio, setAudio] = useState<Blob | null>(null);
  const [error, setError] = useState<string | null>(null);
  const media = useRef<MediaRecorder | null>(null);
  const chunks = useRef<Blob[]>([]);
  const rec = useRef<SR | null>(null);
  const active = useRef(false);
  const started = useRef(0);
  const timer = useRef<ReturnType<typeof setInterval> | null>(null);
  const sttSupported = speechCtor() !== null;

  const stopAll = useCallback(() => {
    active.current = false;
    rec.current?.stop();
    if (media.current && media.current.state !== "inactive") media.current.stop();
    if (timer.current) clearInterval(timer.current);
    setRecording(false);
    setInterim("");
  }, []);

  useEffect(() => () => {
    active.current = false;
    rec.current?.abort();
    if (media.current && media.current.state !== "inactive") media.current.stop();
    media.current?.stream.getTracks().forEach((t) => t.stop());
    if (timer.current) clearInterval(timer.current);
  }, []);

  const start = useCallback(async () => {
    setError(null);
    setAudio(null);
    let stream: MediaStream;
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    } catch {
      setError("Không mở được micro. Cho phép trình duyệt dùng micro rồi thử lại, hoặc gõ câu trả lời.");
      return;
    }
    chunks.current = [];
    const mr = new MediaRecorder(stream);
    mr.ondataavailable = (e) => { if (e.data.size) chunks.current.push(e.data); };
    mr.onstop = () => {
      setAudio(new Blob(chunks.current, { type: mr.mimeType || "audio/webm" }));
      stream.getTracks().forEach((t) => t.stop());
    };
    mr.start();
    media.current = mr;

    const Ctor = speechCtor();
    if (Ctor) {
      const r = new Ctor();
      r.lang = "en-GB";
      r.continuous = true;
      r.interimResults = true;
      r.onresult = (e) => {
        let fin = "";
        let mid = "";
        for (let i = e.resultIndex; i < e.results.length; i++) {
          const res = e.results[i];
          if (res.isFinal) fin += res[0].transcript;
          else mid += res[0].transcript;
        }
        if (fin) setFinalText((t) => (t ? t.trimEnd() + " " : "") + fin.trim());
        setInterim(mid);
      };
      // Chrome tự dừng sau một lúc im lặng: còn đang ghi thì mở lại.
      r.onend = () => { if (active.current) { try { r.start(); } catch { /* đang chạy */ } } };
      r.onerror = (e) => {
        if (e.error === "not-allowed" || e.error === "service-not-allowed") setError("Trình duyệt chặn nhận dạng giọng nói. Vẫn ghi âm được, hãy gõ lại câu trả lời.");
      };
      rec.current = r;
      try { r.start(); } catch { /* bỏ qua */ }
    }
    active.current = true;
    started.current = Date.now();
    setSeconds(0);
    timer.current = setInterval(() => setSeconds(Math.floor((Date.now() - started.current) / 1000)), 250);
    setRecording(true);
  }, []);

  const reset = useCallback(() => {
    stopAll();
    setFinalText("");
    setInterim("");
    setAudio(null);
    setSeconds(0);
    setError(null);
  }, [stopAll]);

  return { recording, seconds, text: finalText, setText: setFinalText, interim, audio, error, start, stop: stopAll, reset, sttSupported };
}

export function clock(sec: number) {
  const s = Math.max(0, Math.floor(sec));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}
