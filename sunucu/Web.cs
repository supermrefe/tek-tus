using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Authentication;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

namespace TekTus {
    /// Kaba kuvvet freni: 5 başarısız denemeden sonra o adresten 5 dakika yeni telefon eşleşemez. Eşleşmiş telefonun imzalı girişi
    /// engellenmez; yoksa aynı adresi paylaşan kötü bir uygulama sahibini dışarıda bırakırdı. Kimliksiz bağlantı adres başına en çok 6.
    static class Fren {
        class Kayit { public int Hata, Acik; public DateTime Ilk, Ban, Yazildi; }
        static readonly Dictionary<string, Kayit> d = new Dictionary<string, Kayit>();
        static Kayit Al(string ip) {
            var t = DateTime.UtcNow; Kayit k;
            if (d.Count > 500) foreach (var x in d.Where(p => p.Value.Acik == 0 && p.Value.Ban < t && p.Value.Ilk < t.AddMinutes(-5)).Select(p => p.Key).ToList()) d.Remove(x);
            if (!d.TryGetValue(ip, out k)) d[ip] = k = new Kayit { Ilk = t };
            return k;
        }
        public static bool Kapali(string ip) { lock (d) return DateTime.UtcNow < Al(ip).Ban; }
        public static bool Gir(string ip) { lock (d) { var k = Al(ip); if (k.Acik >= 6) return false; k.Acik++; return true; } }
        public static void Cik(string ip) { lock (d) { var k = Al(ip); if (k.Acik > 0) k.Acik--; } }
        public static void Hata(string ip) {
            lock (d) {
                var t = DateTime.UtcNow; var k = Al(ip);
                if (k.Ilk < t.AddMinutes(-5)) { k.Ilk = t; k.Hata = 0; }
                if (++k.Hata >= 5) { k.Ban = t.AddMinutes(5); k.Hata = 0; Kasa.Gunluk("UYARI " + ip + " 5 hatalı deneme: eşleştirme 5 dakika kapalı"); }
            }
        }
        public static void Temiz(string ip) { lock (d) Al(ip).Hata = 0; }
        /// Ret kayıtları günlüğü şişirip eski kayıtları düşürmesin: adres başına dakikada bir satır.
        public static void Yaz(string ip, string s) { lock (d) { var k = Al(ip); if (k.Yazildi > DateTime.UtcNow.AddMinutes(-1)) return; k.Yazildi = DateTime.UtcNow; } Kasa.Gunluk(s); }
    }

    /// Yalnız TLS dinler: ev ağı adresi (izin verildiyse) ve Tailscale adresi. Tek uç /ws, tek istemci kendi uygulamamız; kare ekrandayken ayrıca indirme sayfası (Sayfa.cs).
    class Sunucu {
        public const int Kapi = 47801, UdpKapi = 47802;
        class Uc { public TcpListener L; public string Ip; public int Acik; }
        readonly Dictionary<string, Uc> uclar = new Dictionary<string, Uc>(); // ad → uç ("ev", "ts", "deneme")
        volatile bool bitti;

        public string Ip(string ad) { lock (uclar) { Uc u; return uclar.TryGetValue(ad, out u) ? u.Ip : null; } }
        public List<string> Adresler() { lock (uclar) return new[] { "ev", "ts", "deneme" }.Where(uclar.ContainsKey).Select(a => uclar[a].Ip).ToList(); }

        /// ip null ise ucu kapatır; aynıysa dokunmaz.
        public void Ayarla(string ad, string ip) {
            lock (uclar) {
                Uc eski; uclar.TryGetValue(ad, out eski);
                if (eski?.Ip == ip) return;
                if (eski != null) { uclar.Remove(ad); eski.L.Stop(); Kasa.Gunluk("Dinleme kapandı: " + eski.Ip); Oturum.AdresKapandi(eski.Ip); }
                if (ip == null || bitti) return;
                var u = new Uc { Ip = ip, L = new TcpListener(IPAddress.Parse(ip), Kapi) { ExclusiveAddressUse = true } };
                u.L.Start(16); uclar[ad] = u;
                new Thread(() => Dinle(u)) { IsBackground = true, Name = "dinle " + ad }.Start();
                Kasa.Gunluk("Dinleniyor: " + ip + ":" + Kapi);
            }
        }
        public void Bitir() { bitti = true; lock (uclar) { foreach (var u in uclar.Values) u.L.Stop(); uclar.Clear(); } }

