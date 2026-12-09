import Link from "next/link";
import { Icon, type IconName } from "./Icon";

export type Skill = "vocab" | "grammar" | "reading" | "writing" | "listening" | "speaking";

const SKILLS: [Skill, IconName, string, string | null][] = [
  ["vocab", "book", "Từ vựng", "/lo-trinh"],
  ["grammar", "grammar", "Ngữ pháp", null],
  ["reading", "reading", "Reading", null],
  ["writing", "writing", "Writing", "/writing"],
  ["listening", "listening", "Listening", null],
  ["speaking", "mic", "Speaking", "/speaking"],
];

/** Thanh chọn mảng học ở đầu Lộ trình. Mảng chưa làm hiện mờ. */
export function SkillTabs({ active }: { active: Skill }) {
  return (
    <div className="tabs" role="tablist" aria-label="Mảng học">
      {SKILLS.map(([key, icon, name, href]) =>
        href ? (
          <Link key={key} role="tab" href={href} aria-selected={key === active}>
            <Icon name={icon} size="sm" />{name}
          </Link>
        ) : (
          <button key={key} role="tab" aria-selected={false} aria-disabled title="Có ở đợt sau">
            <Icon name={icon} size="sm" />{name}
          </button>
        ),
      )}
    </div>
  );
}
