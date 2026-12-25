// Açılıştan görüntüye süre, iki koşulda: adres aynı / bilgisayarın adresi değişmiş (kayıtlı adres eski). Öykünücü ve APK hazır olmalı: bash testler/gizli.sh baglan.mjs. ~50 sn
import { execFileSync } from 'node:child_process'; import { writeFileSync } from 'node:fs'; import { bekle, denetle, dugme, kok, qrOku, sonuc, tektusBaslat, tektusDurdur } from './ortak.mjs';
const ADB = process.env.LOCALAPPDATA + '/Android/Sdk/platform-tools/adb.exe', P = 'tr.barlas.tektus', adb = (...a) => execFileSync(ADB, ['-e', ...a], { encoding: 'utf8', maxBuffer: 5e7 }), AY = `/data/data/${P}/shared_prefs/tektus.xml`;
const resim = ad => writeFileSync(kok + 'testler/cikti/' + ad, execFileSync(ADB, ['-e', 'exec-out', 'screencap', '-p'], { maxBuffer: 5e7 }));
/// Uygulama açılışı → çözücünün ilk kareyle açılması, cihazın kendi saatiyle (ms); süre dolarsa null.
async function ac(sinir) { adb('shell', 'am', 'force-stop', P); await bekle(700); adb('logcat', '-c'); adb('shell', 'am', 'start', '-n', P + '/.Ana'); const s = Date.now(); while (Date.now() - s < sinir) { const l = adb('logcat', '-d', '-v', 'epoch'), z = l.split('\n').find(x => /tektus.*çözücü \S/.test(x) && !/Exception/.test(x)), a = l.split('\n').find(x => /ActivityTaskManager: START.*tektus/.test(x)); if (z && a) return Math.round((parseFloat(z) - parseFloat(a)) * 1000); await bekle(150); } return null; }
const orta = l => l.sort((a, b) => a - b)[l.length >> 1]; await tektusBaslat();
try {
  adb('root'); await bekle(1500); adb('wait-for-device'); adb('shell', 'settings', 'put', 'secure', 'immersive_mode_confirmations', 'confirmed'); adb('shell', 'pm', 'clear', P); adb('shell', 'am', 'start', '-n', P + '/.Ana'); await bekle(2000);
  const qr = await qrOku(); adb('shell', `am start -a android.intent.action.VIEW -d '${qr}' ${P}`); await bekle(1500); dugme(adb, 'Bağlan'); for (let i = 0; i < 40 && !/name="id"/.test(adb('shell', `cat ${AY} 2>/dev/null || true`)); i++) await bekle(200);
  const ayar = adb('shell', 'cat', AY); denetle('Eşleşti', /name="id"/.test(ayar), (ayar.match(/name="adres">([^<]*)/) || [])[1]);
  const ayni = []; for (let i = 0; i < 7; i++) ayni.push(await ac(9000)); denetle('Adres aynı: açılış → ilk kare', !ayni.includes(null), 'ortanca ' + orta([...ayni]) + ' ms (' + ayni.join(' ') + ')');
  const eski = []; for (let i = 0; i < 8; i++) { adb('shell', 'am', 'force-stop', P); await bekle(500); adb('shell', `sed -i 's#name="adres">[^<]*#name="adres">10.0.2.${40 + 25 * i}#' ${AY}`); eski.push(await ac(12000)); if (!i) { await bekle(600); resim('b-eski-adres.png'); } if (eski.at(-1) === null) break; }
  denetle('Bilgisayarın adresi değişmiş: kendisi buluyor', !eski.includes(null), eski.includes(null) ? '12 sn\'de bulamadı' : 'ortanca ' + orta([...eski]) + ' ms (' + eski.join(' ') + ')');
} catch (e) { denetle('Beklenmeyen hata yok', false, e.stack); } finally { tektusDurdur(); sonuc(); process.exit(); }
