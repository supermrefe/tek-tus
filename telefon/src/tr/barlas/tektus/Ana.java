package tr.barlas.tektus;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Tek ekran: aç → bağlan → oyna. Geri hareketi menüyü açar. */
public final class Ana extends Activity implements SurfaceHolder.Callback {
    private static final int ZEMIN = 0xFF0B1016, YUZEY = 0xF017202B, DUGME = 0xFF243140, YAZI = 0xFFEEF3F8, SOLUK = 0xFFA9B6C4, VURGU = 0xFF3DDC84, KOYU = 0xFF06210F;
    private final Handler ui = new Handler(Looper.getMainLooper()); private Kimlik kimlik; private SharedPreferences p; private float dp;
    private FrameLayout kok; private SurfaceView yuzey; private ImageView imlec; private LinearLayout kart; private ScrollView kartKap, menu; private TextView hud, serit; private Yazici yazici; private QrTara tara;
    private Kol kol; private Video video; private Ses ses; private volatile Akis akis; private volatile Baglanti bag; private volatile int nesil; private int deneme; private boolean acik, baglandi, goruntu, elleKesti, ayrildi, kolVardi; private ExecutorService gonderen; private WifiManager.WifiLock wifi; private Surface hazirYuzey;
    private int pcW = 1920, pcH = 1080, monitor, monitorSay = 1; private float imX, imY; private boolean imVar;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); dp = getResources().getDisplayMetrics().density; kimlik = new Kimlik(this); p = getSharedPreferences("ayar", MODE_PRIVATE); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); getWindow().setStatusBarColor(ZEMIN); getWindow().setNavigationBarColor(ZEMIN);
        kok = new FrameLayout(this); kok.setBackgroundColor(Color.BLACK); kok.setFocusableInTouchMode(true); kok.setDefaultFocusHighlightEnabled(false); yuzey = new SurfaceView(this); yuzey.getHolder().addCallback(this); kok.addView(yuzey, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        imlec = new ImageView(this); imlec.setVisibility(View.GONE); imlec.setPivotX(0); imlec.setPivotY(0); kok.addView(imlec, new FrameLayout.LayoutParams(-2, -2)); yazici = new Yazici(this); kok.addView(yazici, new FrameLayout.LayoutParams(1, 1));
        hud = yazi("", 12, YAZI); hud.setBackgroundColor(0x99000000); hud.setPadding(d(8), d(3), d(8), d(3)); hud.setFontFeatureSettings("tnum"); hud.setVisibility(View.GONE); kok.addView(hud, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
        serit = yazi("", 14, 0xFFFFE9C4); serit.setBackground(yuvar(0xF05A3A08, 10)); serit.setPadding(d(14), d(9), d(14), d(9)); serit.setVisibility(View.GONE); FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); sl.topMargin = d(12); kok.addView(serit, sl);
        kart = new LinearLayout(this); kart.setOrientation(LinearLayout.VERTICAL); kart.setGravity(Gravity.CENTER); kart.setPadding(d(32), d(20), d(32), d(20)); kartKap = new ScrollView(this); kartKap.setFillViewport(true); kartKap.setBackgroundColor(ZEMIN); kartKap.addView(kart, new FrameLayout.LayoutParams(-1, -2)); kok.addView(kartKap, new FrameLayout.LayoutParams(-1, -1));
        menu = new ScrollView(this); menu.setVisibility(View.GONE); menu.setBackgroundColor(YUZEY); kok.addView(menu, new FrameLayout.LayoutParams(d(380), -1, Gravity.END)); setContentView(kok);
        kok.addOnLayoutChangeListener((v, l, t, r, a, ol, ot, or, ob) -> { if (r - l != or - ol || a - t != ob - ot) kok.post(this::sigdir); }); yuzey.setOnTouchListener(this::dokun); kok.setOnTouchListener(this::dokun);
        kol = new Kol(this, new Kol.Olay() { public void takildi(String ad, int vid, int pid) { kolVardi = true; bildir(ad + " bağlandı", 2500); kolSoyle(ad, vid, pid); menuKur(); } public void cikti(boolean v) { if (!v) bildir("Oyun kolu çıktı. Kolu yeniden bağla.", 0); menuKur(); } });
        kol.telefonTitre = p.getBoolean("titre", true); wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tektus"); wifi.setReferenceCounted(false); hizliEkran(); niyet(getIntent());
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); niyet(i); if (acik && beklenenKare != null) onayIste(); }
    @Override public void onWindowFocusChanged(boolean v) { super.onWindowFocusChanged(v); if (v) tamEkran(); kol.ara(!v || menuAcik()); }
    @Override protected void onStart() { super.onStart(); acik = true; ayrildi = false; tamEkran(); kol.tara(); if (beklenenKare != null) onayIste(); else if (!kimlik.var()) karsila(); else if (!elleKesti) { deneme = 0; baglan(null); } }
    /** Ana ekrana dönünce Android onStop'u saniyelerce geciktirebilir; bağlantı beklemeden kesilir ki basılı tuş ve kol açık kalmasın. */
    @Override protected void onUserLeaveHint() { super.onUserLeaveHint(); if (bag != null) { ayrildi = true; kapat(); } }
    @Override protected void onResume() { super.onResume(); if (ayrildi && acik && bag == null && beklenenKare == null && !elleKesti && kimlik.var()) { deneme = 0; baglan(null); } ayrildi = false; }
    @Override protected void onStop() { super.onStop(); acik = false; taraKapat(); kapat(); }
    @Override protected void onDestroy() { super.onDestroy(); kol.bitir(); }
    private void tamEkran() { getWindow().setDecorFitsSystemWindows(false); WindowInsetsController c = getWindow().getInsetsController(); if (c != null) { c.hide(WindowInsets.Type.systemBars()); c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); } }
    /** Aynı çözünürlükte en yüksek yenileme hızı: kare ekrana daha az bekleyerek çıkar. */
    private void hizliEkran() { Display e = getDisplay(); Display.Mode s = e.getMode(), en = s; for (Display.Mode m : e.getSupportedModes()) if (m.getPhysicalWidth() == s.getPhysicalWidth() && m.getPhysicalHeight() == s.getPhysicalHeight() && m.getRefreshRate() > en.getRefreshRate()) en = m; WindowManager.LayoutParams l = getWindow().getAttributes(); l.preferredDisplayModeId = en.getModeId(); getWindow().setAttributes(l); }

    // ---------- küçük arayüz parçaları ----------
    private int d(float x) { return Math.round(x * dp); }
    private static Drawable yuvar(int r, float y) { GradientDrawable g = new GradientDrawable(); g.setColor(r); g.setCornerRadius(y * android.content.res.Resources.getSystem().getDisplayMetrics().density); return g; }
    private TextView yazi(String s, float b, int r) { TextView t = new TextView(this); t.setText(s); t.setTextSize(b); t.setTextColor(r); t.setLineSpacing(0, 1.12f); return t; }
    private Button dugme(String s, boolean asil, Runnable is) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(15); b.setTextColor(asil ? KOYU : YAZI); b.setStateListAnimator(null); b.setMinHeight(d(48)); b.setPadding(d(14), 0, d(14), 0); StateListDrawable g = new StateListDrawable(); GradientDrawable o = (GradientDrawable) yuvar(asil ? VURGU : DUGME, 12); o.setStroke(d(3), 0xFFFFFFFF); g.addState(new int[]{android.R.attr.state_focused}, o); g.addState(new int[0], yuvar(asil ? VURGU : DUGME, 12)); b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, null)); b.setOnClickListener(v -> is.run()); return b;
    }
    private void kartGoster(String baslik, String metin, String[] adim, Object... dugmeler) {
        kart.removeAllViews(); ImageView i = new ImageView(this); i.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager())); kart.addView(i, new LinearLayout.LayoutParams(d(64), d(64))); TextView b = yazi(baslik, 23, YAZI); b.setTypeface(Typeface.create("sans-serif-medium", 0)); b.setGravity(Gravity.CENTER); b.setPadding(0, d(10), 0, d(4)); kart.addView(b, orta());
        if (metin != null) { TextView m = yazi(metin, 16, SOLUK); m.setGravity(Gravity.CENTER); m.setMaxWidth(d(460)); kart.addView(m, orta()); } if (adim != null) { StringBuilder s = new StringBuilder(); for (int k = 0; k < adim.length; k++) s.append(k > 0 ? "\n" : "").append(k + 1).append(".  ").append(adim[k]); TextView m = yazi(s.toString(), 16, SOLUK); m.setMaxWidth(d(480)); m.setPadding(0, d(8), 0, 0); m.setLineSpacing(d(5), 1); kart.addView(m, orta()); }
        LinearLayout sira = new LinearLayout(this); sira.setPadding(0, d(18), 0, 0); for (int k = 0; k + 1 < dugmeler.length; k += 2) { Button x = dugme((String) dugmeler[k], k == 0, (Runnable) dugmeler[k + 1]); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, d(52)); l.setMargins(d(6), 0, d(6), 0); x.setMinWidth(d(160)); sira.addView(x, l); if (k == (odakSon ? dugmeler.length - 2 : 0)) x.post(x::requestFocus); } odakSon = false; kart.addView(sira, orta()); kartKap.setVisibility(View.VISIBLE); menuKapat(); kol.ara(true); imlec.setVisibility(View.GONE); serit.setVisibility(View.GONE);
    }
    private static LinearLayout.LayoutParams orta() { return new LinearLayout.LayoutParams(-2, -2); }
    private final Runnable seritKapat = () -> serit.setVisibility(View.GONE);
    private void bildir(String s, int ms) { ui.removeCallbacks(seritKapat); serit.setText(s); serit.setVisibility(View.VISIBLE); serit.bringToFront(); if (ms > 0) ui.postDelayed(seritKapat, ms); }

    // ---------- eşleştirme ----------
    private String beklenenKare;
    private void karsila() { kartGoster("Bu telefonu bilgisayarına bağla", "Bir kez yapılır. Sonra uygulamaya dokunman yeter.", new String[]{"Bilgisayarda Tek Tuş penceresini aç (saatin yanındaki simge).", "Aşağıdaki düğmeye dokun, kamerayı ekrandaki kareye tut."}, "Kareyi okut", (Runnable) this::kamera); }
    private void kamera() { if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.CAMERA}, 1); else taraAc(); }
    @Override public void onRequestPermissionsResult(int k, String[] a, int[] s) { if (s.length > 0 && s[0] == PackageManager.PERMISSION_GRANTED) taraAc(); else kartGoster("Kamera izni gerekli", "Yalnız bilgisayardaki kareyi okumak için kullanılır; görüntü kaydedilmez.", null, "İzin ver", (Runnable) this::kamera, "Ayarları aç", (Runnable) () -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)))); }
    private void taraAc() {
        taraKapat(); tara = new QrTara(this, new QrTara.Sonuc() { public void bulundu(String s) { taraKapat(); eslestir(s); } public void olmadi(String n) { taraKapat(); kartGoster("Kare okunamadı", n, null, "Yeniden dene", (Runnable) Ana.this::kamera); } });
        kartKap.setVisibility(View.GONE); kok.addView(tara, new FrameLayout.LayoutParams(-1, -1)); bildir("Bilgisayardaki kareyi ortala", 0);
    }
    private void taraKapat() { if (tara == null) return; QrTara t = tara; tara = null; t.bitir(); kok.removeView(t); serit.setVisibility(View.GONE); }
    private void niyet(Intent i) { if (i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) { beklenenKare = i.getData().toString(); setIntent(new Intent()); } }
    /** Bağlantı başka bir uygulamadan (kamera uygulaması, web sayfası) geldiyse önce sorulur. */
    private boolean odakSon; // onay kartında odak "Vazgeç"te: oyunda basılan A tuşu yanlışlıkla onaylamasın
    @SuppressWarnings("unchecked") private void onayIste() {
        String k = beklenenKare; beklenenKare = null; ayrildi = false; Object[] q = kareCoz(k); if (q == null) { if (bag == null) gecersiz(); else bildir("Bu kare Tek Tuş'a ait değil", 3000); return; }
        odakSon = true; kartGoster("Yeni bir bilgisayara bağlanılsın mı?", "Adres: " + String.join(", ", (List<String>) q[2]) + "\nYalnız kareyi kendi bilgisayarının ekranından okuttuysan onayla.", null, "Bağlan", (Runnable) () -> eslestir(k), "Vazgeç", (Runnable) () -> { if (baglandi && goruntu) { kartKap.setVisibility(View.GONE); kol.ara(false); kok.requestFocus(); } else if (kimlik.var()) baglan(null); else karsila(); });
    }
    private static Object[] kareCoz(String s) {
        try { byte[] q = Base64.getUrlDecoder().decode(s.substring(s.indexOf("e/") + 2)); if (q[0] != 1 || q.length < 37 || q.length > 65 || (q.length - 33) % 4 != 0) return null; List<String> a = new ArrayList<>(); for (int i = 33; i < q.length; i += 4) a.add((q[i] & 255) + "." + (q[i + 1] & 255) + "." + (q[i + 2] & 255) + "." + (q[i + 3] & 255)); return new Object[]{Arrays.copyOfRange(q, 1, 17), Baglanti.b64(Arrays.copyOfRange(q, 17, 33)), a}; }
        catch (RuntimeException e) { return null; }
    }
    private void gecersiz() { kartGoster("Bu kare Tek Tuş'a ait değil", "Bilgisayardaki Tek Tuş penceresinde görünen kareyi okut.", null, "Yeniden dene", (Runnable) this::kamera); }
    private void eslestir(String s) { Object[] q = kareCoz(s); if (q == null) { gecersiz(); return; } deneme = 0; elleKesti = false; baglan(q); }

    // ---------- bağlantı ----------
    @SuppressWarnings("unchecked") private void baglan(Object[] yeni) {
        kapat(); if (!acik) return; final int n = nesil; if (kartKap.getVisibility() != View.VISIBLE || deneme == 0) kartGoster("Bağlanıyor…", null, null);
        new Thread(() -> {
            Baglanti b = null; boolean kayitli = false; int kod = 0; String neden = "";
            try {
                byte[] iz = yeni != null ? (byte[]) yeni[0] : kimlik.iz(); List<String> adr = yeni != null ? (List<String>) yeni[2] : kimlik.adresler(); Kimlik.Anahtar an = yeni != null ? kimlik.uret() : null; b = Baglanti.yaris(adr, iz, 3500); if (n != nesil) { b.close(); return; } bag = b;
                b.gir(an != null ? an : kimlik, kimlik.id(), yeni != null ? (String) yeni[1] : null, Build.MODEL); if (n != nesil && yeni == null) { b.close(); return; } if (yeni != null) { kimlik.kaydet(b.id, iz, adr, b.bilgisayar, an); kayitli = true; } kimlik.adresEkle(b.adresler); b.s.setSoTimeout(6000); final Baglanti bb = b; ui.post(() -> { if (n == nesil) baglandi(bb); }); ayarYolla(b); String ad = kol.ad(); if (ad != null) for (int i : InputDevice.getDeviceIds()) { InputDevice c = InputDevice.getDevice(i); if (Kol.kolMu(c)) b.metin(kolJson(c.getName(), c.getVendorId(), c.getProductId())); }
                while (n == nesil) { Baglanti.Ileti i = b.oku(); if (i.metin != null) { if ("udp".equals(Baglanti.al(i.metin, "t"))) akisAc(n, b, i.metin); } else ikili(i.ikili); }
            } catch (Baglanti.Kapandi e) { kod = e.kod; neden = e.neden; } catch (Exception e) { android.util.Log.w("tektus", "bağlantı", e); neden = String.valueOf(e.getMessage()); }
            if (b != null) b.close(); final int k = kod; final String z = neden; final Object[] y = kayitli ? null : yeni; ui.post(() -> { if (n == nesil) koptu(k, z, y); }); // eşleştikten sonra kopan bağlantı kendiliğinden yeniden kurulur
        }, "baglanti").start();
    }
    private void baglandi(Baglanti b) { baglandi = true; deneme = 0; if (!wifi.isHeld()) wifi.acquire(); if (gonderen == null) gonderen = Executors.newSingleThreadExecutor(); kartGoster("Görüntü geliyor…", null, null); final int n = nesil; ui.post(new Runnable() { int say; public void run() { if (n != nesil) return; gonder(x -> x.metin("{\"t\":\"p\"}")); if (++say % 5 == 0) olcumYolla(); Akis a = akis; if (a != null && Akis.us() - a.sonPaket > 4000000 && say > 5) { gonder(Baglanti::close); return; } hudYaz(); ui.postDelayed(this, 1000); } }); }
    private void akisAc(int n, Baglanti b, String j) throws Exception {
        byte[] k = Base64.getDecoder().decode(Baglanti.al(j, "anahtar")); final Ses s = new Ses(); s.sustur = !p.getBoolean("ses", true);
        final Akis[] kap = new Akis[1]; final Video v = new Video(() -> { Akis a = kap[0]; if (a != null) new Thread(a::anahtarIste).start(); }, () -> ui.post(() -> { if (n == nesil) goruntuGeldi(); })); v.acilmadi = () -> ui.post(() -> { if (n == nesil) kucult(); });
        Akis a = kap[0] = new Akis(b.adres, Integer.parseInt(Baglanti.al(j, "kapi")), (int) Long.parseLong(Baglanti.al(j, "oturum")), k, new Akis.Dinleyici() { public void kare(byte[] d, int u, boolean ah, int w, int h, long an, boolean hevc) { v.ver(d, u, ah, w, h, an, hevc); } public void ses(byte[] d, int o, int u) { s.ver(d, o, u); } public void titresim(int i, int bb, int kk) { kol.titret(i, bb, kk); } });
        v.akis = a; ui.post(() -> { if (n != nesil) { a.bitir(); v.bitir(); s.bitir(); return; } akis = a; video = v; ses = s; if (hazirYuzey != null) v.yuzey(hazirYuzey); a.basla(); kol.akis = a; });
    }
    private void goruntuGeldi() { goruntu = true; kartKap.setVisibility(View.GONE); kol.ara(menuAcik()); kok.requestFocus(); imlecCiz(); if (!p.contains("ipucu")) { p.edit().putBoolean("ipucu", true).apply(); bildir("Menü: ekranın kenarından içeri kaydır, açılmazsa bir daha", 7000); } }
    private void koptu(int kod, String neden, Object[] yeni) {
        boolean vardi = baglandi; kapat(); Runnable yeniden = () -> { deneme = 0; elleKesti = false; baglan(null); };
        if (kod == 4004) { kartGoster("Karenin süresi dolmuş", "Bilgisayardaki pencerede yeni bir kare var; onu okut.", null, "Kareyi okut", (Runnable) this::kamera); return; } if (yeni == null && kod == 4001 || "unutuldu".equals(neden)) { kimlik.unut(); kartGoster("Bu telefonun izni kaldırılmış", "Yeniden bağlanmak için bilgisayardaki kareyi okut.", null, "Kareyi okut", (Runnable) this::kamera); return; }
        if (kod == 4002) { kartGoster("Başka bir telefon bağlandı", "Aynı anda tek telefon oynayabilir.", null, "Geri al", yeniden); return; } if (kod == 4003 && !"ag".equals(neden)) { kartGoster("Bağlantı bilgisayardan kesildi", null, null, "Yeniden bağlan", yeniden); return; }
        if (yeni != null) { kartGoster("Bilgisayara ulaşılamadı", "Telefon evdeki Wi-Fi'da mı? Dışarıdaysan iki tarafta da Tailscale açık olmalı.", null, kimlik.var() ? new Object[]{"Kareyi yeniden okut", (Runnable) this::kamera, "Eski bilgisayara dön", yeniden} : new Object[]{"Kareyi yeniden okut", (Runnable) this::kamera}); return; }
        deneme++; if (vardi) kartGoster("Bağlantı koptu, yeniden deneniyor…", null, null); else if (deneme >= 2) { boolean ts = getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn") != null; Object[] g = ts ? new Object[]{"Yeniden dene", yeniden, "Tailscale'i aç", (Runnable) () -> startActivity(getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn"))} : new Object[]{"Yeniden dene", yeniden}; kartGoster("Bilgisayara ulaşılamıyor", "Denemeye devam ediyorum.", new String[]{"Bilgisayar açık, uyanık ve Windows oturumu açık olmalı.", "Bilgisayarda Tek Tuş çalışıyor olmalı.", "Evde: aynı Wi-Fi. Dışarıda: telefonda Tailscale açık."}, g); }
        final int n = nesil; ui.postDelayed(() -> { if (n == nesil && acik && !elleKesti) baglan(null); }, Math.min(6000, 300L << Math.min(5, deneme)));
    }
    private void kapat() { nesil++; kol.ara(true); baglandi = goruntu = false; kol.akis = null; Baglanti b = bag; bag = null; if (b != null) new Thread(b::close).start(); Akis a = akis; akis = null; if (a != null) a.bitir(); if (video != null) video.bitir(); video = null; if (ses != null) ses.bitir(); ses = null; if (wifi != null && wifi.isHeld()) wifi.release(); kol.titret(0, 0, 0); basili = 0; }
    private interface Is { void yap(Baglanti b) throws Exception; }
    private void gonder(Is is) { final Baglanti b = bag; if (b == null || !baglandi || gonderen == null) return; gonderen.execute(() -> { try { is.yap(b); } catch (Exception e) { b.close(); } }); }
    private int enCok = 1440, varsayilan; // enCok: çözücünün bu açılışta açabildiği en büyük boyut
    private int yukseklik() { if (varsayilan == 0) varsayilan = Video.yapar(2560, 1440, 60) ? 1440 : 1080; return Math.min(enCok, p.getInt("yukseklik", varsayilan)); }
    private void kucult() { int y = yukseklik(); if (y <= 720) return; enCok = y > 1080 ? 1080 : 720; bildir("Bu telefon " + y + "p görüntüyü açamadı; " + enCok + "p'ye geçildi.", 7000); gonder(this::ayarYolla); menuKur(); }
    private void ayarYolla(Baglanti b) throws Exception { int y = yukseklik(); b.metin("{\"t\":\"ayar\",\"monitor\":" + monitor + ",\"yukseklik\":" + y + ",\"fps\":" + p.getInt("fps", 60) + ",\"mbit\":" + (y >= 1440 ? 100 : y >= 1080 ? 60 : 25) + ",\"hevc\":" + Video.hevcVar() + ",\"ses\":true}"); }
    private void ayarDegis(String k, int v) { enCok = 1440; p.edit().putInt(k, v).apply(); gonder(this::ayarYolla); menuKur(); }
    private static String kolJson(String ad, int vid, int pid) { return "{\"t\":\"kol\",\"ad\":\"" + ad.replaceAll("[^\\p{L}\\p{N} ._()-]", "") + "\",\"vid\":" + vid + ",\"pid\":" + pid + "}"; }
    private void kolSoyle(String ad, int vid, int pid) { gonder(b -> b.metin(kolJson(ad, vid, pid))); }

    // ---------- ölçüm ----------
    private int eCiz, eKare, eKayip, eIstenen, eAtilan, eOnar; private long eTop, eAg, eBay, eT = Akis.us(); private String olcum = "";
    private void hudYaz() {
        Akis a = akis; Video v = video; if (a == null || v == null) { eCiz = eKare = eKayip = eIstenen = eAtilan = eOnar = 0; eTop = eAg = eBay = 0; eT = Akis.us(); return; } long t = Akis.us(); double sn = Math.max(.1, (t - eT) / 1e6); int c = v.cizilen - eCiz, k = a.kareSay - eKare; long top = v.toplamUs - eTop, ag = a.agToplamUs - eAg, by = a.baytSay - eBay; int at = a.atilanSay - eAtilan, ky = a.kayipSay - eKayip, is = a.istenenSay - eIstenen, on = a.onarilanSay - eOnar;
        eCiz = v.cizilen; eKare = a.kareSay; eTop = v.toplamUs; eAg = a.agToplamUs; eBay = a.baytSay; eAtilan = a.atilanSay; eKayip = a.kayipSay; eIstenen = a.istenenSay; eOnar = a.onarilanSay; eT = t; double top_ = c > 0 ? top / 1000. / c : 0, ag_ = k > 0 ? ag / 1000. / k : 0;
        olcum = String.format(Locale.ROOT, "\"fps\":%.1f,\"toplamMs\":%.1f,\"agMs\":%.1f,\"cozmeMs\":%.1f,\"rttMs\":%.1f,\"mbit\":%.1f,\"onarilan\":%d,\"atilan\":%d,\"kayip\":%d,\"istenen\":%d,\"en\":%d,\"boy\":%d", c / sn, top_, ag_, v.cozmeUs / 1000., a.rttUs / 1000., by * 8 / sn / 1e6, on, at, ky, is, v.genislik, v.yukseklik);
        if (hud.getVisibility() == View.VISIBLE) hud.setText(String.format(new Locale("tr"), "%.0f kare/sn · toplam %.0f ms · ağ %.0f · çözme %.0f · %.1f Mbit · kayıp %d · atılan %d · %dp", c / sn, top_, ag_, v.cozmeUs / 1000., by * 8 / sn / 1e6, ky, at, v.yukseklik));
    }
    private void olcumYolla() { if (!olcum.isEmpty() && goruntu) { final String o = olcum; gonder(b -> b.metin("{\"t\":\"olc\"," + o + "}")); } }

    // ---------- bilgisayardan gelen bilgiler ----------
    private void ikili(byte[] d) {
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        switch (d[0]) {
            case 2: { final boolean v = d[1] != 0; final int x = b.getShort(2), y = b.getShort(4); ui.post(() -> { imVar = v; imX = x; imY = y; imlecCiz(); }); break; }
            case 3: { int w = b.getShort(1) & 0xffff, h = b.getShort(3) & 0xffff; if (w == 0 || h == 0 || d.length < 5 + w * h * 4) break; int[] r = new int[w * h]; for (int i = 0; i < r.length; i++) { int o = 5 + i * 4; r[i] = (d[o + 3] & 255) << 24 | (d[o] & 255) << 16 | (d[o + 1] & 255) << 8 | d[o + 2] & 255; } Bitmap m = Bitmap.createBitmap(r, w, h, Bitmap.Config.ARGB_8888); m.setDensity(Bitmap.DENSITY_NONE); ui.post(() -> { BitmapDrawable z = new BitmapDrawable(getResources(), m); imlec.setScaleType(ImageView.ScaleType.MATRIX); imlec.setImageDrawable(z); imlec.setLayoutParams(new FrameLayout.LayoutParams(w, h)); }); break; }
            case 4: { String j = new String(d, 1, d.length - 1, StandardCharsets.UTF_8); final int s = Integer.parseInt(Baglanti.al(j, "secili")); String[] e = j.substring(j.indexOf('[')).split("\\},\\{"); final int w = Integer.parseInt(Baglanti.al(e[s], "w")), h = Integer.parseInt(Baglanti.al(e[s], "h")), n = e.length; ui.post(() -> { monitor = s; monitorSay = n; pcW = w; pcH = h; sigdir(); menuKur(); }); break; }
            case 5: { final String s = new String(d, 1, d.length - 1, StandardCharsets.UTF_8); ui.post(() -> { switch (s) { case "kilitli": bildir("Bilgisayarda kilit ekranı ya da yönetici onayı açık; buradan görünmez.", 0); if (!goruntu) kartGoster("Bilgisayar kilitli", "Windows şifresi bilgisayarın başında girilmeli. Açılınca görüntü kendiliğinden gelir.", null); break; case "yonetici": bildir("Öndeki pencere yönetici yetkisinde; dokunma ona işlemez.", 6000); break; case "tamam": serit.setVisibility(View.GONE); break; case "ekran_yok": bildir("Bilgisayara bağlı açık bir ekran yok.", 0); break; default: bildir("Görüntü hazırlanıyor…", 0); } }); break; }
        }
    }
    private void sigdir() { int w = kok.getWidth(), h = kok.getHeight(); if (w == 0 || h == 0) return; float o = Math.min((float) w / pcW, (float) h / pcH); FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) yuzey.getLayoutParams(); int a = Math.round(pcW * o), b = Math.round(pcH * o); if (l.width != a || l.height != b) { l.width = a; l.height = b; yuzey.setLayoutParams(l); } yuzey.post(this::imlecCiz); }
    private void imlecCiz() { imlec.setVisibility(imVar && goruntu ? View.VISIBLE : View.GONE); float o = (float) yuzey.getWidth() / pcW; imlec.setTranslationX(yuzey.getLeft() + imX * o); imlec.setTranslationY(yuzey.getTop() + imY * o); float k = Math.max(o, .5f * dp / 2.6f); imlec.setScaleX(k); imlec.setScaleY(k); }
    public void surfaceCreated(SurfaceHolder h) { hazirYuzey = h.getSurface(); if (Build.VERSION.SDK_INT >= 30) try { hazirYuzey.setFrameRate(p.getInt("fps", 60), Surface.FRAME_RATE_COMPATIBILITY_DEFAULT); } catch (IllegalStateException e) { /* sürücü istemedi */ } if (video != null) video.yuzey(hazirYuzey); }
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    public void surfaceDestroyed(SurfaceHolder h) { hazirYuzey = null; if (video != null) video.yuzey(null); }

    // ---------- oyun kolu ----------
    private boolean menuAcik() { return menu.getVisibility() == View.VISIBLE || kartKap.getVisibility() == View.VISIBLE || tara != null; }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int c = e.getKeyCode(); boolean k = Kol.kolMu(e.getDevice()) && (KeyEvent.isGamepadButton(c) || c >= KeyEvent.KEYCODE_DPAD_UP && c <= KeyEvent.KEYCODE_DPAD_CENTER);
        if (k && menuAcik()) { if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_A) return super.dispatchKeyEvent(new KeyEvent(e.getDownTime(), e.getEventTime(), e.getAction(), KeyEvent.KEYCODE_DPAD_CENTER, e.getRepeatCount())); if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_B) { if (e.getAction() == KeyEvent.ACTION_UP) menuKapat(); return true; } return super.dispatchKeyEvent(e); }
        if ((k || Kol.kolMu(e.getDevice()) && (c == KeyEvent.KEYCODE_BACK || c == KeyEvent.KEYCODE_MENU)) && kol.tus(e)) return true; return super.dispatchKeyEvent(e);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { if (!menuAcik() && kol.hareket(e)) return true; return super.dispatchGenericMotionEvent(e); }
    @Override public void onAttachedToWindow() { super.onAttachedToWindow(); if (Build.VERSION.SDK_INT >= 30) kok.requestUnbufferedDispatch(InputDevice.SOURCE_CLASS_JOYSTICK | InputDevice.SOURCE_CLASS_POINTER); }
    @SuppressWarnings("deprecation") @Override public void onBackPressed() { if (tara != null) { taraKapat(); if (kimlik.var()) baglan(null); else karsila(); } else if (menu.getVisibility() == View.VISIBLE) menuKapat(); else if (goruntu || baglandi) menuAc(); else super.onBackPressed(); }

    // ---------- menü ----------
    private void menuAc() { kol.ara(true); menuKur(); menu.setVisibility(View.VISIBLE); menu.bringToFront(); menu.post(() -> { View f = menu.findFocus(); if (f == null) menu.requestFocus(); }); }
    private void menuKapat() { if (menu.getVisibility() != View.VISIBLE) return; menu.setVisibility(View.GONE); kol.ara(menuAcik()); kok.requestFocus(); }
    private void sec(LinearLayout l, String ad, String[] s, int sec, java.util.function.IntConsumer f) { TextView t = yazi(ad, 13, SOLUK); t.setPadding(0, d(10), 0, d(4)); l.addView(t); LinearLayout r = new LinearLayout(this); for (int i = 0; i < s.length; i++) { final int k = i; Button b = dugme(s[i], i == sec, () -> f.accept(k)); b.setTextSize(14); b.setPadding(d(4), 0, d(4), 0); LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(0, d(48), 1); if (i > 0) x.leftMargin = d(6); r.addView(b, x); } l.addView(r); }
    private void menuKur() {
        if (menu == null) return; LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(d(18), d(12), d(18), d(18)); String a = kol == null ? null : kol.ad(); l.addView(yazi(a != null ? "Oyun kolu: " + a : "Oyun kolu takılı değil", 15, a != null ? VURGU : SOLUK));
        int y = yukseklik(), dk = dokunKipi(); sec(l, "Görüntü", new String[]{"720p", "1080p", "1440p"}, y == 720 ? 0 : y == 1080 ? 1 : 2, i -> ayarDegis("yukseklik", new int[]{720, 1080, 1440}[i])); sec(l, "Kare hızı", new String[]{"60", "120"}, p.getInt("fps", 60) == 120 ? 1 : 0, i -> ayarDegis("fps", i == 1 ? 120 : 60));
        sec(l, "Dokunmatik fare", new String[]{"Kapalı", "Doğrudan", "Fare gibi"}, dk, i -> { p.edit().putInt("dokun", i).apply(); menuKur(); }); boolean s = p.getBoolean("ses", true); sec(l, "Ses telefonda", new String[]{"Açık", "Kapalı"}, s ? 0 : 1, i -> { p.edit().putBoolean("ses", i == 0).apply(); if (ses != null) ses.sustur = i == 1; menuKur(); });
        boolean t = p.getBoolean("titre", true); sec(l, "Kolda titreşim yoksa telefon titresin", new String[]{"Evet", "Hayır"}, t ? 0 : 1, i -> { p.edit().putBoolean("titre", i == 0).apply(); kol.telefonTitre = i == 0; menuKur(); }); if (monitorSay > 1) { String[] m = new String[monitorSay]; for (int i = 0; i < m.length; i++) m[i] = "" + (i + 1); sec(l, "Ekran", m, monitor, i -> { monitor = i; gonder(this::ayarYolla); }); }
        sec(l, "Bilgisayar", new String[]{"Klavye", "Esc", "Pencereler", "Başlat"}, -1, i -> { if (i == 0) { menuKapat(); yazici.ac(); } else if (i == 1) tus(27); else if (i == 2) { tusHam(91, true); tus(9); tusHam(91, false); menuKapat(); } else tus(91); });
        sec(l, "Ölçüm satırı", new String[]{"Göster", "Gizle"}, hud.getVisibility() == View.VISIBLE ? 0 : 1, i -> { hud.setVisibility(i == 0 ? View.VISIBLE : View.GONE); menuKur(); }); sec(l, "", new String[]{"Oyuna dön", "Bağlantıyı kes"}, 0, i -> { if (i == 0) menuKapat(); else { elleKesti = true; kapat(); kartGoster("Bağlantı kesildi", null, null, "Yeniden bağlan", (Runnable) () -> { elleKesti = false; deneme = 0; baglan(null); }); } });
        int k = menu.getScrollY(); boolean acikti = menu.getVisibility() == View.VISIBLE; int[] od = odakYolu(menu.findFocus()); menu.removeAllViews(); menu.addView(l); if (acikti) menu.post(() -> { menu.scrollTo(0, k); if (od != null) try { ((ViewGroup) l.getChildAt(od[0])).getChildAt(od[1]).requestFocus(); } catch (RuntimeException e) { /* düğme kalmadı */ } });
    }
    private static int[] odakYolu(View f) { if (f == null || !(f.getParent() instanceof ViewGroup) || !(f.getParent().getParent() instanceof ViewGroup)) return null; ViewGroup r = (ViewGroup) f.getParent(); return new int[]{((ViewGroup) r.getParent()).indexOfChild(r), r.indexOfChild(f)}; }

    // ---------- dokunmatik fare (yedek) ----------
    private int dokunKipi() { return p.contains("dokun") ? p.getInt("dokun", 1) : kolVardi ? 0 : 1; } // kol pili bitince ekrana değen parmak oyunda tıklamasın
    private float bx, by, sx, sy, tekerArtik; private long bt; private int cokParmak, basili; private boolean oynadi; private final Runnable uzunBas = () -> { if (oynadi || cokParmak != 1) return; basili = 2; kok.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); };
    private void git(float x, float y) { float a = (x - yuzey.getLeft()) / yuzey.getWidth(), b = (y - yuzey.getTop()) / yuzey.getHeight(); if (a < 0 || b < 0 || a >= 1 || b >= 1) return; final byte[] g = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) 10).putShort((short) (int) (a * 65535)).putShort((short) (int) (b * 65535)).array(); gonder(z -> z.ikili(g)); }
    private void dugmeBas(int b, boolean v) { final byte[] g = {12, (byte) b, (byte) (v ? 1 : 0)}; gonder(z -> z.ikili(g)); }
    private void tik(int b) { dugmeBas(b, true); dugmeBas(b, false); }
    private void tusHam(int vk, boolean v) { final byte[] g = {14, (byte) vk, (byte) (vk >> 8), (byte) (v ? 1 : 0)}; gonder(z -> z.ikili(g)); }
    private void tus(int vk) { tusHam(vk, true); tusHam(vk, false); }
    private boolean dokun(View v, MotionEvent e) {
        if (menu.getVisibility() == View.VISIBLE) { if (e.getActionMasked() == MotionEvent.ACTION_UP) menuKapat(); return true; } int kip = dokunKipi(); if (!goruntu || kip == 0) return true; float ox = v == yuzey ? yuzey.getLeft() : 0, oy = v == yuzey ? yuzey.getTop() : 0, x = e.getX() + ox, y = e.getY() + oy;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: bx = sx = x; by = sy = y; bt = e.getEventTime(); cokParmak = 1; oynadi = false; basili = 0; tekerArtik = 0; if (kip == 1) git(x, y); kok.postDelayed(uzunBas, 420); break;
            case MotionEvent.ACTION_POINTER_DOWN: cokParmak = Math.max(cokParmak, e.getPointerCount()); kok.removeCallbacks(uzunBas); sx = x; sy = y; break;
            case MotionEvent.ACTION_MOVE: { float dx = x - sx, dy = y - sy; if (!oynadi && Math.hypot(x - bx, y - by) < d(8)) break; if (!oynadi) { oynadi = true; kok.removeCallbacks(uzunBas); if (cokParmak == 1 && (kip == 1 || basili == 2)) { basili = 1; dugmeBas(0, true); } } sx = x; sy = y;
                if (cokParmak >= 2) { tekerArtik += dy * 120 / d(36); int n = (int) (tekerArtik / 30) * 30; if (n != 0) { tekerArtik -= n; final byte[] g = ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) 13).putShort((short) n).putShort((short) 0).array(); gonder(z -> z.ikili(g)); } }
                else if (kip == 1) git(x, y); else { float h = (float) Math.hypot(dx, dy) / dp, o = pcW / (float) yuzey.getWidth() * (1 + Math.min(1.5f, h / 10)); final byte[] g = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN).put((byte) 11).putFloat(dx * o).putFloat(dy * o).array(); gonder(z -> z.ikili(g)); } break; }
            case MotionEvent.ACTION_UP: kok.removeCallbacks(uzunBas); if (basili == 1) dugmeBas(0, false); else if (!oynadi) { if (cokParmak >= 2 || basili == 2) tik(1); else tik(0); } basili = 0; break;
            case MotionEvent.ACTION_CANCEL: kok.removeCallbacks(uzunBas); if (basili == 1) dugmeBas(0, false); basili = 0; break;
        } return true;
    }

    // ---------- klavye (yedek) ----------
    private final class Yazici extends View {
        private String taslak = ""; Yazici(Context c) { super(c); setFocusableInTouchMode(true); setDefaultFocusHighlightEnabled(false); }
        void ac() { requestFocus(); InputMethodManager m = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE); post(() -> m.showSoftInput(this, 0)); }
        @Override public boolean onCheckIsTextEditor() { return true; }
        private void yaz(String s) { if (s.isEmpty()) return; for (int i = 0; i < s.length(); i += 4000) { final byte[] u = s.substring(i, Math.min(s.length(), i + 4000)).getBytes(StandardCharsets.UTF_16LE), g = new byte[u.length + 1]; g[0] = 15; System.arraycopy(u, 0, g, 1, u.length); gonder(z -> z.ikili(g)); } }
        /** Klavyenin geçici metni değiştikçe yalnız farkı gönderir. */
        private void fark(String y) { int a = 0; while (a < y.length() && a < taslak.length() && y.charAt(a) == taslak.charAt(a)) a++; if (a > 0 && Character.isHighSurrogate(y.charAt(a - 1))) a--; for (int i = taslak.codePointCount(a, taslak.length()); i > 0; i--) tus(8); yaz(y.substring(a)); taslak = y; }
        @Override public InputConnection onCreateInputConnection(EditorInfo o) {
            o.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; o.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_NONE; taslak = "";
            return new BaseInputConnection(this, false) {
                @Override public boolean commitText(CharSequence s, int n) { fark(s.toString()); taslak = ""; return true; } @Override public boolean setComposingText(CharSequence s, int n) { fark(s.toString()); return true; } @Override public boolean finishComposingText() { taslak = ""; return true; }
                @Override public boolean deleteSurroundingText(int a, int b) { for (int i = 0; i < Math.min(a, 50); i++) tus(8); for (int i = 0; i < Math.min(b, 50); i++) tus(46); return true; } @Override public boolean performEditorAction(int a) { tus(13); return true; }
                @Override public boolean sendKeyEvent(KeyEvent e) { if (e.getAction() != KeyEvent.ACTION_DOWN) return true; int k = e.getKeyCode(), vk = k == KeyEvent.KEYCODE_DEL ? 8 : k == KeyEvent.KEYCODE_ENTER ? 13 : k == KeyEvent.KEYCODE_TAB ? 9 : k == KeyEvent.KEYCODE_FORWARD_DEL ? 46 : k == KeyEvent.KEYCODE_DPAD_LEFT ? 37 : k == KeyEvent.KEYCODE_DPAD_UP ? 38 : k == KeyEvent.KEYCODE_DPAD_RIGHT ? 39 : k == KeyEvent.KEYCODE_DPAD_DOWN ? 40 : 0; if (vk != 0) tus(vk); else if (e.getUnicodeChar() != 0) yaz(new String(Character.toChars(e.getUnicodeChar()))); return true; }
            };
        }
    }
}
