using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;

namespace TekTus {
    /// Bir telefon bağlantısı: önce kimlik (meydan okuma + imza), sonra motorla telefon arasında denetim kanalı.
    /// Görüntü, ses ve oyun kolu bu kanaldan değil, anahtarı burada verilen şifreli UDP'den akar.
    class Oturum {
        static readonly object Kilit = new object();
        static Oturum etkin;
        public static event Action Degisti;
        public static event Action<Cihaz> Eslesti;
        public static string EtkinAd { get { lock (Kilit) return etkin?.cihaz.Ad; } }

        readonly Ws ws; readonly Sunucu sunucu; readonly string yerel, adres; readonly Action kimlikTamam;
        Cihaz cihaz; Process motor; Stream motorGiris; readonly object motorYaz = new object(); volatile bool bitti;
        byte[] udp; long oturumNo;

        public Oturum(Ws ws, Sunucu sunucu, string yerel, string adres, Action kimlikTamam) { this.ws = ws; this.sunucu = sunucu; this.yerel = yerel; this.adres = adres; this.kimlikTamam = kimlikTamam; }

        void Kes(int kod, string neden) { ws.Kapat(kod, neden); MotorKapat(); }
        public static void HepsiniKes(string neden) { Oturum o; lock (Kilit) o = etkin; o?.Kes(4003, neden); }
        public static void AdresKapandi(string ip) { Oturum o; lock (Kilit) o = etkin; if (o != null && o.yerel == ip) ThreadPool.QueueUserWorkItem(_ => o.Kes(4003, "ag")); }

        static Dictionary<string, object> Json(byte[] b) {
            try { return new JavaScriptSerializer { MaxJsonLength = 8192, RecursionLimit = 4 }.DeserializeObject(Encoding.UTF8.GetString(b)) as Dictionary<string, object>; }
            catch (ArgumentException) { return null; } catch (InvalidOperationException) { return null; }
        }
        static string Al(Dictionary<string, object> j, string k) { object v; return j != null && j.TryGetValue(k, out v) ? v as string : null; }
        static int Sayi(Dictionary<string, object> j, string k, int yok, int az, int cok) { object v; int x = j.TryGetValue(k, out v) && v is int ? (int)v : yok; return Math.Max(az, Math.Min(cok, x)); }
        static bool Evet(Dictionary<string, object> j, string k) { object v; return j.TryGetValue(k, out v) && v is bool && (bool)v; }
        static string Yaz(object o) { return new JavaScriptSerializer().Serialize(o); }
        static string Temiz(string s, int n) { return new string((s ?? "").Where(c => char.IsLetterOrDigit(c) || " .-_()".IndexOf(c) >= 0).Take(n).ToArray()).Trim(); }

        public void Yurut() {
            if (!Kimlik()) return;
            kimlikTamam();
            Oturum eski;
            lock (Kilit) {
                if (Kasa.Bul(cihaz.Id) == null) { ws.Kapat(4001, "taninmiyor"); return; } // kimlik doğrulanırken "unut" denmiş olabilir
                eski = etkin; etkin = this;
            }
            var sure = Stopwatch.StartNew();
            try {
                eski?.Kes(4002, "devralindi"); // eskinin motoru kapanmadan yenisi açılmaz: basılı tuş ve sanal kol kalmasın
                Kasa.Goruldu(cihaz);
                Kasa.Gunluk("BAĞLANDI  " + cihaz.Ad + " (" + cihaz.Id.Substring(0, 8) + ") " + adres + (adres.StartsWith("100.") ? " Tailscale" : " ev ağı"));
                Degisti?.Invoke();
                string apkAd; int apkKod = Apk.Kod(out apkAd); ws.Metin(Yaz(new { t = "tamam", id = cihaz.Id, bilgisayar = Environment.MachineName, adresler = sunucu.Adresler(), apk = apkKod }));
                ws.ZamanAsimi = 8000; // telefon saniyede bir yoklar
                Dongu();
            } finally {
                bitti = true; MotorKapat();
                lock (Kilit) if (etkin == this) etkin = null;
                Kasa.Gunluk("AYRILDI   " + cihaz.Ad + " (" + cihaz.Id.Substring(0, 8) + ") süre " + sure.Elapsed.ToString(@"hh\:mm\:ss"));
                Degisti?.Invoke();
            }
        }

