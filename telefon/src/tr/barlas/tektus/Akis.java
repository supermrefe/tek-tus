package tr.barlas.tektus;

import java.net.*;
import java.nio.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;

/** Şifreli UDP akışının telefon ucu: kareleri toplar, kaybı FEC ile onarır, olmazsa yeniden ister. Android'e bağımlı değil. */
final class Akis {
    interface Dinleyici { void kare(byte[] d, int n, boolean anahtar, int w, int h, long yakalamaUs, boolean hevc); void ses(byte[] d, int o, int n); void titresim(int kol, int buyuk, int kucuk); }
    static final int PARCA = 1152, BAS = 31;
    private final DatagramSocket s; private final InetSocketAddress pc; private final int sid; private final SecretKeySpec anahtar; private final Dinleyici d;
    private Cipher coz, sar; private long sayac; private volatile boolean dur; private Thread is, yoklayici;
    /** Testte yapay kayıp: 0–1. */ double kayipOrani; private final Random zar = new Random(1); /** Testte Wi-Fi duraklaması: 150 ms'de bir (50 ms'den uzunsa 4 sn'de bir) bu kadar ms alım yok. */ int takilmaMs; private long sonTakilma; /** Testte dar hat: Mbit/sn; fazlası alma kuyruğunda birikir. */ int hatMbit; private long hatBos;

    // ölçümler
    volatile long fark; volatile int rttUs = 50000; private long farkRtt = Long.MAX_VALUE, farkZaman;
    volatile int kareSay, atilanSay, onarilanSay, istenenSay; volatile long baytSay, agToplamUs; private long enAz = Long.MAX_VALUE, enAzYeni = Long.MAX_VALUE, enAzZaman;
    private long raporSon, gelenPaket, gecBorc; volatile int kayipSay; private int fAtilan; private long fTop, fN; volatile long sonPaket;

    static long us() { return System.nanoTime() / 1000; }
    Akis(String adres, int kapi, int oturum, byte[] k, Dinleyici d) throws Exception { this(adres, kapi, oturum, k, d, null); }
    Akis(String adres, int kapi, int oturum, byte[] k, Dinleyici d, Baglanti.Yol yol) throws Exception {
        this.d = d; sid = oturum; pc = new InetSocketAddress(adres, kapi); anahtar = new SecretKeySpec(k, "AES"); coz = Cipher.getInstance("AES/GCM/NoPadding"); sar = Cipher.getInstance("AES/GCM/NoPadding");
        s = new DatagramSocket(); if (yol != null && Baglanti.yerelMi(adres)) yol.bagla(s); s.connect(pc); s.setReceiveBufferSize(4 << 20); try { s.setTrafficClass(0xB8); } catch (SocketException e) { /* öncelik verilemedi */ }
    }
    void basla() {
        sonPaket = us();
        is = new Thread(this::al, "akis"); is.setPriority(Thread.MAX_PRIORITY); is.start();
        yoklayici = new Thread(() -> { for (int i = 0; !dur; i++) { yokla(); if (i % 3 == 0) geriBildir(); try { Thread.sleep(i < 20 ? 25 : 34); } catch (InterruptedException e) { return; } } }, "yokla"); yoklayici.start();
    }
    void bitir() { dur = true; s.close(); if (yoklayici != null) yoklayici.interrupt(); }

