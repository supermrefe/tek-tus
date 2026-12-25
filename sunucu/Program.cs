using System;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Security.AccessControl;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: System.Runtime.Versioning.TargetFramework(".NETFramework,Version=v4.8")]
namespace TekTus {
    static class Program {
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode)] static extern int GetCurrentPackageFullName(ref int n, System.Text.StringBuilder ad);
        [DllImport("user32.dll")] static extern bool DestroyIcon(IntPtr h);
        /// Paketli bir uygulamanın içinden başlatıldıysak kayıt defterine yazdıklarımız yalnız o pakete görünür.
        public static bool Paketli { get { int n = 0; return GetCurrentPackageFullName(ref n, null) != 15700; } }
        const string RunYolu = @"Software\Microsoft\Windows\CurrentVersion\Run";

        public static bool Deneme; // /deneme: QR bu bilgisayarın kendi adresini gösterir, veri ayrı klasörde durur (otomatik test)
        static Sunucu sunucu; static NotifyIcon simge; static AnaPencere pencere; static Gosterge gosterge; static System.Windows.Forms.Timer evSaat; static SynchronizationContext ui;
        public static Sunucu Sunucu { get { return sunucu; } }

        [STAThread]
        static int Main(string[] arg) {
            // Deneme kopyası, kullanıcının çalışan Tek Tuş'una karışmasın diye ayrı kilit kullanır.
            bool yeni; string ek = arg.Any(a => a.StartsWith("/deneme")) ? "Deneme" : "";
            using (var tek = new Mutex(true, @"Local\TekTusTek" + ek, out yeni))
            using (var dur = new EventWaitHandle(false, EventResetMode.AutoReset, @"Local\TekTusDur" + ek))
            using (var goster = new EventWaitHandle(false, EventResetMode.AutoReset, @"Local\TekTusGoster" + ek)) {
                if (arg.Contains("/deneme")) { Deneme = true; Kasa.Veri = System.IO.Path.Combine(Kasa.Kok, "testler", "cikti", "veri"); }
                if (arg.Contains("/deneme-ag")) Kasa.Veri = System.IO.Path.Combine(Kasa.Kok, "testler", "cikti", "veri"); // gerçek ağ kuralları, deneme verisi
                if (arg.Contains("/durdur")) { if (!yeni) { dur.Set(); try { if (tek.WaitOne(6000)) tek.ReleaseMutex(); else return 1; } catch (AbandonedMutexException) { tek.ReleaseMutex(); } } return 0; }
                if (arg.Contains("/kaldir")) { Kasa.Ac(); BaslangicaYaz(false); return 0; }
                if (arg.Length == 2 && arg[0] == "/qr") { // yalnız QR üreteci testi
                    var m = Qr.Uret(arg[1]); int n = m.GetLength(0); var s = new System.Text.StringBuilder();
                    for (int y = 0; y < n; y++) { for (int x = 0; x < n; x++) s.Append(m[y, x] ? '1' : '0'); s.Append('\n'); }
                    using (var o = Console.OpenStandardOutput()) { var b = System.Text.Encoding.ASCII.GetBytes(s.ToString()); o.Write(b, 0, b.Length); }
                    return 0;
                }
                if (arg.Contains("/ag")) { using (var o = Console.OpenStandardOutput()) { var b = System.Text.Encoding.UTF8.GetBytes(AgDurumu()); o.Write(b, 0, b.Length); } return 0; }
                if (!yeni) { goster.Set(); return 0; }
                dur.Reset(); goster.Reset();
                Calistir(arg.Contains("/sessiz"), dur, goster);
                tek.ReleaseMutex();
            }
            return 0;
        }

        static void Calistir(bool sessiz, EventWaitHandle dur, EventWaitHandle goster) {
            // Beklenmeyen hata Windows'un korkutucu penceresi yerine günlüğe ve tek sade cümleye gitsin.
            Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
            Application.ThreadException += (o, e) => { Kasa.Gunluk("HATA beklenmeyen: " + e.Exception.ToString().Replace("\r\n", " | ")); MessageBox.Show("Bu işlem tamamlanamadı: " + e.Exception.Message + "\n\nTek Tuş çalışmaya devam ediyor; ayrıntı bağlantı günlüğünde.", "Tek Tuş"); };
            Application.EnableVisualStyles(); Application.SetCompatibleTextRenderingDefault(false);
            Kasa.Ac();
            sunucu = new Sunucu();
            Kasa.Gunluk("Tek Tuş başladı");
            var kabuk = new Control(); var _ = kabuk.Handle; ui = new WindowsFormsSynchronizationContext();

            gosterge = new Gosterge();
            simge = new NotifyIcon { Visible = true, ContextMenuStrip = Menu() };
            simge.MouseClick += (o, e) => { if (e.Button == MouseButtons.Left) PencereAc(); };
            Oturum.Degisti += () => ui.Post(x => Tazele(), null);
            Tazele();

            ThreadPool.RegisterWaitForSingleObject(dur, (a, b) => ui.Post(x => Cik(), null), null, -1, true);
            ThreadPool.RegisterWaitForSingleObject(goster, (a, b) => ui.Post(x => PencereAc(), null), null, -1, false);

            if (Deneme) sunucu.Ayarla("deneme", "127.0.0.1");
            else {
                // Tailscale'e sonradan girilebilir ya da adres değişebilir: ara ara yalnız okunur.
                new Thread(() => { while (true) { TsBak(); Thread.Sleep(sunucu.Ip("ts") == null ? 10000 : 60000); } }) { IsBackground = true }.Start();
                EvGuncelle();
                // Bilgisayar açılırken ağ geç tanınabilir ve Windows sonra haber vermeyebilir: ev yolu kapalıysa ara ara yeniden bakılır.
                evSaat = new System.Windows.Forms.Timer { Interval = 5000 }; evSaat.Tick += (o, e) => { if (Kasa.YerelAg && sunucu.Ip("ev") == null) { EvGuncelle(); evSaat.Interval = Math.Min(60000, evSaat.Interval * 2); } else evSaat.Interval = 5000; }; evSaat.Start();
                AcilisIstegi(); OtoGuncelle();
                NetworkChange.NetworkAddressChanged += (o, e) => ui.Post(x => EvGuncelle(), null);
            }

            if (!sessiz) PencereAc();
            Application.Run();
            simge.Visible = false; simge.Dispose();
            Oturum.HepsiniKes("durduruldu"); sunucu.Bitir();
            for (int i = 0; i < 20 && Oturum.EtkinAd != null; i++) Thread.Sleep(100);
            Kasa.Gunluk("Tek Tuş durdu");
        }
        public static void Cik() { Application.Exit(); }
        public static void PencereAc(bool ekle = false) {
            if (pencere == null || pencere.IsDisposed) pencere = new AnaPencere();
            if (ekle) pencere.TelefonEkle(); pencere.Show(); if (pencere.WindowState == FormWindowState.Minimized) pencere.WindowState = FormWindowState.Normal; if (!Deneme) pencere.Activate();
        }

        static void Tazele() {
            string ad = Oturum.EtkinAd;
            var eski = simge.Icon; simge.Icon = SimgeYap(ad != null);
            if (eski != null) { DestroyIcon(eski.Handle); eski.Dispose(); }
            simge.Text = ad != null ? ("Tek Tuş: " + ad + " bağlı") : "Tek Tuş: hazır, bağlı telefon yok";
            gosterge.Goster(ad);
            pencere?.DurumYaz();
        }
        static void TsBak() {
            string ip = Tailscale.Ip();
            try { sunucu.Ayarla("ts", ip); } catch (SocketException e) { Kasa.Gunluk("HATA Tailscale adresi dinlenemedi: " + e.Message); }
        }
        static Icon SimgeYap(bool bagli) {
            using (var b = new Bitmap(32, 32)) using (var g = Graphics.FromImage(b)) {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                using (var f = new SolidBrush(bagli ? Color.FromArgb(34, 160, 90) : Color.FromArgb(96, 106, 122))) g.FillEllipse(f, 1, 1, 30, 30);
                using (var f = new SolidBrush(Color.White)) g.FillEllipse(f, 10, 10, 12, 12);
                return Icon.FromHandle(b.GetHicon());
            }
        }
        static ContextMenuStrip Menu() {
            var m = new ContextMenuStrip();
            var durum = new ToolStripMenuItem { Enabled = false };
            var kes = new ToolStripMenuItem("Bağlantıyı kes", null, (o, e) => Oturum.HepsiniKes("kesildi"));
            var bas = new ToolStripMenuItem("Bilgisayar açılınca başla", null, (o, e) => BaslangicaYaz(!Baslangicta));
            var yerel = new ToolStripMenuItem("Ev ağından bağlanmaya izin ver", null, (o, e) => EvDegistir());
            m.Items.AddRange(new ToolStripItem[] { durum, new ToolStripSeparator(),
                new ToolStripMenuItem("Durdur", null, (o, e) => Cik()), kes, new ToolStripSeparator(),
                new ToolStripMenuItem("Telefon ekle (QR)", null, (o, e) => PencereAc(true)),
                new ToolStripMenuItem("Bütün telefonları unut", null, (o, e) => HepsiniUnut()),
                new ToolStripSeparator(), bas, yerel,
                new ToolStripMenuItem("Bağlantı günlüğü", null, (o, e) => { if (System.IO.File.Exists(Kasa.GunlukYolu)) Process.Start("notepad.exe", "\"" + Kasa.GunlukYolu + "\""); }) });
            m.Opening += (o, e) => {
                string ad = Oturum.EtkinAd; durum.Text = ad != null ? "Bağlı: " + ad : "Hazır; bağlı telefon yok"; kes.Enabled = ad != null;
                bas.Checked = Baslangicta; bas.Enabled = !Paketli; yerel.Checked = Kasa.YerelAg;
            };
            return m;
        }
        public static void HepsiniUnut() {
            if (MessageBox.Show("Eşleşmiş bütün telefonlar silinsin mi? Yeniden bağlanmak için QR gerekir.", "Tek Tuş", MessageBoxButtons.YesNo, MessageBoxIcon.Warning, MessageBoxDefaultButton.Button2) != DialogResult.Yes) return;
            try { Eslestirme.Iptal(); Kasa.Unut(null); Kasa.Gunluk("Bütün cihazlar unutuldu"); }
            catch (Exception e) when (e is System.IO.IOException || e is UnauthorizedAccessException) { MessageBox.Show("Liste diske yazılamadı; yeniden dene. (" + e.Message + ")", "Tek Tuş"); }
            finally { Oturum.HepsiniKes("unutuldu"); pencere?.DurumYaz(); }
        }

        // ---- açılışta başlama ----
        public static bool Baslangicta { get { using (var k = Registry.CurrentUser.OpenSubKey(RunYolu)) return (k?.GetValue("TekTus") as string) == Satir; } }
        static string Satir { get { return "\"" + Application.ExecutablePath + "\" /sessiz"; } }
        public static void BaslangicaYaz(bool ac) {
            using (var k = Registry.CurrentUser.CreateSubKey(RunYolu)) { if (ac) k.SetValue("TekTus", Satir); else k.DeleteValue("TekTus", false); }
            Kasa.Gunluk("Açılışta başlama: " + (ac ? "açık" : "kapalı"));
        }

        /// Kurulum dosyası "açılışta da başla" istediyse bir kez uygulanır; sonradan pencereden kapatılabilir.
        static void AcilisIstegi() { string y = System.IO.Path.Combine(Kasa.Veri, "ACILISTA"); if (Paketli || !System.IO.File.Exists(y)) return; try { BaslangicaYaz(true); System.IO.File.Delete(y); } catch (Exception e) when (e is System.IO.IOException || e is UnauthorizedAccessException) { Kasa.Gunluk("HATA açılış isteği: " + e.Message); } }

        /// Hazırlanan yeni sürüm (bin-yeni\HAZIR) kimse bağlı değilken ve pencere kapalıyken sessizce kurulur. İlk 5 dakika beklenir: kurulamazsa sürekli yeniden başlamasın.
        static System.Windows.Forms.Timer gunSaat;
        static void OtoGuncelle() {
            var t = Stopwatch.StartNew(); string kok = Kasa.Kok, betik = System.IO.Path.Combine(kok, "arac", "oto-guncelle.bat"); if (!Kasa.Bin.TrimEnd('\\').EndsWith("\\bin", StringComparison.OrdinalIgnoreCase)) return;
            gunSaat = new System.Windows.Forms.Timer { Interval = 60000 }; gunSaat.Tick += (o, e) => {
                if (t.ElapsedMilliseconds < 300000 || Oturum.EtkinAd != null || pencere != null && !pencere.IsDisposed && pencere.Visible || !System.IO.File.Exists(System.IO.Path.Combine(kok, "bin-yeni", "HAZIR")) || !System.IO.File.Exists(betik)) return;
                gunSaat.Stop(); Kasa.Gunluk("Yeni sürüm kuruluyor");
                try { Process.Start(new ProcessStartInfo("cmd.exe", "/c \"\"" + betik + "\"\"") { UseShellExecute = false, CreateNoWindow = true, WorkingDirectory = kok })?.Dispose(); } catch (System.ComponentModel.Win32Exception x) { Kasa.Gunluk("HATA güncelleme: " + x.Message); }
            }; gunSaat.Start();
        }

        // ---- ev ağı yolu: yalnız izin verilen ağda ----
        static NetworkInterface EvKarti() {
            return NetworkInterface.GetAllNetworkInterfaces().FirstOrDefault(n => n.OperationalStatus == OperationalStatus.Up && (n.NetworkInterfaceType == NetworkInterfaceType.Ethernet || n.NetworkInterfaceType == NetworkInterfaceType.Wireless80211)
                && n.GetIPProperties().GatewayAddresses.Any(g => g.Address.AddressFamily == AddressFamily.InterNetwork && !g.Address.Equals(IPAddress.Any)) && KartIp(n) != null);
        }
        static string KartIp(NetworkInterface n) { return n.GetIPProperties().UnicastAddresses.Select(a => a.Address).Where(a => a.AddressFamily == AddressFamily.InterNetwork && Ozel(a.GetAddressBytes())).Select(a => a.ToString()).FirstOrDefault(); }
        static bool Ozel(byte[] b) { return b[0] == 10 || b[0] == 192 && b[1] == 168 || b[0] == 172 && b[1] >= 16 && b[1] < 32; }
        /// Windows'un ağ kimliği: bilgisayar başka bir ağa (otel, hastane) bağlanırsa farklıdır, kapı açılmaz.
        static string AgKimligi(NetworkInterface n) {
            try {
                var m = (INetworkListManager)Activator.CreateInstance(Type.GetTypeFromCLSID(new Guid("DCB00C01-570F-4A9B-8D69-199FDBA5723B")));
                foreach (INetworkConnection b in (System.Collections.IEnumerable)m.GetNetworkConnections()) if (b.GetAdapterId() == new Guid(n.Id)) return b.GetNetwork().GetNetworkId().ToString();
            } catch (Exception e) when (e is COMException || e is FormatException || e is InvalidCastException || e is ArgumentException) { EvYaz("UYARI ağ kimliği okunamadı: " + e.Message); }
            return null;
        }
        // Windows Ağ Listesi arayüzleri: yalnız kullanılan yönteme kadar, sırası Windows'taki gibi. (dynamic çağrı Guid döndüremiyor.)
        [ComImport, Guid("DCB00000-570F-4A9B-8D69-199FDBA5723B"), InterfaceType(ComInterfaceType.InterfaceIsDual)] interface INetworkListManager { [return: MarshalAs(UnmanagedType.Interface)] object GetNetworks(int f); [return: MarshalAs(UnmanagedType.Interface)] object GetNetwork(Guid g); [return: MarshalAs(UnmanagedType.Interface)] object GetNetworkConnections(); }
        [ComImport, Guid("DCB00005-570F-4A9B-8D69-199FDBA5723B"), InterfaceType(ComInterfaceType.InterfaceIsDual)] interface INetworkConnection { [return: MarshalAs(UnmanagedType.Interface)] INetwork GetNetwork(); bool IsConnectedToInternet { [return: MarshalAs(UnmanagedType.VariantBool)] get; } bool IsConnected { [return: MarshalAs(UnmanagedType.VariantBool)] get; } int GetConnectivity(); Guid GetConnectionId(); Guid GetAdapterId(); }
        [ComImport, Guid("DCB00002-570F-4A9B-8D69-199FDBA5723B"), InterfaceType(ComInterfaceType.InterfaceIsDual)] interface INetwork { [return: MarshalAs(UnmanagedType.BStr)] string GetName(); void SetName([MarshalAs(UnmanagedType.BStr)] string s); [return: MarshalAs(UnmanagedType.BStr)] string GetDescription(); void SetDescription([MarshalAs(UnmanagedType.BStr)] string s); Guid GetNetworkId(); }
        /// /ag: ev ağının tanınıp tanınmadığını yazar; kapı açmaz, ayar değiştirmez (otomatik test ve arıza bulma).
        static string AgDurumu() { var n = EvKarti(); return n == null ? "ev karti yok" : "kart " + n.Name + " ip " + KartIp(n) + " ag " + (AgKimligi(n) ?? "taninmadi"); }
        public static bool EvIzni { get { return Kasa.YerelAg; } }
        static string sonEv; static void EvYaz(string s) { if (s == sonEv) return; sonEv = s; Kasa.Gunluk(s); } // yinelenen aynı hata günlüğü doldurmasın
        static void EvGuncelle() {
            try {
                var n = Kasa.YerelAg ? EvKarti() : null; string k = n == null ? null : AgKimligi(n);
                sunucu.Ayarla("ev", k != null && k == Kasa.EvAgi ? KartIp(n) : null);
            } catch (Exception e) when (e is SocketException || e is NetworkInformationException) { EvYaz("HATA ev ağı yolu: " + e.Message); }
        }
        public static void EvDegistir() {
            if (Kasa.YerelAg) { Kasa.YerelAg = false; EvGuncelle(); pencere?.Yenile(); } else EvIzinVer();
        }
        public static void EvIzinVer() {
            if (Kasa.YerelAg && Kasa.EvAgi != null && MessageBox.Show("Bilgisayar, izin verdiğin ev ağından farklı bir ağda görünüyor.\n\nBu ağ senin ev ağın mı? Otel, hastane ya da kafe ise Hayır de.", "Tek Tuş", MessageBoxButtons.YesNo, MessageBoxIcon.Question, MessageBoxDefaultButton.Button2) != DialogResult.Yes) return;
            var n = EvKarti(); string kim = n == null ? null : AgKimligi(n);
            if (kim == null) { MessageBox.Show(n == null ? "Ev ağı bulunamadı: bilgisayar yönlendiriciye bağlı görünmüyor." : "Windows bu ağı tanıtamadı; ayrıntı bağlantı günlüğünde.", "Tek Tuş"); return; }
            try {
                using (var p = Process.Start(new ProcessStartInfo("powershell.exe", "-NoProfile -ExecutionPolicy Bypass -File \"" + System.IO.Path.Combine(Kasa.Kok, "EV_AGI_IZNI.ps1") + "\"") { Verb = "runas", UseShellExecute = true })) {
                    if (p == null) return;
                    p.WaitForExit(60000);
                    if (!p.HasExited || p.ExitCode != 0) { MessageBox.Show("Güvenlik duvarı izni verilemedi.", "Tek Tuş"); return; }
                }
            } catch (System.ComponentModel.Win32Exception) { return; } // Windows onayı verilmedi
            Kasa.EvAgi = kim; Kasa.YerelAg = true; EvGuncelle(); pencere?.Yenile();
        }
    }

    /// Bağlantı sürerken ekranın üst ortasında duran şerit. Tıklamayı geçirir; telefona giden görüntüde yer almaz.
    class Gosterge : Form {
        [DllImport("user32.dll")] static extern bool SetWindowDisplayAffinity(IntPtr h, uint a);
        readonly Label yazi = new Label { AutoSize = true, ForeColor = Color.White, Font = new Font("Segoe UI Semibold", 10f), Padding = new Padding(14, 6, 14, 7) };
        public Gosterge() {
            FormBorderStyle = FormBorderStyle.None; ShowInTaskbar = false; TopMost = true; StartPosition = FormStartPosition.Manual;
            BackColor = Color.FromArgb(24, 120, 68); Controls.Add(yazi); Opacity = 0.92; AutoSize = true; AutoSizeMode = AutoSizeMode.GrowAndShrink; Text = "Tek Tuş göstergesi";
        }
        protected override bool ShowWithoutActivation { get { return true; } }
        protected override CreateParams CreateParams { get { var c = base.CreateParams; c.ExStyle |= 0x08000000 | 0x80 | 0x20 | 0x8 | 0x80000; return c; } } // NOACTIVATE|TOOLWINDOW|TRANSPARENT|TOPMOST|LAYERED
        protected override void OnHandleCreated(EventArgs e) { base.OnHandleCreated(e); SetWindowDisplayAffinity(Handle, 0x11); }
        public void Goster(string ad) {
            if (ad == null) { Hide(); return; }
            yazi.Text = "●  " + ad + " bu bilgisayarı yönetiyor";
            if (!Visible) Show();
            var s = Screen.PrimaryScreen.Bounds; Location = new Point(s.X + (s.Width - Width) / 2, s.Y);
        }
    }

    class AnaPencere : Form {
        readonly PictureBox qr = new PictureBox { SizeMode = PictureBoxSizeMode.CenterImage, BackColor = Color.White };
        readonly Label baslik = new Label(), aciklama = new Label(), durum = new Label();
        readonly Button eylem = new Button(), ek = new Button(), unut = new Button(), dur = new Button();
        readonly CheckBox baslangic = new CheckBox();
        readonly System.Windows.Forms.Timer saat = new System.Windows.Forms.Timer { Interval = 2500 };
        string gosterilen; Action eylemIsi, ekIsi; bool eslesti; readonly float o;

        static readonly Color Zemin = Color.FromArgb(9, 12, 19), Soluk = Color.FromArgb(163, 176, 194), Vurgu = Color.FromArgb(61, 220, 132), Yuzey = Color.FromArgb(29, 38, 53);
        public void TelefonEkle() { eslesti = false; gosterilen = null; if (Visible) Yenile(); }
        void Boya(Button b, bool asil) { b.FlatStyle = FlatStyle.Flat; b.FlatAppearance.BorderSize = 0; b.BackColor = asil ? Vurgu : Yuzey; b.ForeColor = asil ? Color.FromArgb(4, 32, 15) : ForeColor; b.Font = new Font("Segoe UI Semibold", asil ? 11f : 9.5f); }
        int P(int x) { return (int)(x * o); }
        public AnaPencere() {
            using (var g = CreateGraphics()) o = g.DpiX / 96f;
            Text = "Tek Tuş"; FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false; StartPosition = FormStartPosition.CenterScreen;
            BackColor = Zemin; ForeColor = Color.FromArgb(242, 245, 250); Font = new Font("Segoe UI", 10f); ClientSize = new Size(P(420), P(690)); AutoScaleMode = AutoScaleMode.None;
            if (Program.Deneme) { StartPosition = FormStartPosition.Manual; Location = new Point(40, 40); }
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            baslik.SetBounds(P(24), P(18), P(372), P(34)); baslik.Font = new Font("Segoe UI Semibold", 15f);
            aciklama.SetBounds(P(24), P(56), P(372), P(74));
            qr.SetBounds(P(50), P(136), P(320), P(320));
            eylem.SetBounds(P(60), P(250), P(300), P(48)); eylem.Click += (s, e) => eylemIsi?.Invoke();
            durum.SetBounds(P(24), P(514), P(372), P(30)); durum.TextAlign = ContentAlignment.MiddleCenter;
            ek.SetBounds(P(60), P(472), P(300), P(36)); ek.Click += (s, e) => ekIsi?.Invoke(); ek.Visible = false;
            baslangic.SetBounds(P(24), P(552), P(372), P(28)); baslangic.Text = "Bilgisayar açılınca kendiliğinden başla";
            baslangic.Enabled = !Program.Paketli; baslangic.Checked = Program.Baslangicta; baslangic.CheckedChanged += (s, e) => Program.BaslangicaYaz(baslangic.Checked);
            unut.SetBounds(P(24), P(592), P(180), P(40)); unut.Text = "Bütün telefonları unut"; unut.Click += (s, e) => Program.HepsiniUnut();
            dur.SetBounds(P(216), P(592), P(180), P(40)); dur.Text = "Durdur"; dur.Click += (s, e) => Program.Cik();
            var alt = new Label { Text = "Bu pencereyi kapatmak Tek Tuş'u durdurmaz; saatin yanındaki simgede çalışır.", ForeColor = Soluk, Font = new Font("Segoe UI", 8.5f) };
            alt.SetBounds(P(24), P(642), P(372), P(40));
            Controls.AddRange(new Control[] { baslik, aciklama, eylem, ek, qr, durum, baslangic, unut, dur, alt });
            foreach (var b in new[] { eylem, ek, unut, dur }) Boya(b, b == eylem);
            aciklama.ForeColor = Soluk;
            Oturum.Eslesti += Eslesti;
            saat.Tick += (s, e) => Yenile();
        }
        protected override bool ShowWithoutActivation { get { return Program.Deneme; } }
        void Eslesti(Cihaz c) { try { BeginInvoke((Action)(() => { eslesti = true; ek.Visible = false; Eylem(c.Ad + " eşleşti", "Bundan sonra telefondaki simgeye dokunman yeter. Bu pencereyi kapatabilirsin.", "Başka telefon ekle", TelefonEkle); DurumYaz(); })); } catch (InvalidOperationException) { } }
        protected override void OnShown(EventArgs e) { base.OnShown(e); Eylem("Hazırlanıyor…", "", null, null); Yenile(); saat.Start(); DurumYaz(); }
        protected override void OnFormClosed(FormClosedEventArgs e) { saat.Stop(); Eslestirme.Iptal(); Oturum.Eslesti -= Eslesti; base.OnFormClosed(e); }

        public void DurumYaz() {
            int n = Kasa.Cihazlar().Count; string ad = Oturum.EtkinAd;
            durum.Text = ad != null ? "●  Bağlı: " + ad : n == 0 ? "Eşleşmiş telefon yok" : "Eşleşmiş: " + string.Join(", ", Kasa.Cihazlar().Select(c => c.Ad));
            durum.ForeColor = ad != null ? Vurgu : Soluk; unut.Visible = n > 0;
        }
        void Eylem(string b, string a, string dugme, Action is_) {
            baslik.Text = b; aciklama.Text = a; qr.Visible = false; eylem.Visible = dugme != null; eylem.Text = dugme ?? ""; eylemIsi = is_; Boya(eylem, dugme == "İzin ver");
            if (is_ == null || !eslesti) { Eslestirme.Iptal(); gosterilen = null; }
        }
        public void Yenile() {
            if (IsDisposed || eslesti) return;
            var a = Program.Sunucu.Adresler();
            if (Program.Deneme) a.Insert(0, "10.0.2.2"); // Android öykünücüsünün bu bilgisayara verdiği ad
            if (a.Count > 0) {
                QrGoster(string.Join(",", a), "Telefonun kamerasını bu kareye tut", "Çıkan bağlantıya dokun: uygulama varsa bağlanır, yoksa indirme düğmesi çıkar. Telefon aynı Wi-Fi'da olsun.");
                bool ts = Program.Sunucu.Ip("ts") != null, ev = Program.EvIzni;
                bool evAcik = Program.Sunucu.Ip("ev") != null; ek.Visible = !Program.Deneme && !(ts && evAcik); ek.Text = !ev ? "Ev ağına da izin ver" : !evAcik ? "Ev ağında değilsin. Bu ağ evin mi?" : "Ev dışı için Tailscale (evde gerekmez)"; ekIsi = !evAcik ? (Action)Program.EvIzinVer : Tailscale.Ac;
                return;
            }
            Eylem("Ev ağına izin ver", "Telefonun bu bilgisayara ulaşabilmesi için Windows bir kez onay soracak; Evet de. İzin yalnız bu ev ağını ve özel ağını kapsar.", "İzin ver", Program.EvIzinVer);
            ek.Visible = false;
        }
        void QrGoster(string adres, string b, string a) {
            if (gosterilen == adres && Eslestirme.Acik) return;
            // [1][sertifika parmak izi 16][tek kullanımlık belirteç 16][adresler 4'er bayt]
            var g0 = new System.Collections.Generic.List<byte> { 1 }; g0.AddRange(Kasa.ParmakIzi().Take(16)); g0.AddRange(Eslestirme.Yeni());
            foreach (var ip in adres.Split(',')) g0.AddRange(IPAddress.Parse(ip).GetAddressBytes());
            string tam = "http://" + adres.Split(',')[0] + ":" + Sunucu.Kapi + "/#" + Eslestirme.Kod(g0.ToArray()); // telefonun kendi kamerası açabilsin; # sonrası ağa gitmez
            var m = Qr.Uret(tam); int n = m.GetLength(0), k = Math.Max(3, qr.Width / (n + 8)), kenar = (qr.Width - n * k) / 2;
            var bmp = new Bitmap(qr.Width, qr.Height);
            using (var g = Graphics.FromImage(bmp)) { g.Clear(Color.White); for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (m[y, x]) g.FillRectangle(Brushes.Black, kenar + x * k, kenar + y * k, k, k); }
            var eski = qr.Image; qr.Image = bmp; eski?.Dispose();
            baslik.Text = b; aciklama.Text = a; eylem.Visible = false; qr.Visible = true; gosterilen = adres;
            Kasa.Gunluk("QR gösterildi (" + adres + ")");
        }
    }
}
