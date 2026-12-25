// Oyun akışı: şifreli UDP (AES-128-GCM), paket kaybına karşı XOR FEC + yeniden gönderim, uyarlanır bit hızı,
// WASAPI ses yakalama ve ViGEmBus sanal Xbox 360 kolu. motor.cpp içinden kullanılır.
#pragma once
#include <winsock2.h>
#include <ws2tcpip.h>
#include <bcrypt.h>
#include <winioctl.h>
#include <setupapi.h>
#include <audioclient.h>
#include <mmdeviceapi.h>
#include <avrt.h>
#include <qos2.h>
#include <array>
#include <condition_variable>
#include <functional>
#include <memory>

// ---------- paket şifreleme ----------
struct Gcm {
    BCRYPT_ALG_HANDLE alg = nullptr; BCRYPT_KEY_HANDLE key = nullptr;
    bool ac(const uint8_t k[16]) {
        return BCryptOpenAlgorithmProvider(&alg, BCRYPT_AES_ALGORITHM, nullptr, 0) == 0
            && BCryptSetProperty(alg, BCRYPT_CHAINING_MODE, (PUCHAR)BCRYPT_CHAIN_MODE_GCM, sizeof(BCRYPT_CHAIN_MODE_GCM), 0) == 0
            && BCryptGenerateSymmetricKey(alg, &key, nullptr, 0, (PUCHAR)k, 16, 0) == 0;
    }
    ~Gcm() { if (key) BCryptDestroyKey(key); if (alg) BCryptCloseAlgorithmProvider(alg, 0); }
    // Tek kullanımlık sayı = yön + sayaç; sayaç hiç tekrarlanmaz (anahtar her bağlantıda yeni).
    bool calis(bool sifrele, uint8_t yon, const uint8_t* bas, uint8_t* veri, ULONG n, uint8_t* etiket) {
        uint8_t iv[12] = {yon, 0, 0, 0}; memcpy(iv + 4, bas + 4, 8);
        BCRYPT_AUTHENTICATED_CIPHER_MODE_INFO m; BCRYPT_INIT_AUTH_MODE_INFO(m);
        m.pbNonce = iv; m.cbNonce = 12; m.pbAuthData = (PUCHAR)bas; m.cbAuthData = 12; m.pbTag = etiket; m.cbTag = 16;
        ULONG c = 0;
        return (sifrele ? BCryptEncrypt(key, veri, n, &m, nullptr, 0, veri, n, &c, 0) : BCryptDecrypt(key, veri, n, &m, nullptr, 0, veri, n, &c, 0)) == 0;
    }
};

// ---------- sanal kol (ViGEmBus sürücüsü; BSD-3, yapı düzeni ViGEmClient'ın açık arayüzü) ----------
#pragma pack(push, 1)
struct XRapor { uint16_t dugme; uint8_t lt, rt; int16_t lx, ly, rx, ry; };
#pragma pack(pop)
static_assert(sizeof(XRapor) == 12, "XUSB_REPORT");
inline bool g_baskaMasa = false; // görünen masaüstünde değilsek (gizli test) ekran, ses, girdi ve kol tamamen kapalı
struct SanalKol {
    static constexpr DWORD kod(DWORD f, DWORD erisim) { return CTL_CODE(FILE_DEVICE_BUS_EXTENDER, 0x801 + f, METHOD_BUFFERED, erisim); }
    HANDLE yol = INVALID_HANDLE_VALUE, dur = nullptr; ULONG seri[4]{}; std::thread titresim[4];
    std::function<void(int, uint8_t, uint8_t)> titret; std::string hata;

