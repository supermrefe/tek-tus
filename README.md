# Tek Tuş

Play your PC games on your Android phone, with a game controller. Scan one QR code with the phone camera; it installs the app if needed and connects.

*Tek tuş* is Turkish for "one button". The app interface and the code comments are in Turkish.

![In-game menu over the built-in test pattern](docs/menu.png)

## What it does

- Streams the Windows desktop or a game to the phone: Desktop Duplication → GPU scaling → NVENC HEVC (H.264 if the phone needs it), up to 1440p and 120 fps
- Turns the controller connected to the phone into a virtual Xbox 360 pad on the PC, with rumble coming back
- Sends PC audio, uncompressed, to avoid codec delay
- Touch can act as a mouse, and the phone keyboard types on the PC
- Pairs with a QR code shown on the PC screen. The code opens a page served by the PC itself: it starts the app, or offers the APK if the app is missing
- Finds the PC again on the same Wi-Fi when the router gives it a new address
- Updates itself: the phone gets a newer APK from its paired PC and installs it after you leave the game (Android asks once)
- No account, no server in the middle, no port forwarding
- Away from home it is designed to use [Tailscale](https://tailscale.com) (not tested yet)

The Android app is about 85 KB and uses no third-party libraries. The PC side uses only what ships with Windows, plus the ViGEmBus driver for the virtual pad.

## Measured

One real session over home Wi-Fi with version 1.0: about 7.5 minutes, 1080p60, Pixel 11 Pro XL, RTX 5080, GameSir G8.

| Capture to screen | Median | 95th percentile |
|---|---|---|
| Total | 20.4 ms | 36.6 ms |
| of which network | 8.5 ms | 15.3 ms |
| of which phone decoder | 8.8 ms | 9.8 ms |

Each sample is a one-second average logged every 5 seconds (88 samples), so single-frame spikes are not visible. The time from pressing a button to the game reacting is not included.

In that session a bug counted late Wi-Fi packets as lost and held the target bitrate at a median of 5.6 Mbit/s, which hurt picture quality. Since 1.2 that is fixed and the default is 1440p where the phone supports it.

Version 1.4 on the same phone and PC, 1440p60, under 3 minutes of desktop use (33 samples): total median 34.6 ms, 95th percentile 84.3 ms; network 8.7 ms, phone decoder 10.3 ms. The PC produced fewer than 60 frames per second for much of that session, for a reason not yet known. The first picture arrived 1.0 s after opening the app.

There is no side-by-side comparison with [Sunshine](https://github.com/LizardByte/Sunshine) and [Moonlight](https://github.com/moonlight-stream). They are mature, support far more hardware, and are the safer choice for most people.

## Limits

- Tested with one PC, one phone and one controller. An NVIDIA card is the only encoder tried
- Windows 11 and Android 11 or newer
- The lock screen and UAC prompts cannot be seen or controlled. That is deliberate: it would need a SYSTEM service listening on the network
- No HDR, no surround sound, one phone at a time
- Android only. An iPhone opens the page but cannot install the app
- Not yet tried end to end on a real phone: 120 fps, rumble, touch mouse, phone keyboard, several monitors
- Touch and keyboard input do not reach windows that run as administrator; the phone shows a notice
- Anti-cheat systems may reject a virtual pad or streaming; not tested

## Security

- All traffic is encrypted: TLS for control, AES-128-GCM over UDP for video, audio and the pad, with a new random key per connection
- The download page is the one exception: plain HTTP, only while the QR code is on screen, only the page and the APK. The pairing data sits after the `#` in the address, which browsers never send. Someone already inside your network could still swap that first APK; later updates come over the encrypted channel and must carry the same signature
- The phone looks for a moved PC by trying one port on its own /24 network, and accepts only the PC with the paired certificate
- The QR code carries the PC certificate's fingerprint and a single-use token, so a machine in the middle is refused
- The phone's private key stays in Android Keystore
- The PC listens only on the home network you approved and, if Tailscale is running, on its Tailscale address (without asking)
- A green bar is shown on the PC while a phone is connected; every connection is logged; one button forgets all phones

It has been reviewed and tested by its author only, with no independent audit. See [SECURITY.md](SECURITY.md).

## Build

You need Visual Studio **Build Tools** 2022 in its default folder (C++ and .NET Framework 4.8; Community and Professional are not detected), a Windows 11 SDK, JDK 17 or newer, the Android SDK (platform 36, build-tools 36.1.0) and Git Bash. Virtual pads need [ViGEmBus](https://github.com/nefarius/ViGEmBus), which is no longer maintained.

PC side, in Command Prompt (builds into `bin\`, then starts):

```bat
derle.cmd
BASLAT.bat
```

Android app, in Git Bash (writes `dagitim/Bilgisayarim-1.4.apk`, signed with a key it creates in `veri/`, then puts it where the PC offers it to phones):

```bash
bash telefon/derle.sh 1.4 5
cp dagitim/Bilgisayarim-1.4.apk bin/Bilgisayarim.apk && printf '5 1.4' > bin/apk.txt
```

The two numbers are the version name and the version code. Raise the code for every release, and keep `veri/apk-imza.*`: Android refuses an update signed with another key. The app is called **Bilgisayarım** ("My PC").

On first start press **İzin ver** (Allow). Windows asks once for permission to add two firewall rules limited to these two programs, your local subnet and Tailscale addresses. If Tailscale is already connected, the button reads **Ev ağına da izin ver**. Then point the phone's camera at the code and open the link. The first download is plain HTTP on your own network, so Chrome asks you to confirm it.

`KALDIR.bat` removes autostart, the firewall rules, paired phones, the certificate and the logs. It keeps the APK signing key and this folder. Uninstall the phone app yourself.

## Test

Build a test copy first, in Command Prompt:

```bat
set "TT_BIN=bin-yeni" && derle.cmd
```

Put `Bilgisayarim.apk` and `apk.txt` in `bin-yeni/` as well, as above.

Then, in Git Bash:

```bash
bash testler/gizli.sh guvenlik.mjs            # 55 checks: pairing, login, network surface
bash testler/gizli.sh akis.mjs hevc 1080 60   # latency, packet loss, Wi-Fi stalls
bash testler/gizli.sh hat.mjs dar 40          # rate control on a 40 Mbit/s link (also: kopma, kolay)
bash testler/gizli.sh telefon.mjs             # the real app in an emulator, with a fake controller
bash testler/gizli.sh baglan.mjs              # the PC has a new address: is it found again?
```

They need Node.js (tested with 26), `java` and `javac` on PATH, and an NVIDIA GPU. `telefon.mjs` and `baglan.mjs` also need a running 3120×1440 emulator with the APK installed; they never touch a real phone. They run on a separate, invisible Windows desktop and stream a generated pattern, so nothing on your screen is captured.

## Layout

| Folder | |
|---|---|
| `motor/` | C++: capture, encode, audio, UDP transport, input, virtual pad |
| `sunucu/` | C#: tray app, QR, pairing, TLS control channel |
| `telefon/` | Java: the Android app |
| `testler/` | Tests |

## License

MIT. ViGEmBus is a separate project under its own BSD-3-Clause license and is not included here.