        void Dinle(Uc u) {
            while (true) {
                TcpClient c;
                try { c = u.L.AcceptTcpClient(); }
                catch (Exception e) when (e is SocketException || e is ObjectDisposedException || e is InvalidOperationException) { lock (uclar) if (bitti || !uclar.ContainsValue(u)) return; Thread.Sleep(50); continue; }
                string ip = ((IPEndPoint)c.Client.RemoteEndPoint).Address.ToString();
                if (!Fren.Gir(ip)) { c.Close(); continue; }
                if (Interlocked.Increment(ref u.Acik) > 24) { Interlocked.Decrement(ref u.Acik); Fren.Cik(ip); c.Close(); continue; }
                new Thread(() => {
                    // Kimliğini 10 saniyede toplamda kanıtlayamayan bağlantı kapanır; damla damla göndermek süreyi uzatmaz.
                    int cikti = 0; Action cik = () => { if (Interlocked.Exchange(ref cikti, 1) == 0) Fren.Cik(ip); };
                    using (var sure = new Timer(_ => c.Close(), null, 10000, Timeout.Infinite))
                        try { Karsila(c, u.Ip, ip, () => { sure.Change(Timeout.Infinite, Timeout.Infinite); cik(); }); }
                        catch (Exception e) when (e is IOException || e is SocketException || e is ObjectDisposedException || e is AuthenticationException || e is InvalidOperationException || e is NullReferenceException && !c.Connected) { }
                        catch (Exception e) { Kasa.Gunluk("HATA " + e.GetType().Name + ": " + e.Message); }
                        finally { cik(); Interlocked.Decrement(ref u.Acik); c.Close(); }
                }) { IsBackground = true }.Start();
            }
        }