    synchronized void yolla(byte[] g) {
        try {
            byte[] p = new byte[12 + g.length + 16]; ByteBuffer b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN); b.putInt(sid).putLong(++sayac); byte[] iv = new byte[12]; iv[0] = 2; System.arraycopy(p, 4, iv, 4, 8);
            sar.init(Cipher.ENCRYPT_MODE, anahtar, new GCMParameterSpec(128, iv)); sar.updateAAD(p, 0, 12); sar.doFinal(g, 0, g.length, p, 12);
            s.send(new DatagramPacket(p, p.length));
        } catch (Exception e) { /* kapanıyor ya da ağ anlık yok; yineleniyor */ }
    }
    private static ByteBuffer yeni(int n) { return ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN); }
    private int yokNo; private void yokla() { if (yokNo++ < 20 || yokNo % 8 == 0) yolla(yeni(9).put((byte) 10).putLong(us()).array()); }
    private int kolNo; void kol(int i, int dugme, int lt, int rt, int lx, int ly, int rx, int ry) { yolla(yeni(18).put((byte) 11).put((byte) i).putInt(++kolNo).putShort((short) dugme).put((byte) lt).put((byte) rt).putShort((short) lx).putShort((short) ly).putShort((short) rx).putShort((short) ry).array()); }
    void kolGitti(int i) { byte[] b = {15, (byte) i}; yolla(b); yolla(b); }
    void anahtarIste() { yolla(new byte[]{14}); }
    private void geriBildir() {
        int a, k, t, b; synchronized (kilit) {
            // Kayıp, bilgisayarın verdiği paket numaralarındaki boşluktur. Geç gelen paket kayıp sayılmaz: Wi-Fi paketleri zaten kümeler hâlinde getirir.
            long yok = enSon - raporSon - gelenPaket + gecBorc; a = (int) Math.min(65535, gelenPaket); raporSon = enSon; gelenPaket = 0; gecBorc = Math.min(0, yok); k = (int) Math.max(0, Math.min(65535, yok)); kayipSay += k; t = fAtilan; b = fN > 0 && enAz < Long.MAX_VALUE ? (int) Math.max(0, Math.min(30000, (fTop / fN - enAz) / 1000)) : bekleyen ? 65535 : 0; fAtilan = 0; fTop = fN = 0; }
        yolla(yeni(9).put((byte) 13).putShort((short) a).putShort((short) k).putShort((short) t).putShort((short) b).array());
    }
    private final Object kilit = new Object();

    // ---- kare toplama ----
    private static final class Kare { int no, veri, grup, uz, w, h, bayrak, gelen, onarilan; long an, gon, ilk, sonPaket, sonIstek; byte[] b; boolean[] var, esVar; byte[][] es; boolean tamam; }
    private final TreeMap<Integer, Kare> acik = new TreeMap<>(); private int sonraki; private boolean anahtarBekle = true; private long sonAnahtarIstegi, bosluktan; private volatile boolean bekleyen;

    private final long[] gorulen = new long[1024]; private volatile long enSon;
    private void al() {
        byte[] t = new byte[2048], c = new byte[2048], iv = new byte[12]; iv[0] = 1; DatagramPacket p = new DatagramPacket(t, t.length); int sure = -1;
        while (!dur) {
            try {
                int is = acik.isEmpty() ? 100 : 3; if (is != sure) s.setSoTimeout(sure = is);
                if (takilmaMs > 0 && us() - sonTakilma > (takilmaMs > 50 ? 4000000 : 150000)) { Thread.sleep(takilmaMs); sonTakilma = us(); } p.setLength(t.length); s.receive(p); int n = p.getLength(); if (n < 29) continue; if (hatMbit > 0) { hatBos = Math.max(hatBos, us() - 2000) + n * 8L / hatMbit; while (us() < hatBos) Thread.onSpinWait(); } if (kayipOrani > 0 && zar.nextDouble() < kayipOrani) continue;
                System.arraycopy(t, 4, iv, 4, 8); coz.init(Cipher.DECRYPT_MODE, anahtar, new GCMParameterSpec(128, iv)); coz.updateAAD(t, 0, 12); int m = coz.doFinal(t, 12, n - 12, c, 0);
                long sy = ByteBuffer.wrap(t, 4, 8).order(ByteOrder.LITTLE_ENDIAN).getLong(); int y = (int) (sy & 1023); if (sy <= enSon - 1024 || gorulen[y] == sy) continue; gorulen[y] = sy; synchronized (kilit) { if (enSon == 0) raporSon = sy - 1; enSon = Math.max(enSon, sy); gelenPaket++; } // yakalanıp yeniden gönderilen paket
                sonPaket = us(); baytSay += n; isle(c, m);
            } catch (SocketTimeoutException e) { /* denetime geç */ }
            catch (InterruptedException e) { return; }
            catch (java.security.GeneralSecurityException e) { continue; }
            catch (PortUnreachableException e) { continue; }
            catch (java.io.IOException e) { if (dur) return; try { Thread.sleep(5); } catch (InterruptedException x) { return; } }
            denetle();
        }
    }
    private void isle(byte[] c, int m) {
        ByteBuffer b = ByteBuffer.wrap(c, 0, m).order(ByteOrder.LITTLE_ENDIAN);
        switch (c[0]) {
            case 1: if (m > BAS) video(b, c, m); break;
            case 2: if (m > 13) d.ses(c, 13, m - 13); break;
            case 3: if (m == 8) d.titresim(c[1], c[2] & 255, c[3] & 255); break;
            case 4: if (m == 17) { long t = b.getLong(1), z = b.getLong(9), s = us(), r = s - t; if (r < 0 || r > 5000000) break; rttUs = (int) (rttUs * .8 + r * .2); if (r <= farkRtt || s - farkZaman > 15000000) { farkRtt = r; farkZaman = s; fark = z - (t + r / 2); } } break;
        }
    }
    private void video(ByteBuffer b, byte[] c, int m) {
        int no = b.getInt(1), i = b.getShort(5) & 0xffff, veri = b.getShort(7) & 0xffff, grup = b.get(9) & 255, bay = b.get(10), uz = b.getInt(15); long s = us();
        if (veri == 0 || grup == 0 || uz <= 0 || (uz + PARCA - 1) / PARCA != veri || uz > 8000000 || (!anahtarBekle && no - sonraki < 0) || (anahtarBekle && (bay & 1) == 0)) return;
        Kare k = acik.get(no);
        if (k == null) { if (acik.size() > 24) acik.pollFirstEntry(); k = new Kare(); k.no = no; k.veri = veri; k.grup = grup; k.uz = uz; k.w = b.getShort(11) & 0xffff; k.h = b.getShort(13) & 0xffff; k.bayrak = bay; k.an = b.getLong(19); k.gon = k.an + b.getInt(27); k.ilk = s; k.b = new byte[veri * PARCA]; k.var = new boolean[veri]; k.es = new byte[grup][]; acik.put(no, k); }
        if (k.tamam || k.veri != veri || k.grup != grup) return; k.sonPaket = s; int g;
        if ((bay & 4) != 0) { if (i >= grup || k.es[i] != null) return; k.es[i] = Arrays.copyOfRange(c, BAS, BAS + PARCA); g = i; }
        else { if (i >= veri || k.var[i]) return; System.arraycopy(c, BAS, k.b, i * PARCA, Math.min(PARCA, m - BAS)); k.var[i] = true; k.gelen++; g = i % grup; }
        if (k.es[g] != null) { int yok = -1, say = 0; for (int x = g; x < veri; x += grup) if (!k.var[x]) { yok = x; say++; } if (say == 1) { byte[] e = k.es[g]; for (int x = g; x < veri; x += grup) if (x != yok) for (int q = 0, o = x * PARCA; q < PARCA; q++) e[q] ^= k.b[o + q]; System.arraycopy(e, 0, k.b, yok * PARCA, PARCA); k.var[yok] = true; k.gelen++; k.onarilan++; onarilanSay++; } }
        if (k.gelen == veri) { k.tamam = true; sirala(); }
    }
    private void sirala() {
        // Sıradaki kare hazırsa ver; daha yeni bir anahtar kare hazırsa doğrudan ona atla.
        for (Kare k : acik.descendingMap().values()) if (k.tamam && (k.bayrak & 1) != 0 && (anahtarBekle || k.no - sonraki > 0)) { anahtarBekle = false; sonraki = k.no; break; }
        if (anahtarBekle) return;
        while (!acik.isEmpty() && acik.firstKey() - sonraki < 0) acik.pollFirstEntry();
        Kare k; while ((k = acik.get(sonraki)) != null && k.tamam) {
            acik.remove(sonraki); sonraki++; bosluktan = 0; long s = us(), g = s + fark - k.gon; kareSay++; agToplamUs += g;
            synchronized (kilit) { fTop += g; fN++; if (s - enAzZaman > 10000000) { enAz = enAzYeni; enAzYeni = Long.MAX_VALUE; enAzZaman = s; } enAz = Math.min(enAz, g); enAzYeni = Math.min(enAzYeni, g); }
            d.kare(k.b, k.uz, (k.bayrak & 1) != 0, k.w, k.h, k.an, (k.bayrak & 2) != 0);
        }
    }
    private void denetle() {
        long s = us(); bekleyen = !acik.isEmpty();
        if (anahtarBekle) { if (s - sonAnahtarIstegi > 100000 + rttUs) { sonAnahtarIstegi = s; anahtarIste(); } }
        if (acik.isEmpty()) return;
        Kare k = anahtarBekle ? acik.firstEntry().getValue() : acik.get(sonraki); boolean yeniVar = !acik.isEmpty() && acik.lastKey() - (k == null ? sonraki : k.no) > 0;
        if (k == null && !yeniVar) return; if (k != null && k.tamam) return;
        if (bosluktan == 0) bosluktan = k == null ? s : k.sonPaket;
        long bek = k == null ? s - bosluktan : s - k.sonPaket;
        if (bek < (yeniVar ? 3000 : 8000)) return;
        long ist = k == null ? sonBosIstek : k.sonIstek;
        if (s - ist > Math.max(5000, rttUs * 5L / 4)) {
            ByteBuffer b = yeni(6 + 128); b.put((byte) 12).putInt(k == null ? sonraki : k.no).put((byte) 0); int n = 0;
            if (k == null) for (; n < 48; n++) b.putShort((short) n); else for (int i = 0; i < k.veri && n < 64; i++) if (!k.var[i]) { b.putShort((short) i); n++; }
            b.put(5, (byte) n); yolla(Arrays.copyOf(b.array(), 6 + 2 * n)); istenenSay += n; if (k == null) sonBosIstek = s; else k.sonIstek = s;
        }
        if (s - bosluktan > 40000 + 3L * rttUs) { atilanSay++; synchronized (kilit) { fAtilan++; } anahtarBekle = true; bosluktan = 0; acik.clear(); sonAnahtarIstegi = s; anahtarIste(); }
    }
    private long sonBosIstek;
}
