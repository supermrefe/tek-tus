package tr.barlas.tektus;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Kamera görüntüsünden QR çözer (M düzeyi, bayt kipi, sürüm 1–10: bilgisayardaki Tek Tuş penceresinin ürettiği tür). */
final class QrCoz {
    private static final int[] ECC = {0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26}, BLOK = {0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5};
    private final int w, h; private final boolean[] k; // koyu mu
    private static final class N { double x, y, m; int say = 1; N(double x, double y, double m) { this.x = x; this.y = y; this.m = m; } }

    static String coz(byte[] gri, int w, int h, int satir) {
        for (int pay : new int[]{10, 3, 22}) { try { String s = new QrCoz(gri, w, h, satir, pay).bul(); if (s != null) return s; } catch (RuntimeException e) { /* bu eşikle olmadı */ } }
        return null;
    }
    private QrCoz(byte[] g, int w, int h, int satir, int pay) {
        this.w = w; this.h = h; k = new boolean[w * h]; int[] t = new int[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) for (int x = 0, a = 0; x < w; x++) { a += g[y * satir + x] & 255; t[(y + 1) * (w + 1) + x + 1] = t[y * (w + 1) + x + 1] + a; }
        int r = Math.max(8, Math.min(w, h) / 12); // yerel ortalama eşiği: ekran parlaması ve gölgeye dayanıklı
        for (int y = 0; y < h; y++) { int y0 = Math.max(0, y - r), y1 = Math.min(h, y + r + 1); for (int x = 0; x < w; x++) { int x0 = Math.max(0, x - r), x1 = Math.min(w, x + r + 1); int s = t[y1 * (w + 1) + x1] - t[y0 * (w + 1) + x1] - t[y1 * (w + 1) + x0] + t[y0 * (w + 1) + x0]; k[y * w + x] = (g[y * satir + x] & 255) * (y1 - y0) * (x1 - x0) < s - pay * (y1 - y0) * (x1 - x0); } }
    }
    private boolean p(int x, int y) { return x >= 0 && y >= 0 && x < w && y < h && k[y * w + x]; }