    bool io(DWORD c, void* b, DWORD n, DWORD ms = 1000) {
        OVERLAPPED o{}; o.hEvent = CreateEventW(nullptr, TRUE, FALSE, nullptr); DWORD k = 0;
        BOOL r = DeviceIoControl(yol, c, b, n, b, n, &k, &o);
        if (!r && GetLastError() == ERROR_IO_PENDING) {
            if (WaitForSingleObject(o.hEvent, ms) != WAIT_OBJECT_0) CancelIoEx(yol, &o);
            r = GetOverlappedResult(yol, &o, &k, TRUE);
        }
        DWORD e = GetLastError(); CloseHandle(o.hEvent); SetLastError(e);
        return r != 0;
    }
    bool ac() {
        if (g_baskaMasa) { hata = "gizli masaustu"; return false; }
        if (yol != INVALID_HANDLE_VALUE) return true;
        static const GUID g = {0x96E42B22, 0xF5E9, 0x42F8, {0xB0, 0x43, 0xED, 0x0F, 0x93, 0x2F, 0x01, 0x4F}};
        HDEVINFO d = SetupDiGetClassDevsW(&g, nullptr, nullptr, DIGCF_PRESENT | DIGCF_DEVICEINTERFACE);
        if (d == INVALID_HANDLE_VALUE) { hata = "surucu yok"; return false; }
        SP_DEVICE_INTERFACE_DATA i{sizeof i};
        for (DWORD k = 0; yol == INVALID_HANDLE_VALUE && SetupDiEnumDeviceInterfaces(d, nullptr, &g, k, &i); k++) {
            DWORD n = 0; SetupDiGetDeviceInterfaceDetailW(d, &i, nullptr, 0, &n, nullptr);
            std::vector<uint8_t> b(n); auto* p = (SP_DEVICE_INTERFACE_DETAIL_DATA_W*)b.data(); p->cbSize = sizeof(*p);
            if (!SetupDiGetDeviceInterfaceDetailW(d, &i, p, n, nullptr, nullptr)) continue;
            yol = CreateFileW(p->DevicePath, GENERIC_READ | GENERIC_WRITE, FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr, OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL | FILE_FLAG_OVERLAPPED, nullptr);
            if (yol == INVALID_HANDLE_VALUE) continue;
            struct { ULONG boy, surum; } v{8, 1};
            if (!io(kod(2, FILE_WRITE_DATA), &v, 8)) { CloseHandle(yol); yol = INVALID_HANDLE_VALUE; }
        }
        SetupDiDestroyDeviceInfoList(d);
        if (yol == INVALID_HANDLE_VALUE) { hata = "surucu acilamadi"; return false; }
        dur = CreateEventW(nullptr, TRUE, FALSE, nullptr);
        return true;
    }
    bool tak(int p) {
        if (seri[p]) return true;
        if (!ac()) return false;
        #pragma pack(push, 1)
        struct { ULONG boy, seri, tur; USHORT vid, pid; } t{16, 0, 0, 0x045E, 0x028E};
        #pragma pack(pop)
        for (ULONG s = 1; s < 200; s++) { t.seri = s; if (io(kod(0, FILE_WRITE_DATA), &t, 16)) { seri[p] = s; break; } }
        if (!seri[p]) { hata = "kol takilamadi " + std::to_string(GetLastError()); return false; }
        struct { ULONG boy, seri; } h{8, seri[p]}; io(kod(3, FILE_WRITE_DATA), &h, 8, 3000);
        titresim[p] = std::thread([this, p] {
            HANDLE e = CreateEventW(nullptr, TRUE, FALSE, nullptr);
            while (seri[p]) {
                struct { ULONG boy, seri; UCHAR buyuk, kucuk, isik, bos; } n{12, seri[p], 0, 0, 0, 0};
                OVERLAPPED o{}; o.hEvent = e; ResetEvent(e); DWORD k = 0;
                BOOL r = DeviceIoControl(yol, kod(0x200, FILE_WRITE_DATA | FILE_READ_DATA), &n, 12, &n, 12, &k, &o);
                if (!r && GetLastError() == ERROR_IO_PENDING) {
                    HANDLE w[2] = {e, dur};
                    if (WaitForMultipleObjects(2, w, FALSE, INFINITE) != WAIT_OBJECT_0) { CancelIoEx(yol, &o); GetOverlappedResult(yol, &o, &k, TRUE); break; }
                    r = GetOverlappedResult(yol, &o, &k, FALSE);
                }
                if (!r) break;
                if (titret) titret(p, n.buyuk, n.kucuk);
            }
            CloseHandle(e);
        });
        return true;
    }
    bool ver(int p, const XRapor& r) {
        if (!seri[p]) return false;
        #pragma pack(push, 1)
        struct { ULONG boy, seri; XRapor r; } s{20, seri[p], r};
        #pragma pack(pop)
        return io(kod(0x201, FILE_WRITE_DATA), &s, 20);
    }
    void sok(int p) {
        if (!seri[p]) return;
        XRapor bos{}; ver(p, bos); ULONG s = seri[p]; seri[p] = 0;
        struct { ULONG boy, seri; } h{8, s}; io(kod(1, FILE_WRITE_DATA), &h, 8); // bekleyen titreşim isteği de böyle biter
        if (titresim[p].joinable()) titresim[p].join();
    }
    ~SanalKol() { if (dur) SetEvent(dur); for (int i = 0; i < 4; i++) sok(i); if (yol != INVALID_HANDLE_VALUE) CloseHandle(yol); if (dur) CloseHandle(dur); }
};

