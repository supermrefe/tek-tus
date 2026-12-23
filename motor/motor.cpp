// Tek Tuş motoru: ekranı yakalar (DXGI Desktop Duplication), GPU'da ölçekler,
// donanımda H.264'e kodlar (Media Foundation) ve girdiyi enjekte eder (SendInput).
// Ağla hiç konuşmaz: komutları stdin'den alır, kareleri stdout'a yazar.
// Çerçeve biçimi iki yönde de aynı: [u32 uzunluk][u8 tür][gövde]; uzunluk = 1 + gövde.
#define NOMINMAX
#define WIN32_LEAN_AND_MEAN
#include <winsock2.h>
#include <windows.h>
#include <mmsystem.h>
#include <objbase.h>
#include <d3d11_4.h>
#include <dxgi1_6.h>
#include <mfapi.h>
#include <mfidl.h>
#include <mftransform.h>
#include <mferror.h>
#include <codecapi.h>
#include <icodecapi.h>
#include <memory>
#include <wrl/client.h>
#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <mutex>
#include <set>
#include <string>
#include <thread>
#include <vector>

using Microsoft::WRL::ComPtr;

#include "akis.hpp"
static std::shared_ptr<Akis> g_akis; static std::mutex g_akisKilit; // telefon uygulaması bağlıyken görüntü stdout yerine buradan gider
static std::shared_ptr<Akis> akisAl() { std::lock_guard<std::mutex> k(g_akisKilit); return g_akis; }

// ---------- çıkış ----------
enum Cikis : uint8_t { C_VIDEO = 1, C_IMLEC = 2, C_IMLEC_SEKLI = 3, C_BILGI = 4, C_DURUM = 5, C_GUNLUK = 6, C_AKIS = 7, C_OLCUM = 8 };
static HANDLE g_out, g_in;
static std::mutex g_outMutex;

static bool yazTam(const void* p, DWORD n) {
    const uint8_t* b = (const uint8_t*)p;
    while (n) {
        DWORD w = 0;
        if (!WriteFile(g_out, b, n, &w, nullptr) || !w) return false;
        b += w; n -= w;
    }
    return true;
}
static void gonder(uint8_t tur, const std::vector<uint8_t>& govde) {
    std::vector<uint8_t> m(5 + govde.size());
    uint32_t len = (uint32_t)govde.size() + 1;
    memcpy(m.data(), &len, 4);
    m[4] = tur;
    if (!govde.empty()) memcpy(m.data() + 5, govde.data(), govde.size());
    std::lock_guard<std::mutex> k(g_outMutex);
    if (!yazTam(m.data(), (DWORD)m.size())) { Sleep(1000); ExitProcess(0); } // sunucu gitti; önce okuyucu basılı tuşları bıraksın
}
static void gonderMetin(uint8_t tur, const std::string& s) { gonder(tur, std::vector<uint8_t>(s.begin(), s.end())); }
static void gunluk(const char* fmt, ...) {
    char b[512]; va_list a; va_start(a, fmt); vsnprintf(b, sizeof b, fmt, a); va_end(a);
    gonderMetin(C_GUNLUK, b);
}
template <class T> static void ekle(std::vector<uint8_t>& v, T x) {
    const uint8_t* p = (const uint8_t*)&x; v.insert(v.end(), p, p + sizeof(T));
}
static int64_t simdiUs() {
    static LARGE_INTEGER f = [] { LARGE_INTEGER x; QueryPerformanceFrequency(&x); return x; }();
    LARGE_INTEGER c; QueryPerformanceCounter(&c);
    return c.QuadPart / f.QuadPart * 1000000 + c.QuadPart % f.QuadPart * 1000000 / f.QuadPart;
}
static std::string dar(const wchar_t* w) {
    int n = WideCharToMultiByte(CP_UTF8, 0, w, -1, nullptr, 0, nullptr, nullptr);
    std::string s(n > 0 ? n - 1 : 0, 0);
    if (n > 1) WideCharToMultiByte(CP_UTF8, 0, w, -1, &s[0], n, nullptr, nullptr);
    return s;
}

// ---------- ayarlar ----------
static std::atomic<int> g_monitor{0}, g_maxH{1440}, g_fps{60};
static std::atomic<uint32_t> g_bitrate{12000000}, g_onay{0}, g_pencere{4};
static std::atomic<bool> g_yenidenKur{false}, g_anahtarKare{false}, g_ayarGeldi{false};
static std::atomic<uint32_t> g_kareNo{0};
static std::mutex g_alanMutex;
static RECT g_alan{0, 0, 1, 1}; // seçili ekranın masaüstündeki yeri

// ---------- girdi ----------
static std::set<WORD> g_basiliTus;
static std::set<int> g_basiliDugme;
static double g_artX = 0, g_artY = 0;

static RECT alan() { std::lock_guard<std::mutex> k(g_alanMutex); return g_alan; }

