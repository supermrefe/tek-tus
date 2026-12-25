package tr.barlas.tektus;

import android.content.Context;
import android.net.*;
import java.io.IOException;
import java.net.*;

/** Telefonun yerel ağı (Wi-Fi ya da kablo). Ev bağlantısı buradan geçer; mobil veri ve VPN kullanılmaz. */
final class Ag implements Baglanti.Yol {
    private final Network ag; private final String ip;
    private Ag(Network a, String ip) { ag = a; this.ip = ip; }
    private static ConnectivityManager cm(Context c) { return (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE); }

    /** Yerel ağ yoksa null. */
    @SuppressWarnings("deprecation") static Ag bul(Context c) {
        Ag kablo = null; ConnectivityManager m = cm(c);
        for (Network n : m.getAllNetworks()) {
            NetworkCapabilities y = m.getNetworkCapabilities(n); LinkProperties l = m.getLinkProperties(n); if (y == null || l == null || y.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            boolean wifi = y.hasTransport(NetworkCapabilities.TRANSPORT_WIFI); if (!wifi && !y.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) continue;
            for (LinkAddress a : l.getLinkAddresses()) if (a.getAddress() instanceof Inet4Address && Baglanti.yerelMi(a.getAddress().getHostAddress())) { Ag g = new Ag(n, a.getAddress().getHostAddress()); if (wifi) return g; kablo = g; }
        }
        return kablo;
    }
    /** Wi-Fi gelince haber verir (kapanıp açılan Wi-Fi'da beklemeden yeniden bağlanmak için). */
    static ConnectivityManager.NetworkCallback izle(Context c, Runnable geldi) {
        ConnectivityManager.NetworkCallback k = new ConnectivityManager.NetworkCallback() { @Override public void onAvailable(Network n) { geldi.run(); } };
        cm(c).registerNetworkCallback(new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), k); return k;
    }
    static void birak(Context c, ConnectivityManager.NetworkCallback k) { cm(c).unregisterNetworkCallback(k); }

    public String ip() { return ip; }
    // Bağlama reddedilirse (ör. "VPN'siz bağlantıyı engelle" açık) olağan yol denenir.
    public void bagla(Socket s) { try { ag.bindSocket(s); } catch (IOException e) { android.util.Log.w("tektus", "karta bağlanamadı", e); } }
    public void bagla(DatagramSocket s) { try { ag.bindSocket(s); } catch (IOException e) { android.util.Log.w("tektus", "karta bağlanamadı", e); } }
}
