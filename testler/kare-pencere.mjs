// Bilgisayar penceresinin görüntüsü: bash testler/gizli.sh kare-pencere.mjs → testler/cikti/p-kare.png. ~5 sn
import { bekle, denetle, hedef, kok, qrAdres, sonuc, tektusBaslat, tektusDurdur } from './ortak.mjs';
await tektusBaslat(); try { denetle('Kare web adresi', /^http:\/\/[\d.]+:47801\/#[\w-]+$/.test(await qrAdres())); await bekle(500); hedef('pencere', kok + 'testler/cikti/p-kare.png'); } finally { tektusDurdur(); sonuc(); process.exit(); }
