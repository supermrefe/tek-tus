using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Web.Script.Serialization;

namespace TekTus {
    /// Tailscale'in yalnız durumunu okur (özel ağdaki adresimiz). Giriş yapmaz, ayarına dokunmaz.
    static class Tailscale {
        static readonly string Klasor = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Tailscale");
        public static bool Kurulu { get { return File.Exists(Path.Combine(Klasor, "tailscale.exe")); } }
        /// Bağlıysa 100.x adresi, değilse null.
        public static string Ip() {
            if (!Kurulu) return null;
            try {
                using (var p = new Process { StartInfo = new ProcessStartInfo(Path.Combine(Klasor, "tailscale.exe"), "status --json --peers=false") { UseShellExecute = false, CreateNoWindow = true, RedirectStandardOutput = true, StandardOutputEncoding = Encoding.UTF8 } }) {
                    var b = new StringBuilder();
                    p.OutputDataReceived += (o, e) => { if (e.Data != null) lock (b) b.AppendLine(e.Data); };
                    p.Start(); p.BeginOutputReadLine();
                    if (!p.WaitForExit(6000)) { try { p.Kill(); } catch (InvalidOperationException) { } return null; }
                    p.WaitForExit();
                    var j = new JavaScriptSerializer { MaxJsonLength = 20000000 }.DeserializeObject(b.ToString()) as Dictionary<string, object>;
                    object s, l; if (j == null || !j.TryGetValue("BackendState", out s) || (s as string) != "Running" || !j.TryGetValue("TailscaleIPs", out l) || !(l is object[])) return null;
                    foreach (var x in (object[])l) { IPAddress a; if (IPAddress.TryParse(x as string, out a) && a.AddressFamily == AddressFamily.InterNetwork) return a.ToString(); }
                }
            } catch (Exception e) when (e is System.ComponentModel.Win32Exception || e is ArgumentException || e is InvalidOperationException) { }
            return null;
        }
        public static void Ac() { string g = Path.Combine(Klasor, "tailscale-ipn.exe"); if (File.Exists(g)) Process.Start(g); }
    }
}
