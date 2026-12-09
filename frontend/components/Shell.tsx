"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from "react";
import { api, post } from "@/lib/api";
import { Icon, type IconName } from "./Icon";

type Me = { email: string; displayName: string };
type Nav = { due: number; streak: number };

const ShellCtx = createContext<{ me: Me | null; refreshNav: () => void }>({ me: null, refreshNav: () => {} });
export const useShell = () => useContext(ShellCtx);

type Key = "home" | "roadmap" | "review" | "history" | "content";
const LINKS: [Key, string, string, IconName, string?][] = [
  ["home", "Trang chủ", "/", "home"],
  ["roadmap", "Lộ trình", "/lo-trinh", "route"],
  ["review", "Ôn tập", "/on-tap", "layers"],
  ["history", "Lịch sử", "/lich-su", "history"],
  ["content", "Quản lý nội dung", "/noi-dung", "inbox", "Nội dung"],
];

/** Kiểm tra đăng nhập trước khi hiện trang. Dùng cho cả màn có thanh trên cùng và màn tập trung. */
export function AuthGate({ children }: { children: (me: Me) => ReactNode }) {
  const [me, setMe] = useState<Me | null>(null);
  useEffect(() => {
    api<Me>("/auth/me").then(setMe).catch(() => {});
  }, []);
  if (!me) return <div className="loading">Đang mở…</div>;
  return <>{children(me)}</>;
}

export function Shell({ active, children }: { active: Key; children: ReactNode }) {
  return (
    <AuthGate>
      {(me) => (
        <ShellInner active={active} me={me}>
          {children}
        </ShellInner>
      )}
    </AuthGate>
  );
}

function ShellInner({ active, me, children }: { active: Key; me: Me; children: ReactNode }) {
  const router = useRouter();
  const [nav, setNav] = useState<Nav | null>(null);
  const [menu, setMenu] = useState(false);
  const refreshNav = useCallback(() => {
    api<Nav>("/nav").then(setNav).catch(() => {});
  }, []);
  useEffect(refreshNav, [refreshNav]);

  async function logout() {
    await post("/auth/logout").catch(() => {});
    router.replace("/login");
  }

  return (
    <ShellCtx.Provider value={{ me, refreshNav }}>
      <header className="topbar">
        <Link className="brand" href="/">
          <span className="brand-mark">W</span>WordPractice
        </Link>
        <nav className="nav" aria-label="Chính">
          {LINKS.map(([k, label, href]) => (
            <Link key={k} href={href} aria-current={k === active ? "page" : undefined}>
              {label}
              {k === "review" && nav && nav.due > 0 ? <span className="count">{nav.due}</span> : null}
            </Link>
          ))}
        </nav>
        <div className="topbar-right">
          <span className="streak" title="Chuỗi ngày học">
            <Icon name="flame" />
            {nav?.streak ?? 0}
          </span>
          <div className="avatar-menu">
            <button className="avatar" aria-label="Tài khoản" aria-expanded={menu} onClick={() => setMenu((v) => !v)}>
              {(me.displayName || me.email).trim().charAt(0).toUpperCase()}
            </button>
            {menu && (
              <div className="avatar-pop" role="menu">
                <p>{me.displayName}<br />{me.email}</p>
                <button role="menuitem" onClick={logout}>Đăng xuất</button>
              </div>
            )}
          </div>
        </div>
      </header>
      {children}
      <nav className="tabbar" aria-label="Chính">
        {LINKS.map(([k, label, href, icon, short]) => (
          <Link key={k} href={href} aria-current={k === active ? "page" : undefined}>
            <Icon name={icon} />
            {short ?? label}
          </Link>
        ))}
      </nav>
    </ShellCtx.Provider>
  );
}

export function Stars({ n, max = 3 }: { n: number; max?: number }) {
  return (
    <span className="stars" aria-label={`${n} trên ${max} sao`}>
      {"★".repeat(n)}
      <span className="off">{"★".repeat(Math.max(0, max - n))}</span>
    </span>
  );
}

export function Toast({ text, onDone }: { text: string | null; onDone: () => void }) {
  useEffect(() => {
    if (!text) return;
    const t = setTimeout(onDone, 2600);
    return () => clearTimeout(t);
  }, [text, onDone]);
  if (!text) return null;
  return <div className="toast" role="status">{text}</div>;
}
