# Tek Tuş

Play your PC games on your Android phone, with a game controller. Scan one QR code once, then tap one icon.

*Tek tuş* is Turkish for "one button". The app interface and the code comments are in Turkish.

![In-game menu over the built-in test pattern](docs/menu.png)

## What it does

- Streams the Windows desktop or a game to the phone: Desktop Duplication → GPU scaling → NVENC HEVC (H.264 if the phone needs it), up to 1440p and 120 fps
- Turns the controller connected to the phone into a virtual Xbox 360 pad on the PC, with rumble coming back
- Sends PC audio, uncompressed, to avoid codec delay
- Touch can act as a mouse, and the phone keyboard types on the PC
- Pairs with a QR code shown on the PC screen. No account, no server in the middle, no port forwarding
- Away from home it is designed to use [Tailscale](https://tailscale.com) (not tested yet)

The Android app is about 70 KB and uses no third-party libraries. The PC side uses only what ships with Windows, plus the ViGEmBus driver for the virtual pad.

## Measured

One real session over home Wi-Fi with version 1.0: about 7.5 minutes, 1080p60, Pixel 11 Pro XL, RTX 5080, GameSir G8.

| Capture to screen | Median | 95th percentile |
|---|---|---|
| Total | 20.4 ms | 36.6 ms |
| of which network | 8.5 ms | 15.3 ms |
| of which phone decoder | 8.8 ms | 10.1 ms |

This does not include the time from pressing a button to the game reacting. Version 1.1 raises the default to 1440p and the bitrate ceiling to 100 Mbit/s; it has not been measured on a phone yet.

There is no side-by-side comparison with [Sunshine](https://github.com/LizardByte/Sunshine) and [Moonlight](https://github.com/moonlight-stream). They are mature, support far more hardware, and are the safer choice for most people.

## Limits

- Tested with one PC, one phone and one controller. An NVIDIA card is the only encoder tried
- Windows 11 and Android 11 or newer
- The lock screen and UAC prompts cannot be seen or controlled. That is deliberate: it would need a SYSTEM service listening on the network
- No HDR, no surround sound, one phone at a time
- Anti-cheat systems may reject a virtual pad or streaming; not tested

## Security

- All traffic is encrypted: TLS for control, AES-128-GCM over UDP for video, audio and the pad, with a new random key per connection
- The QR code carries the PC certificate's fingerprint and a single-use token, so a machine in the middle is refused
- The phone's private key stays in Android Keystore
- The PC listens only on the home network you approved and on Tailscale
- A green bar is shown on the PC while a phone is connected; every connection is logged; one button forgets all phones

It has been reviewed and tested by its author only, with no independent audit. See [SECURITY.md](SECURITY.md).

## Build

You need Visual Studio Build Tools 2022 (C++ and .NET Framework 4.8), a Windows 11 SDK, JDK 17 or newer, the Android SDK (platform 36, build-tools 36.1.0) and Git Bash. Virtual pads need [ViGEmBus](https://github.com/nefarius/ViGEmBus), which is no longer maintained.

```
derle.cmd                       PC side, into bin\
bash telefon/derle.sh 1.1 2     Android app, into dagitim\
BASLAT.bat                      start
```

On first start press **İzin ver** (Allow). Windows asks once for permission to add two firewall rules limited to these two programs, your local subnet and Tailscale addresses. Then open the app on the phone and scan the code. `KALDIR.bat` removes everything.

## Test

```
bash testler/gizli.sh guvenlik.mjs               44 checks on pairing, login and the network surface
bash testler/gizli.sh akis.mjs hevc 1080 60      latency, packet loss and Wi-Fi stalls
bash testler/gizli.sh telefon.mjs                the real app in an emulator, with a fake controller
```

Tests expect a build in `bin-yeni\` (`set TT_BIN=bin-yeni` before `derle.cmd`). They run on a separate, invisible Windows desktop and stream a generated pattern, so nothing on your screen is captured.

## Layout

| Folder | |
|---|---|
| `motor/` | C++: capture, encode, audio, UDP transport, input, virtual pad |
| `sunucu/` | C#: tray app, QR, pairing, TLS control channel |
| `telefon/` | Java: the Android app |
| `testler/` | Tests |

## License

MIT. ViGEmBus is a separate project under its own BSD-3-Clause license and is not included here.
