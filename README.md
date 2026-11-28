# KidTube

**A kid-safe video feed for Android TV / Fire TV and Android phones.** Parents choose exactly what goes
in — YouTube links or videos saved on the device — and organise it into **numbered channels**, like cable
TV. The child never sees YouTube search, recommendations or comments: only what a parent added.

<p>
  <a href="https://github.com/gusdslara/kidtube/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/gusdslara/kidtube?sort=semver&label=release"></a>
  <a href="https://github.com/gusdslara/kidtube/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/gusdslara/kidtube/actions/workflows/ci.yml/badge.svg"></a>
  <a href="LICENSE"><img alt="License: GPL-3.0" src="https://img.shields.io/badge/license-GPL--3.0-blue"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B%20%7C%20TV%20%7C%20Fire%20TV-3DDC84">
</p>

> **Disclaimer.** KidTube is an independent, non-commercial project. It is **not affiliated with, endorsed
> or sponsored by YouTube, YouTube Kids or Google LLC**. All trademarks belong to their respective owners.
> KidTube does not host any content. Parents remain responsible for what they add.

## Download

Get `KidTube-<version>.apk` from the [latest release](https://github.com/gusdslara/kidtube/releases/latest)
and check it against `SHA256SUMS.txt`. One universal APK (arm64-v8a, armeabi-v7a, x86, x86_64) covers
phones, tablets and TVs: on Android TV / Fire TV it opens the TV interface (and shows up in the
Leanback launcher / *Your apps*), on phones and tablets the touch interface. Android 8.0+.

- **Phone/tablet**: open the APK on the device (allow "install unknown apps"), or `adb install KidTube-<version>.apk`.
- **Android TV / Fire TV**: enable *Developer options › ADB debugging* (or *Apps from unknown sources*), then
  `adb connect <tv-ip>` and `adb install KidTube-<version>.apk`, or use the *Downloader* app.

> **Upgrading from builds before v1.3.1:** releases are now signed with a release key. Older builds
> (signed with a debug key) cannot be updated in place — uninstall the old app once, then install the
> new APK. Channels and videos stored by the old build are removed with it.

There is no iOS version: KidTube is a native Kotlin/Jetpack Compose Android app.

## Features

**On the TV (Android TV / Fire TV, remote control)**
- Video feed, local search and watch history.
- Numbered channels/playlists: `Channel +` / `Channel -`, type a channel number, and a **Guide**.
- Parental lock with a PIN to leave kid mode or change settings.
- **Parents' panel from the phone**: the TV shows a QR code; in the phone's browser parents can paste
  YouTube URLs, upload videos from the phone and manage channels. The TV runs a local server (NanoHTTPD)
  and announces itself on the network via NSD (`_kidstv._tcp`).
- Storage management for uploaded videos.

**Parents' area (always behind the PIN)**
- **Search YouTube** inside the app (no API key) on the phone, the TV and the web panel. Each result can be
  just **added** (streams) or **added and downloaded** (saved on the device up to 720p; downloaded copies
  always play first).
- **What the child likes**: likes/dislikes, most watched, what they skip, time watched and interests.
- The parents' session expires after 10 minutes of inactivity or when the screen locks.

**Recommendations for the child**
- Home is sorted by an on-device algorithm (nothing leaves the device) that combines likes/dislikes,
  videos finished, repeated or skipped, title/channel similarity, freshness and anti-repetition.
  Autoplay skips disliked videos.

**On the phone**
- Same catalog, channels and history, with a screen lock that only the PIN can undo.
- A YouTube Kids-style player: no seek bar, no YouTube controls; "Episode X of N".
- **Connect TV**: finds the TV on the network (or by address, e.g. `http://192.168.1.50:8787`) and sends
  videos to play there. **TV-only mode** via Miracast/Smart View turns the phone into a remote.

> Limitation: YouTube does not allow downloading videos marked "made for kids" (many cartoons and kids'
> songs). Those still stream, and the app says so.

## Screenshots

Screenshots are coming soon.

## Tech

Kotlin + Jetpack Compose (Material 3), Room, Media3/ExoPlayer for local and downloaded videos, the
official YouTube embedded player for streaming, NewPipeExtractor (search and downloads), OkHttp, Coil,
ZXing (QR codes), NanoHTTPD (web panel). `minSdk 26`, `targetSdk 35`. The UI is in Portuguese (pt-BR).

```
app/src/main/java/com/kidstv/app/
├── data/        Room (videos, playlists, history), repository, parents' PIN, storage,
│                YouTube search/download, recommendations
├── player/      YouTube player, local player, kid overlay, external display (mirroring)
├── server/      TV local server, phone client, Parents' panel HTML
├── ui/tv/       TV interface (D-pad)
├── ui/mobile/   phone interface
└── ui/components, ui/theme, util/
```

> Formerly **MeuTube** / KidsTV. The visible name is now **KidTube**; the package id stays
> `com.kidstv.app`.

## Building

Requires JDK 17 and the Android SDK (path in `local.properties`, not committed).

```sh
./gradlew assembleDebug              # APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest          # unit tests
KIDTUBE_LIVE_TESTS=true ./gradlew testDebugUnitTest --tests '*YouTubeServiceLiveTest*'  # real search/download
./gradlew assembleRelease            # signed with keystore.properties if present, else the debug key
```

For a release-signed build, create `keystore.properties` in the project root with `storeFile`,
`storePassword`, `keyAlias` and `keyPassword` (ignored by git). Pushing a `v*` tag runs the *Release*
workflow, which builds the APK and publishes it with `SHA256SUMS.txt`.

## Credits

[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0),
[AndroidX Media3](https://github.com/androidx/media), [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd),
[ZXing](https://github.com/zxing/zxing), [Coil](https://github.com/coil-kt/coil) and the rest of the
libraries listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

## License

[GPL-3.0](LICENSE). The corresponding source for each released APK is the tagged commit.

Leia em português: [README.pt-BR.md](README.pt-BR.md).