static void imleciTasi(LONG x, LONG y) {
    LONG vx = GetSystemMetrics(SM_XVIRTUALSCREEN), vy = GetSystemMetrics(SM_YVIRTUALSCREEN);
    LONG vw = std::max(1, GetSystemMetrics(SM_CXVIRTUALSCREEN)), vh = std::max(1, GetSystemMetrics(SM_CYVIRTUALSCREEN));
    INPUT i{}; i.type = INPUT_MOUSE;
    i.mi.dx = (LONG)(((int64_t)(x - vx) * 65536 + 32768) / vw);
    i.mi.dy = (LONG)(((int64_t)(y - vy) * 65536 + 32768) / vh);
    i.mi.dwFlags = MOUSEEVENTF_MOVE | MOUSEEVENTF_ABSOLUTE | MOUSEEVENTF_VIRTUALDESK;
    SendInput(1, &i, sizeof i);
}
static void dugme(int d, bool bas) {
    static const DWORD f[3][2] = {{MOUSEEVENTF_LEFTUP, MOUSEEVENTF_LEFTDOWN}, {MOUSEEVENTF_RIGHTUP, MOUSEEVENTF_RIGHTDOWN}, {MOUSEEVENTF_MIDDLEUP, MOUSEEVENTF_MIDDLEDOWN}};
    if (d < 0 || d > 2) return;
    if (!bas && !g_basiliDugme.count(d)) return; // bizim basmadığımızı bırakma
    INPUT i{}; i.type = INPUT_MOUSE; i.mi.dwFlags = f[d][bas ? 1 : 0];
    bool oldu = SendInput(1, &i, sizeof i) == 1; // kilit ekranında başarısız olursa listede kalsın, sonra yeniden bırakılır
    if (bas) g_basiliDugme.insert(d); else if (oldu) g_basiliDugme.erase(d);
}
static bool uzatilmis(WORD vk) {
    switch (vk) {
    case VK_LEFT: case VK_RIGHT: case VK_UP: case VK_DOWN: case VK_HOME: case VK_END: case VK_PRIOR: case VK_NEXT:
    case VK_INSERT: case VK_DELETE: case VK_LWIN: case VK_RWIN: case VK_APPS: case VK_RCONTROL: case VK_RMENU:
    case VK_VOLUME_MUTE: case VK_VOLUME_DOWN: case VK_VOLUME_UP: case VK_MEDIA_PLAY_PAUSE: case VK_MEDIA_NEXT_TRACK: case VK_MEDIA_PREV_TRACK:
        return true;
    }
    return false;
}
static void tus(WORD vk, bool bas) {
    if (!vk || vk > 0xFE) return;
    if (!bas && !g_basiliTus.count(vk)) return;
    INPUT i{}; i.type = INPUT_KEYBOARD; i.ki.wVk = vk; i.ki.wScan = (WORD)MapVirtualKeyW(vk, MAPVK_VK_TO_VSC);
    i.ki.dwFlags = (bas ? 0 : KEYEVENTF_KEYUP) | (uzatilmis(vk) ? KEYEVENTF_EXTENDEDKEY : 0);
    bool oldu = SendInput(1, &i, sizeof i) == 1;
    if (bas) g_basiliTus.insert(vk); else if (oldu) g_basiliTus.erase(vk);
}
static void metin(const wchar_t* s, size_t n) {
    std::vector<INPUT> v;
    for (size_t k = 0; k < n; k++) {
        INPUT i{}; i.type = INPUT_KEYBOARD;
        if (s[k] == L'\r') continue;
        if (s[k] == L'\n' || s[k] == L'\t') i.ki.wVk = s[k] == L'\n' ? VK_RETURN : VK_TAB;
        else { i.ki.wScan = s[k]; i.ki.dwFlags = KEYEVENTF_UNICODE; }
        v.push_back(i); i.ki.dwFlags |= KEYEVENTF_KEYUP; v.push_back(i);
    }
    // Uzun yapıştırmada hedef uygulamanın kuyruğu taşmasın diye parça parça.
    for (size_t k = 0; k < v.size(); k += 64) {
        SendInput((UINT)std::min<size_t>(64, v.size() - k), &v[k], sizeof(INPUT));
        if (v.size() > 128) Sleep(4);
    }
}
static void hepsiniBirak() {
    for (WORD vk : std::set<WORD>(g_basiliTus)) tus(vk, false);
    for (int d : std::set<int>(g_basiliDugme)) dugme(d, false);
}

static bool okuTam(void* p, DWORD n) {
    uint8_t* b = (uint8_t*)p;
    while (n) { DWORD r = 0; if (!ReadFile(g_in, b, n, &r, nullptr) || !r) return false; b += r; n -= r; }
    return true;
}
template <class T> static T al(const std::vector<uint8_t>& v, size_t o) { T x; memcpy(&x, v.data() + o, sizeof(T)); return x; }

static void komutIsle(std::vector<uint8_t>& m) {
    uint8_t t = m[0]; size_t n = m.size() - 1;
    switch (t) {
    case 1: if (n == 8) {
        g_monitor = m[1]; g_maxH = std::clamp<int>(al<uint16_t>(m, 2), 240, 4320); g_fps = std::clamp<int>(m[4], 1, 120);
        g_bitrate = std::clamp<uint32_t>(al<uint32_t>(m, 5), 300000, 150000000); if (auto a = akisAl()) { a->tavan = g_bitrate.load(); if (!g_ayarGeldi) a->bitrate = std::min<uint32_t>(30000000, g_bitrate); } // akış ayardan önce açılır: başlangıç hızı ilk ayarla belli olur
        g_yenidenKur = true; g_ayarGeldi = true;
    } break;
    case 2: if (n == 4) { uint32_t id = al<uint32_t>(m, 1); if ((int32_t)(id - g_onay) > 0 && (int32_t)(g_kareNo - id) >= 0) g_onay = id; } break;
    case 3: if (n == 1) g_pencere = std::clamp<int>(m[1], 1, 60); break;
    case 4: g_anahtarKare = true; break;
    case 5: if (n == 4) g_bitrate = std::clamp<uint32_t>(al<uint32_t>(m, 1), 300000, 150000000); break;
    case 10: if (n == 4) {
        RECT r = alan(); LONG w = r.right - r.left, h = r.bottom - r.top;
        LONG x = std::min<LONG>(w - 1, (LONG)((int64_t)al<uint16_t>(m, 1) * w / 65536)), y = std::min<LONG>(h - 1, (LONG)((int64_t)al<uint16_t>(m, 3) * h / 65536));
        imleciTasi(r.left + x, r.top + y);
    } break;
    case 11: if (n == 8) {
        float dx = al<float>(m, 1), dy = al<float>(m, 5);
        if (!std::isfinite(dx) || !std::isfinite(dy)) break;
        g_artX += std::clamp(dx, -5000.f, 5000.f); g_artY += std::clamp(dy, -5000.f, 5000.f);
        LONG ix = (LONG)g_artX, iy = (LONG)g_artY; g_artX -= ix; g_artY -= iy;
        POINT p; if ((ix || iy) && GetCursorPos(&p)) {
            RECT r = alan();
            imleciTasi(std::clamp(p.x + ix, r.left, r.right - 1), std::clamp(p.y + iy, r.top, r.bottom - 1));
        }
    } break;
    case 12: if (n == 2) dugme(m[1], m[2] != 0); break;
    case 13: if (n == 4) {
        int16_t dy = al<int16_t>(m, 1), dx = al<int16_t>(m, 3);
        INPUT i{}; i.type = INPUT_MOUSE;
        if (dy) { i.mi.dwFlags = MOUSEEVENTF_WHEEL; i.mi.mouseData = (DWORD)(int)dy; SendInput(1, &i, sizeof i); }
        if (dx) { i.mi.dwFlags = MOUSEEVENTF_HWHEEL; i.mi.mouseData = (DWORD)(int)dx; SendInput(1, &i, sizeof i); }
    } break;
    case 14: if (n == 3) tus(al<uint16_t>(m, 1), m[3] != 0); break;
    case 15: if (n && n % 2 == 0) { std::vector<wchar_t> w(n / 2); memcpy(w.data(), &m[1], n); metin(w.data(), w.size()); } break;
    case 16: hepsiniBirak(); break;
    case 20: if (n == 32) { // [16 anahtar][u32 oturum][4 ip][u16 kapı][u8 kodek][u8 ses][4 telefon ip]
        auto a = std::make_shared<Akis>(); a->saat = simdiUs; a->anahtarKare = [] { g_anahtarKare = true; }; a->yazGunluk = [](const char* s) { gunluk("%s", s); };
        a->tavan = g_bitrate.load(); a->bitrate = std::min<uint32_t>(30000000, g_bitrate);
        if (!a->ac(&m[1], al<uint32_t>(m, 17), al<uint32_t>(m, 21), al<uint16_t>(m, 25), m[27], m[28] != 0, al<uint32_t>(m, 29))) { gunluk("udp acilamadi %d", WSAGetLastError()); break; }
        SecureZeroMemory((void*)&m[1], 16);
        { std::lock_guard<std::mutex> k(g_akisKilit); g_akis = a; } g_yenidenKur = true; gonderMetin(C_AKIS, "hazir");
    } break;
    }
}
static void okuyucu() {
    for (;;) {
        uint32_t len;
        if (!okuTam(&len, 4) || len < 1 || len > 65536) break;
        std::vector<uint8_t> m(len);
        if (!okuTam(m.data(), len)) break;
        if (g_baskaMasa && m[0] >= 10 && m[0] <= 15) continue;
        komutIsle(m);
    }
    hepsiniBirak();
    { std::shared_ptr<Akis> a; { std::lock_guard<std::mutex> k(g_akisKilit); a.swap(g_akis); } if (a) { a->dur = true; if (a->alici.joinable()) a->alici.join(); } } // kolları alıcı söker
    ExitProcess(0);
}

