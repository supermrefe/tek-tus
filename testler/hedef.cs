// Test yardımcısı. "pencere": bilinen noktalarda hedefleri olan deneme penceresi, olayları JSON satırı olarak yazar.
// "qr": ekranda görünen Tek Tuş karesini okur (telefon kamerası yerine). "unut", "kes", "var": pencere denetimleri.
using System; using System.Drawing; using System.Runtime.InteropServices; using System.Text; using System.Threading; using System.Windows.Forms;
static class H {
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern IntPtr FindWindow(string c, string t);
    delegate bool Ep(IntPtr h, IntPtr l);
    [DllImport("user32.dll")] static extern bool EnumChildWindows(IntPtr p, Ep f, IntPtr l);
    [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr h, out RECT r);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr h);
    [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr h, IntPtr a, int x, int y, int w, int g, uint f);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
    [DllImport("user32.dll")] static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
    [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] static extern bool GetLastInputInfo(ref LII l);
    struct LII { public uint n, t; } struct RECT { public int l, t, r, b; }
    static void De(string s) { var b = new UTF8Encoding(false).GetBytes(s + "\n"); var o = Console.OpenStandardOutput(); o.Write(b, 0, b.Length); o.Flush(); }
    static string J(string s) { var b = new StringBuilder("\""); foreach (char c in s) if (c == '"' || c == '\\') b.Append('\\').Append(c); else if (c < 32) b.AppendFormat("\\u{0:x4}", (int)c); else b.Append(c); return b.Append('"').ToString(); }
    class Sessiz : Form { protected override bool ShowWithoutActivation { get { return true; } } protected override CreateParams CreateParams { get { var c = base.CreateParams; c.ExStyle |= 0x08000000 | 0x20 | 0x80000; return c; } } }
    [DllImport("dwmapi.dll")] static extern int DwmFlush();
    struct XS { public uint n; public ushort b; public byte lt, rt; public short lx, ly, rx, ry; } struct XV { public ushort l, r; }
    [DllImport("xinput1_4.dll")] static extern uint XInputGetState(uint i, out XS s); [DllImport("xinput1_4.dll")] static extern uint XInputSetState(uint i, ref XV v);
    [DllImport("user32.dll")] static extern bool PrintWindow(IntPtr h, IntPtr dc, uint f);
    [STAThread] static int Main(string[] a) {
        SetProcessDpiAwarenessContext((IntPtr)(-4));
        if (a[0] == "bosta") { var l = new LII { n = 8 }; GetLastInputInfo(ref l); De(((uint)Environment.TickCount - l.t).ToString()); return 0; }
        if (a[0] == "var") { var h = FindWindow(null, a[1]); De(h != IntPtr.Zero && IsWindowVisible(h) ? "1" : "0"); return 0; }
        if (a[0] == "unut") {
            var h = FindWindow(null, "Tek Tuş"); IntPtr d = IntPtr.Zero;
            EnumChildWindows(h, (c, l) => { var s = new StringBuilder(99); GetWindowText(c, s, 99); if (s.ToString() == "Bütün telefonları unut") d = c; return true; }, IntPtr.Zero);
            PostMessage(d, 0xF5, IntPtr.Zero, IntPtr.Zero);
            for (int i = 0; i < 30; i++) { Thread.Sleep(100); var m = FindWindow("#32770", "Tek Tuş"); if (m != IntPtr.Zero) { Thread.Sleep(200); PostMessage(m, 0x111, (IntPtr)6, IntPtr.Zero); De("1"); return 0; } }
            De("0"); return 1;
        }
        if (a[0] == "pencere") { var h = FindWindow(null, "Tek Tuş"); RECT w; if (h == IntPtr.Zero) return 2; GetWindowRect(h, out w); using (var b = new Bitmap(w.r - w.l, w.b - w.t)) { using (var g = Graphics.FromImage(b)) { var dc = g.GetHdc(); PrintWindow(h, dc, 2); g.ReleaseHdc(dc); } b.Save(a[1]); } return 0; }
        if (a[0] == "qr") {
            var h = FindWindow(null, "Tek Tuş"); if (h == IntPtr.Zero) return 2;
            
            RECT q = new RECT(); int en = 0;
            EnumChildWindows(h, (c, l) => { RECT r; GetWindowRect(c, out r); int w = r.r - r.l, g = r.b - r.t; if (IsWindowVisible(c) && Math.Abs(w - g) < 3 && w > en) { en = w; q = r; } return true; }, IntPtr.Zero);
            if (en < 100) return 3;
            using (var b = new Bitmap(en, en)) { RECT w; GetWindowRect(h, out w); using (var tum = new Bitmap(w.r - w.l, w.b - w.t)) { using (var g = Graphics.FromImage(tum)) { var dc = g.GetHdc(); PrintWindow(h, dc, 2); g.ReleaseHdc(dc); } using (var g = Graphics.FromImage(b)) g.DrawImage(tum, new Rectangle(0, 0, en, en), new Rectangle(q.l - w.l, q.t - w.t, en, en), GraphicsUnit.Pixel); }
                int x0 = en, y0 = en, x1 = 0, y1 = 0; for (int y = 0; y < en; y++) for (int x = 0; x < en; x++) if (b.GetPixel(x, y).R < 100) { x0 = Math.Min(x0, x); y0 = Math.Min(y0, y); x1 = Math.Max(x1, x); y1 = Math.Max(y1, y); }
                int yedi = 0; while (b.GetPixel(x0 + yedi, y0).R < 100) yedi++; double k = yedi / 7.0; int n = (int)Math.Round((x1 - x0 + 1) / k); k = (x1 - x0 + 1.0) / n;
                var s = new StringBuilder(); for (int y = 0; y < n; y++) { for (int x = 0; x < n; x++) s.Append(b.GetPixel((int)(x0 + (x + .5) * k), (int)(y0 + (y + .5) * k)).R < 100 ? '1' : '0'); s.Append('\n'); } De(s.ToString()); }
            return 0;
        }
        if (a[0] == "xinput") { for (uint i = 0; i < 4; i++) { XS x; if (XInputGetState(i, out x) == 0) De(i + " " + x.b + " " + x.lt + " " + x.rt + " " + x.lx + " " + x.ly + " " + x.rx + " " + x.ry); } return 0; }
        if (a[0] == "titret") { uint i = uint.Parse(a[1]); var v = new XV { l = 40000, r = 20000 }; De(XInputSetState(i, ref v).ToString()); Thread.Sleep(300); v = new XV(); XInputSetState(i, ref v); return 0; }
        if (a[0] == "anim") { // odağı almayan, sürekli değişen küçük pencere: akışa hareket sağlar
            SetProcessDpiAwarenessContext((IntPtr)(-4)); var w = new Sessiz { FormBorderStyle = FormBorderStyle.None, StartPosition = FormStartPosition.Manual, TopMost = true, ShowInTaskbar = false, Bounds = new Rectangle(1900, 1000, 640, 360) }; int n = 0; var son = DateTime.Now.AddSeconds(int.Parse(a[1]));
            w.Show(); while (DateTime.Now < son) { n++; using (var g = w.CreateGraphics()) using (var b = new Bitmap(640, 360)) { using (var q = Graphics.FromImage(b)) { q.Clear(Color.FromArgb(n * 3 % 256, 60, 120)); for (int k = 0; k < 60; k++) q.FillRectangle(k % 2 == 0 ? Brushes.White : Brushes.Orange, (k * 53 + n * 7) % 640, (k * 37 + n * 3) % 360, 22, 14); q.DrawString(n.ToString(), new Font("Consolas", 60), Brushes.Black, 200, 120); } g.DrawImageUnscaled(b, 0, 0); } Application.DoEvents(); DwmFlush(); if (n % 3 == 0) DwmFlush(); }
            return 0; }
        // pencere
        SetProcessDpiAwarenessContext((IntPtr)(-4));
        var f = new Form { Text = "Tek Tuş deneme hedefi", FormBorderStyle = FormBorderStyle.None, StartPosition = FormStartPosition.Manual, TopMost = true, Bounds = new Rectangle(400, 200, 1000, 700), BackColor = Color.White, AutoScaleMode = AutoScaleMode.None };
        var renk = new Panel { Bounds = new Rectangle(20, 20, 300, 300), BackColor = Color.Red };
        var kutu = new TextBox { Bounds = new Rectangle(20, 400, 900, 200), Multiline = true, Font = new Font("Segoe UI", 20f) };
        bool r_ = true; renk.MouseDown += (o, e) => { r_ = !r_; renk.BackColor = r_ ? Color.Red : Color.Blue; renk.Refresh(); };
        MouseEventHandler bas = (o, e) => { var p = ((Control)o).PointToScreen(e.Location); De("{\"o\":\"bas\",\"d\":\"" + e.Button + "\",\"x\":" + p.X + ",\"y\":" + p.Y + "}"); };
        MouseEventHandler kalk = (o, e) => { var p = ((Control)o).PointToScreen(e.Location); De("{\"o\":\"kalk\",\"d\":\"" + e.Button + "\",\"x\":" + p.X + ",\"y\":" + p.Y + "}"); };
        foreach (Control c in new Control[] { f, renk }) { c.MouseDown += bas; c.MouseUp += kalk; c.MouseWheel += (o, e) => De("{\"o\":\"teker\",\"n\":" + e.Delta + "}"); c.MouseDoubleClick += (o, e) => De("{\"o\":\"cift\"}"); }
        kutu.TextChanged += (o, e) => De("{\"o\":\"yazi\",\"s\":" + J(kutu.Text) + "}");
        kutu.KeyDown += (o, e) => De("{\"o\":\"tus\",\"k\":\"" + e.KeyCode + "\",\"c\":" + (e.Control ? 1 : 0) + "}");
        f.Controls.AddRange(new Control[] { renk, kutu });
        f.Shown += (o, e) => { f.Activate(); De("{\"o\":\"hazir\"}"); };
        new Thread(() => { string s; while ((s = Console.ReadLine()) != null) if (s == "odak") De("{\"o\":\"odak\",\"v\":" + (GetForegroundWindow() == (IntPtr)f.Invoke((Func<IntPtr>)(() => f.Handle)) ? 1 : 0) + "}"); else if (s == "temizle") f.Invoke((Action)(() => kutu.Clear())); f.Invoke((Action)(() => f.Close())); }) { IsBackground = true }.Start();
        Application.Run(f); return 0;
    }
    [DllImport("user32.dll")] static extern bool SetProcessDpiAwarenessContext(IntPtr v);
}
