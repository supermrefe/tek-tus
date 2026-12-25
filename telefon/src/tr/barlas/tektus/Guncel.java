package tr.barlas.tektus;

import android.app.PendingIntent;
import android.content.*;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.nio.file.Files;

/** Yeni sürümü eşleşmiş bilgisayardan alır ve kurar. Android yalnız aynı anahtarla imzalanmış dosyayı kabul eder. */
public final class Guncel extends BroadcastReceiver {
    /** Uygulama ekranda mı: kurulum onayı yalnız o zaman açılabilir. */ static volatile boolean onde;
    private static SharedPreferences p(Context c) { return c.getSharedPreferences("guncel", Context.MODE_PRIVATE); }
    private static File dosya(Context c) { return new File(c.getFilesDir(), "yeni.apk"); }
    static int kod(Context c) { try { return (int) c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode(); } catch (PackageManager.NameNotFoundException e) { return Integer.MAX_VALUE; } }
    static String ad(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return ""; } }

    /** Bilgisayardaki sürüm yeni ve daha alınmamış mı? */
    static boolean gerek(Context c, String kod) { try { int k = Integer.parseInt(kod); return k > kod(c) && !(dosya(c).exists() && p(c).getInt("kod", 0) >= k); } catch (NumberFormatException e) { return false; } }
    static boolean kaydet(Context c, byte[] d, int bas) {
        File f = dosya(c); try (FileOutputStream o = new FileOutputStream(f)) { o.write(d, bas, d.length - bas); } catch (IOException e) { f.delete(); return false; }
        PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0); if (i == null || !c.getPackageName().equals(i.packageName) || i.getLongVersionCode() <= kod(c)) { f.delete(); return false; }
        p(c).edit().putInt("kod", (int) i.getLongVersionCode()).putString("ad", i.versionName).remove("elle").remove("sonra").apply(); return true;
    }
    /** Kurulmayı bekleyen sürümün adı; yoksa null. */
    static String bekleyen(Context c) { if (!dosya(c).exists()) return null; if (p(c).getInt("kod", 0) <= kod(c)) { dosya(c).delete(); return null; } return p(c).getString("ad", ""); }
    /** Sessiz kurulamıyor (izin yok ya da Android onay istedi): kullanıcıya sorulmalı. */
    static boolean sorulsun(Context c) { return bekleyen(c) != null && !p(c).getBoolean("sonra", false) && (!c.getPackageManager().canRequestPackageInstalls() || p(c).getBoolean("elle", false)); }
    static boolean sessiz(Context c) { return bekleyen(c) != null && c.getPackageManager().canRequestPackageInstalls() && !p(c).getBoolean("elle", false); }
    static void sonra(Context c) { p(c).edit().putBoolean("sonra", true).apply(); }

    static void kur(Context c) {
        c = c.getApplicationContext(); PackageInstaller y = c.getPackageManager().getPackageInstaller(); PackageInstaller.SessionParams q = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL); q.setAppPackageName(c.getPackageName()); if (Build.VERSION.SDK_INT >= 31) q.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        try { int no = y.createSession(q); try (PackageInstaller.Session s = y.openSession(no)) { try (OutputStream o = s.openWrite("apk", 0, dosya(c).length())) { Files.copy(dosya(c).toPath(), o); s.fsync(o); }
            s.commit(PendingIntent.getBroadcast(c, no, new Intent(c, Guncel.class), PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0)).getIntentSender()); } }
        catch (IOException | RuntimeException e) { android.util.Log.w("tektus", "güncelleme", e); p(c).edit().putBoolean("elle", true).apply(); }
    }
    @SuppressWarnings("deprecation") @Override public void onReceive(Context c, Intent i) {
        int d = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE); android.util.Log.i("tektus", "güncelleme durumu " + d + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)); if (d == PackageInstaller.STATUS_SUCCESS) return;
        p(c).edit().putBoolean("elle", true).apply(); if (d == PackageInstaller.STATUS_PENDING_USER_ACTION && onde) { Intent x = i.getParcelableExtra(Intent.EXTRA_INTENT); if (x != null) c.startActivity(x.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    }
}
