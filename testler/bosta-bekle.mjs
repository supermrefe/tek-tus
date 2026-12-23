// Bilgisayar en az 30 sn boşta kalana dek bekler (en çok 90 sn). Kullanılıyorsa çıkış kodu 3.
import { bekle, hedef, hedefDerle } from './ortak.mjs';
hedefDerle(); const b = Date.now(); let ms = 0;
while (Date.now() - b < 90000) { ms = +hedef('bosta'); if (ms > 30000) process.exit(0); await bekle(1500); }
console.log('bilgisayar kullanılıyor, boşta süre', ms, 'ms'); process.exit(3);
