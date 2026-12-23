// Motoru tek başına çalıştırır: kare geliyor mu, kaç ms sürüyor, H.264 geçerli mi. Girdi göndermez.
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { writeFileSync, mkdirSync } from 'node:fs';
const kok = fileURLToPath(new URL('..', import.meta.url));
if (!process.argv.includes('--canli')) { console.log('Bu test gerçek ekranı yakalar: yalnız ekranın sahibi izin verince --canli ile.'); process.exit(2); }
const m = spawn(kok + 'bin-yeni/TekTusMotor.exe', [], { stdio: ['pipe', 'pipe', 'inherit'] });
const yolla = (t, b = Buffer.alloc(0)) => { const h = Buffer.alloc(5); h.writeUInt32LE(b.length + 1); h[4] = t; m.stdin.write(Buffer.concat([h, b])); };
const ayar = (mon, h, fps, br) => { const b = Buffer.alloc(8); b[0] = mon; b.writeUInt16LE(h, 1); b[3] = fps; b.writeUInt32LE(br, 4); yolla(1, b); };
let tampon = Buffer.alloc(0), n = 0, bayt = 0, sure = [], h264 = [], ilk = 0; const t0 = performance.now();
m.stdout.on('data', d => {
  tampon = Buffer.concat([tampon, d]);
  while (tampon.length >= 4) {
    const l = tampon.readUInt32LE(0); if (tampon.length < 4 + l) break;
    const p = tampon.subarray(4, 4 + l); tampon = tampon.subarray(4 + l);
    if (p[0] === 1) {
      if (!ilk) { ilk = performance.now() - t0; console.log('ilk kare', ilk.toFixed(0), 'ms anahtar', p[1], p.readUInt16LE(6) + 'x' + p.readUInt16LE(8), 'nal', p.subarray(26, 60).toString('hex')); }
      n++; bayt += l; h264.push(Buffer.from(p.subarray(26)));
      sure.push(Number(p.readBigInt64LE(18) - p.readBigInt64LE(10)) / 1000);
      const a = Buffer.alloc(4); a.writeUInt32LE(p.readUInt32LE(2)); yolla(2, a);
    } else if (p[0] >= 4) console.log({ 4: 'bilgi', 5: 'durum', 6: 'gunluk' }[p[0]], p.subarray(1).toString());
    else if (p[0] === 3) console.log('imlec sekli', p.readUInt16LE(1), p.readUInt16LE(3));
  }
});
setTimeout(() => ayar(0, 1080, 60, 8e6), 3000);
setTimeout(() => {
  sure.sort((a, b) => a - b);
  console.log({ kare: n, MB: (bayt / 1e6).toFixed(2), kodlama_ms_orta: sure[sure.length >> 1], p95: sure[(sure.length * .95) | 0] });
  mkdirSync(kok + 'testler/cikti', { recursive: true }); writeFileSync(kok + 'testler/cikti/motor.h264', Buffer.concat(h264));
  m.stdin.end();
}, 6000);
m.on('exit', c => console.log('motor cikis', c));
