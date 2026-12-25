package tr.barlas.tektus;

import java.io.*;
import java.net.*;
import java.nio.channels.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.*;
import javax.net.ssl.*;

/** Denetim kanalı: parmak izi sabitlenmiş TLS üstünde küçük bir WebSocket istemcisi ve kimlik kanıtı. Android'e bağımlı değil. */
final class Baglanti implements Closeable {
    interface Imzaci { byte[] acik() throws Exception; byte[] imzala(byte[] m) throws Exception; }
    static final int KAPI = 47801;
    static final class Kapandi extends IOException { final int kod; final String neden; Kapandi(int k, String n) { super(k + " " + n); kod = k; neden = n; } }

    final SSLSocket s; final String adres; private final InputStream g; private final OutputStream c; private final byte[] iz;
    private final SecureRandom rast = new SecureRandom();
    String id, bilgisayar, apk; List<String> adresler = new ArrayList<>();
    /** Son okunan ileti: metin ya da ikili. */
    static final class Ileti { String metin; byte[] ikili; }

    private Baglanti(SSLSocket s, String adres) throws Exception {
        this.s = s; this.adres = adres; g = new BufferedInputStream(s.getInputStream(), 65536); c = s.getOutputStream();
        iz = MessageDigest.getInstance("SHA-256").digest(s.getSession().getPeerCertificates()[0].getEncoded());
    }

    /** Telefonun yerel ağ kartı. Ev adresleri doğrudan bu karttan denenir: açık bir VPN ya da mobil veri araya girmez. */
    interface Yol { /** Bu karttaki IPv4 adresimiz. */ String ip(); void bagla(Socket s) throws IOException; void bagla(DatagramSocket s) throws IOException; }

    private static int[] sayi(String a) { String[] p = a.split("\\."); if (p.length != 4) return null; int[] n = new int[4]; try { for (int i = 0; i < 4; i++) { n[i] = Integer.parseInt(p[i]); if (n[i] < 0 || n[i] > 255) return null; } } catch (NumberFormatException e) { return null; } return n; }
    /** Ev ağı adresi mi (RFC 1918)? Tailscale 100.64/10 kullanır. */
    static boolean yerelMi(String a) { int[] n = sayi(a); return n != null && (n[0] == 10 || n[0] == 192 && n[1] == 168 || n[0] == 172 && n[1] >= 16 && n[1] < 32); }
    static boolean disMi(String a) { int[] n = sayi(a); return n != null && n[0] == 100 && n[1] >= 64 && n[1] < 128; }
    private static String ag(String a) { return a.substring(0, a.lastIndexOf('.') + 1); }
    /** Telefon, bilgisayarın daha önce görüldüğü adres aralığında mı? Yaygın aralıklar (192.168.1.x) başka yerde de çıkabilir; o yüzden kesin kanıt değildir ve arama seyrek yapılır. */
    static boolean evdeMi(String ip, List<String> adresler) { if (ip == null || !yerelMi(ip)) return false; for (String a : adresler) if (yerelMi(a) && ag(a).equals(ag(ip))) return true; return false; }

    static Baglanti yaris(List<String> adresler, byte[] pin, int ms) throws Exception { return yaris(adresler, pin, ms, null, true); }
    /**
     * Bilinen adresleri aynı anda dener, ilk bağlananı kullanır. Ev ağındaysak ve bilgisayar hemen yanıt vermezse adresi değişmiş
     * olabilir (modem yeniden dağıtır): aynı ağda bizim kapımız açık olan aranır. Bulunan da parmak izinden geçer. Tailscale evde en son denenir.
     */
    static Baglanti yaris(List<String> adresler, byte[] pin, int ms, Yol yol, boolean aramali) throws Exception {
        final boolean evde = yol != null && evdeMi(yol.ip(), adresler); final AtomicBoolean bitti = new AtomicBoolean(); final long t0 = System.nanoTime();
        ExecutorService ex = Executors.newCachedThreadPool(); CompletionService<Baglanti> cs = new ExecutorCompletionService<>(ex); int n = 0; Exception son = new IOException("adres yok");
        for (String a : adresler) { final int gec = !disMi(a) ? 0 : evde ? 1500 : yol == null ? 300 : 0; n++; cs.submit(() -> { Thread.sleep(gec); if (bitti.get()) throw new IOException("gerek kalmadı"); return tek(a, pin, ms, yol); }); }
        if (aramali && yol != null && yol.ip() != null) { n++; cs.submit(() -> { Thread.sleep(150); return ara(yol, adresler, pin, bitti); }); }
        Baglanti b = null;
        try { for (int i = 0; i < n && b == null; i++) try { b = cs.take().get(); } catch (ExecutionException e) { son = (Exception) e.getCause(); } }
        finally {
            bitti.set(true); final int kalan = n; final Baglanti kazanan = b; ex.shutdown();
            Thread t = new Thread(() -> { for (int i = 0; i < kalan; i++) try { Future<Baglanti> f = cs.poll(ms + 3000, TimeUnit.MILLISECONDS); if (f == null) return; Baglanti x = f.get(); if (x != kazanan) x.close(); } catch (Exception e) { /* yarışı kaybeden */ } }); t.setDaemon(true); t.start();
        }
        if (b == null) throw son;
        b.sureMs = (int) ((System.nanoTime() - t0) / 1000000); return b;
    }
    int sureMs;