// ---------- UDP ----------
struct Akis {
    static constexpr int BAS = 31, PARCA = 1152; // Tailscale MTU'su 1280: 20 + 8 + 12 + 31 + 1152 + 16 = 1239
    SOCKET s = INVALID_SOCKET; Gcm gcm; uint32_t sid = 0; uint8_t kodek = 0;
    std::mutex yaz; uint64_t sayac = 0; sockaddr_in es{}; uint32_t telefonIp = 0; std::atomic<int64_t> sonDuyulan{0};
    uint64_t enSon = 0, maske = 0; std::atomic<bool> dur{false};
    std::atomic<uint32_t> bitrate{15000000}, tavan{30000000};
    std::atomic<int> fecYuzde{10};
    SanalKol kol; uint32_t kolSira[4]{}; bool kolGoruldu[4]{}, kolHata = false; std::array<std::atomic<uint16_t>, 4> titre{}; std::atomic<uint32_t> titreSira{0};
    std::function<void()> anahtarKare; std::function<int64_t()> saat; std::function<void(const char*)> yazGunluk;
    struct Paketler { uint32_t no = 0; std::vector<std::vector<uint8_t>> v; };
    std::array<Paketler, 64> gecmis; std::mutex gecmisKilit;
    std::thread alici, sesci;

