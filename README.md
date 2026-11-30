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
- **Set up the TV from a phone in a minute** (*Set up with phone*, behind the PIN; a TV with no videos
  opens on it). Two ways, both over the home Wi-Fi:
  - **Copy from the child's phone**: on the phone, *Parents › Settings › Copy library to the TV* finds the TV (NSD,
    or its address), asks for the TV's parents' PIN and copies the YouTube videos, channels in order and,
    optionally, likes and the parents' settings (same PIN, storage limit, mobile-data quality). Videos
    are matched by YouTube id and channels by name, so copying twice adds nothing twice, and nothing on
    the TV is deleted. Downloads are not copied: the TV streams the videos or, if asked, downloads its
    own copies. Videos stored only on the phone stay there.
  - **QR code for any phone**: scanning it opens a mobile page served by the TV (NanoHTTPD), behind the
    TV's PIN: search YouTube, paste several links at once, pick or create a channel, upload videos
    from the phone, manage channels and storage. On the child's Android phone the same page offers to
    open KidTube there and copy its library.
  The TV starts its local server when that screen opens and announces itself via NSD (`_kidstv._tcp`).
- Storage management for uploaded videos.

**Parents' area (always behind the PIN)**
- **Search YouTube** inside the app (no API key) on the phone, the TV and the web panel, with silent
  previews and a "Watch" page. Each result can be just **added** (streams) or **added and downloaded**
  (saved on the device up to 720p in the background, resumable; downloaded copies always play first).
- **What the child likes**: likes/dislikes, most watched, what they skip, time watched and interests.
- The parents' session expires after 10 minutes of inactivity or when the screen turns off. Five wrong
  PINs lock attempts for 30 seconds; the PIN is stored hashed with PBKDF2.

**Recommendations for the child**
- Home is sorted by an on-device algorithm (nothing leaves the device; parents may copy likes to their
  own TV) that combines likes/dislikes,
  videos finished, repeated or skipped, title/channel similarity, freshness and anti-repetition.
  Autoplay skips disliked videos.

**On the phone**
- Same catalog, channels and history, with a screen lock that only the PIN can undo.
- A YouTube Kids-style player: no seek bar, no YouTube controls, no ads in KidTube's own player; "Episode X of N".
- **Connect TV**: finds the TV on the network (or by address, e.g. `http://192.168.1.50:8787`) and sends
  videos to play there. **Copy library to the TV** sends the phone's catalog to a KidTube TV. **TV-only mode** via Miracast/Smart View turns the phone into a remote.

**No ads, almost any video.** KidTube extracts the video streams itself (NewPipeExtractor, falling back
to YouTube's iOS/Android app clients for videos NewPipe cannot play) and plays them with its own Media3
player, up to 1080p on Wi-Fi and 480p on mobile data. The same streams are used for downloads.

**"Made for kids" videos too (since 2.1).** YouTube serves these only to players that prove they
are genuine (a PO token from Google's BotGuard), and only over SABR, the streaming protocol of its web
player. Plain URLs stop after the first ~4 MB. For these videos KidTube briefly opens YouTube's own
mobile player in a hidden, muted WebView. It copies the streaming session that player starts: the
SABR URL, the PO token and the client info. Then it closes the page and streams the video with its
own SABR client into the same Media3 player, up to 1080p. Downloads work the same way. If YouTube's
player cannot start (for example, a WebView too old for document-start scripts), the video falls back
to YouTube's embedded player as in 2.0.

## Screenshots

Screenshots are coming soon.

## Tech

Kotlin 2.4, Jetpack Compose (Material 3), Hilt, Room, DataStore, WorkManager, Media3/ExoPlayer,
NewPipeExtractor, OkHttp, Coil 3, ZXing, NanoHTTPD. `minSdk 26`, `targetSdk 36`, `compileSdk 37`.
The UI is in Portuguese (pt-BR).

```
app/                 Application (Hilt, WorkManager), MainActivity: phone or TV shell, TV mirror
core/model           plain Kotlin models
core/common          dispatchers, app scope, formatters, YouTube id parsing
core/database        Room (schema 3, exported; migrations from 1), DAOs
core/datastore       parental settings and PIN (PBKDF2), migrated from v1 SharedPreferences
core/youtube         NewPipe + app-client fallback, stream selection, URL cache
core/data            repositories, recommender, parent session, child lock, storage
core/download        WorkManager downloads (resumable ranges, MP4 mux)
core/player          the app-wide ExoPlayer, playback/queue/channels, kid player UI, TV mirror
core/network         TV local server (Parents' panel), phone-to-TV client, NSD
core/designsystem    theme and logo        core/ui   shared components
feature/home         child's feed, channels, history     feature/parents   parents' area, YouTube search
feature/remote       TV mode, pairing, QR panel, library copy         feature/phone, feature/tv   the two shells
build-logic/         Gradle convention plugins
```

## Credits

[NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor) (GPL-3.0),
[AndroidX Media3](https://github.com/androidx/media), [NanoHTTPD](https://github.com/NanoHttpd/nanohttpd),
[ZXing](https://github.com/zxing/zxing), [Coil](https://github.com/coil-kt/coil) and the rest of the
libraries listed in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

## License

[GPL-3.0](LICENSE). The corresponding source for each released APK is the tagged commit.

Leia em português: [README.pt-BR.md](README.pt-BR.md).