        // ---------- kimlik ----------
        bool Kimlik() {
            var n = new byte[32]; using (var r = RandomNumberGenerator.Create()) r.GetBytes(n);
            string soru = Eslestirme.Kod(n), kanal = string.Concat(Kasa.ParmakIzi().Select(x => x.ToString("x2")));
            ws.Metin(Yaz(new { t = "soru", n = soru }));
            bool metin; var g = ws.Oku(out metin); if (g == null) return false;
            var j = metin ? Json(g) : null; string tur = Al(j, "t");
            // İmza, sunucunun sertifikasını da kapsar: araya giren biri başka sertifikayla aldığı imzayı buraya taşıyamaz.
            if (tur == "giris") {
                var c = Kasa.Bul(Al(j, "id") ?? "");
                if (c != null && Dogrula(Convert.FromBase64String(c.Anahtar), "TekTus2|giris|" + kanal + "|" + soru, Al(j, "imza"))) { cihaz = c; Fren.Temiz(adres); return true; }
                return Red("taninmiyor", 4001);
            }
            if (tur == "eslestir") {
                if (Fren.Kapali(adres)) return Red("bekle", 4004);
                byte[] anahtar = Eslestirme.Coz(Al(j, "anahtar")); string b = Al(j, "belirtec") ?? "";
                if (!Dogrula(anahtar, "TekTus2|eslestir|" + kanal + "|" + soru + "|" + b, Al(j, "imza"))) return Red("imza", 4001); // önce imza: bozuk istek belirteci harcamasın
                if (!Eslestirme.Kullan(b)) return Red("belirtec", 4004);
                string id; using (var h = SHA256.Create()) id = string.Concat(h.ComputeHash(anahtar).Take(16).Select(x => x.ToString("x2")));
                string ad = Temiz(Al(j, "ad"), 32);
                cihaz = new Cihaz { Id = id, Ad = ad == "" ? "Telefon" : ad, Anahtar = Convert.ToBase64String(anahtar), Eklendi = Kasa.Simdi() };
                Kasa.Ekle(cihaz); Fren.Temiz(adres);
                Kasa.Gunluk("EŞLEŞTİ   " + cihaz.Ad + " (" + id.Substring(0, 8) + ") " + adres);
                Eslesti?.Invoke(cihaz);
                return true;
            }
            return Red("bicim", 4001);
        }
        bool Red(string neden, int kod) { Fren.Hata(adres); Fren.Yaz(adres, "REDDEDİLDİ (" + neden + ") " + adres); Thread.Sleep(300); ws.Kapat(kod, neden); Thread.Sleep(200); return false; }
        static bool Dogrula(byte[] acik, string ileti, string imza) {
            byte[] i = Eslestirme.Coz(imza);
            if (acik == null || acik.Length != 65 || acik[0] != 4 || i.Length != 64) return false;
            try {
                var p = new ECParameters { Curve = ECCurve.NamedCurves.nistP256, Q = new ECPoint { X = acik.Skip(1).Take(32).ToArray(), Y = acik.Skip(33).ToArray() } };
                using (var k = ECDsa.Create(p)) return k.VerifyData(Encoding.UTF8.GetBytes(ileti), i, HashAlgorithmName.SHA256);
            } catch (CryptographicException) { return false; }
        }

        // ---------- motor ----------
        void MotorAc(bool hevc, bool ses) {
            var p = new Process { StartInfo = new ProcessStartInfo(Path.Combine(Kasa.Bin, "TekTusMotor.exe")) { UseShellExecute = false, CreateNoWindow = true, RedirectStandardInput = true, RedirectStandardOutput = true } };
            udp = new byte[16]; var no = new byte[4]; using (var r = RandomNumberGenerator.Create()) { r.GetBytes(udp); r.GetBytes(no); }
            oturumNo = BitConverter.ToUInt32(no, 0);
            lock (motorYaz) { if (ws.Kapali) return; p.Start(); motor = p; motorGiris = p.StandardInput.BaseStream; }
            new Thread(() => MotorOku(p)) { IsBackground = true }.Start();
            var m = new byte[33]; m[0] = 20; Buffer.BlockCopy(udp, 0, m, 1, 16); Buffer.BlockCopy(no, 0, m, 17, 4); Buffer.BlockCopy(IPAddress.Parse(yerel).GetAddressBytes(), 0, m, 21, 4);
            Buffer.BlockCopy(BitConverter.GetBytes((ushort)Sunucu.UdpKapi), 0, m, 25, 2); m[27] = (byte)(hevc ? 1 : 0); m[28] = (byte)(ses ? 1 : 0); Buffer.BlockCopy(IPAddress.Parse(adres).GetAddressBytes(), 0, m, 29, 4); // akış yalnız bu telefonun adresine gider
            MotoraYaz(m); Array.Clear(m, 0, m.Length);
        }
        void MotorKapat() {
            Process p; lock (motorYaz) { p = motor; motor = null; try { motorGiris?.Close(); } catch (IOException) { } motorGiris = null; }
            if (p == null) return;
            if (!p.WaitForExit(3000)) try { p.Kill(); } catch (InvalidOperationException) { } catch (System.ComponentModel.Win32Exception) { }
            p.Dispose();
        }
        void MotoraYaz(byte[] g) {
            var m = new byte[4 + g.Length]; Buffer.BlockCopy(BitConverter.GetBytes(g.Length), 0, m, 0, 4); Buffer.BlockCopy(g, 0, m, 4, g.Length);
            lock (motorYaz) { if (motorGiris == null || ws.Kapali) return; try { motorGiris.Write(m, 0, m.Length); motorGiris.Flush(); } catch (IOException) { } catch (ObjectDisposedException) { } }
        }
        static bool Tam(Stream s, byte[] b, int n) { int o = 0; while (o < n) { int r = s.Read(b, o, n - o); if (r <= 0) return false; o += r; } return true; }
        void MotorOku(Process p) {
            var b4 = new byte[4]; var s = p.StandardOutput.BaseStream;
            try {
                while (!bitti && Tam(s, b4, 4)) {
                    int n = BitConverter.ToInt32(b4, 0); if (n < 1 || n > 4000000) break;
                    var m = new byte[n]; if (!Tam(s, m, n)) break;
                    if (m[0] == 6) Kasa.Gunluk("motor: " + Encoding.UTF8.GetString(m, 1, n - 1));
                    else if (m[0] == 7) { ws.Metin(Yaz(new { t = "udp", kapi = Sunucu.UdpKapi, oturum = oturumNo, anahtar = Convert.ToBase64String(udp) })); Array.Clear(udp, 0, 16); }
                    else if (m[0] == 8) Kasa.Olcum("PC", Encoding.UTF8.GetString(m, 1, n - 1));
                    else if (m[0] >= 2 && m[0] <= 5) ws.Gonder(2, m, 0, n);
                }
            } catch (Exception e) when (e is IOException || e is ObjectDisposedException || e is InvalidOperationException) { ws.Dispose(); return; }
            bool bizim; lock (motorYaz) bizim = motor == p;
            if (!bitti && bizim) { Kasa.Gunluk("HATA motor beklenmedik biçimde kapandı"); ws.Kapat(4010, "motor"); }
        }