    /** Aynı ağdaki (en çok 254) adreste kapımızı yoklar; eski adrese yakın olandan başlar. Yalnız doğru sertifikayı gösteren kabul edilir. */
    private static Baglanti ara(Yol yol, List<String> bilinen, byte[] pin, AtomicBoolean bitti) throws Exception {
        final String on = ag(yol.ip()); int m = 100; for (String a : bilinen) if (yerelMi(a) && ag(a).equals(on)) { m = sayi(a)[3]; break; } final int merkez = m;
        List<Integer> sira = new ArrayList<>(); for (int i = 1; i < 255; i++) if (!bilinen.contains(on + i) && !yol.ip().equals(on + i)) sira.add(i); sira.sort(Comparator.comparingInt(i -> Math.abs(i - merkez)));
        Selector sec = Selector.open(); int k = 0; long t0 = System.nanoTime(), dalga = 0;
        try {
            while (!bitti.get()) {
                long t = (System.nanoTime() - t0) / 1000000; if (t > 2600 || k == sira.size() && sec.keys().isEmpty()) break;
                if (k < sira.size() && t >= dalga) { dalga = t + 25; for (int j = 0; j < 32 && k < sira.size(); j++, k++) { SocketChannel c = SocketChannel.open(); try { c.configureBlocking(false); yol.bagla(c.socket()); String h = on + sira.get(k); if (c.connect(new InetSocketAddress(InetAddress.getByName(h), KAPI))) c.close(); else c.register(sec, SelectionKey.OP_CONNECT, h); } catch (IOException e) { c.close(); } } }
                sec.select(15);
                for (Iterator<SelectionKey> i = sec.selectedKeys().iterator(); i.hasNext(); ) {
                    SelectionKey x = i.next(); i.remove(); SocketChannel c = (SocketChannel) x.channel(); String h = (String) x.attachment(); boolean acik = false; try { acik = c.finishConnect(); } catch (IOException e) { /* o adreste biz yokuz */ } x.cancel(); c.close();
                    for (int j = 0; acik && j < 2 && !bitti.get(); j++) try { return tek(h, pin, 1500, yol); } catch (SSLException | SocketTimeoutException e) { break; /* başka bir bilgisayar ya da sessiz bir aygıt */ } catch (IOException e) { /* anlık kopma: bir kez daha */ }
                }
            }
        } finally { for (SelectionKey x : sec.keys()) try { x.channel().close(); } catch (IOException e) { /* kapanıyor */ } sec.close(); }
        throw new IOException("bu ağda yok");
    }
    private static Baglanti tek(String adres, byte[] pin, int ms, Yol yol) throws Exception {
        if (pin == null || pin.length != 16) throw new IOException("parmak izi yok"); // boş iz her sertifikaya uyardı
        Socket d = new Socket(); d.setTcpNoDelay(true); if (yol != null && yerelMi(adres)) yol.bagla(d); d.connect(new InetSocketAddress(adres, KAPI), ms); d.setSoTimeout(Math.min(6000, ms + 500));
        try {
            SSLContext x = SSLContext.getInstance("TLS");
            x.init(null, new TrustManager[]{new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] z, String t) throws CertificateException { throw new CertificateException(); }
                public void checkServerTrusted(X509Certificate[] z, String t) throws CertificateException {
                    // Kuruma değil, bilgisayar ekranından okunan parmak izine güvenilir.
                    try { if (!MessageDigest.isEqual(pin, Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(z[0].getEncoded()), pin.length))) throw new CertificateException("parmak izi farklı"); }
                    catch (NoSuchAlgorithmException e) { throw new CertificateException(e); }
                }
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            }}, null);
            SSLSocket s = (SSLSocket) x.getSocketFactory().createSocket(d, adres, KAPI, true); s.startHandshake(); s.setSoTimeout(6000);
            return new Baglanti(s, adres);
        } catch (Exception e) { d.close(); throw e; }
    }

    static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    static String al(String j, String k) { Matcher m = Pattern.compile("\"" + k + "\":(?:\"([^\"]*)\"|(-?\\d+))").matcher(j); return m.find() ? m.group(1) != null ? m.group(1) : m.group(2) : null; }

    /** belirtec null değilse eşleşir, yoksa kayıtlı kimlikle girer. */
    void gir(Imzaci im, String kimlik, String belirtec, String ad) throws Exception {
        byte[] a = new byte[16]; rast.nextBytes(a);
        c.write(("GET /ws HTTP/1.1\r\nHost: " + adres + ":" + KAPI + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nOrigin: tektus://app\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Key: " + Base64.getEncoder().encodeToString(a) + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII)); c.flush();
        StringBuilder b = new StringBuilder(); while (b.length() < 4096 && b.indexOf("\r\n\r\n") < 0) { int x = g.read(); if (x < 0) throw new EOFException(); b.append((char) x); }
        if (!b.toString().startsWith("HTTP/1.1 101")) throw new IOException("sunucu kabul etmedi");
        String soru = al(oku().metin, "n"); StringBuilder h = new StringBuilder(); for (byte x : iz) h.append(String.format("%02x", x));
        if (belirtec != null) metin("{\"t\":\"eslestir\",\"belirtec\":\"" + belirtec + "\",\"anahtar\":\"" + b64(im.acik()) + "\",\"ad\":\"" + ad.replaceAll("[^\\p{L}\\p{N} .-]", "") + "\",\"imza\":\"" + b64(im.imzala(("TekTus2|eslestir|" + h + "|" + soru + "|" + belirtec).getBytes(StandardCharsets.UTF_8))) + "\"}");
        else metin("{\"t\":\"giris\",\"id\":\"" + kimlik + "\",\"imza\":\"" + b64(im.imzala(("TekTus2|giris|" + h + "|" + soru).getBytes(StandardCharsets.UTF_8))) + "\"}");
        String j = oku().metin; if (j == null || !"tamam".equals(al(j, "t"))) throw new IOException("beklenmeyen yanıt");
        id = al(j, "id"); bilgisayar = al(j, "bilgisayar"); apk = al(j, "apk"); Matcher m = Pattern.compile("\"adresler\":\\[([^\\]]*)\\]").matcher(j);
        if (m.find()) for (String x : m.group(1).split(",")) { String y = x.replace("\"", "").trim(); if (y.matches("[\\d.]{7,15}")) adresler.add(y); }
    }
    private void tam(byte[] b, int n) throws IOException { int o = 0; while (o < n) { int r = g.read(b, o, n - o); if (r < 0) throw new EOFException(); o += r; } }
    Ileti oku() throws IOException {
        byte[] h = new byte[8];
        while (true) {
            tam(h, 2); int op = h[0] & 15; long n = h[1] & 127;
            if (n == 126) { tam(h, 2); n = (h[0] & 255) << 8 | h[1] & 255; } else if (n == 127) { tam(h, 8); n = 0; for (int i = 0; i < 8; i++) n = n << 8 | h[i] & 255; }
            if (n < 0 || n > 4000000) throw new IOException("uzun ileti");
            byte[] d = new byte[(int) n]; tam(d, d.length); Ileti i = new Ileti();
            if (op == 1) { i.metin = new String(d, StandardCharsets.UTF_8); return i; }
            if (op == 2) { i.ikili = d; return i; }
            if (op == 8) throw new Kapandi(d.length >= 2 ? (d[0] & 255) << 8 | d[1] & 255 : 1005, d.length > 2 ? new String(d, 2, d.length - 2, StandardCharsets.UTF_8) : "");
        }
    }
    void metin(String t) throws IOException { cerceve(1, t.getBytes(StandardCharsets.UTF_8)); }
    void ikili(byte[] b) throws IOException { cerceve(2, b); }
    private synchronized void cerceve(int op, byte[] d) throws IOException {
        int hb = d.length < 126 ? 2 : 4; if (d.length > 65535) throw new IOException("uzun"); byte[] f = new byte[hb + 4 + d.length], m = new byte[4]; rast.nextBytes(m);
        f[0] = (byte) (0x80 | op); if (hb == 2) f[1] = (byte) (0x80 | d.length); else { f[1] = (byte) (0x80 | 126); f[2] = (byte) (d.length >> 8); f[3] = (byte) d.length; }
        System.arraycopy(m, 0, f, hb, 4); for (int i = 0; i < d.length; i++) f[hb + 4 + i] = (byte) (d[i] ^ m[i & 3]);
        c.write(f); c.flush();
    }
    public void close() { try { s.close(); } catch (IOException e) { /* zaten kapalı */ } }
}
