# OpenStream

Native Android app for discovering and streaming movies, series and anime. Metadata comes from TMDB;
streams come from source extensions listed in a JSON catalog. Anime gets dedicated rows and handling
(original vs. dub audio), but the app is not anime-only. Code names like `AnimeDto`,
`AnimeRepository` and `animeId` predate that and are fine to keep.

When a doc and the code disagree, trust the code, then fix the doc.

## Build and run

```sh
./gradlew :app:compileDebugKotlin     # fastest compile check
./gradlew installDebug                # build + install (applicationId com.ivor.openstream.debug)
./gradlew :app:testDebugUnitTest      # JVM unit tests
```

`local.properties` holds `TMDB_API_KEY` (falls back to `DEMO_KEY`) and optionally
`VIDKING_API_BASE_URL`. `assembleRelease` signs when `OPENSTREAM_KEYSTORE_PATH`,
`OPENSTREAM_KEYSTORE_PASSWORD`, `OPENSTREAM_KEY_ALIAS` and `OPENSTREAM_KEY_PASSWORD` are set in the
environment.
`.github/workflows/build.yml` builds debug and release APKs as artifacts on pushes to (and pull
requests into) `main` and `beta`, behind an `authorize` job so fork PRs from outsiders build
nothing. A pull request builds its APKs as artifacts and posts nothing; the push that lands it on
`beta` posts the signed APK and its changelog to Telegram. There are no other CI checks.
`codeql.yml` scans `main` and `beta`; `telegram-notify.yml` announces stars and published
releases. Detail: `docs/CI.md`.

## Toolchain

Versions live only in `gradle/libs.versions.toml`; never hard-code them in Gradle files.

- Gradle 9.8, AGP 9.4 with **built-in Kotlin**: the app module does not apply
  `org.jetbrains.kotlin.android` and has no `kotlinOptions`. The root build declares the Kotlin plugin
  only to pin its version (2.3.21).
- compileSdk 37, targetSdk 36, minSdk 26.
- Compose BOM 2026.09.00 with **Material 3 `1.5.0-alpha29`** (Expressive). KSP, Hilt, Room 2.8,
  kotlinx-serialization, Retrofit/OkHttp, Coil 3, Media3 1.3.
- Alpha APIs change between releases. Before using a Material 3 API, confirm it exists in alpha29
  (for example, `javap` on the cached AAR under `~/.gradle/caches/modules-2`). Known change: `Slider`
  with custom `thumb`/`track` is now state-based (`rememberSliderState`).

## Architecture

Single activity (`MainActivity`), Navigation Compose, Hilt everywhere.

```
data/remote        TMDB (TmdbApi), GitHub releases, DTOs
data/local         Room: profiles, watch later, custom lists, downloads, watch progress, id mappings
data/repository    Repository implementations (anime, downloads, progress, lists, OpenSubtitles)
data/cast          Cast options, media item converter, LAN proxy the receiver streams through
data/streaming     Source resolution, extension -> provider registry, id mapping
data/extensions    Extension catalog: repos, cache, parser, ranking, bundled copy
data/service       Media3 download service
data/cache         HTTP cache rules for TMDB, cache budget, AppCaches (size/clear)
data/images        ArtworkPrefetcher
domain             Models and repository interfaces
presentation       Screens + ViewModels; player/session holds the app-wide player
ui/theme           Colors, type, ExpressiveShapes
```

Rules:
- Composables render state and forward intent. ViewModels own screen state as `StateFlow`.
  Networking and persistence stay in `data/`.
- Routes and arguments live in `presentation/navigation/AppNavigation.kt`.
- Room schema changes need a real `Migration` in `di/DatabaseModule.kt` (current version 9).
  `fallbackToDestructiveMigration` is only a safety net; users' downloads and progress live there.

## How the main features work