// Öndeki pencere bizden yüksek yetkideyse Windows girdimizi sessizce yutar; telefona söyleyebilmek için bakılır.
static bool ondekiYonetici() {
    HWND h = GetForegroundWindow(); DWORD pid = 0;
    if (!h) return false;
    GetWindowThreadProcessId(h, &pid);
    HANDLE p = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, pid);
    if (!p) return false;
    HANDLE t = nullptr; bool yuksek = false;
    if (OpenProcessToken(p, TOKEN_QUERY, &t)) {
        TOKEN_ELEVATION e{}; DWORD n = 0;
        if (GetTokenInformation(t, TokenElevation, &e, sizeof e, &n)) yuksek = e.TokenIsElevated != 0;
        CloseHandle(t);
    } else yuksek = GetLastError() == ERROR_ACCESS_DENIED;
    CloseHandle(p);
    return yuksek;
}

// ---------- kodlayıcı ----------
struct Kodlayici {
    ComPtr<IMFTransform> mft;
    ComPtr<IMFMediaEventGenerator> olay;
    ComPtr<ICodecAPI> api;
    ComPtr<IMFDXGIDeviceManager> yonetici;
    std::thread is;
    std::atomic<int> istek{0};
    std::atomic<bool> bozuk{false}, dur{false};
    std::vector<uint8_t> baslik;
    uint32_t kurulanBitrate = 0;
    UINT w = 0, h = 0;

