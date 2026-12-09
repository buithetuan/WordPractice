// Định dạng tiếng Việt và phát âm bằng giọng đọc của trình duyệt.

const WEEKDAYS = ["Chủ Nhật", "Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy"];
const SHORT = ["CN", "T2", "T3", "T4", "T5", "T6", "T7"];

/** "Thứ Tư, 9 tháng 12" từ "2026-12-09". */
export function longDate(iso: string) {
  const [y, m, d] = iso.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return `${WEEKDAYS[date.getDay()]}, ${d} tháng ${m}`;
}

export function shortDay(iso: string) {
  const [y, m, d] = iso.split("-").map(Number);
  return SHORT[new Date(y, m - 1, d).getDay()];
}

export function dateTime(iso: string) {
  const d = new Date(iso);
  const p = (n: number) => String(n).padStart(2, "0");
  return `${p(d.getHours())}:${p(d.getMinutes())}, ${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()}`;
}

export function num(n: number) {
  return n.toLocaleString("vi-VN");
}

export function minutes(sec: number) {
  if (sec < 60) return `${sec} giây`;
  return `${Math.round(sec / 60)} phút`;
}

const POS_VI: Record<string, string> = {
  n: "danh từ",
  v: "động từ",
  adj: "tính từ",
  adv: "trạng từ",
  prep: "giới từ",
  phr: "cụm từ",
  idiom: "thành ngữ",
};

export function posLabel(pos: string | null | undefined, posRaw?: string | null, entryType?: string | null) {
  if (entryType === "COLLOCATION") return "collocation";
  if (pos === "idiom") return "thành ngữ";
  if (entryType === "PHRASAL_VERB") return "cụm động từ";
  const base = pos ? POS_VI[pos] ?? pos : posRaw ?? null;
  if (entryType === "PHRASE" && base && base !== "cụm từ") return `cụm ${base}`;
  return base;
}

let voice: SpeechSynthesisVoice | null | undefined;

export function speak(text: string) {
  if (typeof window === "undefined" || !("speechSynthesis" in window)) return;
  const synth = window.speechSynthesis;
  if (voice === undefined) {
    const voices = synth.getVoices();
    voice = voices.find((v) => v.lang === "en-GB") ?? voices.find((v) => v.lang.startsWith("en")) ?? null;
  }
  synth.cancel();
  const u = new SpeechSynthesisUtterance(text);
  u.lang = voice?.lang ?? "en-GB";
  if (voice) u.voice = voice;
  u.rate = 0.92;
  synth.speak(u);
}

/** Tô bút dạ từ (hoặc dạng biến đổi của từ) trong câu ví dụ. */
export function markWord(example: string, headword: string): { text: string; hl: boolean }[] {
  const words = headword.trim().split(/\s+/).map((w) => w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
  if (!words.length) return [{ text: example, hl: false }];
  const last = words[words.length - 1];
  const stem = last.length > 4 && /[ey]$/.test(last) ? last.slice(0, -1) : last;
  const body = [...words.slice(0, -1), `${stem}\\p{L}{0,4}`].join("\\s+");
  const re = new RegExp(`(?<!\\p{L})${body}(?!\\p{L})`, "iu");
  const m = re.exec(example);
  if (!m) return [{ text: example, hl: false }];
  return [
    { text: example.slice(0, m.index), hl: false },
    { text: m[0], hl: true },
    { text: example.slice(m.index + m[0].length), hl: false },
  ];
}