- **Sources.** `ExtensionProviderRegistry` turns installed catalog entries into providers.
  `StreamingRepositoryImpl` resolves them in parallel, ranks with `ServerRanker`, and runs
  `fallback` providers only when direct ones return nothing, or have found nothing after 8 s (or on
  "Find more" / failover). Each provider gets 25 s, enforced by awaiting rather than by cancelling
  (OkHttp's blocking `execute()` ignores coroutine cancellation); the IMDb id lookup gets 8 s.
  Cancelled resolutions record nothing; five failures in a row skip a provider for two minutes.
  Users rank installed sources (Marketplace > Installed, `ExtensionStateStore.sourceOrder`); a
  provider's priority is its position. Search mode (`SourceSearchMode` in `AppSettings`): all at
  once (rank by quality, order breaks ties) or in order (one at a time, stop at the first with
  streams; ranking puts the order before quality; "Find more" searches everything).
  The player's automatic search first asks the source that last played this title
  (`rememberWorkingSource`, kept per movie and per show across its episodes for the 100 titles
  played most recently; a title nothing has played yet gets the normal search) on its own, and
  stops there only when it has a stream at the quality cap the player applies (`streamMaxHeight`,
  or the stricter mobile-data cap; with no cap, 1080p or better; "Auto"/"HD" don't count). Below
  the cap its streams are sent at
  once and the normal search runs for the rest (in order: up to the first other source with
  streams); with none, or no answer in 10 s, the normal search runs. Downloads and "Find more"
  search everything.
  That automatic search alone answers from `ResolvedStreamCache` (memory only, 10 minutes, keyed by
  episode plus a fingerprint of the installed sources, order and search mode) and only keeps complete
  searches that found something; `onPlaybackError` drops the episode's entry. No source documents
  how long its links stay valid, which is why the window is short.
  `StreamProbe` reads a prefix of a link (first bytes, or playlist plus first segment) to tell
  playable, dead (error status/page, empty) and no answer apart; `DeadStreamLinks` remembers dead
  links for 10 minutes and the player sorts them last (never drops them). The player probes its
  first automatic pick while it loads and skips it silently if dead; the next-episode warm-up
  (last 5 minutes) probes the next episode's top 3. When the player screen closes before
  anything played, `PlaybackHandoff` carries the search on in the app scope, probes and starts
  servers through `PlaybackSession.playFromSearch` (failing over up to 4 times, waiting for the
  app to be in the foreground unless background playback is on), and the mini player shows a
  "Finding a source" card. Opening the player again cancels it.
  Engines: `vidking-direct` (`VidkingDirectApi`, encrypted payload, prefers the master playlist so
  quality switches in-player), `web-embed` and `vidking-webview` (`WebEmbedResolver`: first a native
  pass through `HosterExtractors` (Filemoon, StreamWish/VidHide, Voe, Mp4Upload, Vidmoly, ok.ru) when
  the embed is or frames a known hoster, else a hidden WebView that records media requests).
  Anime engines (`data/streaming/anime`): `anikoto`, `reanime`, `animepahe`, `fouranimo`, `animegg`,
  `anipm-beta` (direct HLS on AniPM's CDN) and `anipm-default` (its Settlar embed in the WebView).
  Every server a source returns must be an http(s) link (`StreamUrlPolicy`, applied in
  `ExtensionStreamProvider`): Media3's DefaultDataSource would otherwise open `file:`/`content:`.
  `stremio` (`StremioAddonProvider`): any Stremio add-on by base URL; direct-`url` streams only
  (no torrents/debrid). A pasted Stremio `manifest.json` becomes a one-add-on repository
  (`ExtensionIndexParser`), installed right away when it can play.
  `VideoServer` can carry a MIME hint (HLS for URLs without `.m3u8`) and the source's own intro/outro
  times, which the player prefers over AniSkip. `ExtensionStreamProvider` stamps each server with its
  `SourceOrigin` (extension name, repository, official or not), which source lists show.
  `AnimeEpisodeMapper` maps TMDB season/episode to an AniList episode (ani.zip + AniList GraphQL, both keyless);
  megaplay embeds decrypt with a fixed AES key; `ImagePrefixStrippingDataSource` strips the fake
  PNG header some anime CDNs put before TS segments.
- **Catalog.** `extensions/index.json` is published; `app/src/main/assets/extensions/official-repo.json`
  must be a byte-identical copy (`OfficialCatalogTest` checks). Bundled and fetched copies are merged
  per entry by `versionCode`. Contributor guide: `extensions/README.md`; format: `docs/EXTENSIONS.md`.
- **Playback.** `PlaybackSession` owns one `ExoPlayer` for the whole app. `ExoPlayerView` attaches
  to it and never releases it; leaving the player keeps playback going in `MiniPlayer`. The session
  also records watch progress (`WatchProgressRepository`) and queues the next episode for
  Continue Watching. Debug builds log player events under `EventLogger`.
  `StreamCache` keeps bytes streams already sent (`cacheDir/playback_buffer`, LRU sized by the
  Cache size setting, a tenth of free space at most), keyed by URL + headers so a reopen within
  the links' life reads from disk; playlists are never cached, a stream that fails as a source
  drops what it wrote, and entries untouched for a day are trimmed at startup. Request headers
  go to every host a stream touches, except Cookie and Authorization, which only go to the
  stream's own site (registrable domain).
  The session also owns a `MediaSession`; `PlaybackService` (Media3 `MediaSessionService`) shows it
  as the media notification and keeps playback going in the background. The service is started
  with a plain `startService` and adds the session itself in `onCreate`: Media3 1.3 ignores a plain
  start intent, and `startForegroundService` crashes the app when `startForeground` doesn't follow.
- **Casting.** `PlaybackSession` also owns a Media3 `CastPlayer` (Default Media Receiver, options in
  `CastOptionsProvider`, initialised from `MainActivity`). `activePlayer` is the TV while casting;
  connecting moves the item there at the phone's position, disconnecting brings it back paused.
  Everything the receiver loads goes through `CastMediaProxy`, a small HTTP server on the phone:
  stateless URLs carry the target and headers, HLS playlists are rewritten, segments are read through
  the download cache and `ImagePrefixStrippingDataSource`, subtitles are served as WebVTT. The
  phone must stay on the TV's network. `PlayerScreen` swaps `ExoPlayerView` for `CastPlaybackView`.
  The TV keeps the phone's source, quality and audio: connecting reads the local player's pinned
  height (or its ceiling on automatic) and audio rendition into an `HlsSelection`, which rides in
  the master playlist URL's query, and `HlsRenditionSelector` narrows the master to those variants
  and that audio rendition (DEFAULT=YES) before the receiver sees it. `CastPlaybackView`'s settings
  menu changes source, quality and audio by reloading at the TV's position. Downloads cast as stored.
- **Player UI.** Controls in `PlayerControls`; settings and sources share `PlayerPanelHost`
  (bottom sheet inline, in-player side panel in fullscreen so immersive mode survives).
- **Subtitles.** `CombinedSubtitleRepository`: `OpenSubtitlesRepository` (keyless legacy REST API)
  and `SubSourceRepository` (keyless, mirrors subsource.net's own API: IMDb search -> list ->
  download token -> zip), plus any the stream carries. `SubtitleFetcher` downloads and unwraps
  them (gzip, zip, charset) for both the player and the cast proxy; promo cues are stripped.
  `SubtitleCharset` picks the charset: a BOM, else UTF-16 or valid UTF-8, else the usual Windows
  codepage of the subtitle's language (Turkish 1254, Cyrillic 1251...; 1252 for Western ones),
  else, with no language, a guess from the file's high bytes. Text is UTF-8 from there on.
  `SavedSubtitleRepository` keeps subtitles on the device (`filesDir/subtitles/<download id>/`, files
  plus `index.json`), saved from Downloads (any language, or an imported file). Downloads also
  record the stream's own subtitles there (`stream.json`) so the sheet can offer them; older
  downloads re-resolve the stream sources to find them. `DownloadSubtitleSaver` saves every
  subtitle in the languages chosen in Settings (default English) when a download starts: the
  stream's own, plus OpenSubtitles/SubSource unless turned off. The player lists
  them first for that title/episode, online or offline; `SubtitleFetcher` reads `file:` URLs only
  from that folder because the cast proxy fetches whatever URL it is given. Deleting a download
  deletes its saved subtitles.
- **Network.** `AppDns` (DNS-over-HTTPS, default AdGuard, chosen in Settings) backs every OkHttp
  client and Coil's image loader (`OpenStreamApp`), because some ISPs block TMDB at the DNS level.
  Media3 playback/downloads and WebView sources still use the system resolver.
- **Caching.** TMDB answers live in an OkHttp disk cache (`cacheDir/tmdb_http`). TMDB's own cache
  headers are not relied on: `MetadataCacheHeadersInterceptor` stamps each successful answer with a
  lifetime from `MetadataCachePolicy` (lists and discover 3 h, titles and seasons 6 h, search 1 h,
  person 1 day, ratings 7 days, external ids 30 days), and `StaleIfErrorInterceptor` answers from
  the cache, up to 30 days old, when TMDB is unreachable or returns 5xx/429. The `TmdbFresh` API
  (`ForceRefreshInterceptor`) revalidates first; pull to refresh, `EpisodeNotifier` and
  `SmartDownloads` use it (`fresh = true`), and what it fetches refreshes the shared cache. Home's
  built lists are also kept in memory for 3 h (`AnimeRepositoryImpl`); the old SharedPreferences copy
  is only read as an offline fallback and deleted after the next successful load. Artwork is Coil's
  disk cache in its default folder (`coil3_disk_cache`). The Cache size setting sizes both caches when
  the app starts, capped at a tenth of free space (`CacheBudget`). `ArtworkPrefetcher` fills Coil's
  disk cache for Home rows and Details rails off screen: unmetered network only, not with Data Saver,
  battery saver or on low-RAM devices, two at a time, after a 1.5 s head start, skipping anything
  already on disk. `AppCaches` measures and clears all of it for Settings.
- **Settings.** `AppSettingsStore` (SharedPreferences) holds theme, dynamic color, Ignore safe areas
  (`WindowChrome`: bars hidden, cutout inset zeroed by a listener in `MainActivity`, re-hidden on
  window focus; the player restores it on leaving fullscreen), the phone tab bar style
  (floating toolbar or docked `ShortNavigationBar`), DNS,
  Wi-Fi-only and charging-only downloads, the subtitle languages saved with downloads, cache size and
  artwork preload, haptics (off: `MainActivity` provides a no-op `LocalHapticFeedback`), paused watch
  history (`PlaybackSession` records nothing), the start tab, Home's row order and hidden rows
  (`HomeRows`), and when watched downloads are deleted (`WatchedDownloadCleaner`); plus the kids lock,
  a parental PIN asked before a kids profile switches to a profile without its own PIN.
  `PlayerPreferences` keeps caption style and the preferred audio and subtitle language, shared by the
  player and Settings. `MainActivity` applies the theme. Cache size and preload are device settings
  and stay out of `LibraryBackup`. The phone screen is a list of categories (`SettingsLayout`: one
  pane in portrait, list and page side by side when wider) with a search over every setting
  (`SettingsSearch`) that opens the category and pulses the row; the catalogue is in `SettingsScreen`.
- **Skip intro.** `SkipTimesRepository`: `AnimeEpisodeMapper` gives the MAL id and the episode within
  that entry (AniList title search only as a fallback), AniSkip v2 gives the intro/recap/credits
  times (anime only), and the player picks the submission timed on the closest file length. All
  keyless public APIs with no stability promise.
- **Profiles.** `profiles` table (seeded with profile 1); the active id is in `AppSettingsStore`.
  Watch Later, progress, hidden titles and custom lists carry `profileId`; their DAOs take it and
  the repositories follow the active id with `flatMapLatest`. Downloads are device-wide.
  Switching profile stops playback. Kids profiles: `KidsContentFilter` adds TMDB certification
  filters to discover calls and checks everything else against the US rating (G/PG,
  TV-Y..TV-PG; unrated is hidden); Home hides Settings and leaving takes a hold on the avatar.
  `include_adult=false` is added to every TMDB request.
- **Home rows.** `AnimeCatalog` lists load first; the per-service rows (`StreamingService`:
  Netflix, Prime Video, Disney+, Apple TV, HBO Max, Crunchyroll) load after Home is on screen and
  append below. Each is a movie + series `discover` with `with_watch_providers` (all of a service's
  regional provider ids), subscription titles only, in the device's country (`watch_region`, from
  the system locale rather than the app language; US when it has none). A service with nothing in
  that region gets no row.
- **Lists.** Watch Later plus user lists (`CustomListRepository`, `custom_lists` tables); Details has
  "Add to list" and "Mark all watched", the Saved tab shows the lists.
- **Calendar.** `UpcomingRepository` builds a schedule from Watch Later and shows with progress:
  each title's next and last episode, their season lists, and saved films. TMDB dates carry no air
  time, so everything stops at the day. `CalendarScreen` (opened from Saved) and `TvCalendarScreen`
  (a drawer entry) share `CalendarViewModel`; relative dates come from the system (`CalendarFormat`).
- **Backup / diagnostics.** `LibraryBackup` (JSON, merge on restore) and `Diagnostics` (crash files
  in `filesDir/crashes`, recorder installed in `OpenStreamApp`) back the Settings entries.
- **Deep links.** `MainActivity` is `singleTask`; `DeepLinks` turns TMDB links (VIEW or shared text)
  into Details, `AppShortcut` handles launcher shortcuts.
- **TV.** `TvDimens` (gutter = 5% of window width per side, poster rail = 6 cards +
  a 0.4-card peek, landscape rail = 4 + peek, hero = 55–60% of window height, focus
  scale 1.09) plus `TvTheme` (10-foot type scale, pinned fontScale) wrap the whole
  TV shell in `TvNavigation` (permanent nav rail, one Back rule). Every TV screen is
  a real D-pad surface: Home/Details/Search/Saved/Downloads/Sources/Settings all
  request initial focus, confirm deletions in place (no dialogs/sheets/dropdowns),
  and route their ViewModels from the phone feature packages unchanged. `StreamQuality`
  cap (`streamMaxHeight`, default 1080p) lives in `AppSettingsStore`. Phone paths are
  untouched; phone-only affordances (document pickers, typed text, cast sheet) are
  guarded by `tvControls` in the shared player components.
- **Downloads.** Everything goes through Media3's `DownloadManager` (`DownloadRepositoryImpl`):
  queue resolves sources in the app scope, live progress from the manager, pause/resume/retry,
  one rendition up to 1080p from master playlists. Offline playback reads the same cache, which lives
  on internal storage or an SD card (`DownloadStorage`; a move copies, switches, deletes the old copy,
  then restarts the app because the cache opens its folder once per process).
  `DownloadBackgroundGate` pauses the manager while the app is in the background and downloads are
  waiting (for Wi-Fi, or after a sticky restart): Android 12+ forbids the foreground start they would
  need, and Media3 cannot catch that failure. They resume when the app comes to the foreground.

## Known external constraints

- `vidking.net` (the web embed) is down; the Vidking API used by `vidking-direct` works.
- Vidking dub routes (English/Hindi) return links locked to Vidking's server IP, so their CDN often
  answers 403 on devices. The player falls back to the previous stream when a picked source fails.
- Several Vidking routes currently 404/500 for most titles; Yoru (`cdn`) is the reliable one.
- AniList (about 90 requests a minute) and AniSkip are unauthenticated and undocumented as a
  contract; skip buttons simply don't appear when they fail.
- Casting relies on the receiver being allowed to load `http://` media from the phone's LAN address
  (the Default Media Receiver page is HTTPS). Networks with client isolation block it.
- Wyzie subtitles now require an API key and were removed. Don't add features that need users to
  supply API keys.

## Design

Material 3 Expressive first: prefer expressive components (`LoadingIndicator`, `SegmentedListItem`,
`ToggleButton`, carousels, `HorizontalFloatingToolbar`) over hand-built equivalents. Use
`MaterialTheme.colorScheme` roles and `ExpressiveShapes`; no random hard-coded colors. Artwork does
real work on Home, Details and the player. Keep edge-to-edge, 48dp touch targets, headings marked for
screen readers, and meaningful content descriptions. Design references (guidelines, M3 Expressive
guides, component list) live in `docs/design/`.

## Working agreements

- Don't write tests for their own sake, or temporary test files for probing. Probe with one-off
  scripts outside the repo; add tests when behavior needs guarding.
- Don't drive the app on the emulator unless asked; the maintainer tests. `installDebug` when asked.
- Never use emojis: not in code, comments, commits, PRs, changelogs or messages sent anywhere.
- Commit and push only when asked. End commit messages with the attribution trailer in use.
- This is a Windows checkout (Git Bash and PowerShell, `core.autocrlf`). Don't pass long or
  multi-line text inline: PowerShell here-strings given to `git commit -F -` become a pathspec,
  and long Git Bash heredocs full of non-ASCII text fail with "unexpected EOF". Write commit
  messages, PR bodies, scripts and translation data to a file in the scratchpad with the Write
  tool, then pass the path (`git commit -F <file>`, `gh pr create --body-file <file>`,
  `python <script> <args>`). Scripts that edit tracked files keep each file's existing line
  endings.
- Every pull request targets `beta`, never `main`. Branch new work from `beta` and open the PR
  with `gh pr create --base beta`; never change a base to `main`, and retarget a PR already
  opened against `main` (`gh pr edit --base beta`) instead of merging it. `beta` is the branch
  testers follow: a PR builds its APKs as artifacts and posts nothing, and the push that lands it
  on `beta` posts the signed APK and its changelog to Telegram. `main` is what releases are cut
  from and moves only through the `beta` -> `main` PR the owner opens. Merge into `beta` with a
  merge commit, never a squash: a squashed message folds several `Changelog:` sections into one
  and the testers' post comes out mangled (`docs/CI.md`).
- Commits that change an APK end with a `Changelog:` section of `- ` bullets describing only
  user-visible changes, each standing alone on one line. Write them for someone using the app,
  not a developer: short, plain words, what they will notice. Open with a clear verb (Added,
  Fixed, Improved), describe a fix as the bug looked to them, no internals, class or file names,
  numbers they cannot see, or filler. Only git trailers (`Token: value` lines) may follow it;
  `build.yml` publishes everything after the marker otherwise. Omit it for docs/CI/refactors.

```text
Fix the queue jumping back to the top after a reorder

Changelog:
- Fixed the queue scrolling back to the top after you move a song.
```

- Compile before calling work done, and say plainly what was and wasn't verified.
- Treat playback and source changes as high risk; name any undocumented third-party behavior they
  rely on.