    static void ayar(ICodecAPI* a, const GUID& g, uint32_t v, const char* ad) {
        VARIANT x{}; x.vt = VT_UI4; x.ulVal = v;
        HRESULT hr = a->SetValue(&g, &x);
        if (FAILED(hr)) gunluk("kodlayici ayari yok: %s 0x%08lX", ad, hr);
    }
    static void ayarB(ICodecAPI* a, const GUID& g, bool v, const char* ad) {
        VARIANT x{}; x.vt = VT_BOOL; x.boolVal = v ? VARIANT_TRUE : VARIANT_FALSE;
        HRESULT hr = a->SetValue(&g, &x);
        if (FAILED(hr)) gunluk("kodlayici ayari yok: %s 0x%08lX", ad, hr);
    }
    bool hevc = false;
    bool kur(ID3D11Device* dev, LUID luid, UINT gw, UINT gh, UINT fps, uint32_t bitrate, bool hevc_) {
        hevc = hevc_;
        w = gw; h = gh; kurulanBitrate = bitrate;
        MFT_REGISTER_TYPE_INFO gir{MFMediaType_Video, MFVideoFormat_NV12}, cik{MFMediaType_Video, hevc ? MFVideoFormat_HEVC : MFVideoFormat_H264};
        ComPtr<IMFAttributes> at; MFCreateAttributes(&at, 1);
        at->SetBlob(MFT_ENUM_ADAPTER_LUID, (const UINT8*)&luid, sizeof luid);
        IMFActivate** liste = nullptr; UINT32 adet = 0;
        HRESULT hr = MFTEnum2(MFT_CATEGORY_VIDEO_ENCODER, MFT_ENUM_FLAG_HARDWARE | MFT_ENUM_FLAG_SORTANDFILTER, &gir, &cik, at.Get(), &liste, &adet);
        if (FAILED(hr) || !adet) { gunluk("donanim kodlayici bulunamadi 0x%08lX", hr); return false; }
        for (UINT32 i = 0; i < adet; i++) {
            if (!mft && SUCCEEDED(liste[i]->ActivateObject(IID_PPV_ARGS(&mft)))) {
                WCHAR ad[128] = L""; UINT32 n = 0;
                liste[i]->GetString(MFT_FRIENDLY_NAME_Attribute, ad, 128, &n);
                gunluk("kodlayici: %s %ux%u %u fps %u kbps", dar(ad).c_str(), w, h, fps, bitrate / 1000);
            }
            liste[i]->Release();
        }
        CoTaskMemFree(liste);
        if (!mft) return false;
        ComPtr<IMFAttributes> ma;
        if (SUCCEEDED(mft->GetAttributes(&ma))) { ma->SetUINT32(MF_TRANSFORM_ASYNC_UNLOCK, TRUE); ma->SetUINT32(MF_LOW_LATENCY, TRUE); }
        UINT tok = 0;
        if (FAILED(MFCreateDXGIDeviceManager(&tok, &yonetici)) || FAILED(yonetici->ResetDevice(dev, tok))) return false;
        if (FAILED(hr = mft->ProcessMessage(MFT_MESSAGE_SET_D3D_MANAGER, (ULONG_PTR)yonetici.Get()))) { gunluk("d3d yoneticisi 0x%08lX", hr); return false; }
        if (SUCCEEDED(mft.As(&api))) {
            ayar(api.Get(), CODECAPI_AVEncCommonRateControlMode, eAVEncCommonRateControlMode_CBR, "cbr");
            ayar(api.Get(), CODECAPI_AVEncCommonMeanBitRate, bitrate, "bitrate");
            ayarB(api.Get(), CODECAPI_AVLowLatencyMode, true, "dusuk gecikme");
            ayar(api.Get(), CODECAPI_AVEncCommonQualityVsSpeed, 0, "hiz");
            ayar(api.Get(), CODECAPI_AVEncMPVGOPSize, 60000, "gop");
        }
        ComPtr<IMFMediaType> o, g;
        MFCreateMediaType(&o); MFCreateMediaType(&g);
        for (auto* t : {o.Get(), g.Get()}) {
            t->SetGUID(MF_MT_MAJOR_TYPE, MFMediaType_Video);
            MFSetAttributeSize(t, MF_MT_FRAME_SIZE, w, h);
            MFSetAttributeRatio(t, MF_MT_FRAME_RATE, fps, 1);
            MFSetAttributeRatio(t, MF_MT_PIXEL_ASPECT_RATIO, 1, 1);
            t->SetUINT32(MF_MT_INTERLACE_MODE, MFVideoInterlace_Progressive);
            t->SetUINT32(MF_MT_VIDEO_NOMINAL_RANGE, MFNominalRange_16_235);
            t->SetUINT32(MF_MT_YUV_MATRIX, MFVideoTransferMatrix_BT709);
            t->SetUINT32(MF_MT_VIDEO_PRIMARIES, MFVideoPrimaries_BT709);
            t->SetUINT32(MF_MT_TRANSFER_FUNCTION, MFVideoTransFunc_709);
        }
        o->SetGUID(MF_MT_SUBTYPE, hevc ? MFVideoFormat_HEVC : MFVideoFormat_H264);
        o->SetUINT32(MF_MT_AVG_BITRATE, bitrate);
        o->SetUINT32(MF_MT_MPEG2_PROFILE, hevc ? eAVEncH265VProfile_Main_420_8 : eAVEncH264VProfile_High);
        g->SetGUID(MF_MT_SUBTYPE, MFVideoFormat_NV12);
        if (FAILED(hr = mft->SetOutputType(0, o.Get(), 0))) { gunluk("cikis turu 0x%08lX", hr); return false; }
        if (FAILED(hr = mft->SetInputType(0, g.Get(), 0))) { gunluk("giris turu 0x%08lX", hr); return false; }
        if (FAILED(mft.As(&olay))) return false;
        mft->ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0);
        mft->ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0);
        is = std::thread([this] { olayDongusu(); });
        return true;
    }
    void basligiAl() {
        ComPtr<IMFMediaType> t; UINT32 n = 0;
        if (SUCCEEDED(mft->GetOutputCurrentType(0, &t)) && SUCCEEDED(t->GetBlobSize(MF_MT_MPEG_SEQUENCE_HEADER, &n)) && n) {
            baslik.resize(n); t->GetBlob(MF_MT_MPEG_SEQUENCE_HEADER, baslik.data(), n, &n);
        }
    }
    void olayDongusu() {
        CoInitializeEx(nullptr, COINIT_MULTITHREADED);
        SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_HIGHEST);
        while (!dur) {
            ComPtr<IMFMediaEvent> e;
            if (FAILED(olay->GetEvent(0, &e))) { if (!dur) bozuk = true; break; }
            MediaEventType t; e->GetType(&t);
            if (t == METransformNeedInput) istek++;
            else if (t == METransformHaveOutput) { if (!cikisAl() && !dur) { bozuk = true; break; } }
            else if (t == METransformDrainComplete) break;
            else if (t == MEError) { bozuk = true; break; }
        }
        CoUninitialize();
    }
    bool cikisAl() {
        MFT_OUTPUT_DATA_BUFFER b{}; DWORD st = 0;
        HRESULT hr = mft->ProcessOutput(0, 1, &b, &st);
        if (b.pEvents) b.pEvents->Release();
        if (hr == MF_E_TRANSFORM_STREAM_CHANGE) {
            ComPtr<IMFMediaType> t;
            if (SUCCEEDED(mft->GetOutputAvailableType(0, 0, &t))) mft->SetOutputType(0, t.Get(), 0);
            baslik.clear();
            return true;
        }
        if (FAILED(hr) || !b.pSample) { gunluk("cikis alinamadi 0x%08lX", hr); return false; }
        ComPtr<IMFSample> s; s.Attach(b.pSample);
        ComPtr<IMFMediaBuffer> mb; s->ConvertToContiguousBuffer(&mb);
        UINT32 temiz = 0; s->GetUINT32(MFSampleExtension_CleanPoint, &temiz);
        LONGLONG zaman = 0, sure = 0; s->GetSampleTime(&zaman); s->GetSampleDuration(&sure);
        BYTE* p = nullptr; DWORD n = 0;
        if (FAILED(mb->Lock(&p, nullptr, &n))) return false;
        bool spsVar = false;
        for (DWORD i = 0; i + 4 < n && i < 256; i++) if (!p[i] && !p[i + 1] && p[i + 2] == 1 && (hevc ? (p[i + 3] >> 1 & 63) == 33 : (p[i + 3] & 31) == 7)) { spsVar = true; break; }
        if (temiz && !spsVar && baslik.empty()) basligiAl();
        if (auto a = akisAl()) {
            int64_t an = yakalamaAni[(zaman / 10) % 256]; sureTopla += simdiUs() - an; sureAdet++;
            std::vector<uint8_t> t; if (temiz && !spsVar) t = baslik; t.insert(t.end(), p, p + n); mb->Unlock();
            a->video((uint32_t)(zaman / 10), temiz != 0, (uint16_t)w, (uint16_t)h, an, t.data(), t.size());
            return true;
        }
        std::vector<uint8_t> g; g.reserve(n + 64);
        ekle<uint8_t>(g, temiz ? 1 : 0);
        ekle<uint32_t>(g, (uint32_t)(zaman / 10)); // örnek zamanı = kare no (µs biriminde saklanır)
        ekle<uint16_t>(g, (uint16_t)w); ekle<uint16_t>(g, (uint16_t)h);
        ekle<int64_t>(g, yakalamaAni[(zaman / 10) % 256]);
        ekle<int64_t>(g, simdiUs());
        if (temiz && !spsVar) g.insert(g.end(), baslik.begin(), baslik.end());
        g.insert(g.end(), p, p + n);
        mb->Unlock();
        gonder(C_VIDEO, g);
        return true;
    }
    std::atomic<int64_t> yakalamaAni[256]{}, sureTopla{0}, sureAdet{0};
    void bitrateAyarla(uint32_t b) {
        if (!api || b == kurulanBitrate) return;
        kurulanBitrate = b; ayar(api.Get(), CODECAPI_AVEncCommonMeanBitRate, b, "bitrate");
    }
    bool ver(ID3D11Texture2D* tex, uint32_t no, UINT fps, bool anahtar, int64_t an) {
        if (anahtar && api) ayar(api.Get(), CODECAPI_AVEncVideoForceKeyFrame, 1, "anahtar kare");
        ComPtr<IMFMediaBuffer> mb; ComPtr<IMFSample> s;
        if (FAILED(MFCreateDXGISurfaceBuffer(__uuidof(ID3D11Texture2D), tex, 0, FALSE, &mb)) || FAILED(MFCreateSample(&s))) return false;
        ComPtr<IMF2DBuffer> b2; DWORD len = 0;
        if (SUCCEEDED(mb.As(&b2)) && SUCCEEDED(b2->GetContiguousLength(&len))) mb->SetCurrentLength(len);
        s->AddBuffer(mb.Get());
        yakalamaAni[no % 256] = an;
        s->SetSampleTime((LONGLONG)no * 10); s->SetSampleDuration(10000000 / fps);
        istek--;
        HRESULT hr = mft->ProcessInput(0, s.Get(), 0);
        if (FAILED(hr)) { gunluk("kare verilemedi 0x%08lX", hr); return false; }
        return true;
    }
    ~Kodlayici() {
        dur = true;
        if (mft) { mft->ProcessMessage(MFT_MESSAGE_COMMAND_FLUSH, 0); mft->ProcessMessage(MFT_MESSAGE_NOTIFY_END_STREAMING, 0); }
        ComPtr<IMFShutdown> k; if (mft && SUCCEEDED(mft.As(&k))) k->Shutdown();
        if (is.joinable()) is.join();
    }
};

