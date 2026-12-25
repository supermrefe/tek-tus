package tr.barlas.tektus;

import android.content.*;
import android.security.keystore.*;
import java.math.BigInteger;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.*;

/** Telefonun anahtarı Android Keystore'da üretilir ve oradan çıkarılamaz; bilgisayara yalnız açık anahtar gider. */
final class Kimlik implements Baglanti.Imzaci {
    final SharedPreferences p;
    Kimlik(Context c) { p = c.getSharedPreferences("tektus", Context.MODE_PRIVATE); }
    boolean var() { return p.contains("id") && p.contains("iz"); }
    String id() { return p.getString("id", ""); }
    byte[] iz() { return Base64.getUrlDecoder().decode(p.getString("iz", "")); }
    List<String> adresler() { List<String> l = new ArrayList<>(); for (String s : p.getString("adres", "").split(",")) if (!s.isEmpty()) l.add(s); return l; }
    /** Yeni anahtar ancak bilgisayar kabul edince eskisinin yerine geçer; başarısız eşleşme eldeki kaydı bozmaz. */
    void kaydet(String id, byte[] iz, List<String> a, String ad, Anahtar k) { String eski = takma(); p.edit().putString("anahtar", k.ad).putString("id", id).putString("iz", Baglanti.b64(iz)).putString("adres", String.join(",", a)).putString("ad", ad).commit(); if (!eski.equals(k.ad)) sil(eski); }
    private String takma() { return p.getString("anahtar", "tektus"); }
    private static void sil(String ad) { try { depo().deleteEntry(ad); } catch (Exception e) { /* yoktu */ } }
    /** Bilgisayarın bildirdiği güncel adresler öne, eskiler arkaya: ev ağı adresi ya da Tailscale sonradan eklenebilir. */
    void adresEkle(List<String> yeni) { LinkedHashSet<String> s = new LinkedHashSet<>(yeni); s.addAll(adresler()); List<String> l = new ArrayList<>(); int ev = 0; for (String a : s) if (!Baglanti.yerelMi(a) || ev++ < 3) l.add(a); p.edit().putString("adres", String.join(",", l.subList(0, Math.min(6, l.size())))).apply(); } // eski ev adresleri dış adresi listeden itmesin
    void unut() { p.edit().remove("id").remove("iz").remove("adres").apply(); sil(takma()); }
    Anahtar uret() throws Exception { String ad = takma().equals("tektus") ? "tektus2" : "tektus"; KeyPairGenerator g = KeyPairGenerator.getInstance("EC", "AndroidKeyStore"); g.initialize(new KeyGenParameterSpec.Builder(ad, KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build()); g.generateKeyPair(); return new Anahtar(ad); }
    public byte[] acik() throws Exception { return new Anahtar(takma()).acik(); }
    public byte[] imzala(byte[] m) throws Exception { return new Anahtar(takma()).imzala(m); }
    private static KeyStore depo() throws Exception { KeyStore k = KeyStore.getInstance("AndroidKeyStore"); k.load(null); return k; }
    private static void yaz(BigInteger b, byte[] o, int i) { byte[] x = b.toByteArray(); int n = Math.min(32, x.length); System.arraycopy(x, x.length - n, o, i + 32 - n, n); }
    static final class Anahtar implements Baglanti.Imzaci { final String ad; Anahtar(String ad) { this.ad = ad; }
    public byte[] acik() throws Exception { ECPoint n = ((ECPublicKey) depo().getCertificate(ad).getPublicKey()).getW(); byte[] o = new byte[65]; o[0] = 4; yaz(n.getAffineX(), o, 1); yaz(n.getAffineY(), o, 33); return o; }
    public byte[] imzala(byte[] m) throws Exception {
        Signature s = Signature.getInstance("SHA256withECDSA"); s.initSign((PrivateKey) depo().getKey(ad, null)); s.update(m); byte[] d = s.sign(), o = new byte[64]; int i = d[1] < 0 ? 3 : 2;
        for (int k = 0; k < 2; k++) { int n = d[i + 1]; yaz(new BigInteger(1, Arrays.copyOfRange(d, i + 2, i + 2 + n)), o, 32 * k); i += 2 + n; } return o;
    } }
}