        void Karsila(TcpClient c, string yerel, string ip, Action kimlikTamam) {
            c.NoDelay = true; c.ReceiveTimeout = 10000; c.SendTimeout = 5000;
            var bas = new byte[1]; if (c.Client.Receive(bas, 1, SocketFlags.Peek) != 1) return;
            if (bas[0] == 'G') { string i; Dictionary<string, string> h; var d = c.GetStream(); if (BaslikOku(d, out i, out h)) Sayfa.Yanitla(d, i, h, yerel, ip); return; } // TLS 0x16 ile başlar; bu yalnız indirme sayfası
            using (var s = new SslStream(c.GetStream(), false)) {
                s.AuthenticateAsServer(Kasa.Sertifika(), false, SslProtocols.Tls12 | SslProtocols.Tls13, false);
                Dictionary<string, string> b; string ilk;
                if (!BaslikOku(s, out ilk, out b)) return;
                string koken, anahtar; b.TryGetValue("origin", out koken); b.TryGetValue("sec-websocket-key", out anahtar);
                // Tarayıcı bu kökeni üretemez: hiçbir web sitesi buraya bağlanamaz.
                if (ilk != "GET /ws HTTP/1.1" || koken != "tektus://app" || anahtar == null || b.ContainsKey("content-length") || b.ContainsKey("transfer-encoding")) {
                    Fren.Yaz(ip, "REDDEDİLDİ (tanınmayan istek) " + ip);
                    var r = Encoding.ASCII.GetBytes("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"); s.Write(r, 0, r.Length); return;
                }
                string kabul; using (var sha = SHA1.Create()) kabul = Convert.ToBase64String(sha.ComputeHash(Encoding.ASCII.GetBytes(anahtar + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11")));
                var y = Encoding.ASCII.GetBytes("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + kabul + "\r\n\r\n");
                s.Write(y, 0, y.Length);
                using (var ws = new Ws(c, s)) new Oturum(ws, this, yerel, ip, kimlikTamam).Yurut();
            }
        }
        static bool BaslikOku(Stream s, out string ilk, out Dictionary<string, string> b) {
            ilk = null; b = new Dictionary<string, string>(); var t = new List<byte>(512); var bir = new byte[1];
            while (true) {
                if (s.Read(bir, 0, 1) != 1 || t.Count > 4096) return false;
                t.Add(bir[0]); int n = t.Count;
                if (n >= 4 && t[n - 1] == 10 && t[n - 2] == 13 && t[n - 3] == 10 && t[n - 4] == 13) break;
            }
            var satir = Encoding.ASCII.GetString(t.ToArray()).Split(new[] { "\r\n" }, StringSplitOptions.None); ilk = satir[0];
            foreach (var x in satir.Skip(1)) { int i = x.IndexOf(':'); if (i > 0) b[x.Substring(0, i).Trim().ToLowerInvariant()] = x.Substring(i + 1).Trim(); }
            return true;
        }
    }

    /// En küçük WebSocket sunucu ucu: maskeli istemci çerçeveleri, 128 KB ileti sınırı.
    class Ws : IDisposable {
        readonly TcpClient c; readonly Stream s; readonly object yaz = new object(); volatile bool kapali;
        public Ws(TcpClient c, Stream s) { this.c = c; this.s = s; }
        public int ZamanAsimi { set { c.ReceiveTimeout = value; } }

        bool Tam(byte[] b, int n) { int o = 0; while (o < n) { int r = s.Read(b, o, n - o); if (r <= 0) return false; o += r; } return true; }

        /// null: bağlantı bitti.
        public byte[] Oku(out bool metin) {
            metin = false; MemoryStream ileti = null; var h = new byte[8];
            while (true) {
                if (kapali || !Tam(h, 2) || kapali) return null; // kesilen cihazın yolda kalan iletileri işlenmez
                bool son = (h[0] & 0x80) != 0; int op = h[0] & 15; bool maske = (h[1] & 0x80) != 0; long n = h[1] & 127;
                if ((h[0] & 0x70) != 0 || !maske) return null;
                if (n == 126) { if (!Tam(h, 2)) return null; n = h[0] << 8 | h[1]; }
                else if (n == 127) { if (!Tam(h, 8)) return null; n = 0; for (int i = 0; i < 8; i++) n = n << 8 | h[i]; }
                if (n < 0 || n > 131072 || (op >= 8 && (n > 125 || !son)) || (ileti != null && ileti.Length + n > 131072)) return null;
                var m = new byte[4]; if (!Tam(m, 4)) return null;
                var g = new byte[n]; if (!Tam(g, (int)n)) return null;
                for (int i = 0; i < g.Length; i++) g[i] ^= m[i & 3];
                if (op == 8) return null;
                if (op == 9) { Gonder(10, g, 0, g.Length); continue; }
                if (op == 10) continue;
                if (op == 1 || op == 2) { if (ileti != null) return null; metin = op == 1; if (son) return g; ileti = new MemoryStream(); }
                else if (op != 0 || ileti == null) return null;
                ileti.Write(g, 0, g.Length);
                if (son) return ileti.ToArray();
            }
        }
        public void Gonder(int op, byte[] g, int o, int n) {
            int hb = n < 126 ? 2 : n < 65536 ? 4 : 10;
            var f = new byte[hb + n];
            f[0] = (byte)(0x80 | op);
            if (hb == 2) f[1] = (byte)n;
            else if (hb == 4) { f[1] = 126; f[2] = (byte)(n >> 8); f[3] = (byte)n; }
            else { f[1] = 127; for (int i = 0; i < 8; i++) f[9 - i] = (byte)((long)n >> (8 * i)); }
            Buffer.BlockCopy(g, o, f, hb, n);
            lock (yaz) { if (kapali) throw new IOException("kapalı"); s.Write(f, 0, f.Length); }
        }
        public void Metin(string t) { var b = Encoding.UTF8.GetBytes(t); Gonder(1, b, 0, b.Length); }
        public bool Kapali { get { return kapali; } }
        public void Kapat(int kod, string neden) {
            kapali = true; // önce kapı: bundan sonra gelen hiçbir ileti işlenmez
            var n = Encoding.UTF8.GetBytes(neden); var f = new byte[4 + n.Length]; f[0] = 0x88; f[1] = (byte)(2 + n.Length); f[2] = (byte)(kod >> 8); f[3] = (byte)kod; Buffer.BlockCopy(n, 0, f, 4, n.Length);
            if (Monitor.TryEnter(yaz, 300))
                try { s.Write(f, 0, f.Length); c.Client.Shutdown(SocketShutdown.Send); }
                catch (Exception e) when (e is IOException || e is ObjectDisposedException || e is InvalidOperationException || e is SocketException) { }
                finally { Monitor.Exit(yaz); }
            // Karşı uç kapanışı okusun diye kısa süre tanı, sonra soketi iki yönde de kapat.
            var t = new Timer(_ => c.Close(), null, 500, Timeout.Infinite); GC.KeepAlive(t); bekleyen = t;
        }
        Timer bekleyen;
        public void Dispose() { kapali = true; c.Close(); }
    }
}
