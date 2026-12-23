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

- Gradle 9.9.2 (pinned in `gradle/wrapper/gradle-wrapper.properties`), AGP 9.4 with **built-in Kotlin**: the app module does not apply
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
- Room schema changes need a real `Migration` in `di/DatabaseModule.kt` (current version 10).
  `fallbackToDestructiveMigration` is only a safety net; users' downloads and progress live there.

## How the main features work

The detail is in `docs/FEATURES.md`, one heading per feature. **Read a feature's section before
changing it**; the timeouts, orderings and fallbacks there are deliberate. Sections: Sources, Catalog, Playback, Casting, Player UI, Subtitles, Network, Caching, Settings, Skip intro, Profiles, Home rows, Lists, Calendar, Backup / diagnostics, Deep links, TV, Downloads,
Picture and sound, Files on the device, Notifications and reminders, Likes and matches, Languages,
Widget, Trailers, Stats.

What reaches across features:
- One `ExoPlayer` for the whole app, owned by `PlaybackSession`. `ExoPlayerView` attaches to it and
  never releases it.
- Every server a source returns must be an http(s) link (`StreamUrlPolicy`). Cookie and
  Authorization headers only go to the stream's own site.
- `app/src/main/assets/extensions/official-repo.json` is a byte-identical copy of
  `extensions/index.json`. Change both together.
- Every OkHttp client goes through `AppDns`.
- Watch Later, progress, hidden titles and custom lists carry a `profileId`; downloads are
  device-wide.
- When a feature changes, update its section in `docs/FEATURES.md` in the same change.

## Known external constraints

- `vidking.net` (the web embed) is down. The Vidking API that `vidking-direct` uses
  (`api.speedracelight.com`, the default `VIDKING_API_BASE_URL`) answered 404 to its `/seed` step on
  2026-12-23, and every `vidking-direct` source needs that step. `desktop/README.md` describes the
  replacement backend the Windows app moved to; the Android app has not been moved.
- Vidking dub routes (English/Hindi) return links locked to Vidking's server IP, so their CDN often
  answers 403 on devices. The player falls back to the previous stream when a picked source fails.
- Before that, several Vidking routes already gave 404/500 for most titles; Yoru (`cdn`) was the
  reliable one.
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
