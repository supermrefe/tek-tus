using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using System.Web.Script.Serialization;

namespace TekTus {
    class Cihaz {
        public string Id { get; set; }
        public string Ad { get; set; }
        public string Anahtar { get; set; } // yalnız AÇIK anahtar (P-256, ham 65 bayt, base64)
        public string Eklendi { get; set; }
        public string SonBaglanti { get; set; }
    }

    class Ayarlar {
        public List<Cihaz> Cihazlar { get; set; } = new List<Cihaz>();
        public bool YerelAg { get; set; }
        public string EvAgi { get; set; } // yedek değil asıl ev yolu: yalnız bu Windows ağ kimliğinde dinlenir
    }

    /// Kalıcı veri: eşleşmiş cihazların açık anahtarları, ayarlar, günlük. Gizli tek şey yerel ağ sertifikasıdır; DPAPI ile saklanır.
    static class Kasa {
        public static readonly string Bin = AppDomain.CurrentDomain.BaseDirectory;
        public static readonly string Kok = Path.GetFullPath(Path.Combine(Bin, ".."));
        public static string Veri = Path.Combine(Kok, "veri");
        static string AyarYolu { get { return Path.Combine(Veri, "ayarlar.json"); } }
        static readonly object Kilit = new object();
        static Ayarlar ayar = new Ayarlar();

        public static void Ac() {
            Directory.CreateDirectory(Veri);
            if (!File.Exists(AyarYolu)) return;
            try { ayar = new JavaScriptSerializer().Deserialize<Ayarlar>(File.ReadAllText(AyarYolu)) ?? new Ayarlar(); }
            catch (Exception e) {
                // Bozuk dosyayı ezme: kenara al, kimse eşleşmemiş say.
                Gunluk("UYARI ayarlar.json okunamadı, yedeklendi: " + e.Message);
                File.Copy(AyarYolu, AyarYolu + ".bozuk", true);
                ayar = new Ayarlar();
            }
            if (ayar.Cihazlar == null) ayar.Cihazlar = new List<Cihaz>();
        }
        static void Kaydet() {
            string g = AyarYolu + ".yeni";
            for (int i = 0; ; i++) try { // yedekleme ya da virüs tarayıcı dosyayı bir an tutabilir
                File.WriteAllText(g, new JavaScriptSerializer().Serialize(ayar), new UTF8Encoding(false));
                if (File.Exists(AyarYolu)) File.Replace(g, AyarYolu, null); else File.Move(g, AyarYolu);
                return;
            } catch (Exception e) when (i < 5 && (e is IOException || e is UnauthorizedAccessException)) { System.Threading.Thread.Sleep(100); }
        }
        public static string EvAgi { get { lock (Kilit) return ayar.EvAgi; } set { lock (Kilit) { ayar.EvAgi = value; Kaydet(); } } }
        public static bool YerelAg {
            get { lock (Kilit) return ayar.YerelAg; }
            set { lock (Kilit) { ayar.YerelAg = value; Kaydet(); } }
        }
        public static List<Cihaz> Cihazlar() { lock (Kilit) return ayar.Cihazlar.ToList(); }
        public static Cihaz Bul(string id) { lock (Kilit) return ayar.Cihazlar.FirstOrDefault(c => c.Id == id); }
        public static void Ekle(Cihaz c) { lock (Kilit) { ayar.Cihazlar.RemoveAll(x => x.Id == c.Id); ayar.Cihazlar.Add(c); Kaydet(); } }
        public static void Goruldu(Cihaz c) { lock (Kilit) { c.SonBaglanti = Simdi(); if (ayar.Cihazlar.Contains(c)) Kaydet(); } }
        public static void Unut(string id) { lock (Kilit) { ayar.Cihazlar.RemoveAll(c => id == null || c.Id == id); Kaydet(); } }
        public static string Simdi() { return DateTime.Now.ToString("dd.MM.yyyy HH:mm:ss"); }

        // ---- günlük ----
        static readonly object GunlukKilit = new object();
        public static string GunlukYolu { get { return Path.Combine(Veri, "baglanti-" + DateTime.Now.ToString("yyyy-MM") + ".log"); } }
        public static void Gunluk(string s) {
            // Dışarıdan gelen metin satır bölemesin.
            var b = new StringBuilder();
            foreach (char ch in s) b.Append(char.IsControl(ch) ? ' ' : ch);
            if (b.Length > 400) b.Length = 400;
            try {
                lock (GunlukKilit) {
                    string y = GunlukYolu;
                    if (File.Exists(y) && new FileInfo(y).Length > 5000000) { File.Delete(y + ".eski"); File.Move(y, y + ".eski"); }
                    File.AppendAllText(y, Simdi() + "  " + b + "\r\n", Encoding.UTF8);
                }
            } catch (IOException) { } catch (UnauthorizedAccessException) { }
        }

