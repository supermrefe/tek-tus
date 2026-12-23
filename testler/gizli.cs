// Testi Windows'un ayrı, görünmez bir masaüstünde çalıştırır: pencere, tepsi simgesi, gösterge ya da odak değişimi
// kullanıcının ekranına düşmez. Kullanım: gizli.exe <program> <argümanlar…>. Kapanınca başlattığı her şey de kapanır.
using System; using System.Runtime.InteropServices; using System.Text;
static class G {
    [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] struct SI { public int cb; public string r1, masa, baslik; public int x, y, w, h, cw, ch, fa; public int flags; public short goster, r2; public IntPtr r3, gir, cik, hata; }
    [StructLayout(LayoutKind.Sequential)] struct PI { public IntPtr p, t; public int pid, tid; }
    [DllImport("user32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern IntPtr CreateDesktop(string ad, IntPtr a, IntPtr b, int f, uint erisim, IntPtr s);
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)] static extern bool CreateProcess(string u, StringBuilder k, IntPtr a, IntPtr b, bool miras, uint f, IntPtr o, string d, ref SI s, out PI p);
    [DllImport("kernel32.dll")] static extern IntPtr GetStdHandle(int n);
    [DllImport("kernel32.dll")] static extern bool SetHandleInformation(IntPtr h, int m, int f);
    [DllImport("kernel32.dll")] static extern IntPtr CreateJobObject(IntPtr a, string n);
    [DllImport("kernel32.dll")] static extern bool SetInformationJobObject(IntPtr j, int t, byte[] b, int n);
    [DllImport("kernel32.dll")] static extern bool AssignProcessToJobObject(IntPtr j, IntPtr p);
    [DllImport("kernel32.dll")] static extern int ResumeThread(IntPtr t);
    [DllImport("kernel32.dll")] static extern uint WaitForSingleObject(IntPtr h, uint ms);
    [DllImport("kernel32.dll")] static extern bool GetExitCodeProcess(IntPtr p, out int k);
    static int Main(string[] arg) {
        if (arg.Length == 0) return 64;
        if (CreateDesktop("TekTusTest", IntPtr.Zero, IntPtr.Zero, 0, 0x01FF, IntPtr.Zero) == IntPtr.Zero) { Console.Error.WriteLine("ayrı masaüstü açılamadı " + Marshal.GetLastWin32Error()); return 65; }
        var s = new SI { masa = @"WinSta0\TekTusTest", flags = 0x100, gir = GetStdHandle(-10), cik = GetStdHandle(-11), hata = GetStdHandle(-12) }; s.cb = Marshal.SizeOf(s); // standart giriş/çıkış bize ait kalır
        foreach (var h in new[] { s.gir, s.cik, s.hata }) SetHandleInformation(h, 1, 1);
        var j = CreateJobObject(IntPtr.Zero, null); var b = new byte[144]; BitConverter.GetBytes(0x2000).CopyTo(b, 16); // iş kapanınca süreçler de kapanır
        if (!SetInformationJobObject(j, 9, b, b.Length)) return 66;
        var k = new StringBuilder(); foreach (var a in arg) k.Append('"').Append(a.Replace("\"", "\\\"")).Append("\" ");
        Environment.SetEnvironmentVariable("TEKTUS_GIZLI", "1"); PI p;
        if (!CreateProcess(null, k, IntPtr.Zero, IntPtr.Zero, true, 0x08000004, IntPtr.Zero, null, ref s, out p)) { Console.Error.WriteLine("başlatılamadı " + Marshal.GetLastWin32Error()); return 67; }
        AssignProcessToJobObject(j, p.p); ResumeThread(p.t); if (WaitForSingleObject(p.p, 100000) != 0) { Console.Error.WriteLine("süre doldu (100 sn), kapatıldı"); return 68; } int c; GetExitCodeProcess(p.p, out c); return c;
    }
}
