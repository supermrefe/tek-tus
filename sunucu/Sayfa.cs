using System;
using System.Collections.Generic;
using System.IO;
using System.Text;

namespace TekTus {
    /// Bu bilgisayarın yanında duran Android uygulaması: eşleşmiş telefon buradan güncellenir, yeni telefon buradan indirir.
    static class Apk {
        static string Yol { get { return Path.Combine(Kasa.Bin, "Bilgisayarim.apk"); } }
        /// apk.txt: "4 1.3" (sürüm kodu, ad). Yoksa 0.
        public static int Kod(out string ad) {
            ad = ""; try { var p = File.ReadAllText(Path.Combine(Kasa.Bin, "apk.txt")).Trim().Split(' '); int k; if (p.Length == 2 && int.TryParse(p[0], out k) && File.Exists(Yol)) { ad = p[1]; return k; } } catch (IOException) { } catch (UnauthorizedAccessException) { }
            return 0;
        }
        public static byte[] Oku() { try { return File.ReadAllBytes(Yol); } catch (IOException) { return null; } catch (UnauthorizedAccessException) { return null; } }
    }

    /// Kare telefonun kendi kamerasıyla okutulunca açılan tek sayfa. Yalnız kare ekrandayken, yalnız iki adres (/ ve /Bilgisayarim.apk).
    /// Şifresizdir: eşleştirme bilgisi adresin # bölümündedir, tarayıcı onu ağa hiç göndermez. Denetim ve görüntü buradan geçmez.
    static class Sayfa {
        public static void Yanitla(Stream s, string ilk, Dictionary<string, string> b, string yerel, string ip) {
            string konak; b.TryGetValue("host", out konak); bool konakDogru = konak == yerel + ":" + Sunucu.Kapi || Program.Deneme && konak == "10.0.2.2:" + Sunucu.Kapi; // başka bir ad üzerinden (DNS oyunu) gelinmesin
            if (!Eslestirme.Acik || !konakDogru || b.ContainsKey("content-length") || b.ContainsKey("transfer-encoding")) return;
            string ad; int kod = Apk.Kod(out ad);
            if (ilk == "GET / HTTP/1.1" || ilk == "GET /?y HTTP/1.1") Yaz(s, "text/html; charset=utf-8", "", Encoding.UTF8.GetBytes(Html.Replace("{SURUM}", kod > 0 ? ad : "")));
            else if (ilk == "GET /Bilgisayarim.apk HTTP/1.1" && kod > 0) { var g = Apk.Oku(); if (g == null) return; Kasa.Gunluk("Uygulama indirildi (" + ad + ") " + ip); Yaz(s, "application/vnd.android.package-archive", "Content-Disposition: attachment; filename=\"Bilgisayarim-" + ad + ".apk\"\r\n", g); }
        }
        static void Yaz(Stream s, string tur, string ek, byte[] g) {
            var h = Encoding.ASCII.GetBytes("HTTP/1.1 200 OK\r\nContent-Type: " + tur + "\r\nContent-Length: " + g.Length + "\r\n" + ek + "Cache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'\r\nConnection: close\r\n\r\n");
            s.Write(h, 0, h.Length); s.Write(g, 0, g.Length); s.Flush();
        }
        // tektus4: yalnız kendini güncelleyebilen sürümler (1.4+) bu adı tanır; daha eskisi yüklüyse sayfa yeni sürümü indirtir.
        const string Html = @"<!doctype html><html lang=tr><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>Bilgisayarım</title>
<style>*{box-sizing:border-box}body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:radial-gradient(circle at 50% 18%,#14283a,#0d1522 42%,#090c13);color:#f2f5fa;font:17px/1.5 system-ui,sans-serif;padding:24px}main{width:100%;max-width:380px}svg{display:block;width:132px;margin:0 auto 20px}h1{font-size:26px;line-height:1.25;margin:0 0 8px;text-align:center}p{color:#a3b0c2;margin:0 0 22px;text-align:center}a.d{display:block;text-align:center;text-decoration:none;font-weight:600;border-radius:28px;padding:15px 20px;margin:0 0 12px;background:#1d2635;color:#f2f5fa}a.asil{background:#3ddc84;color:#04200f}a:focus-visible{outline:3px solid #fff;outline-offset:2px}ol{list-style:none;padding:0;margin:0 0 20px;counter-reset:n}li{counter-increment:n;padding:0 0 12px 40px;position:relative}li:before{content:counter(n);position:absolute;left:0;top:0;width:26px;height:26px;border-radius:13px;background:#3ddc8426;color:#3ddc84;font-size:14px;line-height:26px;text-align:center}[hidden]{display:none!important}</style>
<main><svg viewBox='0 0 150 100' fill=none stroke=#dce4ef stroke-width=5 stroke-linecap=round stroke-linejoin=round aria-hidden=true><rect x=6 y=6 width=96 height=62 rx=8 /><path d='M54 68v18M34 90h40'/><rect x=112 y=26 width=32 height=60 rx=7 fill=#0e1521 /><circle cx=128 cy=56 r=5 fill=#3ddc84 stroke=none /></svg>
<section id=var><h1>Bilgisayarına bağlan</h1><p>Uygulama yüklüyse açılır ve bağlanır.</p><a class='d asil' id=ac>Bağlan</a><a class=d id=gec href='#'>Uygulama yüklü değil</a></section>
<section id=yok hidden><h1>Önce uygulamayı yükle</h1><p>Bir kez yapılır. Sonraki sürümler kendiliğinden gelir.</p><ol><li>İndir'e dokun. Uyarı çıkarsa indirmeyi onayla.<li>İnen dosyayı aç, <b>Yükle</b> ya da <b>Güncelle</b> de.<li>Bu sayfaya dön, Bağlan'a dokun.</ol><a class='d asil' id=indir href='/Bilgisayarim.apk'>İndir {SURUM}</a><a class=d id=ac2>Bağlan</a></section>
<section id=bozuk hidden><h1>Kareyi yeniden okut</h1><p>Bilgisayardaki Tek Tuş penceresinde duran kareyi telefonun kamerasıyla okut.</p></section></main>
<script>(function(){var k=location.hash.slice(1),y=k.charAt(0)=='!';if(y)k=k.slice(1);function g(i,v){document.getElementById(i).hidden=!v}
if(!/^[A-Za-z0-9_-]{49,90}$/.test(k)){g('var',0);g('bozuk',1);return}
var geri=location.origin+'/?y#!'+k,u='intent://e/'+k+'#Intent;scheme=tektus4;package=tr.barlas.tektus;S.browser_fallback_url='+encodeURIComponent(geri)+';end';
function yok(){g('var',0);g('yok',1)}document.getElementById('ac').href=document.getElementById('ac2').href=u;document.getElementById('gec').onclick=function(e){e.preventDefault();yok()};if(y)yok();else location.href=u})()</script>";
    }
}
