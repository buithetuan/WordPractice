import type { Metadata, Viewport } from "next";
import { Be_Vietnam_Pro, Literata, Patrick_Hand } from "next/font/google";
import "./base.css";
import "./screens.css";
import "./speaking.css";

const ui = Be_Vietnam_Pro({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600", "700", "800"],
  variable: "--f-ui",
  display: "swap",
});
const read = Literata({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600"],
  style: ["normal", "italic"],
  variable: "--f-read",
  display: "swap",
});
const hand = Patrick_Hand({ subsets: ["latin"], weight: "400", variable: "--f-hand", display: "swap" });

export const metadata: Metadata = {
  title: { default: "WordPractice", template: "%s — WordPractice" },
  description: "Học IELTS cá nhân: từ vựng, ôn tập, Reading, Writing, Listening, Speaking.",
};

export const viewport: Viewport = { width: "device-width", initialScale: 1, themeColor: "#0F3D3A" };

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="vi" className={`${ui.variable} ${read.variable} ${hand.variable}`}>
      <body>{children}</body>
    </html>
  );
}