        // Telefondan gelebilecek ikili iletiler ve izinli uzunlukları; listede olmayan hiçbir şey motora geçmez.
        static bool Gecerli(byte[] g) {
            switch (g[0]) {
                case 4: case 16: return g.Length == 1;
                case 10: case 13: return g.Length == 5;
                case 11: return g.Length == 9;
                case 12: return g.Length == 3 && g[1] < 3 && g[2] < 2;
                case 14: return g.Length == 4 && g[3] < 2;
                case 15: return g.Length >= 3 && g.Length <= 8001 && g.Length % 2 == 1;
            }
            return false;
        }
        void Dongu() {
            bool acildi = false, apkGitti = false; int kolKaydi = 0; var olcum = new Stopwatch();
            while (true) {
                bool metin; var g = ws.Oku(out metin);
                if (g == null || g.Length == 0) return;
                if (!metin) {
                    if (!Gecerli(g)) { Kasa.Gunluk("UYARI geçersiz ileti, bağlantı kesildi: " + cihaz.Ad); return; }
                    MotoraYaz(g); continue;
                }
                var j = Json(g); string t = Al(j, "t");
                if (t == "p") ws.Metin("{\"t\":\"p\"}");
                else if (t == "ayar") {
                    if (!acildi) { acildi = true; MotorAc(Evet(j, "hevc"), Evet(j, "ses")); }
                    var m = new byte[9]; m[0] = 1; m[1] = (byte)Sayi(j, "monitor", 0, 0, 15);
                    Buffer.BlockCopy(BitConverter.GetBytes((ushort)Sayi(j, "yukseklik", 1080, 360, 2160)), 0, m, 2, 2); m[4] = (byte)Sayi(j, "fps", 60, 30, 120);
                    Buffer.BlockCopy(BitConverter.GetBytes(Sayi(j, "mbit", 60, 2, 150) * 1000000), 0, m, 5, 4); MotoraYaz(m);
                }
                else if (t == "apk") { if (apkGitti) continue; apkGitti = true; var d = Apk.Oku(); if (d == null || d.Length > 3900000) continue; var m = new byte[d.Length + 1]; m[0] = 9; Buffer.BlockCopy(d, 0, m, 1, d.Length); ws.Gonder(2, m, 0, m.Length); }
                else if (t == "kol") { if (kolKaydi++ < 20) Kasa.Gunluk("OYUN KOLU " + Temiz(Al(j, "ad"), 60) + " (vid " + Sayi(j, "vid", 0, 0, 65535).ToString("x4") + " pid " + Sayi(j, "pid", 0, 0, 65535).ToString("x4") + ")"); }
                else if (t == "olc") { if (olcum.IsRunning && olcum.ElapsedMilliseconds < 1000) continue; olcum.Restart(); Kasa.Olcum("TEL", string.Join(" ", j.Where(k => k.Key != "t" && k.Key.Length < 16 && (k.Value is int || k.Value is decimal || k.Value is double)).Take(20).Select(k => Temiz(k.Key, 15) + "=" + Convert.ToString(k.Value, CultureInfo.InvariantCulture)))); }
                else return;
            }
        }
    }
}