// ---------- yakalama ----------
struct Ekran { ComPtr<IDXGIAdapter1> kart; ComPtr<IDXGIOutput1> cikis; DXGI_OUTPUT_DESC d; bool birincil; };

static std::vector<Ekran> ekranlar() {
    std::vector<Ekran> v; ComPtr<IDXGIFactory1> f;
    if (FAILED(CreateDXGIFactory1(IID_PPV_ARGS(&f)))) return v;
    ComPtr<IDXGIAdapter1> a;
    for (UINT i = 0; f->EnumAdapters1(i, a.ReleaseAndGetAddressOf()) != DXGI_ERROR_NOT_FOUND; i++) {
        ComPtr<IDXGIOutput> o;
        for (UINT j = 0; a->EnumOutputs(j, o.ReleaseAndGetAddressOf()) != DXGI_ERROR_NOT_FOUND; j++) {
            Ekran e; e.kart = a;
            if (FAILED(o.As(&e.cikis)) || FAILED(o->GetDesc(&e.d)) || !e.d.AttachedToDesktop) continue;
            e.birincil = e.d.DesktopCoordinates.left == 0 && e.d.DesktopCoordinates.top == 0;
            v.push_back(e);
        }
    }
    std::stable_sort(v.begin(), v.end(), [](const Ekran& x, const Ekran& y) {
        if (x.birincil != y.birincil) return x.birincil;
        return x.d.DesktopCoordinates.left < y.d.DesktopCoordinates.left; });
    return v;
}

struct Yakalayici {
    ComPtr<ID3D11Device> dev; ComPtr<ID3D11DeviceContext> ctx;
    ComPtr<ID3D11VideoDevice> vdev; ComPtr<ID3D11VideoContext> vctx;
    ComPtr<ID3D11VideoProcessorEnumerator> ven; ComPtr<ID3D11VideoProcessor> vp;
    ComPtr<ID3D11VideoProcessorInputView> giris;
    ComPtr<ID3D11Texture2D> son;
    std::vector<ComPtr<ID3D11Texture2D>> havuz; std::vector<ComPtr<ID3D11VideoProcessorOutputView>> gorunum;
    size_t sira = 0;
    ComPtr<IDXGIOutputDuplication> dup;
    std::unique_ptr<Kodlayici> kod;
    DXGI_OUTDUPL_DESC dd{};
    LUID luid{};
    UINT w = 0, h = 0; // kodlanan boyut
    int indeks = 0;
    std::string hata;

