package tr.barlas.tektus;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;

/** Renkler ve elle çizilen küçük parçalar. */
final class Gorsel {
    static final int ZEMIN = 0xFF090C13, YUZEY = 0xFF121824, YUZEY2 = 0xFF1D2635, CIZGI = 0xFF2C384B, YAZI = 0xFFF2F5FA, SOLUK = 0xFFA3B0C2, VURGU = 0xFF3DDC84, KOYU = 0xFF04200F, SARI = 0xFFFFC069;
    private Gorsel() { }

    static float dp(float x) { return x * android.content.res.Resources.getSystem().getDisplayMetrics().density; }
    static GradientDrawable yuvar(int r, float y) { GradientDrawable g = new GradientDrawable(); g.setColor(r); g.setCornerRadius(dp(y)); return g; }
    static GradientDrawable yuvar(int r, float y, int cizgi) { GradientDrawable g = yuvar(r, y); g.setStroke(Math.round(dp(1)), cizgi); return g; }
    /** Kart zemini: düz siyah yerine soldan gelen hafif ışık. */
    static Drawable zemin() { GradientDrawable g = new GradientDrawable(); g.setGradientType(GradientDrawable.RADIAL_GRADIENT); g.setColors(new int[]{0xFF14283A, 0xFF0D1522, ZEMIN}); g.setGradientCenter(.24f, .5f); g.setGradientRadius(dp(430)); return g; }

    /** Bilgisayar ile telefon arasındaki durumu anlatan çizim. */
    static final class Sahne extends View {
        static final int ARA = 0, YOK = 1, KARE = 2, KILIT = 3, KES = 4;
        private final int kip; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF(); private final long bas = System.nanoTime(); private final Path yol = new Path();
        Sahne(Context c, int kip) { super(c); this.kip = kip; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        private void cizgi(int renk, float kalin) { p.setStyle(Paint.Style.STROKE); p.setColor(renk); p.setStrokeWidth(kalin); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); }
        private void dolu(int renk) { p.setStyle(Paint.Style.FILL); p.setColor(renk); }
        @Override protected void onDraw(Canvas c) {
            float b = Math.min(getWidth() / 330f, getHeight() / 200f); c.translate(getWidth() / 2f - 165 * b, getHeight() / 2f - 100 * b); c.scale(b, b);
            boolean hareket = ValueAnimator.areAnimatorsEnabled() && (kip == ARA || kip == KARE); float t = hareket ? (System.nanoTime() - bas) / 1e9f : .4f; boolean pc = kip != YOK && kip != KES;
            // ekran
            int kenar = pc ? 0xFFDCE4EF : 0xFF5B697D; r.set(14, 34, 170, 134); dolu(0xFF0E1521); c.drawRoundRect(r, 10, 10, p); cizgi(kenar, 5); c.drawRoundRect(r, 10, 10, p); c.drawLine(92, 134, 92, 156, p); c.drawLine(62, 158, 122, 158, p);
            // telefon (yatay)
            r.set(246, 66, 318, 106); dolu(0xFF0E1521); c.drawRoundRect(r, 9, 9, p); cizgi(0xFFDCE4EF, 4.5f); c.drawRoundRect(r, 9, 9, p); dolu(VURGU); c.drawCircle(282, 86, 6.5f, p);
            // ekranın içi
            if (kip == KARE) kare(c, t); else if (kip == KILIT) { cizgi(SARI, 5); c.drawArc(80, 60, 104, 88, 180, 180, false, p); dolu(SARI); r.set(74, 76, 110, 104); c.drawRoundRect(r, 5, 5, p); }
            else { dolu(pc ? VURGU : 0xFF3A475A); yol.reset(); yol.moveTo(82, 66); yol.lineTo(82, 102); yol.lineTo(112, 84); yol.close(); c.drawPath(yol, p); }
            // aradaki yol
            if (kip == YOK || kip == KES) { cizgi(0xFF5B697D, 4); c.drawLine(182, 86, 194, 86, p); c.drawLine(222, 86, 234, 86, p); cizgi(kip == YOK ? SARI : 0xFF8A98AB, 5); c.drawLine(201, 79, 215, 93, p); c.drawLine(215, 79, 201, 93, p); }
            else for (int i = 0; i < 5; i++) { float k = (float) (.5 + .5 * Math.sin(t * 5.5 + i * 1.05)); dolu(VURGU); p.setAlpha(Math.round(60 + 195 * k)); c.drawCircle(184 + i * 12, 86, 2.6f + 1.4f * k, p); }
            if (hareket && isShown()) postInvalidateOnAnimation();
        }
        private void kare(Canvas c, float t) {
            dolu(0xFFEEF3FA); r.set(62, 54, 122, 114); c.drawRoundRect(r, 4, 4, p); dolu(0xFF0E1521); int[] m = {0b1110111, 0b1010101, 0b1110111, 0b0001010, 0b1110110, 0b1010011, 0b1110101}; for (int y = 0; y < 7; y++) for (int x = 0; x < 7; x++) if ((m[y] >> 6 - x & 1) != 0) c.drawRect(67.5f + x * 7, 59.5f + y * 7, 74.6f + x * 7, 66.6f + y * 7, p);
            float y = 84 + 26 * (float) Math.sin(t * 2.2); cizgi(VURGU, 3); c.drawLine(54, y, 130, y, p);
        }
    }

    /** Açık/kapalı anahtarı. */
    static final class Anahtar extends View {
        private final boolean acik; private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); private final RectF r = new RectF();
        Anahtar(Context c, boolean acik) { super(c); this.acik = acik; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas c) { float h = getHeight(), w = getWidth(); r.set(0, 0, w, h); p.setColor(acik ? VURGU : 0xFF3A475A); c.drawRoundRect(r, h / 2, h / 2, p); p.setColor(acik ? KOYU : 0xFFDCE4EF); c.drawCircle(acik ? w - h / 2 : h / 2, h / 2, h / 2 - dp(3), p); }
    }

    /** Kamera görüntüsünün üstünde, karenin tutulacağı yeri gösteren köşeler. */
    static final class Cerceve extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); Cerceve(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), b = Math.min(w, h) * .33f, k = b * .32f, x = w / 2, y = h / 2; p.setStyle(Paint.Style.FILL); p.setColor(0x80000000); c.drawRect(0, 0, w, y - b, p); c.drawRect(0, y + b, w, h, p); c.drawRect(0, y - b, x - b, y + b, p); c.drawRect(x + b, y - b, w, y + b, p);
            p.setStyle(Paint.Style.STROKE); p.setColor(VURGU); p.setStrokeWidth(dp(5)); p.setStrokeCap(Paint.Cap.ROUND); for (int i = -1; i < 2; i += 2) for (int j = -1; j < 2; j += 2) { c.drawLine(x + i * b, y + j * b, x + i * (b - k), y + j * b, p); c.drawLine(x + i * b, y + j * b, x + i * b, y + j * (b - k), p); }
        }
    }
}
