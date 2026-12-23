package tr.barlas.tektus;

import android.content.Context;
import android.hardware.input.InputManager;
import android.os.*;
import android.view.*;
import java.util.*;

/** Telefona takılı her standart oyun kolunu okur, Xbox düzenine çevirir, titreşimi geri verir. */
final class Kol implements InputManager.InputDeviceListener {
    interface Olay { void takildi(String ad, int vid, int pid); void cikti(boolean baskaVar); }
    private static final class D { int no, b, lt, rt, lx, ly, rx, ry, hat; InputDevice c; Vibrator[] v; int buyuk = -1, kucuk = -1; }
    private final Map<Integer, D> kollar = new HashMap<>(); private final InputManager im; private final Olay olay; volatile Akis akis; private final Vibrator telefon; volatile boolean telefonTitre = true; private final Object degisti = new Object(); private volatile boolean dur; private boolean yeni;
    Kol(Context c, Olay o) {
        olay = o; im = (InputManager) c.getSystemService(Context.INPUT_SERVICE); telefon = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE); im.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
        // Değişince hemen, değişmese de 16 ms'de bir yinele: kaybolan paket basılı tuş bırakmaz.
        // Düğme değişimleri sıraya girer: telefon anlık takılıp basma ve bırakma birlikte gelse de kısa basış kaybolmaz (oyun görebilsin diye 16 ms aralıkla).
        Thread t = new Thread(() -> { try { while (!dur) {
            int[] k = siradaki(); if (k == null) { synchronized (degisti) { if (!yeni) degisti.wait(16); yeni = false; } k = siradaki(); }
            Akis a = akis; if (a == null) continue;
            if (k != null) { yolla(a, k); boolean var; synchronized (kollar) { var = !sira.isEmpty(); } if (var) Thread.sleep(16); }
            else { List<int[]> l = new ArrayList<>(); synchronized (kollar) { for (D d : kollar.values()) l.add(durum(d)); } for (int[] x : l) yolla(a, x); }
        } } catch (InterruptedException e) { /* bitti */ } }, "kol"); t.setPriority(Thread.MAX_PRIORITY); t.start();
    }
    private final ArrayDeque<int[]> sira = new ArrayDeque<>(); private int[] siradaki() { synchronized (kollar) { return sira.poll(); } }
    private static int[] durum(D d) { return new int[]{d.no, d.b | d.hat, d.lt, d.rt, d.lx, d.ly, d.rx, d.ry}; }
    private static void yolla(Akis a, int[] k) { a.kol(k[0], k[1], k[2], k[3], k[4], k[5], k[6], k[7]); }
    /** Menü ya da kart açıkken oyuna boş kol gider: basılı tetik ya da çubuk oyunda takılı kalmaz. */
    private volatile boolean ara; void ara(boolean v) { if (v == ara) return; ara = v; if (v) synchronized (kollar) { sira.clear(); for (D d : kollar.values()) { d.b = d.hat = d.lt = d.rt = d.lx = d.ly = d.rx = d.ry = 0; } } bildir(); }
    void tara() { for (int i : InputDevice.getDeviceIds()) al(InputDevice.getDevice(i)); }
    boolean var() { synchronized (kollar) { return !kollar.isEmpty(); } }
    String ad() { synchronized (kollar) { for (D d : kollar.values()) return d.c.getName(); } return null; }
    void bitir() { dur = true; im.unregisterInputDeviceListener(this); titret(0, 0, 0); }
    static boolean kolMu(InputDevice c) { return c != null && !c.isVirtual() && ((c.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (c.getSources() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK) && c.getMotionRange(MotionEvent.AXIS_X) != null; }
    private D al(InputDevice c) {
        if (!kolMu(c)) return null; D d;
        synchronized (kollar) {
            d = kollar.get(c.getId()); if (d != null) return d; boolean[] dolu = new boolean[4]; for (D x : kollar.values()) dolu[x.no] = true; int n = 0; while (n < 4 && dolu[n]) n++; if (n == 4) return null; d = new D(); d.no = n; d.c = c;
            List<Vibrator> v = new ArrayList<>(); if (Build.VERSION.SDK_INT >= 31) { VibratorManager m = c.getVibratorManager(); for (int i : m.getVibratorIds()) v.add(m.getVibrator(i)); } else if (c.getVibrator().hasVibrator()) v.add(c.getVibrator()); d.v = v.toArray(new Vibrator[0]); kollar.put(c.getId(), d);
        }
        olay.takildi(c.getName(), c.getVendorId(), c.getProductId()); return d;
    }
    public void onInputDeviceAdded(int i) { al(InputDevice.getDevice(i)); }
    public void onInputDeviceChanged(int i) { }
    public void onInputDeviceRemoved(int i) { D d; boolean k; synchronized (kollar) { d = kollar.remove(i); sira.clear(); k = !kollar.isEmpty(); } if (d != null) { Akis a = akis; if (a != null) { final int no = d.no; new Thread(() -> a.kolGitti(no)).start(); } olay.cikti(k); } }
    private void bildir() { synchronized (degisti) { yeni = true; degisti.notify(); } }

    private static int bit(int k) { switch (k) {
        case KeyEvent.KEYCODE_BUTTON_A: return 0x1000; case KeyEvent.KEYCODE_BUTTON_B: return 0x2000; case KeyEvent.KEYCODE_BUTTON_X: return 0x4000; case KeyEvent.KEYCODE_BUTTON_Y: return 0x8000;
        case KeyEvent.KEYCODE_BUTTON_L1: return 0x100; case KeyEvent.KEYCODE_BUTTON_R1: return 0x200; case KeyEvent.KEYCODE_BUTTON_THUMBL: return 0x40; case KeyEvent.KEYCODE_BUTTON_THUMBR: return 0x80;
        case KeyEvent.KEYCODE_BUTTON_START: case KeyEvent.KEYCODE_MENU: return 0x10; case KeyEvent.KEYCODE_BUTTON_SELECT: case KeyEvent.KEYCODE_BACK: return 0x20; case KeyEvent.KEYCODE_BUTTON_MODE: return 0x400;
        case KeyEvent.KEYCODE_DPAD_UP: return 1; case KeyEvent.KEYCODE_DPAD_DOWN: return 2; case KeyEvent.KEYCODE_DPAD_LEFT: return 4; case KeyEvent.KEYCODE_DPAD_RIGHT: return 8; } return 0; }
    boolean tus(KeyEvent e) {
        D d = al(e.getDevice()); if (d == null) return false; int k = e.getKeyCode(); boolean bas = e.getAction() == KeyEvent.ACTION_DOWN;
        if (k == KeyEvent.KEYCODE_BUTTON_L2 || k == KeyEvent.KEYCODE_BUTTON_R2) { boolean eksen = d.c.getMotionRange(MotionEvent.AXIS_LTRIGGER) != null || d.c.getMotionRange(MotionEvent.AXIS_BRAKE) != null; if (!eksen) synchronized (kollar) { if (k == KeyEvent.KEYCODE_BUTTON_L2) d.lt = bas ? 255 : 0; else d.rt = bas ? 255 : 0; } bildir(); return true; } // analog tetik varsa eksen konuşur
        int b = bit(k); if (b == 0) return false; if (e.getRepeatCount() > 0) return true; synchronized (kollar) { if (bas) d.b |= b; else d.b &= ~b; if (sira.size() < 32) sira.add(durum(d)); } bildir(); return true;
    }
    private static int cubuk(float v) { return Math.max(-32768, Math.min(32767, Math.round(v * 32767))); }
    boolean hareket(MotionEvent e) {
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK || e.getAction() != MotionEvent.ACTION_MOVE) return false; D d = al(e.getDevice()); if (d == null) return false; InputDevice c = d.c;
        boolean z = c.getMotionRange(MotionEvent.AXIS_Z) != null && c.getMotionRange(MotionEvent.AXIS_RZ) != null; float hx = e.getAxisValue(MotionEvent.AXIS_HAT_X), hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
        synchronized (kollar) {
            d.lx = cubuk(e.getX()); d.ly = cubuk(-e.getY()); d.rx = cubuk(e.getAxisValue(z ? MotionEvent.AXIS_Z : MotionEvent.AXIS_RX)); d.ry = cubuk(-e.getAxisValue(z ? MotionEvent.AXIS_RZ : MotionEvent.AXIS_RY));
            if (c.getMotionRange(MotionEvent.AXIS_LTRIGGER) != null || c.getMotionRange(MotionEvent.AXIS_BRAKE) != null) { d.lt = Math.round(255 * Math.max(0, Math.min(1, Math.max(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))))); d.rt = Math.round(255 * Math.max(0, Math.min(1, Math.max(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))))); }
            d.hat = (hy < -.5 ? 1 : 0) | (hy > .5 ? 2 : 0) | (hx < -.5 ? 4 : 0) | (hx > .5 ? 8 : 0);
        } bildir(); return true;
    }
    /** Büyük motor kalın, küçük motor ince titreşim. Kolda motor yoksa telefonun kendisi titrer. */
    void titret(int no, int buyuk, int kucuk) {
        D d = null; synchronized (kollar) { for (D x : kollar.values()) if (x.no == no) d = x; } if (d == null || d.buyuk == buyuk && d.kucuk == kucuk) return; d.buyuk = buyuk; d.kucuk = kucuk;
        if (d.v.length >= 2) { ver(d.v[0], buyuk); ver(d.v[1], kucuk); } else if (d.v.length == 1) ver(d.v[0], Math.max(buyuk, kucuk)); else if (telefonTitre) ver(telefon, Math.max(buyuk * 2 / 3, kucuk / 3));
    }
    private static void ver(Vibrator v, int g) { try { if (g < 4) v.cancel(); else v.vibrate(VibrationEffect.createOneShot(5000, v.hasAmplitudeControl() ? Math.min(255, g) : VibrationEffect.DEFAULT_AMPLITUDE)); } catch (RuntimeException e) { /* kol o an çıktı */ } }
}