        // ---- sertifika: telefon QR'daki parmak iziyle tanır, adres ya da kurum önemli değil ----
        static X509Certificate2 sert; static readonly object SertKilit = new object();
        /// Kilitli: ilk açılışta pencere ve gelen bağlantı aynı anda isterse iki ayrı sertifika üretilip karedeki parmak izi boşa düşmesin.
        public static X509Certificate2 Sertifika() { lock (SertKilit) return SertifikaAc(); }
        static X509Certificate2 SertifikaAc() {
            if (sert != null) return sert;
            string yol = Path.Combine(Veri, "sertifika.bin"); byte[] ek = Encoding.UTF8.GetBytes("TekTus|sertifika|2");
            if (File.Exists(yol)) try { return sert = new X509Certificate2(ProtectedData.Unprotect(File.ReadAllBytes(yol), ek, DataProtectionScope.CurrentUser), "", X509KeyStorageFlags.UserKeySet); }
                catch (CryptographicException) { Gunluk("UYARI sertifika okunamadı, yenisi üretildi; telefonlar yeniden eşleşmeli"); }
            using (var k = ECDsa.Create(ECCurve.NamedCurves.nistP256)) {
                var istek = new CertificateRequest("CN=TekTus", k, HashAlgorithmName.SHA256);
                using (var c = istek.CreateSelfSigned(DateTimeOffset.Now.AddDays(-1), DateTimeOffset.Now.AddYears(20))) {
                    byte[] pfx = c.Export(X509ContentType.Pfx, "");
                    File.WriteAllBytes(yol, ProtectedData.Protect(pfx, ek, DataProtectionScope.CurrentUser));
                    sert = new X509Certificate2(pfx, "", X509KeyStorageFlags.UserKeySet);
                    Array.Clear(pfx, 0, pfx.Length);
                    return sert;
                }
            }
        }
        public static byte[] ParmakIzi() { using (var h = SHA256.Create()) return h.ComputeHash(Sertifika().RawData); }

        /// Oynarken toplanan sayılar (kare hızı, gecikme): sonraki ayar için. Yalnız sayı içerir.
        public static void Olcum(string kaynak, string satir) {
            try { lock (GunlukKilit) File.AppendAllText(Path.Combine(Veri, "olcum-" + DateTime.Now.ToString("yyyy-MM-dd") + ".log"), DateTime.Now.ToString("HH:mm:ss") + " " + kaynak + " " + satir + "\r\n"); }
            catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
    }

    /// Tek kullanımlık eşleştirme belirteci: yalnız bellekte, yalnız QR penceresi açıkken, en çok 10 dakika.
    static class Eslestirme {
        static readonly object Kilit = new object();
        static byte[] belirtec; static DateTime bitis; static int yanlis;
        public static event Action Degisti;

        public static byte[] Yeni() {
            var b = new byte[16];
            using (var r = RandomNumberGenerator.Create()) r.GetBytes(b);
            lock (Kilit) { belirtec = b; bitis = DateTime.UtcNow.AddMinutes(10); yanlis = 0; }
            return b;
        }
        public static void Iptal() { lock (Kilit) belirtec = null; }
        public static bool Acik { get { lock (Kilit) return belirtec != null && DateTime.UtcNow < bitis; } }
        /// Doğruysa belirteci tüketir; bir belirteç bir telefon içindir.
        public static bool Kullan(string s) {
            bool iptal = false, tamam = false;
            lock (Kilit) {
                if (belirtec == null || DateTime.UtcNow >= bitis) return false;
                byte[] g = Coz(s);
                int fark = g.Length ^ belirtec.Length;
                for (int i = 0; i < belirtec.Length; i++) fark |= belirtec[i] ^ (i < g.Length ? g[i] : 0);
                if (fark == 0) { belirtec = null; tamam = true; }
                else if (++yanlis >= 5) { belirtec = null; iptal = true; }
            }
            if (iptal) { Kasa.Gunluk("UYARI 5 yanlış eşleştirme denemesi: QR iptal edildi"); Degisti?.Invoke(); }
            return tamam;
        }
        public static string Kod(byte[] b) { return Convert.ToBase64String(b).TrimEnd('=').Replace('+', '-').Replace('/', '_'); }
        public static byte[] Coz(string s) {
            try {
                s = (s ?? "").Replace('-', '+').Replace('_', '/');
                return Convert.FromBase64String(s + new string('=', (4 - s.Length % 4) % 4));
            } catch (FormatException) { return new byte[0]; }
        }
    }
}
