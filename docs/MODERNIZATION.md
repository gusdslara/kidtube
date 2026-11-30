# KidTube 2.0 — modernization plan (done)

Scope: Android only (phones/tablets + Android TV / Fire TV), package `com.kidstv.app`, Kotlin.
No iOS, desktop, web or watch versions.

## Goals

1. **Ad-free playback of any video.** Replace the YouTube IFrame/WebView player (shows ads, refuses
   videos with embedding disabled) with our own Media3/ExoPlayer player fed by our own extraction.
2. **Download any video**, including "made for kids" ones that NewPipe alone refuses today.
3. **Keep every kid-safety rule**: parents' PIN, numbered channels, the child only sees what parents
   added, no YouTube search/recommendations/comments for the child.
4. **Senior-grade codebase**: current toolchain, modules, DI, unidirectional data flow, tests, lint, CI.
5. **No data loss**: v1.3.1 (release-signed) updates in place; Room migrations keep channels, videos,
   history and downloads.

## Toolchain (latest stable, Nov 2026)

| | Today | Target |
|---|---|---|
| Gradle / AGP | 8.11.1 / 8.9.1 | 9.9.2 / 9.5.2 (built-in Kotlin) |
| Kotlin / KSP | 2.1.20 | 2.4.21 / KSP2 |
| Compose BOM | 2025.02.00 | 2026.11.01 |
| compile/target SDK | 36 / 35 | 37 / 36 (min stays 26) |
| Media3 | 1.5.1 | 1.11.1 (+ session, dash, hls) |
| Room | 2.7.1 | 2.8.5 (KSP, exported schemas, migration tests) |
| DI | manual singletons | Hilt 2.60.1 (+ hilt-work, hilt-navigation-compose) |
| Settings/PIN | SharedPreferences | DataStore 1.3.0 (PIN hash stays PBKDF2/salted) |
| Navigation | hand-rolled state | Navigation Compose 2.10 type-safe routes |
| Images | Coil 2.7 | Coil 3.6 |
| OkHttp | 4.12 | 5.5 |
| Downloads | custom thread manager | WorkManager 2.12 (foreground, resumable, constraints) |
| TV UI | phone Material on TV | `androidx.tv:tv-material` 1.1 for the TV shell |

Static analysis: Android Lint (warnings as errors on new code, baseline for the rest) + ktlint via
Spotless. Baseline Profile module for startup/scroll performance. R8 on for release.

## Module layout

```
build-logic/              convention plugins (android app/library, compose, hilt, room, test)
app/                      Application, MainActivity, nav graph, phone vs TV entry
core/model/               pure Kotlin models (Video, Channel, Download, Playback…)
core/common/              dispatchers, Result, time/format utils
core/database/            Room DB, DAOs, entities, migrations 1→N, schema JSON
core/datastore/           parental settings, PIN, preferences (DataStore)
core/youtube/             extraction: NewPipeExtractor + app-client fallback (ported from
                          Ultratube's android/media PlayerFallback/Catalog, typed models,
                          no JSONObject at the API surface), search, stream resolution
core/player/              Media3 ExoPlayer + MediaSessionService, merged DASH video+audio,
                          local files, kid controls, external display/Cast-free mirroring
core/download/            WorkManager downloader, mux (Media3 Transformer/MediaMuxer), storage quota
core/data/                repositories (single source of truth = Room), recommender
core/designsystem/        theme tokens, KidTube logo, shared components (phone + TV)
core/network/             local server (NanoHTTPD) + NSD for the Parents' panel and TV remote
feature/kid-home/         child's home, channels, guide
feature/watch/            player screen, mini-player, fullscreen, queue
feature/parents/          PIN gate, parent search, add/download, likes & insights, settings
feature/tv-remote/        connect to TV, TV-only mode, Parents' panel QR
baselineprofile/          macrobenchmark + baseline profile generator
```

Each feature: `Route` (stateful, ViewModel) + `Screen` (stateless, previewable) + `UiState`/`UiEvent`,
ViewModels expose `StateFlow`, repositories expose `Flow`. The current 1,018-line `KidsTvViewModel` and
2,346-line `MobileAppShell` are split along these lines.

## Playback and extraction

- `StreamResolver` tries NewPipe first; on "unavailable"/age/kids restrictions it asks the YouTube
  iOS/Android app clients (direct URLs) — same technique that works in Ultratube today.
- Player gets separate video + audio (DASH) merged in ExoPlayer, up to 1080p on Wi-Fi / 480p on
  mobile data (setting), HLS for live. Resolved URLs cached until they expire (~6 h).
- Downloaded file always wins over streaming. Failed resolution shows a friendly kid-safe error
  and skips to the next video after a few seconds (current behaviour on TV).
- Kid controls stay: no seeking, big pause, "Episode X of N", queue when paused, landscape fullscreen.

## Testing

- Unit: repositories, recommender, stream selection, URL parsing, PIN, ViewModels (Turbine, coroutines-test).
- Room migration tests from the real v1.3.1 schema.
- Robolectric for DataStore/WorkManager; extractor live tests behind `KIDTUBE_LIVE_TESTS=true`.
- Compose UI tests for the PIN gate and kid player controls.
- CI: lint + ktlint + unit tests + assembleRelease on every PR; release on tags.

## Delivery

