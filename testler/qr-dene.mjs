// QR üreteci: her sürümde üret, bağımsız çözücüyle geri oku.
import { execFileSync } from 'node:child_process';
import { denetle, qrCoz, sonuc, TEKTUS } from './ortak.mjs';
for (const n of [10, 20, 40, 60, 80, 100, 120, 150, 180, 210]) { const t = 'https://pc.ornek.ts.net/#e=ğ'.padEnd(n, 'aZ9_-').slice(0, n); const m = execFileSync(TEKTUS, ['/qr', t], { encoding: 'utf8' }); denetle(`${n} harf, ${m.split('\n').length - 1} modül`, qrCoz(m) === t); }
sonuc();
