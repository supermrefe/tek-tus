package tr.barlas.tektus;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import javax.net.ssl.*;

/** Denetim kanalı: parmak izi sabitlenmiş TLS üstünde küçük bir WebSocket istemcisi ve kimlik kanıtı. Android'e bağımlı değil. */
final class Baglanti implements Closeable {
    interface Imzaci { byte[] acik() throws Exception; byte[] imzala(byte[] m) throws Exception; }
    static final int KAPI = 47801;
    static final class Kapandi extends IOException { final int kod; final String neden; Kapandi(int k, String n) { super(k + " " + n); kod = k; neden = n; } }

    final SSLSocket s; final String adres; private final InputStream g; private final OutputStream c; private final byte[] iz;
    private final SecureRandom rast = new SecureRandom();
    String id, bilgisayar; List<String> adresler = new ArrayList<>();
    /** Son okunan ileti: metin ya da ikili. */
    static final class Ileti { String metin; byte[] ikili; }

    private Baglanti(SSLSocket s, String adres) throws Exception {
        this.s = s; this.adres = adres; g = new BufferedInputStream(s.getInputStream(), 65536); c = s.getOutputStream();
        iz = MessageDigest.getInstance("SHA-256").digest(s.getSession().getPeerCertificates()[0].getEncoded());
    }

    /** Bütün adresleri aynı anda dener, ilk bağlananı kullanır. Ev ağı, Tailscale'den az önce başlar. */
    static Baglanti yaris(List<String> adresler, byte[] pin, int ms) throws Exception {
        ExecutorService ex = Executors.newCachedThreadPool(); CompletionService<Baglanti> cs = new ExecutorCompletionService<>(ex); int n = 0; Exception son = new IOException("adres yok");
        for (String a : adresler) { final int gec = a.startsWith("100.") ? 300 : 0; n++; cs.submit(() -> { Thread.sleep(gec); return tek(a, pin, ms); }); }
        Baglanti b = null;
        try { for (int i = 0; i < n && b == null; i++) try { b = cs.take().get(); } catch (ExecutionException e) { son = (Exception) e.getCause(); } }
        finally {
            final int kalan = n; final Baglanti kazanan = b; ex.shutdown();
            Thread t = new Thread(() -> { for (int i = 0; i < kalan; i++) try { Future<Baglanti> f = cs.poll(ms + 1000, TimeUnit.MILLISECONDS); if (f == null) return; Baglanti x = f.get(); if (x != kazanan) x.close(); } catch (Exception e) { /* yarışı kaybeden */ } }); t.setDaemon(true); t.start();
        }
        if (b == null) throw son;
        return b;
    }
    private static Baglanti tek(String adres, byte[] pin, int ms) throws Exception {
        if (pin == null || pin.length != 16) throw new IOException("parmak izi yok"); // boş iz her sertifikaya uyardı
        Socket d = new Socket(); d.setTcpNoDelay(true); d.connect(new InetSocketAddress(adres, KAPI), ms); d.setSoTimeout(6000);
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
            SSLSocket s = (SSLSocket) x.getSocketFactory().createSocket(d, adres, KAPI, true); s.startHandshake();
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
        id = al(j, "id"); bilgisayar = al(j, "bilgisayar"); Matcher m = Pattern.compile("\"adresler\":\\[([^\\]]*)\\]").matcher(j);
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