    /// Gizli test: masaüstü yerine hareketli desen (zemin + kayan 24 kutu + her karede değişen köşe).
    HRESULT desen(uint32_t n) {
        ComPtr<ID3D11DeviceContext1> c; ComPtr<ID3D11RenderTargetView> v; HRESULT r = ctx.As(&c); if (FAILED(r) || FAILED(r = dev->CreateRenderTargetView(son.Get(), nullptr, &v))) return r;
        D3D11_TEXTURE2D_DESC d; son->GetDesc(&d); float z[4] = {.10f, .14f, .20f, 1}; c->ClearRenderTargetView(v.Get(), z);
        for (uint32_t i = 0; i < 24; i++) { LONG x = (LONG)((i * 197 + n * (3 + i % 7)) % d.Width), y = (LONG)((i * 131) % (d.Height - 90)); D3D11_RECT k{x, y, std::min<LONG>(x + 160, d.Width), y + 90}; float b[4] = {(i * 37 % 100) / 100.f, (i * 61 % 100) / 100.f, (n + i) % 60 / 60.f, 1}; c->ClearView(v.Get(), b, &k, 1); }
        // Oyun görüntüsü gibi zor içerik: her karede yeri ve rengi değişen küçük kareler, kodlayıcıyı bit hızı sınırına dayar.
        static const bool kolay = GetEnvironmentVariableW(L"TEKTUS_DESEN", nullptr, 0) > 0; // hat.mjs kolay: az veri üreten görüntü
        for (uint32_t i = 0; i < (kolay ? 0u : 700u); i++) { uint32_t q = (i * 2654435761u) ^ (n / 2 * 40503u + i * i); LONG x = (LONG)(q % (d.Width - 40)), y = (LONG)((q >> 11) % (d.Height - 40)); D3D11_RECT k{x, y, x + 12 + (LONG)(q & 15), y + 12 + (LONG)(q >> 4 & 15)}; float b[4] = {(q >> 3 & 63) / 63.f, (q >> 9 & 63) / 63.f, (q >> 15 & 63) / 63.f, 1}; c->ClearView(v.Get(), b, &k, 1); }
        return S_OK;
    }
    bool ac() {
        auto l = ekranlar();
        if (l.empty()) { hata = "ekran_yok"; return false; }
        indeks = std::min<int>(g_monitor, (int)l.size() - 1);
        Ekran& e = l[indeks];
        DXGI_ADAPTER_DESC1 ad; e.kart->GetDesc1(&ad); luid = ad.AdapterLuid;
        D3D_FEATURE_LEVEL fl;
        HRESULT hr = D3D11CreateDevice(e.kart.Get(), D3D_DRIVER_TYPE_UNKNOWN, nullptr, D3D11_CREATE_DEVICE_BGRA_SUPPORT | D3D11_CREATE_DEVICE_VIDEO_SUPPORT,
            nullptr, 0, D3D11_SDK_VERSION, &dev, &fl, &ctx);
        if (FAILED(hr)) { hata = "d3d"; gunluk("d3d11 0x%08lX", hr); return false; }
        ComPtr<ID3D11Multithread> mt; if (SUCCEEDED(ctx.As(&mt))) mt->SetMultithreadProtected(TRUE);
        ComPtr<IDXGIDevice1> dx; if (SUCCEEDED(dev.As(&dx))) { dx->SetMaximumFrameLatency(1); dx->SetGPUThreadPriority(7); }
        hr = g_baskaMasa ? S_OK : e.cikis->DuplicateOutput(dev.Get(), &dup); // gizli testte masaüstü hiç yakalanmaz, desen üretilir
        if (FAILED(hr)) {
            hata = hr == E_ACCESSDENIED ? "kilitli" : hr == DXGI_ERROR_NOT_CURRENTLY_AVAILABLE ? "mesgul" : "yakalama";
            if (hr != E_ACCESSDENIED) gunluk("DuplicateOutput 0x%08lX", hr);
            return false;
        }
        if (dup) dup->GetDesc(&dd);
        { std::lock_guard<std::mutex> k(g_alanMutex); g_alan = e.d.DesktopCoordinates; }
        // Döndürülmüş ekranda dup dokusu ham yöndedir; masaüstü boyutu ayrı.
        UINT mw = e.d.DesktopCoordinates.right - e.d.DesktopCoordinates.left, mh = e.d.DesktopCoordinates.bottom - e.d.DesktopCoordinates.top;
        UINT hedefH = std::min<UINT>(mh, g_maxH);
        w = std::min<UINT>(4096, (UINT)((uint64_t)mw * hedefH / mh)) & ~1u; h = (UINT)((uint64_t)w * mh / mw) & ~1u;
        if (w < 160 || h < 128) { hata = "boyut"; return false; }

        bool don = dd.Rotation == DXGI_MODE_ROTATION_ROTATE90 || dd.Rotation == DXGI_MODE_ROTATION_ROTATE270;
        UINT tw = don ? mh : mw, th = don ? mw : mh;
        D3D11_TEXTURE2D_DESC td{}; td.Width = tw; td.Height = th; td.MipLevels = td.ArraySize = 1; td.Format = DXGI_FORMAT_B8G8R8A8_UNORM; // DuplicateOutput HDR ekranda da bunu verir
        td.SampleDesc.Count = 1; td.Usage = D3D11_USAGE_DEFAULT; td.BindFlags = D3D11_BIND_RENDER_TARGET | D3D11_BIND_SHADER_RESOURCE;
        if (FAILED(hr = dev->CreateTexture2D(&td, nullptr, &son))) { hata = "doku"; gunluk("doku 0x%08lX", hr); return false; }
        if (FAILED(dev.As(&vdev)) || FAILED(ctx.As(&vctx))) { hata = "video"; return false; }
        D3D11_VIDEO_PROCESSOR_CONTENT_DESC cd{}; cd.InputFrameFormat = D3D11_VIDEO_FRAME_FORMAT_PROGRESSIVE;
        cd.InputWidth = tw; cd.InputHeight = th; cd.OutputWidth = w; cd.OutputHeight = h;
        cd.InputFrameRate = cd.OutputFrameRate = {60, 1}; cd.Usage = D3D11_VIDEO_USAGE_OPTIMAL_QUALITY;
        if (FAILED(vdev->CreateVideoProcessorEnumerator(&cd, &ven)) || FAILED(vdev->CreateVideoProcessor(ven.Get(), 0, &vp))) { hata = "video"; return false; }
        D3D11_VIDEO_PROCESSOR_INPUT_VIEW_DESC iv{}; iv.ViewDimension = D3D11_VPIV_DIMENSION_TEXTURE2D;
        if (FAILED(hr = vdev->CreateVideoProcessorInputView(son.Get(), ven.Get(), &iv, &giris))) { hata = "video"; gunluk("giris gorunumu 0x%08lX", hr); return false; }
        td.Width = w; td.Height = h; td.Format = DXGI_FORMAT_NV12; td.BindFlags = D3D11_BIND_RENDER_TARGET;
        for (int i = 0; i < 8; i++) {
            ComPtr<ID3D11Texture2D> t; ComPtr<ID3D11VideoProcessorOutputView> ov;
            D3D11_VIDEO_PROCESSOR_OUTPUT_VIEW_DESC od{}; od.ViewDimension = D3D11_VPOV_DIMENSION_TEXTURE2D;
            if (FAILED(dev->CreateTexture2D(&td, nullptr, &t)) || FAILED(vdev->CreateVideoProcessorOutputView(t.Get(), ven.Get(), &od, &ov))) { hata = "video"; return false; }
            havuz.push_back(t); gorunum.push_back(ov);
        }
        D3D11_VIDEO_PROCESSOR_COLOR_SPACE cs{}; cs.RGB_Range = 0; cs.YCbCr_Matrix = 1;
        vctx->VideoProcessorSetStreamColorSpace(vp.Get(), 0, &cs);
        cs.Nominal_Range = D3D11_VIDEO_PROCESSOR_NOMINAL_RANGE_16_235;
        vctx->VideoProcessorSetOutputColorSpace(vp.Get(), &cs);
        vctx->VideoProcessorSetStreamAutoProcessingMode(vp.Get(), 0, FALSE);
        if (dd.Rotation > DXGI_MODE_ROTATION_IDENTITY)
            vctx->VideoProcessorSetStreamRotation(vp.Get(), 0, TRUE, (D3D11_VIDEO_PROCESSOR_ROTATION)(dd.Rotation - 1));

        auto akis = akisAl(); if (akis) { akis->tavan = std::min<uint32_t>(g_bitrate, h < 1080 ? 25000000 : h < 1440 ? 60000000 : 150000000); akis->bitrate = std::min<uint32_t>(akis->bitrate, akis->tavan); } // ekran istenenden küçükse tavan gerçek boyuta göre
        kod = std::make_unique<Kodlayici>();
        if (!kod->kur(dev.Get(), luid, w, h, g_fps, akis ? akis->bitrate.load() : g_bitrate.load(), akis && akis->kodek)) { hata = "kodlayici"; kod.reset(); return false; }

        std::string j = "{\"secili\":" + std::to_string(indeks) + ",\"w\":" + std::to_string(w) + ",\"h\":" + std::to_string(h) + ",\"ekranlar\":[";
        for (size_t i = 0; i < l.size(); i++) {
            const RECT& r = l[i].d.DesktopCoordinates;
            if (i) j += ",";
            j += "{\"w\":" + std::to_string(r.right - r.left) + ",\"h\":" + std::to_string(r.bottom - r.top) + ",\"birincil\":" + (l[i].birincil ? "true" : "false") + "}";
        }
        gonderMetin(C_BILGI, j + "]}");
        return true;
    }
    bool donustur(ID3D11Texture2D** cikan) {
        size_t i = sira++ % havuz.size();
        D3D11_VIDEO_PROCESSOR_STREAM s{}; s.Enable = TRUE; s.pInputSurface = giris.Get();
        if (FAILED(vctx->VideoProcessorBlt(vp.Get(), gorunum[i].Get(), 0, 1, &s))) return false;
        *cikan = havuz[i].Get(); return true;
    }
};

