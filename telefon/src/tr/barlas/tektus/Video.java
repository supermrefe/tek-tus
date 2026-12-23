package tr.barlas.tektus;

import android.media.*;
import android.os.*;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

/** Donanım çözücü: kare gelir gelmez çözer, çözülür çözülmez ekrana verir. */
final class Video {
    private static final class K { byte[] d; int n, w, h; boolean a, hevc; long an; }
    private final LinkedBlockingQueue<K> kuyruk = new LinkedBlockingQueue<>(); private final Runnable anahtarIste; private final Runnable ilkKare; private volatile Surface yuzey; private volatile boolean dur; private MediaCodec c; private Thread cikan; private int w, h; private boolean hevc, bekle = true, ilk = true; private final Thread is; private final HandlerThread olay = new HandlerThread("cizildi");
    volatile int cizilen, fazla; volatile long toplamUs, cozmeUs; volatile Akis akis; volatile int fps = 60; volatile String ad = ""; private final ConcurrentHashMap<Long, Long> giris = new ConcurrentHashMap<>();
    volatile int genislik, yukseklik; private volatile int hata; /** Çözücü bu boyutu art arda açamadı. */ Runnable acilmadi;

    Video(Runnable anahtarIste, Runnable ilkKare) { this.anahtarIste = anahtarIste; this.ilkKare = ilkKare; olay.start(); is = new Thread(this::calis, "cozucu"); is.start(); }
    void yuzey(Surface s) { synchronized (this) { yuzey = s; if (s == null) kapat(); } if (s != null) { bekle = true; anahtarIste.run(); } }
    void ver(byte[] d, int n, boolean a, int w, int h, long an, boolean hevc) { K k = new K(); k.d = d; k.n = n; k.a = a; k.w = w; k.h = h; k.an = an; k.hevc = hevc; kuyruk.add(k); }
    void bitir() { dur = true; is.interrupt(); synchronized (this) { kapat(); } olay.quitSafely(); }

    /** HEVC'yi donanımda çözebiliyor muyuz? Çözemiyorsak bilgisayardan H.264 istenir. */
    static boolean hevcVar() { for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) if (!i.isEncoder() && i.isHardwareAccelerated()) for (String t : i.getSupportedTypes()) if (t.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_HEVC)) return true; return false; }

    /** Donanım çözücü bu boyutu ve hızı açabilir mi? Bilinmiyorsa evet; açamazsa acilmadi devreye girer. */
    static boolean yapar(int w, int h, int fps) { String t = hevcVar() ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC; boolean bulundu = false; for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) if (!i.isEncoder() && i.isHardwareAccelerated()) for (String x : i.getSupportedTypes()) if (x.equalsIgnoreCase(t)) { bulundu = true; if (i.getCapabilitiesForType(x).getVideoCapabilities().areSizeAndRateSupported(w, h, fps)) return true; } return !bulundu; }

    private void calis() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_DISPLAY);
        while (!dur) try {
            K k = kuyruk.take(); if (yuzey == null) continue;
            if (kuyruk.size() > 12) { kuyruk.clear(); bekle = true; anahtarIste.run(); continue; } // telefon yetişemiyor: birikme, tazele
            synchronized (this) {
                if (yuzey == null) continue;
                if (k.a && (c == null || k.w != w || k.h != h || k.hevc != hevc)) { kapat(); ac(k); bekle = false; } else if (k.a) bekle = false;
                if (bekle || c == null) continue;
                int i = c.dequeueInputBuffer(20000); if (i < 0) { bekle = true; anahtarIste.run(); continue; }
                ByteBuffer b = c.getInputBuffer(i); if (b.capacity() < k.n) { c.queueInputBuffer(i, 0, 0, 0, 0); bekle = true; anahtarIste.run(); continue; }
                b.clear(); b.put(k.d, 0, k.n); giris.put(k.an, Akis.us()); c.queueInputBuffer(i, 0, k.n, k.an, k.a ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            }
        } catch (InterruptedException e) { /* bitiyor */ } catch (Exception e) { android.util.Log.w("tektus", "çözücü", e); boolean say; synchronized (this) { say = yuzey != null && yuzey.isValid(); kapat(); } bekle = true; if (say && ++hata >= 3) { hata = 0; acilmadi.run(); } SystemClock.sleep(100); anahtarIste.run(); }
    }
    private void ac(K k) throws Exception {
        String t = k.hevc ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AVC; MediaCodec m = null; w = k.w; h = k.h; hevc = k.hevc;
        MediaFormat f = MediaFormat.createVideoFormat(t, w, h); f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4 << 20); f.setInteger(MediaFormat.KEY_PRIORITY, 0); f.setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE); f.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED); f.setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709); f.setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO);
        String sec = null; boolean dg = false; // önce düşük gecikme kipli donanım çözücü
        for (int tur = 0; tur < 2 && sec == null; tur++) for (MediaCodecInfo i : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) { if (i.isEncoder() || !i.isHardwareAccelerated()) continue; for (String x : i.getSupportedTypes()) if (x.equalsIgnoreCase(t) && sec == null) { MediaCodecInfo.CodecCapabilities y = i.getCapabilitiesForType(x); if (y.isFeatureRequired(MediaCodecInfo.CodecCapabilities.FEATURE_SecurePlayback)) continue; boolean l = Build.VERSION.SDK_INT >= 30 && y.isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency); if (l || tur == 1) { sec = i.getName(); dg = l; } } }
        if (dg) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1); f.setInteger("vendor.rtc-ext-dec-low-latency.enable", 1); f.setInteger("vendor.low-latency.enable", 1);
        for (int d = 0; ; d++) try { m = sec != null && d == 0 ? MediaCodec.createByCodecName(sec) : MediaCodec.createDecoderByType(t); if (d > 0) { f = MediaFormat.createVideoFormat(t, w, h); f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 4 << 20); } m.configure(f, yuzey, null, 0); break; } catch (Exception e) { if (m != null) m.release(); if (d == 1) throw e; }
        ad = m.getName() + (dg ? " düşük gecikme" : ""); android.util.Log.i("tektus", "çözücü " + ad + " " + w + "x" + h);
        m.setOnFrameRenderedListener((x, pts, ns) -> { Akis a = akis; cizilen++; if (a != null) toplamUs += ns / 1000 + a.fark - pts; }, new Handler(olay.getLooper()));
        m.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT); m.start(); c = m; genislik = w; yukseklik = h; final MediaCodec cc = m; cikan = new Thread(() -> cikar(cc), "goster"); cikan.start();
    }
    private void cikar(MediaCodec m) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY); MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
        try { while (!dur) { int i = m.dequeueOutputBuffer(b, 50000); if (i < 0) continue; for (int n; (n = m.dequeueOutputBuffer(b, 0)) >= 0; i = n) { m.releaseOutputBuffer(i, false); fazla++; } Long g = giris.remove(b.presentationTimeUs); if (g != null) cozmeUs = (cozmeUs * 7 + Akis.us() - g) / 8; if (giris.size() > 100) giris.clear(); m.releaseOutputBuffer(i, System.nanoTime()); hata = 0; if (ilk) { ilk = false; ilkKare.run(); } } }
        catch (IllegalStateException e) { /* çözücü kapandı */ }
    }
    private void kapat() { MediaCodec m = c; c = null; if (m == null) return; try { m.stop(); } catch (IllegalStateException e) { /* zaten hatalı */ } m.release(); giris.clear(); }
}
