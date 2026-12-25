package tr.barlas.tektus;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import static tr.barlas.tektus.Gorsel.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Tek ekran: aç → bağlan → oyna. Geri hareketi menüyü açar. */
public final class Ana extends Activity implements SurfaceHolder.Callback {
    private ConnectivityManager.NetworkCallback agIzle; private int kesSol, kesSag;
    private final Handler ui = new Handler(Looper.getMainLooper()); private Kimlik kimlik; private SharedPreferences p; private float dp;
    private FrameLayout kok; private SurfaceView yuzey; private ImageView imlec; private LinearLayout kart; private ScrollView kartKap, menuKaydir; private LinearLayout menu; private TextView menuDurum; private Gorsel.Cerceve cerceve; private TextView hud, serit; private Yazici yazici; private QrTara tara;
    private Kol kol; private Video video; private Ses ses; private volatile Akis akis; private volatile Baglanti bag; private volatile int nesil; private int deneme; private boolean acik, baglandi, goruntu, elleKesti, ayrildi, kolVardi; private ExecutorService gonderen; private WifiManager.WifiLock wifi; private Surface hazirYuzey;
    private int pcW = 1920, pcH = 1080, monitor, monitorSay = 1; private float imX, imY; private boolean imVar;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); dp = getResources().getDisplayMetrics().density; kimlik = new Kimlik(this); p = getSharedPreferences("ayar", MODE_PRIVATE); getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); getWindow().setStatusBarColor(ZEMIN); getWindow().setNavigationBarColor(ZEMIN);
        kok = new FrameLayout(this); kok.setBackgroundColor(Color.BLACK); kok.setFocusableInTouchMode(true); kok.setDefaultFocusHighlightEnabled(false); yuzey = new SurfaceView(this); yuzey.getHolder().addCallback(this); kok.addView(yuzey, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        imlec = new ImageView(this); imlec.setVisibility(View.GONE); imlec.setPivotX(0); imlec.setPivotY(0); kok.addView(imlec, new FrameLayout.LayoutParams(-2, -2)); yazici = new Yazici(this); kok.addView(yazici, new FrameLayout.LayoutParams(1, 1));
        hud = yazi("", 12, YAZI); hud.setBackground(yuvar(0xB3090C13, 8)); hud.setPadding(d(10), d(5), d(10), d(5)); hud.setFontFeatureSettings("tnum"); hud.setVisibility(View.GONE); FrameLayout.LayoutParams hl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START); hl.setMargins(d(10), d(10), 0, 0); kok.addView(hud, hl);
        serit = yazi("", 14, YAZI); serit.setBackground(yuvar(0xF2121824, 22, CIZGI)); serit.setPadding(d(18), d(10), d(18), d(10)); serit.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); serit.setVisibility(View.GONE); FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL); sl.topMargin = d(14); kok.addView(serit, sl);
        kart = new LinearLayout(this); kart.setGravity(Gravity.CENTER_VERTICAL); kartKap = new ScrollView(this); kartKap.setFillViewport(true); kartKap.setBackground(zemin()); kartKap.addView(kart, new FrameLayout.LayoutParams(-1, -1)); kok.addView(kartKap, new FrameLayout.LayoutParams(-1, -1));
        menu = new LinearLayout(this); menu.setOrientation(LinearLayout.VERTICAL); menu.setClickable(true); menu.setVisibility(View.GONE); GradientDrawable mz = new GradientDrawable(); mz.setColor(0xFA0E1420); float y = d(22); mz.setCornerRadii(new float[]{y, y, 0, 0, 0, 0, y, y}); mz.setStroke(d(1), CIZGI); menu.setBackground(mz); kok.addView(menu, new FrameLayout.LayoutParams(d(400), -1, Gravity.END));
        kok.setOnApplyWindowInsetsListener((v, i) -> { Insets k = i.getInsets(WindowInsets.Type.displayCutout()); if (k.left != kesSol || k.right != kesSag) { kesSol = k.left; kesSag = k.right; menu.getLayoutParams().width = d(400) + kesSag; menu.requestLayout(); kartBosluk(); menuKur(); } return i; }); setContentView(kok);
        kok.addOnLayoutChangeListener((v, l, t, r, a, ol, ot, or, ob) -> { if (r - l != or - ol || a - t != ob - ot) kok.post(this::sigdir); }); yuzey.setOnTouchListener(this::dokun); kok.setOnTouchListener(this::dokun);
        kol = new Kol(this, new Kol.Olay() { public void takildi(String ad, int vid, int pid) { kolVardi = true; bildir(ad + " bağlandı", 2500); kolSoyle(ad, vid, pid); menuKur(); } public void cikti(boolean v) { if (!v) bildir("Oyun kolu çıktı. Kolu yeniden bağla.", 0); menuKur(); } });
        kol.telefonTitre = p.getBoolean("titre", true); wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tektus"); wifi.setReferenceCounted(false); hizliEkran(); new Thread(this::yukseklik).start(); niyet(getIntent()); // çözücü listesi yavaş okunur: bağlanırken beklenmesin
        agIzle = Ag.izle(this, () -> ui.post(this::wifiGeldi));
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); niyet(i); if (acik && beklenenKare != null) onayIste(); }
    @Override public void onWindowFocusChanged(boolean v) { super.onWindowFocusChanged(v); if (v) tamEkran(); kol.ara(!v || menuAcik()); }
    @Override protected void onStart() { super.onStart(); acik = true; ayrildi = false; tamEkran(); kol.tara(); Guncel.onde = true; boolean kisaydi = kisa; kisa = false; if (kurulumIzni && getPackageManager().canRequestPackageInstalls()) { kurulumIzni = false; kurulum(); } else if (!kisaydi && beklenenKare == null && Guncel.sorulsun(this)) guncelSor(); else if (beklenenKare != null) onayIste(); else if (!kimlik.var()) karsila(); else if (!elleKesti) { deneme = 0; baglan(null); } }
    /** Ana ekrana dönünce Android onStop'u saniyelerce geciktirebilir; bağlantı beklemeden kesilir ki basılı tuş ve kol açık kalmasın. */
    @Override protected void onUserLeaveHint() { super.onUserLeaveHint(); if (bag != null) { ayrildi = true; kapat(); } }
    @Override protected void onResume() { super.onResume(); if (ayrildi && acik && bag == null && beklenenKare == null && !elleKesti && kimlik.var()) { if (Guncel.sorulsun(this)) guncelSor(); else { deneme = 0; baglan(null); } } ayrildi = false; }
    @Override protected void onStop() { super.onStop(); acik = false; Guncel.onde = false; taraKapat(); kapat(); if (!kisa && !kurulumIzni && !isChangingConfigurations() && Guncel.sessiz(this)) new Thread(() -> Guncel.kur(this)).start(); } // oyun bitti: yeni sürüm arkada kurulur
    @Override protected void onDestroy() { super.onDestroy(); Ag.birak(this, agIzle); kol.bitir(); }
    /** Ayar ekranına gidip dönülecek: o arada güncelleme kurulup uygulama kapanmasın. */ private boolean kisa, kurulumIzni;
    private void git(Intent i) { kisa = true; startActivity(i); }
    private void guncelSor() { kartGoster(Gorsel.Sahne.ARA, "Yeni sürüm hazır: " + Guncel.bekleyen(this), "Bir kez izin ver; sonrakiler sen oynamazken kendiliğinden kurulur.", null, "Güncelle", (Runnable) this::kurulum, "Sonra", (Runnable) () -> { Guncel.sonra(this); devamEt(); }); }
    private void kurulum() { if (!getPackageManager().canRequestPackageInstalls()) { kurulumIzni = true; startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.fromParts("package", getPackageName(), null))); return; } kartGoster(Gorsel.Sahne.ARA, "Güncelleniyor…", "Bitince uygulamayı yeniden aç.", null, "Vazgeç", (Runnable) this::devamEt); kisa = true; new Thread(() -> Guncel.kur(this)).start(); }
    private void devamEt() { if (!kimlik.var()) karsila(); else { deneme = 0; baglan(null); } }
    private void tamEkran() { getWindow().setDecorFitsSystemWindows(false); WindowInsetsController c = getWindow().getInsetsController(); if (c != null) { c.hide(WindowInsets.Type.systemBars()); c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); } }
    /** Aynı çözünürlükte en yüksek yenileme hızı: kare ekrana daha az bekleyerek çıkar. */
    private void hizliEkran() { Display e = getDisplay(); Display.Mode s = e.getMode(), en = s; for (Display.Mode m : e.getSupportedModes()) if (m.getPhysicalWidth() == s.getPhysicalWidth() && m.getPhysicalHeight() == s.getPhysicalHeight() && m.getRefreshRate() > en.getRefreshRate()) en = m; WindowManager.LayoutParams l = getWindow().getAttributes(); l.preferredDisplayModeId = en.getModeId(); getWindow().setAttributes(l); }

    // ---------- küçük arayüz parçaları ----------
    private int d(float x) { return Math.round(x * dp); }
    private TextView yazi(String s, float b, int r) { TextView t = new TextView(this); t.setText(s); t.setTextSize(b); t.setTextColor(r); t.setLineSpacing(0, 1.12f); return t; }
    private Drawable basilir(int renk, float yari) { StateListDrawable g = new StateListDrawable(); GradientDrawable o = yuvar(renk, yari); o.setStroke(d(3), 0xFFFFFFFF); g.addState(new int[]{android.R.attr.state_focused}, o); g.addState(new int[0], yuvar(renk, yari)); return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), g, yuvar(0xFFFFFFFF, yari)); }
    private Button dugme(String s, boolean asil, Runnable is) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setTextSize(15); b.setTypeface(Typeface.create("sans-serif-medium", 0)); b.setTextColor(asil ? KOYU : YAZI); b.setStateListAnimator(null); b.setMinHeight(d(48)); b.setPadding(d(22), 0, d(22), 0); b.setBackground(basilir(asil ? VURGU : YUZEY2, 26)); b.setOnClickListener(v -> is.run()); return b;
    }
    private void kartBosluk() { kart.setPadding(d(28) + kesSol, d(20), d(28) + kesSag, d(20)); }
    /** Solda durumu anlatan çizim, sağda tek mesaj ve en çok iki düğme. */
    private void kartGoster(int kip, String baslik, String metin, String[] adim, Object... dugmeler) {
        kart.removeAllViews(); kartBosluk(); int gen = kok.getWidth() > 0 ? kok.getWidth() : getResources().getDisplayMetrics().widthPixels;
        if (gen >= d(600)) { LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, d(230), 9); l.rightMargin = d(28); kart.addView(new Gorsel.Sahne(this, kip), l); }
        LinearLayout sag = new LinearLayout(this); sag.setOrientation(LinearLayout.VERTICAL); kart.addView(sag, new LinearLayout.LayoutParams(0, -2, 11));
        TextView b = yazi(baslik, 25, YAZI); b.setTypeface(Typeface.create("sans-serif-medium", 0)); b.setAccessibilityHeading(true); b.setMaxWidth(d(460)); sag.addView(b);
        if (metin != null) { TextView m = yazi(metin, 16, SOLUK); m.setMaxWidth(d(440)); m.setPadding(0, d(8), 0, 0); sag.addView(m); }
        if (adim != null) for (int k = 0; k < adim.length; k++) { LinearLayout a = new LinearLayout(this); a.setPadding(0, d(k == 0 ? 14 : 9), 0, 0); TextView n = yazi("" + (k + 1), 13, VURGU); n.setGravity(Gravity.CENTER); n.setBackground(yuvar(0x263DDC84, 13)); a.addView(n, new LinearLayout.LayoutParams(d(26), d(26))); TextView m = yazi(adim[k], 16, YAZI); m.setMaxWidth(d(410)); m.setPadding(d(12), d(1), 0, 0); a.addView(m); sag.addView(a); }
        if (dugmeler.length > 0) { LinearLayout sira = new LinearLayout(this); sira.setPadding(0, d(22), 0, 0); for (int k = 0; k + 1 < dugmeler.length; k += 2) { Button x = dugme((String) dugmeler[k], k == 0, (Runnable) dugmeler[k + 1]); LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, d(52)); l.rightMargin = d(10); sira.addView(x, l); if (k == (odakSon ? dugmeler.length - 2 : 0)) x.post(x::requestFocus); } sag.addView(sira); }
        odakSon = false; kartAdi = baslik; kartKap.setVisibility(View.VISIBLE); menuKapat(); kol.ara(true); imlec.setVisibility(View.GONE); serit.setVisibility(View.GONE);
    }
    private String kartAdi = "";
    private final Runnable seritKapat = () -> serit.setVisibility(View.GONE);
    private void bildir(String s, int ms) { ui.removeCallbacks(seritKapat); serit.setText(s); serit.setVisibility(View.VISIBLE); serit.bringToFront(); if (ms > 0) ui.postDelayed(seritKapat, ms); }

    // ---------- eşleştirme ----------
    private String beklenenKare; private Object[] yedekKare;
    private void karsila() { kartGoster(Gorsel.Sahne.KARE, "Bu telefonu bilgisayarına bağla", "Bir kez yapılır. Sonra uygulamayı açman yeter.", new String[]{"Bilgisayarda Tek Tuş'u aç; ekranda bir kare çıkar.", "Buradan kameranı o kareye tut."}, "Kareyi okut", (Runnable) this::kamera); }
    private void kamera() { if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.CAMERA}, 1); else taraAc(); }
    @Override public void onRequestPermissionsResult(int k, String[] a, int[] s) { if (s.length > 0 && s[0] == PackageManager.PERMISSION_GRANTED) taraAc(); else kartGoster(Gorsel.Sahne.KARE, "Kamera izni gerekli", "Yalnız bilgisayardaki kareyi okumak için kullanılır; görüntü kaydedilmez.", null, "İzin ver", (Runnable) this::kamera, "Ayarları aç", (Runnable) () -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", getPackageName(), null)))); }
    private void taraAc() {
        taraKapat(); tara = new QrTara(this, new QrTara.Sonuc() { public void bulundu(String s) { taraKapat(); eslestir(s); } public void olmadi(String n) { taraKapat(); kartGoster(Gorsel.Sahne.KARE, "Kare okunamadı", n, null, "Yeniden dene", (Runnable) Ana.this::kamera); } });
        kartKap.setVisibility(View.GONE); kok.addView(tara, new FrameLayout.LayoutParams(-1, -1)); kok.addView(cerceve = new Gorsel.Cerceve(this), new FrameLayout.LayoutParams(-1, -1)); bildir("Bilgisayardaki kareyi ortala", 0);
    }
    private void taraKapat() { if (tara == null) return; QrTara t = tara; tara = null; t.bitir(); kok.removeView(t); kok.removeView(cerceve); serit.setVisibility(View.GONE); }
    private void niyet(Intent i) { if (i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null) { beklenenKare = i.getData().toString(); setIntent(new Intent()); } }
    /** Bağlantı başka bir uygulamadan (kamera uygulaması, web sayfası) geldiyse önce sorulur. */
    private boolean odakSon; // onay kartında odak "Vazgeç"te: oyunda basılan A tuşu yanlışlıkla onaylamasın
    @SuppressWarnings("unchecked") private void onayIste() {
        String k = beklenenKare; beklenenKare = null; ayrildi = false; Object[] q = kareCoz(k); if (q == null) { if (bag == null) gecersiz(); else bildir("Bu kare Tek Tuş'a ait değil", 3000); return; }
        if (kimlik.var() && Arrays.equals((byte[]) q[0], kimlik.iz())) { // zaten eşleşilmiş bilgisayarın karesi: sormadan bağlan. İzin bilgisayarda silinmişse kareyle yeniden eşleşir.
            if (baglandi && goruntu) return; kimlik.adresEkle((List<String>) q[2]); yedekKare = q; deneme = 0; elleKesti = false; baglan(null); return; }
        odakSon = true; kartGoster(Gorsel.Sahne.ARA, "Yeni bir bilgisayara bağlanılsın mı?", "Adres: " + String.join(", ", (List<String>) q[2]) + "\nYalnız kareyi kendi bilgisayarının ekranından okuttuysan onayla.", null, "Bağlan", (Runnable) () -> eslestir(k), "Vazgeç", (Runnable) () -> { if (baglandi && goruntu) { kartKap.setVisibility(View.GONE); kol.ara(false); kok.requestFocus(); } else if (kimlik.var()) baglan(null); else karsila(); });
    }
    private static Object[] kareCoz(String s) {
        try { byte[] q = Base64.getUrlDecoder().decode(s.substring(s.startsWith("http://") ? s.indexOf("/#") + 2 : s.indexOf("e/") + 2)); if (q[0] != 1 || q.length < 37 || q.length > 65 || (q.length - 33) % 4 != 0) return null; List<String> a = new ArrayList<>(); for (int i = 33; i < q.length; i += 4) a.add((q[i] & 255) + "." + (q[i + 1] & 255) + "." + (q[i + 2] & 255) + "." + (q[i + 3] & 255)); return new Object[]{Arrays.copyOfRange(q, 1, 17), Baglanti.b64(Arrays.copyOfRange(q, 17, 33)), a}; }
        catch (RuntimeException e) { return null; }
    }
    private void gecersiz() { kartGoster(Gorsel.Sahne.KARE, "Bu kare Tek Tuş'a ait değil", "Bilgisayardaki Tek Tuş penceresinde görünen kareyi okut.", null, "Yeniden dene", (Runnable) this::kamera); }
    private void eslestir(String s) { Object[] q = kareCoz(s); if (q == null) { gecersiz(); return; } deneme = 0; elleKesti = false; baglan(q); }

    // ---------- bağlantı ----------
    private Object[] sonKare; /** Kullanıcı istedi: bu ağ tanınmasa da bir kez ara. */ private boolean zorlaAra;
    private void wifiGeldi() {
        if (!acik || elleKesti) return; if (bag == null) { if (sonKare != null) { deneme = 0; baglan(sonKare); } else if (deneme > 0 && kimlik.var()) { deneme = 0; baglan(null); } return; }
        // Dışarıdan bağlıyken eve gelindi: ev yolu gerçekten açıksa ona geçilir (yaklaşık 1 sn'lik kesinti), değilse oyun hiç bölünmez.
        if (!baglandi || !Baglanti.disMi(bag.adres)) return; final int n = nesil; final Ag g = Ag.bul(this); final List<String> ev = new ArrayList<>(); for (String a : kimlik.adresler()) if (Baglanti.yerelMi(a)) ev.add(a); if (g == null || !Baglanti.evdeMi(g.ip(), ev)) return;
        new Thread(() -> { try { Baglanti.yaris(ev, kimlik.iz(), 2500, g, true).close(); ui.post(() -> { if (n == nesil && acik) { deneme = 0; baglan(null); } }); } catch (Exception e) { /* ev yolu kapalı: olduğu gibi sürer */ } }).start();
    }
    @SuppressWarnings("unchecked") private void baglan(Object[] yeni) {
        kapat(); if (!acik) return; if (deneme == 0) basladi = SystemClock.elapsedRealtime(); final int n = nesil; sonKare = null; final boolean ara = zorlaAra || deneme < 2 || deneme % 6 == 0; final boolean zorla = zorlaAra; zorlaAra = false; // yabancı bir ağda sürekli arama yapılmasın
        if (kartKap.getVisibility() != View.VISIBLE || deneme == 0) { kartGoster(Gorsel.Sahne.ARA, "Bağlanıyor…", null, null); ui.postDelayed(() -> { if (n == nesil && !baglandi && kartAdi.equals("Bağlanıyor…")) kartGoster(Gorsel.Sahne.ARA, "Bilgisayar aranıyor…", "Birkaç saniye sürebilir.", null); }, 1500); }
        new Thread(() -> {
            Baglanti b = null; boolean kayitli = false; int kod = 0; String neden = "";
            try {
                byte[] iz = yeni != null ? (byte[]) yeni[0] : kimlik.iz(); List<String> adr = yeni != null ? (List<String>) yeni[2] : kimlik.adresler(); Kimlik.Anahtar an = yeni != null ? kimlik.uret() : null; Ag g = Ag.bul(this); boolean evde = g != null && Baglanti.evdeMi(g.ip(), adr); b = Baglanti.yaris(adr, iz, evde ? 2500 : 3500, g, zorla || ara && evde); android.util.Log.i("tektus", "yol " + b.adres + " " + b.sureMs + " ms"); if (n != nesil) { b.close(); return; } bag = b;
                b.gir(an != null ? an : kimlik, kimlik.id(), yeni != null ? (String) yeni[1] : null, Build.MODEL); if (n != nesil && yeni == null) { b.close(); return; } if (yeni != null) { kimlik.kaydet(b.id, iz, adr, b.bilgisayar, an); kayitli = true; sonKare = null; } b.adresler.add(0, b.adres); kimlik.adresEkle(b.adresler); b.s.setSoTimeout(6000); final Baglanti bb = b; ui.post(() -> { if (n == nesil) baglandi(bb); }); ayarYolla(b); if (Guncel.gerek(this, b.apk)) b.metin("{\"t\":\"apk\"}"); String ad = kol.ad(); if (ad != null) for (int i : InputDevice.getDeviceIds()) { InputDevice c = InputDevice.getDevice(i); if (Kol.kolMu(c)) b.metin(kolJson(c.getName(), c.getVendorId(), c.getProductId())); }
                while (n == nesil) { Baglanti.Ileti i = b.oku(); if (i.metin != null) { if ("udp".equals(Baglanti.al(i.metin, "t"))) akisAc(n, b, i.metin); } else ikili(i.ikili); }
            } catch (Baglanti.Kapandi e) { kod = e.kod; neden = e.neden; } catch (Exception e) { android.util.Log.w("tektus", "bağlantı", e); neden = String.valueOf(e.getMessage()); }
            if (b != null) b.close(); final int k = kod; final String z = neden; final Object[] y = kayitli ? null : yeni; ui.post(() -> { if (n == nesil) koptu(k, z, y); }); // eşleştikten sonra kopan bağlantı kendiliğinden yeniden kurulur
        }, "baglanti").start();
    }
    private void baglandi(Baglanti b) { baglandi = true; deneme = 0; if (!wifi.isHeld()) wifi.acquire(); if (gonderen == null) gonderen = Executors.newSingleThreadExecutor(); kartGoster(Gorsel.Sahne.ARA, "Görüntü geliyor…", null, null); final int n = nesil; ui.post(new Runnable() { int say; public void run() { if (n != nesil) return; gonder(x -> x.metin("{\"t\":\"p\"}")); if (++say % 5 == 0) olcumYolla(); Akis a = akis; if (a != null && Akis.us() - a.sonPaket > 4000000 && say > 5) { gonder(Baglanti::close); return; } hudYaz(); ui.postDelayed(this, 1000); } }); }
    private void akisAc(int n, Baglanti b, String j) throws Exception {
        byte[] k = Base64.getDecoder().decode(Baglanti.al(j, "anahtar")); final Ses s = new Ses(); s.sustur = !p.getBoolean("ses", true);
        final Akis[] kap = new Akis[1]; final Video v = new Video(() -> { Akis a = kap[0]; if (a != null) new Thread(a::anahtarIste).start(); }, () -> ui.post(() -> { if (n == nesil) goruntuGeldi(); })); v.acilmadi = () -> ui.post(() -> { if (n == nesil) kucult(); });
        Akis a = kap[0] = new Akis(b.adres, Integer.parseInt(Baglanti.al(j, "kapi")), (int) Long.parseLong(Baglanti.al(j, "oturum")), k, new Akis.Dinleyici() { public void kare(byte[] d, int u, boolean ah, int w, int h, long an, boolean hevc) { v.ver(d, u, ah, w, h, an, hevc); } public void ses(byte[] d, int o, int u) { s.ver(d, o, u); } public void titresim(int i, int bb, int kk) { kol.titret(i, bb, kk); } }, Ag.bul(this));
        v.akis = a; ui.post(() -> { if (n != nesil) { a.bitir(); v.bitir(); s.bitir(); return; } akis = a; video = v; ses = s; if (hazirYuzey != null) v.yuzey(hazirYuzey); a.basla(); kol.akis = a; });
    }
    private void goruntuGeldi() { goruntu = true; yedekKare = null; ilkMs = (int) (SystemClock.elapsedRealtime() - basladi); kartKap.setVisibility(View.GONE); kol.ara(menuAcik()); kok.requestFocus(); imlecCiz(); if (!p.contains("ipucu")) { p.edit().putBoolean("ipucu", true).apply(); bildir("Menü: ekranın kenarından içeri kaydır, açılmazsa bir daha", 7000); } else bildir(yolAdi(), 2200); }
    private String yolAdi() { Baglanti b = bag; return b == null ? "Bağlı değil" : Baglanti.disMi(b.adres) ? "Dışarıdan bağlı (Tailscale)" : "Ev ağından doğrudan bağlı"; }
    private void wifiAc() { try { git(new Intent(android.provider.Settings.Panel.ACTION_WIFI)); } catch (ActivityNotFoundException e) { git(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)); } }
    /** Neden ulaşılamadığını söyler. Ev ağındayken Tailscale'den söz edilmez: orada gerekmez. */
    private void ulasilamadi(List<String> adr, Object[] yeni, Runnable yeniden) {
        Ag g = Ag.bul(this); boolean evde = g != null && Baglanti.evdeMi(g.ip(), adr), dis = false; for (String a : adr) dis |= Baglanti.disMi(a); Intent ts = getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn");
        String baslik = evde ? "Bilgisayar yanıt vermiyor" : g == null ? "Telefon Wi-Fi'da değil" : "Bilgisayar bu Wi-Fi'da görünmüyor";
        if (yeni == null && kartKap.getVisibility() == View.VISIBLE && baslik.equals(kartAdi)) return; // yinelenen denemede kart ve odak yerinde kalsın
        String metin = evde ? dis ? "Evde değilsen telefonda ve bilgisayarda Tailscale'i aç." : "Wi-Fi'ın doğru, telefonda bir şey yapman gerekmez." : dis ? "Evdeysen ev Wi-Fi'ına geç. Dışarıdaysan telefonda ve bilgisayarda Tailscale açık olmalı." : "Evdeysen ev Wi-Fi'ına geç; misafir ağı olmaz.";
        String[] adim = evde ? new String[]{"Bilgisayar açık ve oturumu açık olsun.", "Bilgisayarda Tek Tuş'u başlat.", "Penceresinde \"Ev ağına izin ver\" yazıyorsa ona bas."} : null; if (evde && !dis && yeni == null) metin += " Tek Tuş açılınca kendiliğinden bağlanır.";
        sonKare = yeni; Runnable kare = this::kamera, wifi = this::wifiAc, buAg = () -> { zorlaAra = true; deneme = 0; elleKesti = false; baglan(yeni); }; List<Object> d = new ArrayList<>(); if (evde) Collections.addAll(d, "Yeniden dene", yeni != null ? kare : yeniden); else if (g == null) Collections.addAll(d, "Wi-Fi'ı aç", wifi); else Collections.addAll(d, "Bu ağda ara", buAg, "Wi-Fi seç", wifi);
        if (yeni != null && kimlik.var()) { if (!evde && g == null) Collections.addAll(d, "Kareyi okut", kare); Collections.addAll(d, "Eski bilgisayara dön", yeniden); } else if (!evde && dis && ts != null) Collections.addAll(d, "Tailscale'i aç", (Runnable) () -> git(ts)); else Collections.addAll(d, "Kareyi okut", kare);
        kartGoster(Gorsel.Sahne.YOK, baslik, metin, adim, d.toArray());
    }
    @SuppressWarnings("unchecked") private void koptu(int kod, String neden, Object[] yeni) {
        boolean vardi = baglandi; kapat(); Runnable yeniden = () -> { deneme = 0; elleKesti = false; baglan(null); };
        if (kod == 4001 && yeni == null && yedekKare != null) { Object[] q = yedekKare; yedekKare = null; deneme = 0; baglan(q); return; }
        if (kod == 4004) { kartGoster(Gorsel.Sahne.KARE, "Karenin süresi dolmuş", "Bilgisayardaki pencerede yeni bir kare var; onu okut.", null, "Kareyi okut", (Runnable) this::kamera); return; } if (yeni == null && kod == 4001 || "unutuldu".equals(neden)) { kimlik.unut(); kartGoster(Gorsel.Sahne.KARE, "Bu telefonun izni kaldırılmış", "Yeniden bağlanmak için bilgisayardaki kareyi okut.", null, "Kareyi okut", (Runnable) this::kamera); return; }
        if (kod == 4002) { kartGoster(Gorsel.Sahne.KES, "Başka bir telefon bağlandı", "Aynı anda tek telefon oynayabilir.", null, "Geri al", yeniden); return; } if (kod == 4003 && !"ag".equals(neden)) { kartGoster(Gorsel.Sahne.KES, "Bağlantı bilgisayardan kesildi", null, null, "Yeniden bağlan", yeniden); return; }
        if (yeni != null) { ulasilamadi((List<String>) yeni[2], yeni, yeniden); return; }
        deneme++; if (vardi) kartGoster(Gorsel.Sahne.ARA, "Bağlantı koptu, yeniden deneniyor…", null, null); else ulasilamadi(kimlik.adresler(), null, yeniden);
        final int n = nesil; ui.postDelayed(() -> { if (n == nesil && acik && !elleKesti) baglan(null); }, Math.min(5000, 300L << Math.min(5, deneme)));
    }
    private void kapat() { nesil++; kol.ara(true); baglandi = goruntu = false; kol.akis = null; Baglanti b = bag; bag = null; if (b != null) new Thread(b::close).start(); Akis a = akis; akis = null; if (a != null) a.bitir(); if (video != null) video.bitir(); video = null; if (ses != null) ses.bitir(); ses = null; if (wifi != null && wifi.isHeld()) wifi.release(); kol.titret(0, 0, 0); basili = 0; }
    private interface Is { void yap(Baglanti b) throws Exception; }
    private void gonder(Is is) { final Baglanti b = bag; if (b == null || !baglandi || gonderen == null) return; gonderen.execute(() -> { try { is.yap(b); } catch (Exception e) { b.close(); } }); }
    private int enCok = 1440, varsayilan; // enCok: çözücünün bu açılışta açabildiği en büyük boyut
    private synchronized int yukseklik() { if (varsayilan == 0) varsayilan = Video.yapar(2560, 1440, 60) ? 1440 : 1080; return Math.min(enCok, p.getInt("yukseklik", varsayilan)); }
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
        olcum = String.format(Locale.ROOT, "\"fps\":%.1f,\"toplamMs\":%.1f,\"agMs\":%.1f,\"cozmeMs\":%.1f,\"rttMs\":%.1f,\"mbit\":%.1f,\"onarilan\":%d,\"atilan\":%d,\"kayip\":%d,\"istenen\":%d,\"en\":%d,\"boy\":%d,\"yolMs\":%d,\"ilkKareMs\":%d", c / sn, top_, ag_, v.cozmeUs / 1000., a.rttUs / 1000., by * 8 / sn / 1e6, on, at, ky, is, v.genislik, v.yukseklik, bag == null ? 0 : bag.sureMs, ilkMs);
        gecikme = c > 0 ? (int) Math.round(top_) : 0; menuDurumYaz();
        if (hud.getVisibility() == View.VISIBLE) hud.setText(String.format(new Locale("tr"), "%.0f kare/sn · gecikme %.0f ms · ağ %.0f · çözme %.0f · %.1f Mbit · kayıp %d · atılan %d · %dp", c / sn, top_, ag_, v.cozmeUs / 1000., by * 8 / sn / 1e6, ky, at, v.yukseklik));
    }
    private void olcumYolla() { if (!olcum.isEmpty() && goruntu) { final String o = olcum; gonder(b -> b.metin("{\"t\":\"olc\"," + o + "}")); } }

    // ---------- bilgisayardan gelen bilgiler ----------
    private void ikili(byte[] d) {
        ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
        switch (d[0]) {
            case 2: { final boolean v = d[1] != 0; final int x = b.getShort(2), y = b.getShort(4); ui.post(() -> { imVar = v; imX = x; imY = y; imlecCiz(); }); break; }
            case 3: { int w = b.getShort(1) & 0xffff, h = b.getShort(3) & 0xffff; if (w == 0 || h == 0 || d.length < 5 + w * h * 4) break; int[] r = new int[w * h]; for (int i = 0; i < r.length; i++) { int o = 5 + i * 4; r[i] = (d[o + 3] & 255) << 24 | (d[o] & 255) << 16 | (d[o + 1] & 255) << 8 | d[o + 2] & 255; } Bitmap m = Bitmap.createBitmap(r, w, h, Bitmap.Config.ARGB_8888); m.setDensity(Bitmap.DENSITY_NONE); ui.post(() -> { BitmapDrawable z = new BitmapDrawable(getResources(), m); imlec.setScaleType(ImageView.ScaleType.MATRIX); imlec.setImageDrawable(z); imlec.setLayoutParams(new FrameLayout.LayoutParams(w, h)); }); break; }
            case 4: { String j = new String(d, 1, d.length - 1, StandardCharsets.UTF_8); final int s = Integer.parseInt(Baglanti.al(j, "secili")); String[] e = j.substring(j.indexOf('[')).split("\\},\\{"); final int w = Integer.parseInt(Baglanti.al(e[s], "w")), h = Integer.parseInt(Baglanti.al(e[s], "h")), n = e.length; ui.post(() -> { monitor = s; monitorSay = n; pcW = w; pcH = h; sigdir(); menuKur(); }); break; }
            case 9: { if (Guncel.kaydet(this, d, 1)) ui.post(() -> { if (!Guncel.sessiz(this)) bildir("Yeni sürüm geldi: " + Guncel.bekleyen(this) + ". Uygulamayı bir sonraki açışında sorulacak.", 5000); }); break; }
            case 5: { final String s = new String(d, 1, d.length - 1, StandardCharsets.UTF_8); ui.post(() -> { switch (s) { case "kilitli": bildir("Bilgisayarda kilit ekranı ya da yönetici onayı açık; buradan görünmez.", 0); if (!goruntu) kartGoster(Gorsel.Sahne.KILIT, "Bilgisayar kilitli", "Windows şifresi bilgisayarın başında girilmeli. Açılınca görüntü kendiliğinden gelir.", null); break; case "yonetici": bildir("Öndeki pencere yönetici yetkisinde; dokunma ona işlemez.", 6000); break; case "tamam": serit.setVisibility(View.GONE); break; case "ekran_yok": bildir("Bilgisayara bağlı açık bir ekran yok.", 0); break; default: bildir("Görüntü hazırlanıyor…", 0); } }); break; }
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
    private void menuAc() { ui.removeCallbacks(seritKapat); serit.setVisibility(View.GONE); kol.ara(true); menuKur(); menu.setVisibility(View.VISIBLE); menu.bringToFront(); menu.post(() -> { View f = menu.findFocus(); if (f == null) menu.requestFocus(); }); }
    private void menuKapat() { if (menu.getVisibility() != View.VISIBLE) return; menu.setVisibility(View.GONE); kol.ara(menuAcik()); kok.requestFocus(); }
    private int gecikme, ilkMs; private long basladi;
    private void menuDurumYaz() { if (menuDurum != null) { menuDurum.setText(yolAdi() + (gecikme > 0 ? " · " + gecikme + " ms" : "")); menuDurum.setTextColor(gecikme > 60 ? SARI : VURGU); } }
    private TextView baslikYaz(LinearLayout l, String s) { TextView t = yazi(s, 13, SOLUK); t.setPadding(0, d(16), 0, d(7)); l.addView(t); return t; }
    /** Yan yana seçenekler: tek yuva, seçili olan dolu. */
    private void sec(LinearLayout l, String ad, String[] s, int sec, java.util.function.IntConsumer f) {
        baslikYaz(l, ad); LinearLayout r = new LinearLayout(this); r.setBackground(yuvar(YUZEY2, 14)); r.setPadding(d(3), d(3), d(3), d(3));
        for (int i = 0; i < s.length; i++) { final int k = i; Button b = dugme(s[i], i == sec, () -> f.accept(k)); b.setTextSize(14); b.setPadding(d(4), 0, d(4), 0); b.setBackground(basilir(i == sec ? VURGU : YUZEY2, 11)); b.setSelected(i == sec); b.setContentDescription(ad + ": " + s[i]); b.setTag(ad + i); r.addView(b, new LinearLayout.LayoutParams(0, d(48), 1)); }
        l.addView(r);
    }
    private void anahtar(LinearLayout l, String ad, boolean acik, java.util.function.Consumer<Boolean> f) {
        LinearLayout r = new LinearLayout(this); r.setGravity(Gravity.CENTER_VERTICAL); r.setPadding(d(14), 0, d(14), 0); r.setMinimumHeight(d(52)); r.setBackground(basilir(YUZEY2, 14)); r.setFocusable(true); r.setTag(ad); r.setContentDescription(ad); r.setStateDescription(acik ? "Açık" : "Kapalı"); r.setOnClickListener(v -> f.accept(!acik));
        r.addView(yazi(ad, 15, YAZI), new LinearLayout.LayoutParams(0, -2, 1)); r.addView(new Gorsel.Anahtar(this, acik), new LinearLayout.LayoutParams(d(46), d(26))); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = d(8); l.addView(r, p);
    }
    private void menuKur() {
        if (menu == null) return; String a = kol == null ? null : kol.ad(); boolean acikti = menu.getVisibility() == View.VISIBLE; View od = menu.findFocus(); Object et = od == null ? null : od.getTag(); int kay = menuKaydir == null ? 0 : menuKaydir.getScrollY(); menu.removeAllViews(); menu.setPadding(0, 0, kesSag, 0);
        LinearLayout ust = new LinearLayout(this); ust.setOrientation(LinearLayout.VERTICAL); ust.setPadding(d(20), d(16), d(20), d(10)); TextView pc = yazi(getSharedPreferences("tektus", MODE_PRIVATE).getString("ad", "Bilgisayar"), 19, YAZI); pc.setTypeface(Typeface.create("sans-serif-medium", 0)); pc.setSingleLine(); ust.addView(pc); menuDurum = yazi("", 13, VURGU); menuDurum.setFontFeatureSettings("tnum"); menuDurumYaz(); ust.addView(menuDurum); TextView kt = yazi(a != null ? "Kol: " + a : "Oyun kolu takılı değil", 13, SOLUK); kt.setSingleLine(); ust.addView(kt); menu.addView(ust);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(d(20), d(4), d(20), d(14)); menuKaydir = new ScrollView(this); menuKaydir.setVerticalFadingEdgeEnabled(true); menuKaydir.setFadingEdgeLength(d(18)); menuKaydir.addView(l); menu.addView(menuKaydir, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout h = new LinearLayout(this); String[] ha = {"Klavye", "Esc", "Pencereler", "Başlat"}; int[] hi = {R.drawable.i_klavye, R.drawable.i_esc, R.drawable.i_pencere, R.drawable.i_baslat}; Runnable[] hr = {() -> { menuKapat(); yazici.ac(); }, () -> tus(27), () -> { tusHam(91, true); tus(9); tusHam(91, false); menuKapat(); }, () -> tus(91)};
        for (int i = 0; i < 4; i++) { Button b = dugme(ha[i], false, hr[i]); b.setTextSize(12); b.setPadding(0, d(10), 0, d(8)); b.setCompoundDrawablePadding(d(4)); b.setCompoundDrawablesWithIntrinsicBounds(0, hi[i], 0, 0); b.setBackground(basilir(YUZEY2, 14)); b.setTag(ha[i]); LinearLayout.LayoutParams x = new LinearLayout.LayoutParams(0, d(64), 1); if (i > 0) x.leftMargin = d(8); h.addView(b, x); } l.addView(h);
        int y = yukseklik(), dk = dokunKipi(); sec(l, "Görüntü keskinliği", new String[]{"720p", "1080p", "1440p"}, y == 720 ? 0 : y == 1080 ? 1 : 2, i -> ayarDegis("yukseklik", new int[]{720, 1080, 1440}[i])); sec(l, "Saniyede kare", new String[]{"60", "120"}, p.getInt("fps", 60) == 120 ? 1 : 0, i -> ayarDegis("fps", i == 1 ? 120 : 60));
        sec(l, "Ekrana dokununca", new String[]{"Kapalı", "Oraya tıkla", "Fare gibi"}, dk, i -> { p.edit().putInt("dokun", i).apply(); menuKur(); }); if (monitorSay > 1) { String[] m = new String[monitorSay]; for (int i = 0; i < m.length; i++) m[i] = "" + (i + 1); sec(l, "Bilgisayarın ekranı", m, monitor, i -> { monitor = i; gonder(this::ayarYolla); }); }
        baslikYaz(l, "Ses, titreşim, bilgi").setPadding(0, d(16), 0, 0); anahtar(l, "Ses telefondan gelsin", p.getBoolean("ses", true), v -> { p.edit().putBoolean("ses", v).apply(); if (ses != null) ses.sustur = !v; menuKur(); }); anahtar(l, "Kol titremiyorsa telefon titresin", p.getBoolean("titre", true), v -> { p.edit().putBoolean("titre", v).apply(); kol.telefonTitre = v; menuKur(); }); anahtar(l, "Hız bilgisini ekranda göster", hud.getVisibility() == View.VISIBLE, v -> { hud.setVisibility(v ? View.VISIBLE : View.GONE); menuKur(); });
        TextView sr = yazi("Sürüm " + Guncel.ad(this), 12, SOLUK); sr.setPadding(0, d(14), 0, 0); l.addView(sr);
        LinearLayout alt = new LinearLayout(this); alt.setPadding(d(20), d(10), d(20), d(14)); Button don = dugme("Oyuna dön", true, this::menuKapat), kes = dugme("Bağlantıyı kes", false, () -> { elleKesti = true; kapat(); kartGoster(Gorsel.Sahne.KES, "Bağlantı kesildi", "Oyun bilgisayarda açık kalır.", null, "Yeniden bağlan", (Runnable) () -> { elleKesti = false; deneme = 0; baglan(null); }); });
        don.setTag("don"); kes.setTag("kes"); don.setPadding(0, 0, 0, 0); kes.setPadding(0, 0, 0, 0); alt.addView(don, new LinearLayout.LayoutParams(0, d(50), 1)); LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(0, d(50), 1); kl.leftMargin = d(10); alt.addView(kes, kl); menu.addView(alt);
        if (acikti) menu.post(() -> { menuKaydir.scrollTo(0, kay); View v = et == null ? null : menu.findViewWithTag(et); if (v != null) v.requestFocus(); });
    }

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