// İmleç şeklini RGBA'ya çevirir; "ekranı tersle" piksellerini siyah yapıp beyaz çerçeve ekler.
static void sekilGonder(const DXGI_OUTDUPL_POINTER_SHAPE_INFO& si, const std::vector<uint8_t>& b) {
    UINT w = si.Width, h = si.Type == DXGI_OUTDUPL_POINTER_SHAPE_TYPE_MONOCHROME ? si.Height / 2 : si.Height;
    if (!w || !h || w > 512 || h > 512) return;
    std::vector<uint8_t> px((size_t)w * h * 4, 0); std::vector<bool> ters((size_t)w * h, false); bool tersVar = false;
    for (UINT y = 0; y < h; y++) for (UINT x = 0; x < w; x++) {
        uint8_t* o = &px[(y * w + x) * 4]; bool t = false;
        if (si.Type == DXGI_OUTDUPL_POINTER_SHAPE_TYPE_MONOCHROME) {
            bool a = b[y * si.Pitch + x / 8] >> (7 - x % 8) & 1, c = b[(y + h) * si.Pitch + x / 8] >> (7 - x % 8) & 1;
            if (!a) { o[0] = o[1] = o[2] = c ? 255 : 0; o[3] = 255; } else t = c;
        } else {
            const uint8_t* s = &b[y * si.Pitch + x * 4];
            if (si.Type == DXGI_OUTDUPL_POINTER_SHAPE_TYPE_COLOR) { o[0] = s[2]; o[1] = s[1]; o[2] = s[0]; o[3] = s[3]; }
            else if (!s[3]) { o[0] = s[2]; o[1] = s[1]; o[2] = s[0]; o[3] = 255; }
            else t = s[0] | s[1] | s[2];
        }
        if (t) { ters[y * w + x] = true; tersVar = true; o[3] = 255; }
    }
    if (tersVar) for (int y = 0; y < (int)h; y++) for (int x = 0; x < (int)w; x++) {
        uint8_t* o = &px[(y * w + x) * 4]; if (o[3]) continue;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            int nx = x + dx, ny = y + dy;
            if (nx >= 0 && ny >= 0 && nx < (int)w && ny < (int)h && ters[ny * w + nx]) o[0] = o[1] = o[2] = o[3] = 255;
        }
    }
    std::vector<uint8_t> g; ekle<uint16_t>(g, (uint16_t)w); ekle<uint16_t>(g, (uint16_t)h);
    g.insert(g.end(), px.begin(), px.end());
    gonder(C_IMLEC_SEKLI, g);
}

