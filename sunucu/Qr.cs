using System;
using System.Collections.Generic;
using System.Text;

namespace TekTus {
    /// Küçük QR üreteci: bayt kipi, M düzeyi, sürüm 1–10 (213 bayta kadar). Doğrulama: testler/qr-dene.mjs.
    static class Qr {
        static readonly int[] Ecc = { 0, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26 }, Blok = { 0, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5 };
        static int HamModul(int v) {
            int r = (16 * v + 128) * v + 64;
            if (v >= 2) { int a = v / 7 + 2; r -= (25 * a - 10) * a - 55; if (v >= 7) r -= 36; }
            return r;
        }
        static int VeriBayt(int v) { return HamModul(v) / 8 - Ecc[v] * Blok[v]; }

        public static bool[,] Uret(string metin, int maske = -1) {
            byte[] d = Encoding.UTF8.GetBytes(metin); int v = 1;
            while (v <= 10 && 4 + (v < 10 ? 8 : 16) + d.Length * 8 > VeriBayt(v) * 8) v++;
            if (v > 10) throw new ArgumentException("QR için uzun metin");
            var bit = new List<bool>();
            Action<int, int> ek = (x, n) => { for (int i = n - 1; i >= 0; i--) bit.Add((x >> i & 1) != 0); };
            ek(4, 4); ek(d.Length, v < 10 ? 8 : 16); foreach (byte b in d) ek(b, 8);
            int kap = VeriBayt(v) * 8;
            ek(0, Math.Min(4, kap - bit.Count)); ek(0, (8 - bit.Count % 8) % 8);
            for (int p = 0xEC; bit.Count < kap; p ^= 0xEC ^ 0x11) ek(p, 8);
            var veri = new byte[kap / 8]; for (int i = 0; i < bit.Count; i++) if (bit[i]) veri[i >> 3] |= (byte)(128 >> (i & 7));
            return Ciz(v, Karistir(v, veri), maske);
        }
        static byte Carp(int x, int y) { int z = 0; for (int i = 7; i >= 0; i--) { z = z << 1 ^ (z >> 7) * 0x11D; z ^= (y >> i & 1) * x; } return (byte)z; }
        static byte[] Karistir(int v, byte[] veri) {
            int nb = Blok[v], el = Ecc[v], ham = HamModul(v) / 8, kisa = nb - ham % nb, kb = ham / nb;
            var bol = new byte[el]; bol[el - 1] = 1; int kok = 1;
            for (int i = 0; i < el; i++) { for (int j = 0; j < el; j++) { bol[j] = Carp(bol[j], kok); if (j + 1 < el) bol[j] ^= bol[j + 1]; } kok = Carp(kok, 2); }
            var bloklar = new List<byte[]>();
            for (int i = 0, k = 0; i < nb; i++) {
                int n = kb - el + (i < kisa ? 0 : 1); var b = new byte[kb + 1];
                Array.Copy(veri, k, b, 0, n); k += n;
                var kalan = new byte[el];
                for (int q = 0; q < n; q++) { byte f = (byte)(b[q] ^ kalan[0]); Array.Copy(kalan, 1, kalan, 0, el - 1); kalan[el - 1] = 0; for (int j = 0; j < el; j++) kalan[j] ^= Carp(bol[j], f); }
                Array.Copy(kalan, 0, b, kb + 1 - el, el); bloklar.Add(b);
            }
            var s = new List<byte>();
            for (int i = 0; i <= kb; i++) for (int j = 0; j < nb; j++) if (i != kb - el || j >= kisa) s.Add(bloklar[j][i]);
            return s.ToArray();
        }
        static bool[,] Ciz(int v, byte[] kod, int istenen) {
            int n = v * 4 + 17; var m = new bool[n, n]; var f = new bool[n, n]; // [y,x]
            Action<int, int, bool> koy = (x, y, b) => { m[y, x] = b; f[y, x] = true; };
            for (int i = 0; i < n; i++) { koy(6, i, i % 2 == 0); koy(i, 6, i % 2 == 0); }
            foreach (var o in new[] { new[] { 3, 3 }, new[] { n - 4, 3 }, new[] { 3, n - 4 } })
                for (int dy = -4; dy <= 4; dy++) for (int dx = -4; dx <= 4; dx++) {
                    int x = o[0] + dx, y = o[1] + dy, u = Math.Max(Math.Abs(dx), Math.Abs(dy));
                    if (x >= 0 && y >= 0 && x < n && y < n) koy(x, y, u != 2 && u != 4);
                }
            if (v > 1) {
                int a = v / 7 + 2, adim = (v * 4 + a * 2 + 1) / (a * 2 - 2) * 2; var yer = new int[a]; yer[0] = 6;
                for (int i = a - 1, p = v * 4 + 10; i >= 1; i--, p -= adim) yer[i] = p;
                for (int i = 0; i < a; i++) for (int j = 0; j < a; j++) {
                    if (i == 0 && j == 0 || i == 0 && j == a - 1 || i == a - 1 && j == 0) continue;
                    for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) koy(yer[i] + dx, yer[j] + dy, Math.Max(Math.Abs(dx), Math.Abs(dy)) != 1);
                }
            }
            Bicim(koy, n, 0);
            if (v >= 7) { int r = v; for (int i = 0; i < 12; i++) r = r << 1 ^ (r >> 11) * 0x1F25; int b = v << 12 | r; for (int i = 0; i < 18; i++) { bool k = (b >> i & 1) != 0; koy(n - 11 + i % 3, i / 3, k); koy(i / 3, n - 11 + i % 3, k); } }
            int t = 0;
            for (int sag = n - 1; sag >= 1; sag -= 2) {
                if (sag == 6) sag = 5;
                for (int d = 0; d < n; d++) for (int j = 0; j < 2; j++) {
                    int x = sag - j; bool yukari = (sag + 1 & 2) == 0; int y = yukari ? n - 1 - d : d;
                    if (!f[y, x] && t < kod.Length * 8) { m[y, x] = (kod[t >> 3] >> (7 - (t & 7)) & 1) != 0; t++; }
                }
            }
            bool[,] iyi = null; long enAz = long.MaxValue;
            for (int k = 0; k < 8; k++) {
                if (istenen >= 0 && k != istenen) continue;
                var c = (bool[,])m.Clone();
                for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (!f[y, x]) c[y, x] ^= Maske(k, x, y);
                Bicim((x, y, b) => c[y, x] = b, n, k);
                long ceza = Ceza(c, n); if (ceza < enAz) { enAz = ceza; iyi = c; }
            }
            return iyi;
        }
        static bool Maske(int k, int x, int y) {
            switch (k) {
                case 0: return (x + y) % 2 == 0; case 1: return y % 2 == 0; case 2: return x % 3 == 0; case 3: return (x + y) % 3 == 0;
                case 4: return (x / 3 + y / 2) % 2 == 0; case 5: return x * y % 2 + x * y % 3 == 0;
                case 6: return (x * y % 2 + x * y % 3) % 2 == 0; default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
            }
        }
        static void Bicim(Action<int, int, bool> koy, int n, int k) {
            int r = k; for (int i = 0; i < 10; i++) r = r << 1 ^ (r >> 9) * 0x537; int b = (k << 10 | r) ^ 0x5412; // M düzeyi = 00
            Func<int, bool> g = i => (b >> i & 1) != 0;
            for (int i = 0; i <= 5; i++) koy(8, i, g(i));
            koy(8, 7, g(6)); koy(8, 8, g(7)); koy(7, 8, g(8));
            for (int i = 9; i < 15; i++) koy(14 - i, 8, g(i));
            for (int i = 0; i < 8; i++) koy(n - 1 - i, 8, g(i));
            for (int i = 8; i < 15; i++) koy(8, n - 15 + i, g(i));
            koy(8, n - 8, true);
        }
        static long Ceza(bool[,] c, int n) {
            long p = 0; int koyu = 0;
            for (int e = 0; e < 2; e++) for (int i = 0; i < n; i++) for (int j = 0, u = 0; j < n; j++) {
                bool b = e == 0 ? c[i, j] : c[j, i], o = j > 0 && (e == 0 ? c[i, j - 1] : c[j - 1, i]) == b;
                u = o ? u + 1 : 1; if (u == 5) p += 3; else if (u > 5) p++;
            }
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
                if (c[y, x]) koyu++;
                if (x + 1 < n && y + 1 < n && c[y, x] == c[y, x + 1] && c[y, x] == c[y + 1, x] && c[y, x] == c[y + 1, x + 1]) p += 3;
            }
            return p + Math.Abs(koyu * 20 - n * n * 10) / (n * n) * 10;
        }
    }
}