    bool canli() { return saat() - sonDuyulan < 2500000; }
    bool ac(const uint8_t k[16], uint32_t oturum, uint32_t ip, uint16_t kapi, uint8_t kod, bool ses, uint32_t telefon) {
        WSADATA w; WSAStartup(MAKEWORD(2, 2), &w); sid = oturum; kodek = kod; telefonIp = telefon;
        if (!gcm.ac(k)) return false;
        s = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP);
        int b = 4 << 20; setsockopt(s, SOL_SOCKET, SO_SNDBUF, (char*)&b, sizeof b); setsockopt(s, SOL_SOCKET, SO_RCVBUF, (char*)&b, sizeof b);
        BOOL hayir = FALSE; DWORD n; WSAIoctl(s, _WSAIOW(IOC_VENDOR, 12), &hayir, sizeof hayir, nullptr, 0, &n, nullptr, nullptr); // ICMP "ulaşılamıyor" alıcıyı düşürmesin
        DWORD ms = 200; setsockopt(s, SOL_SOCKET, SO_RCVTIMEO, (char*)&ms, sizeof ms);
        sockaddr_in a{}; a.sin_family = AF_INET; a.sin_addr.s_addr = ip; a.sin_port = htons(kapi);
        if (bind(s, (sockaddr*)&a, sizeof a)) return false;
        kol.titret = [this](int p, uint8_t bb, uint8_t kk) { titre[p] = (uint16_t)(bb << 8 | kk); titreSira++; for (int i = 0; i < 2; i++) titresimYolla(p); };
        alici = std::thread([this] { al(); });
        if (ses && !g_baskaMasa) sesci = std::thread([this] { sesDongusu(); });
        return true;
    }
    ~Akis() { dur = true; if (alici.joinable()) alici.join(); if (sesci.joinable()) sesci.join(); if (qosIs.joinable()) qosIs.join(); if (qos) QOSCloseHandle(qos); if (s != INVALID_SOCKET) closesocket(s); }

    bool yolla(const uint8_t* g, size_t n) {
        uint8_t b[1500]; if (n + 28 > sizeof b) return false;
        std::lock_guard<std::mutex> k(yaz);
        if (!es.sin_port) return false;
        uint64_t c = ++sayac; memcpy(b, &sid, 4); memcpy(b + 4, &c, 8); memcpy(b + 12, g, n);
        if (!gcm.calis(true, 1, b, b + 12, (ULONG)n, b + 12 + n)) return false;
        return sendto(s, (char*)b, (int)n + 28, 0, (sockaddr*)&es, sizeof es) > 0;
    }
    /// Ev ağında görüntü paketlerini "video" sınıfıyla işaretler: Wi-Fi modemi onları indirme gibi işlerin önüne alır. Yönetici istemez, olmazsa akış sürer.
    HANDLE qos = nullptr; std::thread qosIs;
    void oncelik(const sockaddr_in& h) {
        uint32_t a = ntohl(h.sin_addr.s_addr); if (qos || !((a >> 24) == 10 || (a >> 16) == 0xC0A8 || (a >> 20) == 0xAC1)) return;
        QOS_VERSION v{1, 0}; QOS_FLOWID akisNo = 0; if (!QOSCreateHandle(&v, &qos)) { qos = nullptr; return; }
        BOOL t = QOSAddSocketToFlow(qos, s, (PSOCKADDR)&h, QOSTrafficTypeAudioVideo, QOS_NON_ADAPTIVE_FLOW, &akisNo);
        char y[64]; snprintf(y, sizeof y, t ? "ag onceligi acik" : "ag onceligi yok %lu", GetLastError()); yazGunluk(y);
    }
    void titresimYolla(int p) { uint8_t g[8] = {3, (uint8_t)p, (uint8_t)(titre[p] >> 8), (uint8_t)titre[p]}; uint32_t q = titreSira; memcpy(g + 4, &q, 4); yolla(g, 8); }

    static void bekleUs(int64_t us) { LARGE_INTEGER f, a, b; QueryPerformanceFrequency(&f); QueryPerformanceCounter(&a); do { YieldProcessor(); QueryPerformanceCounter(&b); } while ((b.QuadPart - a.QuadPart) * 1000000 / f.QuadPart < us); }

    void video(uint32_t no, bool anahtar, uint16_t w, uint16_t h, int64_t an, const uint8_t* p, size_t n) {
        int veri = (int)((n + PARCA - 1) / PARCA); if (!veri || veri > 60000) return;
        int grup = std::clamp((veri * fecYuzde + 99) / 100, 1, 250);
        videoBayt += n; uint32_t gec = (uint32_t)std::clamp<int64_t>(saat() - an, 0, 1000000); // yakalama → gönderim: ağdaki birikmeyi kodlama süresinden ayırır
        Paketler pk; pk.no = no; pk.v.reserve(veri + grup);
        auto baslik = [&](std::vector<uint8_t>& v, uint16_t i, bool es_) {
            v.assign(BAS + PARCA, 0); v[0] = 1; memcpy(&v[1], &no, 4); memcpy(&v[5], &i, 2); uint16_t d = (uint16_t)veri; memcpy(&v[7], &d, 2); v[9] = (uint8_t)grup;
            v[10] = (anahtar ? 1 : 0) | (kodek ? 2 : 0) | (es_ ? 4 : 0); memcpy(&v[11], &w, 2); memcpy(&v[13], &h, 2); uint32_t u = (uint32_t)n; memcpy(&v[15], &u, 4); memcpy(&v[19], &an, 8); memcpy(&v[27], &gec, 4);
        };
        for (int i = 0; i < veri; i++) { std::vector<uint8_t> v; baslik(v, (uint16_t)i, false); size_t o = (size_t)i * PARCA, m = std::min<size_t>(PARCA, n - o); memcpy(&v[BAS], p + o, m); pk.v.push_back(std::move(v)); }
        for (int g = 0; g < grup; g++) { std::vector<uint8_t> v; baslik(v, (uint16_t)g, true); for (int i = g; i < veri; i += grup) for (int k = 0; k < PARCA; k++) v[BAS + k] ^= pk.v[i][BAS + k]; pk.v.push_back(std::move(v)); }
        auto kopya = pk.v; { std::lock_guard<std::mutex> k(gecmisKilit); gecmis[no % 64] = std::move(pk); }
        // Olağan kare (≤ 64 paket, ~75 KB) beklemeden çıkar. Büyüğü erişim noktasının kuyruğunu taşırmadan yay: 16 pakette 0,35 ms ≈ 430 Mbit/sn.
        for (size_t i = 0; i < kopya.size(); i++) { size_t m = i < (size_t)veri ? std::min<size_t>(PARCA, n - i * PARCA) : PARCA; yolla(kopya[i].data(), BAS + m); if (i >= 63 && i % 16 == 15 && i + 1 < kopya.size()) bekleUs(350); }
    }

    // ---- bit hızı: gerçek kayıp ya da SÜREN birikme varsa düş, temizse hızla çık ----
    // Tek bir gecikme sıçraması (Wi-Fi taraması, küme hâlinde teslim) kaliteyi düşürmez; yoksa sağlam hatta görüntü boşuna bozulur.
    // Hedef yalnız gerçekten o hıza yakın veri akarken artar (durağan ekranda hat sınanmamıştır). Üst üste tıkanılan hız hatırlanır, ona yaklaşırken yavaşlanır.
    int64_t sonDus = 0, sonArt = 0, hizZaman = 0; double topPaket = 0, topKayip = 0, akan = 0, tikanma = 0, sonTik = 0; int birikSay = 0; std::atomic<uint64_t> videoBayt{0};
    static constexpr int BILINMIYOR = 65535; // telefon kare bekliyor ama bu aralıkta tamamlanan olmadı
    void geriBildirim(uint32_t alinan, uint32_t kayip, uint32_t atilan, int birikme) {
        int64_t t = saat(); topPaket = topPaket * .9 + alinan + kayip; topKayip = topKayip * .9 + kayip; // ~1 sn'lik ortalama
        if (!hizZaman) { hizZaman = t; videoBayt = 0; } else if (t - hizZaman > 500000) { akan = videoBayt.exchange(0) * 8e6 / (t - hizZaman); hizZaman = t; }
        bool belli = birikme != BILINMIYOR; double oran = topPaket > 0 ? topKayip / topPaket : 0; if (belli) birikSay = birikme > 30 ? birikSay + 1 : 0;
        int hedef = std::clamp((int)(oran * 250) + 5, 5, 40), f = fecYuzde; fecYuzde = hedef > f ? hedef : std::max(hedef, f - 1);
        bool agir = atilan || (belli && (birikSay >= 4 && birikme > 60 || birikSay >= 2 && birikme > 100));
        if ((agir || oran > .10 || birikSay >= 4) && t - sonDus > 600000) {
            // Tek takılma hattın sınırı değildir; 30 sn içinde benzer hızda ikincisi sınırdır.
            double b = bitrate; tikanma = sonTik && t - sonDus < 30000000 && b > sonTik * .7 && b < sonTik * 1.4 ? std::max(b, sonTik) : 0; sonTik = b;
            bitrate = std::max<uint32_t>(1500000, (uint32_t)(bitrate * (agir ? .7 : .85))); sonDus = t; birikSay = 0; }
        else if (belli && oran < .04 && t - sonDus > 1000000 && t - sonArt > 250000 && bitrate < tavan && akan > bitrate * .6) {
            if (tikanma && (bitrate > tikanma * 1.1 || t - sonDus > 60000000)) tikanma = 0; // eski sınır aşıldı ya da çok eskidi: hat düzelmiş
            bool yakin = tikanma && bitrate > tikanma * .8;
            if (birikme < (yakin ? 12 : 25)) { bitrate = std::min<uint32_t>(tavan, (uint32_t)(bitrate * (yakin ? 1.02 : 1.08))); sonArt = t; }
        }
        if (bitrate > tavan) bitrate = tavan.load();
    }
    bool tekrar(uint64_t c) { // yakalanıp yeniden gönderilen paketi at
        if (c > enSon) { uint64_t f = c - enSon; maske = f >= 64 ? 0 : maske << f; maske |= 1; enSon = c; return false; }
        uint64_t f = enSon - c; if (f >= 64 || (maske >> f & 1)) return true; maske |= 1ull << f; return false;
    }
    void al() {
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_HIGHEST);
        uint8_t b[2048]; bool vardi = false; int64_t kolZaman = 0;
        while (!dur) {
            sockaddr_in g{}; int gl = sizeof g; int n = recvfrom(s, (char*)b, sizeof b, 0, (sockaddr*)&g, &gl);
            if (vardi && !canli()) { vardi = false; for (int i = 0; i < 4; i++) { kol.sok(i); kolGoruldu[i] = false; } } // telefon gitti: kol basılı kalmasın
            // Ölü kalan kol: 700 ms kol paketi gelmezse çubukları bırak (telefon tuşlu hâlini sürekli yineler).
            if (kolZaman && saat() - kolZaman > 700000) { kolZaman = 0; XRapor bos{}; for (int i = 0; i < 4; i++) if (kolGoruldu[i]) kol.ver(i, bos); }
            if (n < 29 || memcmp(b, &sid, 4) || g.sin_addr.s_addr != telefonIp) continue; // yalnız denetim kanalını açan telefon; kapısı değişebilir
            uint64_t c; memcpy(&c, b + 4, 8);
            if (!gcm.calis(false, 2, b, b + 12, n - 28, b + n - 16) || tekrar(c)) continue;
            uint8_t* p = b + 12; n -= 28; int64_t t = saat(); sonDuyulan = t;
            if (c == enSon) { std::lock_guard<std::mutex> k(yaz); es = g; } // telefon ağ değiştirirse izle
            if (!vardi) { vardi = true; anahtarKare(); if (!qosIs.joinable()) qosIs = std::thread([this, g] { oncelik(g); }); } // Windows hizmeti ağır açılabilir: ilk kareyi bekletmez
            switch (p[0]) {
            case 10: if (n == 9) { uint8_t y[17] = {4}; memcpy(y + 1, p + 1, 8); memcpy(y + 9, &t, 8); yolla(y, 17); } break;
            case 11: if (n == 18 && p[1] < 4) {
                uint32_t q; memcpy(&q, p + 2, 4); int i = p[1]; if (kolGoruldu[i] && (int32_t)(q - kolSira[i]) <= 0) break;
                if (g_baskaMasa) { static uint8_t son[13]{}; if (memcmp(son, p + 6, 12)) { memcpy(son, p + 6, 12); uint16_t v[6]; memcpy(v, p + 6, 12); char y[96]; snprintf(y, sizeof y, "kol denemesi %04x %02x %02x %d %d %d %d", v[0], p[8], p[9], (int16_t)v[2], (int16_t)v[3], (int16_t)v[4], (int16_t)v[5]); yazGunluk(y); } kolSira[i] = q; break; } // gizli test: sanal kol takılmaz, gelen yazılır
                if (!kolGoruldu[i]) { if (!kol.tak(i)) { if (!kolHata) { kolHata = true; yazGunluk(("sanal kol: " + kol.hata).c_str()); } break; } kolGoruldu[i] = true; yazGunluk("sanal Xbox kolu takildi"); }
                kolSira[i] = q; XRapor r; memcpy(&r, p + 6, 12); kol.ver(i, r); kolZaman = t;
            } break;
            case 12: if (n >= 6 && n == 6 + 2 * p[5] && p[5] <= 64) {
                uint32_t f; memcpy(&f, p + 1, 4); std::vector<std::vector<uint8_t>> v;
                { std::lock_guard<std::mutex> k(gecmisKilit); auto& e = gecmis[f % 64]; if (e.no == f) for (int i = 0; i < p[5]; i++) { uint16_t x; memcpy(&x, p + 6 + 2 * i, 2); if (x < e.v.size()) v.push_back(e.v[x]); } }
                for (auto& x : v) yolla(x.data(), x.size());
            } break;
            case 13: if (n == 9) { uint16_t v[4]; memcpy(v, p + 1, 8); geriBildirim(v[0], v[1], v[2], v[3]); } break;
            case 14: anahtarKare(); break;
            case 15: if (n == 2 && p[1] < 4) { kol.sok(p[1]); kolGoruldu[p[1]] = false; } break;
            }
        }
        for (int i = 0; i < 4; i++) kol.sok(i);
    }

    // ---- ses: varsayılan çıkışın kopyası, 48 kHz 16 bit stereo, 5 ms paket ----
    void sesDongusu() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED); DWORD gorev = 0; HANDLE mm = AvSetMmThreadCharacteristicsW(L"Pro Audio", &gorev); bool soylendi = false;
        while (!dur) {
            HRESULT hr = sesAc();
            if (FAILED(hr) && !soylendi) { soylendi = true; char b[64]; snprintf(b, sizeof b, "ses yakalanamadi 0x%08lX", hr); yazGunluk(b); }
            for (int i = 0; i < 10 && !dur; i++) Sleep(50);
        }
        if (mm) AvRevertMmThreadCharacteristics(mm); CoUninitialize();
    }
    HRESULT sesAc() {
        using Microsoft::WRL::ComPtr; ComPtr<IMMDeviceEnumerator> e; ComPtr<IMMDevice> d; ComPtr<IAudioClient> a; ComPtr<IAudioCaptureClient> c; HRESULT hr;
        if (FAILED(hr = CoCreateInstance(__uuidof(MMDeviceEnumerator), nullptr, CLSCTX_ALL, IID_PPV_ARGS(&e))) || FAILED(hr = e->GetDefaultAudioEndpoint(eRender, eConsole, &d)) || FAILED(hr = d->Activate(__uuidof(IAudioClient), CLSCTX_ALL, nullptr, &a))) return hr;
        LPWSTR kim = nullptr; d->GetId(&kim); std::wstring ilk = kim ? kim : L""; CoTaskMemFree(kim);
        WAVEFORMATEX f{WAVE_FORMAT_PCM, 2, 48000, 192000, 4, 16, 0};
        if (FAILED(hr = a->Initialize(AUDCLNT_SHAREMODE_SHARED, AUDCLNT_STREAMFLAGS_LOOPBACK | AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY, 200000, 0, &f, nullptr)) || FAILED(hr = a->GetService(IID_PPV_ARGS(&c))) || FAILED(hr = a->Start())) return hr;
        std::vector<uint8_t> t; uint32_t no = 0; int64_t bak = saat();
        while (!dur) {
            UINT32 k = 0;
            while (SUCCEEDED(hr = c->GetNextPacketSize(&k)) && k) {
                BYTE* p; UINT32 n; DWORD b; if (FAILED(hr = c->GetBuffer(&p, &n, &b, nullptr, nullptr))) return hr;
                size_t o = t.size(); t.resize(o + n * 4); if (!(b & AUDCLNT_BUFFERFLAGS_SILENT)) memcpy(&t[o], p, n * 4); c->ReleaseBuffer(n);
            }
            if (FAILED(hr)) return hr; // aygıt değişti
            size_t o = 0; for (; t.size() - o >= 960; o += 960) { if (!canli()) continue; uint8_t g[13 + 960]; g[0] = 2; ++no; memcpy(g + 1, &no, 4); int64_t z = saat(); memcpy(g + 5, &z, 8); memcpy(g + 13, &t[o], 960); yolla(g, sizeof g); }
            t.erase(t.begin(), t.begin() + o); Sleep(3);
            if (saat() - bak > 1000000) { bak = saat(); ComPtr<IMMDevice> y; LPWSTR q = nullptr; if (SUCCEEDED(e->GetDefaultAudioEndpoint(eRender, eConsole, &y)) && SUCCEEDED(y->GetId(&q))) { bool ayni = ilk == q; CoTaskMemFree(q); if (!ayni) return S_OK; } }
        }
        return S_OK;
    }
};