int main() {
    SetProcessDpiAwarenessContext(DPI_AWARENESS_CONTEXT_PER_MONITOR_AWARE_V2);
    g_out = GetStdHandle(STD_OUTPUT_HANDLE); g_in = GetStdHandle(STD_INPUT_HANDLE);
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    if (FAILED(MFStartup(MF_VERSION))) return 2;
    { wchar_t ad[64] = L""; DWORD n = 0; g_baskaMasa = !GetUserObjectInformationW(GetThreadDesktop(GetCurrentThreadId()), UOI_NAME, ad, sizeof ad, &n) || _wcsicmp(ad, L"Default"); }
    timeBeginPeriod(1);
    SetPriorityClass(GetCurrentProcess(), HIGH_PRIORITY_CLASS);
    { // Oyun ekran kartını doldururken yakalama ve ölçekleme sırada beklemesin.
        typedef LONG(WINAPI* F)(HANDLE, int); if (auto f = (F)GetProcAddress(LoadLibraryW(L"gdi32.dll"), "D3DKMTSetProcessSchedulingPriorityClass")) f(GetCurrentProcess(), 4);
    }
    if (!g_baskaMasa) SetThreadExecutionState(ES_CONTINUOUS | ES_DISPLAY_REQUIRED | ES_SYSTEM_REQUIRED);
    if (!g_baskaMasa) { // Ekran uykudaysa uyandır: bir piksel git-gel.
        INPUT i[2]{}; i[0].type = i[1].type = INPUT_MOUSE; i[0].mi.dwFlags = i[1].mi.dwFlags = MOUSEEVENTF_MOVE; i[0].mi.dx = 1; i[1].mi.dx = -1;
        SendInput(2, i, sizeof(INPUT));
    }
    std::thread(okuyucu).detach();

    std::string sonDurum; auto durum = [&](const std::string& d) { if (d != sonDurum) { sonDurum = d; gonderMetin(C_DURUM, d); } };
    std::vector<uint8_t> sekil; DXGI_OUTDUPL_POINTER_SHAPE_INFO sekilBilgi{}; bool sekilVar = false;
    POINT imlec{-1, -1}; bool gorunur = false;

    while (!g_ayarGeldi) Sleep(5);
    for (;;) {
        g_yenidenKur = false;
        auto y = std::make_unique<Yakalayici>();
        if (!y->ac()) { durum(y->hata); y.reset(); Sleep(400); continue; }
        // İlk kare anahtar; onay sayacı eski kareleri beklemesin.
        g_onay = g_kareNo.load();
        bool kirli = false, ilk = true, dolu = false; int tazele = 0;
        int64_t vade = 0, sonOlcum = simdiUs(); uint64_t kareSay = 0, sunumSay = 0; int64_t sonKod = 0, yakalama = simdiUs(), sonBakis = 0; bool imlecIlk = true;

        while (!g_yenidenKur && !y->kod->bozuk) {
            int64_t t = simdiUs(), aralik = 1000000 / g_fps;
            if (t - sonBakis > 500000) { sonBakis = t; durum(ondekiYonetici() ? "yonetici" : "tamam"); }
            // Bir sonraki kare zamanı gelene dek yakalama yapma: birikenler tek karede gelir.
            if (t < vade - aralik / 4) { int64_t k = (vade - aralik / 4 - t) / 1000; if (k > 0) Sleep((DWORD)k); }

            DXGI_OUTDUPL_FRAME_INFO fi{}; ComPtr<IDXGIResource> r;
            HRESULT hr;
            if (g_baskaMasa) {
                static uint32_t desenNo = 0; if (!kirli) { hr = y->desen(++desenNo); if (FAILED(hr)) { gunluk("desen 0x%08lX", hr); break; } yakalama = simdiUs(); sunumSay++; kirli = dolu = true; }
            } else if (hr = y->dup->AcquireNextFrame(kirli ? 1 : tazele > 0 ? 25 : 50, &fi, &r); hr == S_OK) {
                if (fi.LastMouseUpdateTime.QuadPart) {
                    bool g = fi.PointerPosition.Visible != 0; POINT p = fi.PointerPosition.Position;
                    if (imlecIlk || g != gorunur || (g && (p.x != imlec.x || p.y != imlec.y))) {
                        imlecIlk = false; gorunur = g; if (g) imlec = p;
                        std::vector<uint8_t> v; ekle<uint8_t>(v, g); ekle<int16_t>(v, (int16_t)imlec.x); ekle<int16_t>(v, (int16_t)imlec.y);
                        gonder(C_IMLEC, v);
                    }
                }
                if (fi.PointerShapeBufferSize) {
                    sekil.resize(fi.PointerShapeBufferSize); UINT n = 0;
                    if (SUCCEEDED(y->dup->GetFramePointerShape((UINT)sekil.size(), sekil.data(), &n, &sekilBilgi))) { sekilVar = true; sekilGonder(sekilBilgi, sekil); }
                }
                if (fi.LastPresentTime.QuadPart || !dolu) {
                    ComPtr<ID3D11Texture2D> tex;
                    if (SUCCEEDED(r.As(&tex))) { y->ctx->CopyResource(y->son.Get(), tex.Get()); yakalama = simdiUs(); sunumSay += fi.AccumulatedFrames; kirli = dolu = true; tazele = 12; }
                }
                y->dup->ReleaseFrame();
            } else if (hr != DXGI_ERROR_WAIT_TIMEOUT) {
                if (hr != DXGI_ERROR_ACCESS_LOST) gunluk("AcquireNextFrame 0x%08lX", hr);
                break; // yeniden aç
            }

            auto akis = akisAl();
            y->kod->bitrateAyarla(akis ? akis->bitrate.load() : g_bitrate.load());
            t = simdiUs();
            bool anahtar = ilk || g_anahtarKare; // yalnız gerçekten kodlanınca tüketilir
            bool gerek = dolu && (kirli || anahtar || (tazele > 0 && t - sonKod > 60000)); // durağan görüntü birkaç karede netleşir
            bool yer = akis ? akis->canli() : (uint32_t)(g_kareNo - g_onay) < g_pencere;
            if (gerek && yer && y->kod->istek > 0 && t >= vade - aralik / 4) {
                ID3D11Texture2D* nv = nullptr;
                if (!y->donustur(&nv)) { gunluk("donusturme basarisiz"); break; }
                anahtar = g_anahtarKare.exchange(false) || ilk;
                if (!kirli) { yakalama = t; if (tazele > 0) tazele--; }
                uint32_t no = ++g_kareNo;
                if (!y->kod->ver(nv, no, g_fps, anahtar, yakalama)) break;
                y->ctx->Flush();
                ilk = kirli = false; sonKod = t; kareSay++;
                vade = std::max(vade + aralik, t); // ortalama hızı korur, oyunun kare ritmini kaydırmaz
            } else if (gerek && !kirli) Sleep(1);
            if (akis && t - sonOlcum > 5000000) { // teşhis: saniyede kare, yakalama→kodlanmış süre
                int64_t a = y->kod->sureAdet.exchange(0), u = y->kod->sureTopla.exchange(0); double sn = (t - sonOlcum) / 1e6;
                char b[160]; snprintf(b, sizeof b, "{\"oyunFps\":%.0f,\"fps\":%.1f,\"kodlamaMs\":%.1f,\"mbit\":%.1f,\"fec\":%d}", sunumSay / sn, kareSay / sn, a ? u / 1000. / a : 0, akis->bitrate / 1e6, akis->fecYuzde.load());
                gonderMetin(C_OLCUM, b); sunumSay = kareSay = 0; sonOlcum = t;
            }
        }
        if (y->kod && y->kod->bozuk) { gunluk("kodlayici durdu, yeniden kuruluyor"); Sleep(300); }
    }
}