    private static boolean oran(int[] a) { int t = 0; for (int x : a) { if (x == 0) return false; t += x; } if (t < 7) return false; double m = t / 7.0, s = m * .6; return Math.abs(a[0] - m) < s && Math.abs(a[1] - m) < s && Math.abs(a[2] - 3 * m) < 2.2 * s && Math.abs(a[3] - m) < s && Math.abs(a[4] - m) < s; }
    /** (x,y) merkezinden (dx,dy) doğrultusunda 1:1:3:1:1 arar; {merkez kayması, modül} ya da null. */
    private double[] capraz(double x, double y, int dx, int dy) {
        int cx = (int) x, cy = (int) y; if (!p(cx, cy)) return null; int[] a = new int[5]; int i = 0, sinir = Math.max(w, h);
        int d = 0; while (p(cx - d * dx, cy - d * dy) && d < sinir) { a[2]++; d++; } int e = d; while (!p(cx - e * dx, cy - e * dy) && e < sinir) { a[1]++; e++; } if (e >= sinir) return null; while (p(cx - e * dx, cy - e * dy)) { a[0]++; e++; }
        int f = 1; while (p(cx + f * dx, cy + f * dy) && f < sinir) { a[2]++; f++; } int o = f; while (!p(cx + o * dx, cy + o * dy) && o < sinir) { a[3]++; o++; } if (o >= sinir) return null; while (p(cx + o * dx, cy + o * dy)) { a[4]++; o++; }
        if (!oran(a)) return null; return new double[]{(f - d) / 2.0, (a[0] + a[1] + a[2] + a[3] + a[4]) / 7.0};
    }
    private String bul() {
        List<N> l = new ArrayList<>();
        for (int y = 2; y < h; y += 2) { int[] a = new int[5]; int x0 = 0; boolean son = false; // koşu uzunlukları
            for (int x = 0; x <= w; x++) { boolean v = x < w && k[y * w + x]; if (v == son && x < w) continue; int u = x - x0; x0 = x; a[0] = a[1]; a[1] = a[2]; a[2] = a[3]; a[3] = a[4]; a[4] = u; boolean koyu = son; son = v;
                if (koyu && oran(a)) { double cx = x - a[4] - a[3] - a[2] / 2.0; double[] d = capraz(cx, y, 0, 1); if (d == null) continue; double cy = y + d[0]; double[] q = capraz(cx, cy, 1, 0); if (q == null) continue; cx += q[0]; double m = (d[1] + q[1]) / 2; if (d[1] > 2.5 * q[1] || q[1] > 2.5 * d[1]) continue;
                    boolean ek = false; for (N n : l) if (Math.hypot(n.x - cx, n.y - cy) < 4 * n.m && Math.abs(n.m - m) < n.m) { n.x = (n.x * n.say + cx) / (n.say + 1); n.y = (n.y * n.say + cy) / (n.say + 1); n.m = (n.m * n.say + m) / (n.say + 1); n.say++; ek = true; break; } if (!ek) l.add(new N(cx, cy, m)); } } }
        l.removeIf(n -> n.say < 2); l.sort((a, b) -> b.say - a.say); if (l.size() > 12) l = l.subList(0, 12);
        List<double[]> uc = new ArrayList<>(); // {hata, a, b, c}: b köşe
        for (int b = 0; b < l.size(); b++) for (int a = 0; a < l.size(); a++) for (int c = a + 1; c < l.size(); c++) { if (a == b || c == b) continue; N A = l.get(a), B = l.get(b), C = l.get(c); double u = Math.hypot(A.x - B.x, A.y - B.y), v = Math.hypot(C.x - B.x, C.y - B.y), z = Math.hypot(A.x - C.x, A.y - C.y), m = (A.m + B.m + C.m) / 3; if (u < 10 * m || v < 10 * m) continue; double hata = Math.abs(u - v) / (u + v) + Math.abs(z * z - u * u - v * v) / (z * z) + (Math.abs(A.m - m) + Math.abs(B.m - m) + Math.abs(C.m - m)) / m; if (hata < 1.2) uc.add(new double[]{hata, a, b, c}); }
        uc.sort(Comparator.comparingDouble(x -> x[0]));
        for (int i = 0; i < Math.min(6, uc.size()); i++) { N A = l.get((int) uc.get(i)[1]), B = l.get((int) uc.get(i)[2]), C = l.get((int) uc.get(i)[3]); if ((A.x - B.x) * (C.y - B.y) - (A.y - B.y) * (C.x - B.x) < 0) { N t = A; A = C; C = t; } String s = dene(B, A, C); if (s != null) return s; }
        return null;
    }
    private String dene(N sol, N sag, N alt) {
        double m = (sol.m + sag.m + alt.m) / 3, d = (Math.hypot(sag.x - sol.x, sag.y - sol.y) + Math.hypot(alt.x - sol.x, alt.y - sol.y)) / 2 / m + 7; int v0 = (int) Math.round((d - 17) / 4);
        for (int f : new int[]{0, 1, -1, 2, -2}) { int v = v0 + f; if (v < 1 || v > 10) continue; int n = 4 * v + 17; double[] ax = {(sag.x - sol.x) / (n - 7), (sag.y - sol.y) / (n - 7)}, ay = {(alt.x - sol.x) / (n - 7), (alt.y - sol.y) / (n - 7)}; List<double[]> aday = new ArrayList<>();
            if (v > 1) { double bx = sol.x + (ax[0] + ay[0]) * (n - 10), by = sol.y + (ax[1] + ay[1]) * (n - 10); // sağ alttaki küçük kare: perspektifi verir
                for (double u = -7; u <= 7; u += .34) for (double t = -7; t <= 7; t += .34) { double cx = bx + ax[0] * u + ay[0] * t, cy = by + ax[1] * u + ay[1] * t; int puan = 0; for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) if (p((int) (cx + ax[0] * j + ay[0] * i), (int) (cy + ax[1] * j + ay[1] * i)) == (Math.max(Math.abs(i), Math.abs(j)) != 1)) puan++; if (puan >= 21) aday.add(new double[]{puan * 100 - Math.hypot(u, t), cx, cy}); }
                aday.sort((a, b) -> Double.compare(b[0], a[0])); if (aday.size() > 10) aday = new ArrayList<>(aday.subList(0, 10)); }
            aday.add(null);
            for (double[] a : aday) { double[] H = a != null ? donusum(n, sol, sag, alt, a[1], a[2], n - 6.5) : donusum(n, sol, sag, alt, sag.x + alt.x - sol.x, sag.y + alt.y - sol.y, n - 3.5); if (H == null) continue; try { String s = oku(H, v, n); if (s != null) return s; } catch (RuntimeException e) { /* bozuk örnekleme */ } } }
        return null;
    }
    private static double[] donusum(int n, N a, N b, N c, double dx, double dy, double u) {
        double[][] s = {{3.5, 3.5, a.x, a.y}, {n - 3.5, 3.5, b.x, b.y}, {3.5, n - 3.5, c.x, c.y}, {u, u, dx, dy}}, M = new double[8][9];
        for (int i = 0; i < 4; i++) { double x = s[i][0], y = s[i][1], X = s[i][2], Y = s[i][3]; M[2 * i] = new double[]{x, y, 1, 0, 0, 0, -x * X, -y * X, X}; M[2 * i + 1] = new double[]{0, 0, 0, x, y, 1, -x * Y, -y * Y, Y}; }
        for (int i = 0; i < 8; i++) { int e = i; for (int r = i; r < 8; r++) if (Math.abs(M[r][i]) > Math.abs(M[e][i])) e = r; double[] t = M[i]; M[i] = M[e]; M[e] = t; if (Math.abs(M[i][i]) < 1e-9) return null; for (int r = 0; r < 8; r++) if (r != i) { double f = M[r][i] / M[i][i]; for (int j = i; j < 9; j++) M[r][j] -= f * M[i][j]; } }
        double[] H = new double[8]; for (int i = 0; i < 8; i++) H[i] = M[i][8] / M[i][i]; return H;
    }
    private String oku(double[] H, int v, int n) {
        boolean[][] m = new boolean[n][n]; for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) { double a = x + .5, b = y + .5, z = H[6] * a + H[7] * b + 1; int px = (int) ((H[0] * a + H[1] * b + H[2]) / z), py = (int) ((H[3] * a + H[4] * b + H[5]) / z), s = 0; for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) if (p(px + j, py + i)) s += i == 0 && j == 0 ? 2 : 1; m[y][x] = s >= 5; }
        int f1 = 0, f2 = 0; for (int i = 0; i < 15; i++) { boolean a = i < 6 ? m[i][8] : i == 6 ? m[7][8] : i == 7 ? m[8][8] : i == 8 ? m[8][7] : m[8][14 - i], b = i < 8 ? m[8][n - 1 - i] : m[n - 15 + i][8]; if (a) f1 |= 1 << i; if (b) f2 |= 1 << i; }
        int mas = -1, en = 5; for (int q = 0; q < 8; q++) { int r = q; for (int i = 0; i < 10; i++) r = r << 1 ^ (r >> 9) * 0x537; int b = (q << 10 | r) ^ 0x5412; int u = Math.min(Integer.bitCount(b ^ f1), Integer.bitCount(b ^ f2)); if (u < en) { en = u; mas = q; } } if (mas < 0) return null;
        boolean[][] f = new boolean[n][n]; dol(f, 0, 0, 9, 9); dol(f, n - 8, 0, 8, 9); dol(f, 0, n - 8, 9, 8); dol(f, 6, 0, 1, n); dol(f, 0, 6, n, 1); if (v >= 7) { dol(f, n - 11, 0, 3, 6); dol(f, 0, n - 11, 6, 3); }
        if (v > 1) { int a = v / 7 + 2, adim = (v * 4 + a * 2 + 1) / (a * 2 - 2) * 2; int[] yer = new int[a]; yer[0] = 6; for (int i = a - 1, q = v * 4 + 10; i >= 1; i--, q -= adim) yer[i] = q; for (int i = 0; i < a; i++) for (int j = 0; j < a; j++) if (!(i == 0 && j == 0 || i == 0 && j == a - 1 || i == a - 1 && j == 0)) dol(f, yer[i] - 2, yer[j] - 2, 5, 5); }
        int ham = 0; for (boolean[] r : f) for (boolean x : r) if (!x) ham++; ham /= 8; int[] kod = new int[ham]; int t = 0;
        for (int sag = n - 1; sag >= 1; sag -= 2) { if (sag == 6) sag = 5; for (int d = 0; d < n; d++) for (int j = 0; j < 2; j++) { int x = sag - j, y = (sag + 1 & 2) == 0 ? n - 1 - d : d; if (f[y][x] || t >= ham * 8) continue; if (m[y][x] ^ maske(mas, x, y)) kod[t >> 3] |= 128 >> (t & 7); t++; } }
        int nb = BLOK[v], el = ECC[v], kisa = nb - ham % nb, uz = ham / nb - el; int[][] b = new int[nb][]; for (int i = 0; i < nb; i++) b[i] = new int[uz + (i < kisa ? 0 : 1) + el]; int q = 0;
        for (int i = 0; i <= uz; i++) for (int j = 0; j < nb; j++) if (i < uz || j >= kisa) b[j][i] = kod[q++]; for (int i = 0; i < el; i++) for (int j = 0; j < nb; j++) b[j][b[j].length - el + i] = kod[q++];
        StringBuilder bit = new StringBuilder(); for (int[] x : b) { if (!onar(x, el)) return null; for (int i = 0; i < x.length - el; i++) for (int j = 7; j >= 0; j--) bit.append(x[i] >> j & 1); }
        if (!bit.substring(0, 4).equals("0100")) return null; int ub = v < 10 ? 8 : 16, L = Integer.parseInt(bit.substring(4, 4 + ub), 2); byte[] o = new byte[L]; for (int i = 0; i < L; i++) o[i] = (byte) Integer.parseInt(bit.substring(4 + ub + i * 8, 12 + ub + i * 8), 2); return new String(o, StandardCharsets.UTF_8);
    }
    private static void dol(boolean[][] f, int x, int y, int a, int b) { for (int i = y; i < y + b; i++) for (int j = x; j < x + a; j++) f[i][j] = true; }
    private static boolean maske(int k, int x, int y) { switch (k) { case 0: return (x + y) % 2 == 0; case 1: return y % 2 == 0; case 2: return x % 3 == 0; case 3: return (x + y) % 3 == 0; case 4: return (x / 3 + y / 2) % 2 == 0; case 5: return x * y % 2 + x * y % 3 == 0; case 6: return (x * y % 2 + x * y % 3) % 2 == 0; default: return ((x + y) % 2 + x * y % 3) % 2 == 0; } }

    // ---- Reed–Solomon (GF 256, 0x11D) ----
    private static final int[] US = new int[512], LG = new int[256]; static { int x = 1; for (int i = 0; i < 255; i++) { US[i] = US[i + 255] = x; LG[x] = i; x = x << 1 ^ (x >> 7) * 0x11D; } }
    private static int c(int a, int b) { return a == 0 || b == 0 ? 0 : US[LG[a] + LG[b]]; } private static int bol(int a, int b) { return a == 0 ? 0 : US[LG[a] + 255 - LG[b]]; }
    static boolean onar(int[] d, int el) {
        int n = d.length; int[] S = new int[el]; boolean temiz = true; for (int i = 0; i < el; i++) { int s = 0; for (int x : d) s = c(s, US[i]) ^ x; S[i] = s; temiz &= s == 0; } if (temiz) return true;
        int[] C = new int[el + 1], B = new int[el + 1]; C[0] = B[0] = 1; int L = 0, m = 1, b = 1; // Berlekamp–Massey
        for (int i = 0; i < el; i++) { int e = S[i]; for (int j = 1; j <= L; j++) e ^= c(C[j], S[i - j]); if (e == 0) { m++; continue; } int[] T = C.clone(); int k = bol(e, b); for (int j = 0; j + m <= el; j++) C[j + m] ^= c(k, B[j]); if (2 * L <= i) { L = i + 1 - L; B = T; b = e; m = 1; } else m++; }
        if (L * 2 > el) return false; int[] O = new int[el]; for (int i = 0; i < el; i++) for (int j = 0; j <= Math.min(i, L); j++) O[i] ^= c(S[i - j], C[j]); int bulunan = 0;
        for (int i = 0; i < n; i++) { int z = US[(255 - (n - 1 - i) % 255) % 255], v = 0, u = 1; for (int j = 0; j <= L; j++) { v ^= c(C[j], u); u = c(u, z); } if (v != 0) continue; bulunan++; int pay = 0, bolen = 0; u = 1; for (int j = 0; j < el; j++) { pay ^= c(O[j], u); u = c(u, z); } for (int j = 1; j <= L; j += 2) { int g = 1; for (int q = 0; q < j - 1; q++) g = c(g, z); bolen ^= c(C[j], g); } if (bolen == 0) return false; d[i] ^= c(bol(pay, bolen), US[(n - 1 - i) % 255]); }
        if (bulunan != L) return false; for (int i = 0; i < el; i++) { int s = 0; for (int x : d) s = c(s, US[i]) ^ x; if (s != 0) return false; } return true;
    }
}