Branch `modernize/v2`, small commits per step (toolchain → modules/DI → data → extraction/player →
downloads → features → TV → tests/CI), PR into `main`, release **v2.0.0** signed with the existing
release key (updates v1.3.1 in place).

Risk: YouTube changes break extraction from time to time; the client list in `core/youtube` is the one
place to update (same as Ultratube).

## Status (2.0.0)

Done: toolchain, modules, Hilt, DataStore (with v1 migration and PBKDF2 PIN), Room schema export and
migration tests, app-client fallback, the Media3 player for all playback, WorkManager downloads,
focused ViewModels, R8, Lint + ktlint in CI.

**Not done: ad-free "made for kids" videos (goal 2 and part of goal 1).** The iOS client resolves
these videos when NewPipe refuses them, at 1080p for playback and 720p for download. But googlevideo
serves only the first ~4 MB of these URLs without a PO token: ranges after that answer 403. Normal
videos serve fully. Measured in Nov 2026 with the IOS and ANDROID clients. ANDROID_VR, TVHTML5 and the
embedded clients refuse the video outright. So `FullAccessProbe` asks for the tail of each track before
playing. When the tail is refused, the resolver throws `StreamsRestrictedException`. The kid player
then plays the video in YouTube's IFrame embed (`EmbedPlayer`, one WebView, no touches, YouTube's
controls hidden, driven by KidTube's overlay). Downloads say the video cannot be downloaded yet.

**Done in 2.1: "made for kids" videos over SABR.** What the plan above expected did not work:
- NewPipeExtractor v0.27.1 ignores `PoTokenProvider`: `setPoTokenProvider` is a no-op until it supports
  SABR. Its only client, VISIONOS, refuses these videos.
- The WEB clients only stream over SABR now. They have no plain URLs and no HLS.
- PO tokens minted the NewPipe/bgutils way (BotGuard in an offline WebView, or in headless Chromium)
  are not accepted by SABR's attestation. googlevideo answers stream protection status 2, then 3, and
  stops after about 60 s. That is exactly what happens with no token at all, whatever the content
  binding: video id or visitor data, encoded or not.
- NewPipeExtractor's `n` deobfuscation fails on the current player.

YouTube's own mobile player, running in an Android WebView, gets status 1 (OK). So 2.1 borrows its
session:
- `PlayerHarvester` loads `m.youtube.com/watch?v=…` in a hidden, muted WebView. A document-start
  script (`assets/kidtube/harvest.js`) copies the player's first SABR request that carries a full PO
  token (≥ 32 bytes; the very first request carries a 10-byte cold-start one). It takes the URL with
  `n` already solved, the ustreamer config, the raw StreamerContext.ClientInfo and the token, plus the
  player response. Then it destroys the page, about 3 s after loading it.
- `SabrMedia` (`core/youtube/internal/sabr`) is KidTube's SABR client, a port of the request loop of
  LuanRT's googlevideo (MIT). It has a hand-written protobuf codec and a UMP reader. It writes each
  segment at its byte offset in the original file (found from the MP4 `sidx`), so the result is the
  regular googlevideo MP4. Readers block until their bytes arrive, and a read far ahead seeks the
  stream. Status 2/3 re-harvests at most every 30 s.
- `SabrStreams` addresses these files as `sabr://<key>/video|audio` inside an ordinary
  `ResolvedStreams.Split`. The player reads them through `SabrDataSource`; the downloader copies them
  once complete and muxes them as before.
- `FullAccessProbe` still decides when SABR is needed. The embed stays as the last resort: it is used
  when the harvest fails, or when a SABR stream breaks twice during playback.

Measured on a Galaxy A23 (Android 14, Nov 30 2026): a 29:36 "made for kids" album downloads fully at
360p, 48.9 MB + 28.7 MB in 6.5 s, and plays at 1080p past the old 60 s / 4 MB limits. A 1:08 clip
downloads at 720p (7.6 MB). On an Android TV 11 emulator (WebView 90, the oldest engine tested), the
same album plays at 1080p in the TV player and downloads at 720p through the TV UI. TVs and tablets
get a phone User-Agent for the harvest, so m.youtube.com serves its mobile player. WebViews without
document-start scripts get `harvest.js` injected when the page starts instead.

Where the build differs from the plan above, on purpose:

- **One player, no MediaSessionService.** A singleton ExoPlayer with a MediaSession (remote/headset
  keys) is shared by every screen and the TV mirror. Background playback with the screen off is not a
  goal for a kids' app, so no foreground playback service.
- **Feature modules follow the existing screens**: `feature:home`, `feature:parents`,
  `feature:remote`, `feature:phone`, `feature:tv` (instead of kid-home/watch/parents/tv-remote).
  The phone and TV shells are still large composables; they now take focused ViewModels instead of
  the old 1,018-line one. Splitting the shells into smaller files is follow-up work.
- **No Navigation Compose / tv-material yet.** The tab and section state is a small enum per shell;
  moving to type-safe routes and `androidx.tv:tv-material` would change the TV look and focus
  behaviour and needs testing on a TV first.
- **No baseline-profile module yet**: generating a profile needs a device run; `profileinstaller` is in.
- Gradle runs on JDK 21+ (Robolectric needs it for SDK 36+); the app bytecode stays Java 17.

