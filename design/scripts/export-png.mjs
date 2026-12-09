// Xuất mọi màn trong design/screens ra PNG (desktop 1440px, mobile 390px @2x).
// Chạy:  node design/scripts/export-png.mjs            (tất cả)
//        node design/scripts/export-png.mjs 05 06      (chỉ các file có chứa "05", "06")
// Cần Google Chrome; đổi đường dẫn bằng biến môi trường CHROME_PATH nếu cần.
import { spawn } from 'node:child_process';
import { mkdir, mkdtemp, readdir, rm, writeFile } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const screensDir = path.join(root, 'screens');
const outDir = path.join(root, 'png');
const CHROME = process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const PORT = 9333;
const VIEWPORTS = [
  { name: 'desktop', width: 1440, height: 900, mobile: false, scale: 1 },
  { name: 'mobile', width: 390, height: 844, mobile: true, scale: 2 }
];
const only = process.argv.slice(2);
const sleep = ms => new Promise(r => setTimeout(r, ms));

const profile = await mkdtemp(path.join(tmpdir(), 'wp-design-'));
const chrome = spawn(CHROME, [
  '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`,
  '--hide-scrollbars', '--no-first-run', '--no-default-browser-check', 'about:blank'
], { stdio: 'ignore' });

let pageWs;
for (let i = 0; i < 50 && !pageWs; i++) {
  try {
    const list = await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json();
    pageWs = list.find(t => t.type === 'page')?.webSocketDebuggerUrl;
  } catch { /* Chrome chưa sẵn sàng */ }
  if (!pageWs) await sleep(200);
}
if (!pageWs) throw new Error('Không kết nối được Chrome headless');

const ws = new WebSocket(pageWs);
await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
let seq = 0;
const pending = new Map();
const listeners = new Set();
ws.onmessage = ev => {
  const msg = JSON.parse(ev.data);
  if (msg.id && pending.has(msg.id)) {
    const { resolve, reject } = pending.get(msg.id);
    pending.delete(msg.id);
    msg.error ? reject(new Error(msg.error.message)) : resolve(msg.result);
  } else if (msg.method) listeners.forEach(fn => fn(msg));
};
const send = (method, params = {}) => new Promise((resolve, reject) => {
  const id = ++seq;
  pending.set(id, { resolve, reject });
  ws.send(JSON.stringify({ id, method, params }));
});
const once = method => new Promise(resolve => {
  const fn = m => { if (m.method === method) { listeners.delete(fn); resolve(m.params); } };
  listeners.add(fn);
});

try {
  await send('Page.enable');
  const files = (await readdir(screensDir))
    .filter(f => f.endsWith('.html'))
    .filter(f => !only.length || only.some(o => f.includes(o)))
    .sort();
  for (const vp of VIEWPORTS) {
    await mkdir(path.join(outDir, vp.name), { recursive: true });
    for (const f of files) {
      const metrics = h => send('Emulation.setDeviceMetricsOverride',
        { width: vp.width, height: h, deviceScaleFactor: vp.scale, mobile: vp.mobile });
      await metrics(vp.height);
      const loaded = once('Page.loadEventFired');
      await send('Page.navigate', { url: pathToFileURL(path.join(screensDir, f)).href });
      await loaded;
      await send('Runtime.evaluate', { expression: 'document.fonts.ready.then(() => true)', awaitPromise: true });
      await sleep(150);
      const { result } = await send('Runtime.evaluate', {
        expression: 'Math.max(document.documentElement.scrollHeight, document.body.scrollHeight)', returnByValue: true
      });
      const height = Math.max(vp.height, Math.ceil(result.value));
      await metrics(height);
      await sleep(100);
      const shot = await send('Page.captureScreenshot', { format: 'png' });
      const out = path.join(outDir, vp.name, f.replace(/\.html$/, '.png'));
      await writeFile(out, Buffer.from(shot.data, 'base64'));
      console.log(`${vp.name}/${path.basename(out)}  ${vp.width}x${height}`);
    }
  }
} finally {
  ws.close();
  chrome.kill();
  await sleep(500);
  await rm(profile, { recursive: true, force: true }).catch(() => {});
}
