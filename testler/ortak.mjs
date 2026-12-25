// Testlerin ortak parçaları: süreç başlatma, QR çözme, Chrome'u DevTools protokolüyle sürme.
import { spawn, execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { existsSync, statSync, mkdirSync, rmSync, mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import net from 'node:net';
export const kok = fileURLToPath(new URL('..', import.meta.url));
export const bekle = ms => new Promise(r => setTimeout(r, ms));
export const HEDEF = kok + 'bin/hedef.exe', BIN = process.env.TT_BIN || 'bin-yeni', TEKTUS = kok + BIN + '/TekTus.exe';
let gecti = 0, kaldi = 0;
export function denetle(ad, kosul, ek = '') { kosul ? gecti++ : kaldi++; console.log((kosul ? 'GEÇTİ  ' : 'KALDI  ') + ad + (ek !== '' ? '  → ' + ek : '')); return kosul; }
export const sonuc = () => { console.log(`\n${gecti} geçti, ${kaldi} kaldı`); process.exitCode = kaldi ? 1 : 0; };
export function hedefDerle() {
  if (existsSync(HEDEF) && statSync(HEDEF).mtimeMs > statSync(kok + 'testler/hedef.cs').mtimeMs) return;
  execFileSync('C:/Program Files (x86)/Microsoft Visual Studio/2022/BuildTools/MSBuild/Current/Bin/Roslyn/csc.exe', ['/nologo', '/target:winexe', '/out:' + HEDEF, '/langversion:latest', '/r:System.Windows.Forms.dll', '/r:System.Drawing.dll', kok + 'testler/hedef.cs'], { stdio: 'inherit' });
}
export const hedef = (...a) => execFileSync(HEDEF, a, { encoding: 'utf8' }).trim();
export const kapiAcik = (p, h = '127.0.0.1') => new Promise(r => { const s = net.connect(p, h); s.on('connect', () => { s.destroy(); r(true); }); s.on('error', () => r(false)); });
/// QR karesini çözer (hata düzeltmesiz; ekrandan okunan kusursuz görüntü için). M düzeyi, bayt kipi, sürüm 1–10.
export function qrCoz(satirlar) {
  const m = satirlar.trim().split(/\s+/).map(s => [...s].map(Number)), n = m.length, v = (n - 17) / 4;
  const bicim = [0, 1, 2, 3, 4, 5].reduce((a, i) => a | m[i][8] << i, 0) | m[7][8] << 6 | m[8][8] << 7 | m[8][7] << 8 | [9, 10, 11, 12, 13, 14].reduce((a, i) => a | m[8][14 - i] << i, 0);
  const k = (bicim ^ 0x5412) >> 10 & 7; if ((bicim ^ 0x5412) >> 13 !== 0) throw Error('M değil');
  const f = Array.from({ length: n }, () => Array(n).fill(false)), dol = (x, y, w, h) => { for (let b = y; b < y + h; b++) for (let a = x; a < x + w; a++) f[b][a] = true; };
  dol(0, 0, 9, 9); dol(n - 8, 0, 8, 9); dol(0, n - 8, 9, 8); dol(6, 0, 1, n); dol(0, 6, n, 1); if (v >= 7) { dol(n - 11, 0, 3, 6); dol(0, n - 11, 6, 3); }
  const hiz = [[], [], [6, 18], [6, 22], [6, 26], [6, 30], [6, 34], [6, 22, 38], [6, 24, 42], [6, 26, 46], [6, 28, 50]][v], s = hiz.length - 1;
  hiz.forEach((x, i) => hiz.forEach((y, j) => { if (!((i === 0 && (j === 0 || j === s)) || (i === s && j === 0))) dol(x - 2, y - 2, 5, 5); }));
  const mas = [(x, y) => (x + y) % 2, (x, y) => y % 2, x => x % 3, (x, y) => (x + y) % 3, (x, y) => ((x / 3 | 0) + (y / 2 | 0)) % 2, (x, y) => x * y % 2 + x * y % 3, (x, y) => (x * y % 2 + x * y % 3) % 2, (x, y) => ((x + y) % 2 + x * y % 3) % 2][k];
  const bit = []; let yuk = true;
  for (let r = n - 1; r > 0; r -= 2) { if (r === 6) r--; for (let d = 0; d < n; d++) for (const x of [r, r - 1]) { const y = yuk ? n - 1 - d : d; if (!f[y][x]) bit.push(m[y][x] ^ (mas(x, y) === 0 ? 1 : 0)); } yuk = !yuk; }
  const kod = []; for (let i = 0; i + 8 <= bit.length; i += 8) kod.push(parseInt(bit.slice(i, i + 8).join(''), 2));
  const ecc = [0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26][v], nb = [0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5][v], kisa = nb - kod.length % nb, uz = (kod.length / nb | 0) - ecc;
  const bl = Array.from({ length: nb }, () => []); let p = 0; for (let i = 0; i <= uz; i++) for (let b = 0; b < nb; b++) if (i < uz || b >= kisa) bl[b].push(kod[p++]);
  const d = bl.flat().map(x => x.toString(2).padStart(8, '0')).join(''); const uzB = v < 10 ? 8 : 16, L = parseInt(d.slice(4, 4 + uzB), 2);
  if (d.slice(0, 4) !== '0100') throw Error('bayt kipi değil'); const o = []; for (let i = 0; i < L; i++) o.push(parseInt(d.slice(4 + uzB + i * 8, 12 + uzB + i * 8), 2)); return Buffer.from(o).toString();
}
/// Tek Tuş'u deneme kipinde (ayrı veri klasörü) açar; ekrandaki kareyi okuyup adresi döndürür.
export async function tektusBaslat(temiz = true, sessiz = false) {
  if (process.env.TEKTUS_GIZLI !== '1' && !process.argv.includes('--canli')) throw Error('Bu test gerçek ekranı açar. Görünmeden: bash testler/gizli.sh <test>. Gerçek ekranda yalnız ekranın sahibi izin verince: --canli');
  hedefDerle(); mkdirSync(kok + 'testler/cikti', { recursive: true });
  if (await kapiAcik(47801)) throw Error('Tek Tuş zaten çalışıyor; önce DURDUR.bat');
  if (temiz) rmSync(kok + 'testler/cikti/veri', { recursive: true, force: true });
  const p = spawn(TEKTUS, sessiz ? ['/deneme', '/sessiz'] : ['/deneme'], { stdio: 'ignore' });
  for (let i = 0; i < 50 && !await kapiAcik(47801); i++) await bekle(100);
  return p;
}
/// Karedeki web adresi (telefon kamerasının gördüğü).
export async function qrAdres() { for (let i = 0; i < 12; i++) { try { return qrCoz(hedef('qr')); } catch (e) { if (i === 11) throw e; await bekle(400); } } }
/// Aynı bilgi, uygulamanın bağlantı biçiminde.
export async function qrOku() { for (let i = 0; i < 12; i++) { try { return 'tektus:e/' + qrCoz(hedef('qr')).split('/#')[1]; } catch (e) { if (i === 11) throw e; await bekle(400); } } }
/// Öykünücüde yazısı verilen düğmeye dokunur (ekran düzeni değişse de çalışır).
export function dugme(adb, yazi) { for (let i = 0; i < 4; i++) { adb('shell', 'rm', '-f', '/sdcard/d.xml'); if (/dumped/.test(adb('shell', 'uiautomator dump /sdcard/d.xml 2>&1 || true'))) break; } const x = adb('shell', 'cat', '/sdcard/d.xml'), d = [...x.matchAll(/<node [^>]*>/g)].map(m => m[0]).find(n => n.includes(`text="${yazi}"`) || n.includes(`content-desc="${yazi}"`)); if (!d) throw Error('düğme yok: ' + yazi + ' | ' + [...x.matchAll(/text="([^"]+)"/g)].map(m => m[1]).join(' / ')); const [, a, b, c, e] = d.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).map(Number); adb('shell', 'input', 'tap', '' + (a + c >> 1), '' + (b + e >> 1)); }
export const gizli = process.env.TEKTUS_GIZLI === '1';
export const tektusDurdur = () => { try { execFileSync(TEKTUS, ['/durdur', '/deneme'], { timeout: 9000 }); } catch { } };

export async function chrome({ w = 375, h = 812, dpr = 3 } = {}) {
  const prof = mkdtempSync(join(tmpdir(), 'tektus-chrome-'));
  const p = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + prof, '--no-first-run', '--no-default-browser-check', '--disable-extensions', '--disable-background-networking', '--disable-sync', '--ignore-certificate-errors', 'about:blank'], { stdio: ['ignore', 'ignore', 'pipe'] });
  const adres = await new Promise((ok, no) => { let b = ''; p.stderr.on('data', d => { b += d; const m = b.match(/ws:\/\/\S+/); if (m) ok(m[0]); }); setTimeout(() => no(Error('chrome açılmadı')), 15000); });
  const ws = new WebSocket(adres); await new Promise(r => ws.onopen = r);
  let no = 0; const bek = new Map(), dinle = [];
  ws.onmessage = e => { const j = JSON.parse(e.data); if (j.id) { const b = bek.get(j.id); bek.delete(j.id); j.error ? b[1](Error(j.error.message)) : b[0](j.result); } else dinle.forEach(f => f(j)); };
  const cdp = (method, params = {}, sessionId) => new Promise((a, b) => { bek.set(++no, [a, b]); ws.send(JSON.stringify({ id: no, method, params, sessionId })); });
  async function sayfa() {
    const { targetId } = await cdp('Target.createTarget', { url: 'about:blank' }), { sessionId } = await cdp('Target.attachToTarget', { targetId, flatten: true });
    const c = (m, a) => cdp(m, a, sessionId), konsol = [];
    dinle.push(j => { if (j.sessionId !== sessionId) return; if (j.method === 'Runtime.consoleAPICalled') konsol.push(j.params.args.map(a => a.value ?? a.description).join(' ')); if (j.method === 'Runtime.exceptionThrown') konsol.push('İSTİSNA ' + (j.params.exceptionDetails.exception?.description || j.params.exceptionDetails.text)); if (j.method === 'Log.entryAdded' && j.params.entry.level === 'error') konsol.push(j.params.entry.text); });
    await c('Page.enable'); await c('Runtime.enable'); await c('Log.enable');
    await c('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: dpr, mobile: true }); await c('Emulation.setTouchEmulationEnabled', { enabled: true, maxTouchPoints: 5 });
    await c('Emulation.setUserAgentOverride', { userAgent: 'Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0 Mobile Safari/537.36', platform: 'Linux armv81' });
    const js = async t => { const r = await c('Runtime.evaluate', { expression: t, awaitPromise: true, returnByValue: true }); if (r.exceptionDetails) throw Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text); return r.result.value; };
    const kosul = async (t, ms = 10000) => { const s = Date.now(); while (Date.now() - s < ms) { if (await js(t).catch(() => false)) return true; await bekle(60); } return false; };
    const dokun = (type, ...n) => c('Input.dispatchTouchEvent', { type, touchPoints: n.map(([x, y], id) => ({ x, y, id })) });
    const resim = async ad => { const { data } = await c('Page.captureScreenshot', { format: 'png' }); const { writeFileSync } = await import('node:fs'); writeFileSync(kok + 'testler/cikti/' + ad, Buffer.from(data, 'base64')); };
    return { c, js, kosul, dokun, resim, konsol, git: url => c('Page.navigate', { url }), kapat: () => cdp('Target.closeTarget', { targetId }) };
  }
  return { sayfa, kapat: async () => { try { await Promise.race([cdp('Browser.close'), bekle(2000)]); } catch { } ws.close(); await bekle(500); try { rmSync(prof, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }); } catch { } } };
}
