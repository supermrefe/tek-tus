package tr.barlas.tektus;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.*;
import android.hardware.camera2.*;
import android.media.*;
import android.os.*;
import android.util.Size;
import android.view.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Arka kamerayla kareyi okur; görüntü hiçbir yere kaydedilmez. */
final class QrTara extends TextureView implements TextureView.SurfaceTextureListener {
    interface Sonuc { void bulundu(String s); void olmadi(String neden); }
    private final Sonuc sonuc; private CameraDevice kam; private ImageReader oku; private final HandlerThread t = new HandlerThread("kamera"); private final Handler h; private volatile boolean bitti; private Size boy = new Size(1280, 720); private int yon = 90;
    QrTara(Context c, Sonuc s) { super(c); sonuc = s; t.start(); h = new Handler(t.getLooper()); setSurfaceTextureListener(this); }
    void bitir() { bitti = true; h.post(() -> { if (kam != null) kam.close(); if (oku != null) oku.close(); t.quitSafely(); }); }
    @SuppressLint("MissingPermission") public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int hh) {
        try {
            CameraManager m = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE); String sec = null;
            for (String id : m.getCameraIdList()) { CameraCharacteristics c = m.getCameraCharacteristics(id); Integer f = c.get(CameraCharacteristics.LENS_FACING); if (sec == null || f != null && f == CameraCharacteristics.LENS_FACING_BACK) { sec = id; Integer y = c.get(CameraCharacteristics.SENSOR_ORIENTATION); yon = y == null ? 90 : y; Size en = null; for (Size s : c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888)) if (s.getWidth() <= 1920 && s.getWidth() >= 960 && (en == null || Math.abs(s.getWidth() - 1280) + Math.abs(s.getHeight() - 720) < Math.abs(en.getWidth() - 1280) + Math.abs(en.getHeight() - 720))) en = s; if (en != null) boy = en; if (f != null && f == CameraCharacteristics.LENS_FACING_BACK) break; } }
            if (sec == null) { sonuc.olmadi("Kamera bulunamadı."); return; }
            st.setDefaultBufferSize(boy.getWidth(), boy.getHeight()); yerlestir(w, hh); Surface onizleme = new Surface(st); oku = ImageReader.newInstance(boy.getWidth(), boy.getHeight(), ImageFormat.YUV_420_888, 2);
            oku.setOnImageAvailableListener(r -> { try (Image i = r.acquireLatestImage()) { if (i == null || bitti) return; Image.Plane p = i.getPlanes()[0]; ByteBuffer b = p.getBuffer(); byte[] g = new byte[b.remaining()]; b.get(g); String s = QrCoz.coz(g, i.getWidth(), i.getHeight(), p.getRowStride()); if (s != null && (s.startsWith("tektus:") || s.startsWith("http://") && s.contains("/#")) && !bitti) { bitti = true; post(() -> sonuc.bulundu(s)); } } catch (IllegalStateException e) { /* kapanıyor */ } }, h);
            m.openCamera(sec, new CameraDevice.StateCallback() {
                public void onOpened(CameraDevice c) { kam = c; if (bitti) { c.close(); return; } try { CaptureRequest.Builder q = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW); q.addTarget(onizleme); q.addTarget(oku.getSurface()); q.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE); c.createCaptureSession(Arrays.asList(onizleme, oku.getSurface()), new CameraCaptureSession.StateCallback() { public void onConfigured(CameraCaptureSession s) { try { if (!bitti) s.setRepeatingRequest(q.build(), null, h); } catch (CameraAccessException | IllegalStateException e) { hata(); } } public void onConfigureFailed(CameraCaptureSession s) { hata(); } }, h); } catch (CameraAccessException | IllegalStateException e) { hata(); } }
                public void onDisconnected(CameraDevice c) { c.close(); hata(); } public void onError(CameraDevice c, int e) { c.close(); hata(); } }, h);
        } catch (CameraAccessException | RuntimeException e) { hata(); }
    }
    private void hata() { if (!bitti) post(() -> sonuc.olmadi("Kamera açılamadı. Başka bir uygulama kullanıyor olabilir.")); }
    private void yerlestir(int w, int hh) {
        int d = getDisplay() == null ? 1 : getDisplay().getRotation(); Matrix m = new Matrix(); float cx = w / 2f, cy = hh / 2f; boolean yatay = d == Surface.ROTATION_90 || d == Surface.ROTATION_270; float bw = yatay ? boy.getWidth() : boy.getHeight(), bh = yatay ? boy.getHeight() : boy.getWidth(), o = Math.max(w / bw, hh / bh);
        if (yatay) { RectF v = new RectF(0, 0, w, hh), b = new RectF(0, 0, boy.getHeight(), boy.getWidth()); b.offset(cx - b.centerX(), cy - b.centerY()); m.setRectToRect(v, b, Matrix.ScaleToFit.FILL); m.postScale(o, o, cx, cy); m.postRotate(90 * (d - 2), cx, cy); } else { m.setScale(bw * o / w, bh * o / hh, cx, cy); if (d == Surface.ROTATION_180) m.postRotate(180, cx, cy); } setTransform(m);
    }
    public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int hh) { yerlestir(w, hh); }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { bitir(); return true; }
    public void onSurfaceTextureUpdated(SurfaceTexture s) { }
}
