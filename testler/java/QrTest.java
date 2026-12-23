package tr.barlas.tektus;
import java.awt.*; import java.awt.geom.*; import java.awt.image.*; import java.util.*;
/** QR çözücüyü telefon kamerasına benzer görüntülerle sınar: eğim, perspektif, bulanıklık, gürültü, parlama. */
public class QrTest {
    public static void main(String[] a) throws Exception {
        Random r = new Random(7); int gecti = 0, top = 0; long sure = 0; String[] zor = {"düz", "eğik", "perspektif", "bulanık+gürültü", "parlama"};
        for (int z = 0; z < 5; z++) { int ok = 0, N = 12; for (int i = 0; i < N; i++) {
            byte[] b = new byte[33 + 4 * (1 + i % 3)]; r.nextBytes(b); String t = "tektus:e/" + Base64.getUrlEncoder().withoutPadding().encodeToString(b);
            Process p = new ProcessBuilder(a[0], "/qr", t).start(); String[] m = new String(p.getInputStream().readAllBytes()).trim().split("\\s+"); int n = m.length, W = 1280, H = 720; double k = 9 + r.nextDouble() * 5; if (z == 0) k = 10;
            double aci = z == 0 ? 0 : Math.toRadians(r.nextDouble() * 50 - 25 + (i % 4) * 90), px = z >= 2 ? (r.nextDouble() - .5) * .0009 : 0, py = z >= 2 ? (r.nextDouble() - .5) * .0009 : 0; byte[] g = new byte[W * H]; double cx = 640 + r.nextInt(80), cy = 360 + r.nextInt(40);
            for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { double s = 0; for (int q = 0; q < 4; q++) { double u = x + (q & 1) * .5 - cx, v = y + (q >> 1) * .5 - cy, d = 1 + px * u + py * v; u /= d; v /= d; double X = (Math.cos(aci) * u + Math.sin(aci) * v) / k + n / 2.0, Y = (-Math.sin(aci) * u + Math.cos(aci) * v) / k + n / 2.0; int ix = (int) Math.floor(X), iy = (int) Math.floor(Y); boolean kagit = X > -5 && Y > -5 && X < n + 5 && Y < n + 9; s += !kagit ? 60 + ((x / 23 + y / 31) % 3) * 40 : ix >= 0 && iy >= 0 && ix < n && iy < n && m[iy].charAt(ix) == '1' ? 35 : 225; } g[y * W + x] = (byte) (s / 4); }
            if (z >= 3) { for (int t2 = 0; t2 < 2; t2++) { byte[] h = g.clone(); for (int y = 1; y < H - 1; y++) for (int x = 1; x < W - 1; x++) { int s = 0; for (int e = -1; e <= 1; e++) for (int f = -1; f <= 1; f++) s += h[(y + e) * W + x + f] & 255; g[y * W + x] = (byte) (s / 9); } } for (int q = 0; q < g.length; q++) g[q] = (byte) Math.max(0, Math.min(255, (g[q] & 255) + r.nextGaussian() * 12)); }
            if (z == 4) for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { double e = 90 * Math.exp(-((x - 760.) * (x - 760) + (y - 300.) * (y - 300)) / 30000); g[y * W + x] = (byte) Math.min(255, (g[y * W + x] & 255) + e); }
            long t0 = System.nanoTime(); String s = QrCoz.coz(g, W, H, W); sure += System.nanoTime() - t0; if (t.equals(s)) ok++; else if (s != null) System.out.println("YANLIŞ OKUDU"); }
            System.out.println((ok >= N * .8 ? "GEÇTİ  " : "KALDI  ") + zor[z] + " " + ok + "/" + N); gecti += ok; top += N; }
        System.out.println(gecti + "/" + top + ", kare başına " + sure / top / 1000000 + " ms"); if (gecti < top * .85) System.exit(1);
    }
}
