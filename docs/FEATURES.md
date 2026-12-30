# How the main features work

Moved from CLAUDE.md. One heading per feature.

## Sources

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
  No live catalog entry uses `vidking-direct`, `animepahe` or `fouranimo` since 2026-12-23; films and
  series come from the HdHub add-on (on by default), then the web players, plus the optional Stremio
  add-ons. PlavioHD is off since 2026-12-29: asked for an episode it can't find, which happens when
  TMDB counts an anime's seasons as one, it answers with other episodes.
  Anime engines (`data/streaming/anime`): `anikoto`, `reanime`, `animepahe`, `fouranimo`, `animegg`,
  `anipm` (AniPM Beta: direct HLS on AniPM's CDN), `anipm-settlar` (AniPM Default: Settlar's session API,
  then its embed in the WebView), `miruro` (a JSON API by AniList id, several servers per episode) and
  `animesalt` (matched by title, one stream with every language). `anipm-settlar` was `anipm-default` up
  to 3.0: the catalog is read live from `main`, so an engine that starts working again needs a new key,
  or older versions would run their broken one.
  A source's subtitle can carry its own headers (`StreamSubtitle.headers`), which the player and the
  cast proxy send instead of the stream's: Miruro keeps some on a host with its own Referer.
  Every server a source returns must be an http(s) link (`StreamUrlPolicy`, applied in
  `ExtensionStreamProvider`): Media3's DefaultDataSource would otherwise open `file:`/`content:`.
  `stremio` (`StremioAddonProvider`): any Stremio add-on by base URL; direct-`url` streams only
  (no torrents). Links on a pasted add-on's own server are listed without being tried first, because
  opening one makes the add-on fetch the file. A file whose own name (the add-on's, or the host's
  `Content-Disposition`) is tagged as another episode is dropped (`EpisodeFileName.kt`); a tag from
  another season passes when its episode is the requested number or the anime's number in its real season. A pasted Stremio `manifest.json` becomes a one-add-on repository
  (`ExtensionIndexParser`), installed right away when it can play.
  `VideoServer` can carry a MIME hint (HLS for URLs without `.m3u8`) and the source's own intro/outro
  times, which the player prefers over AniSkip. `ExtensionStreamProvider` stamps each server with its
  `SourceOrigin` (extension name, repository, official or not), which source lists show.
  `AnimeEpisodeMapper` maps TMDB season/episode to an AniList episode (ani.zip + AniList GraphQL, both keyless);
  megaplay embeds decrypt with a fixed AES key; `ImagePrefixStrippingDataSource` strips the fake
  PNG header some anime CDNs put before TS segments.

- **How Sources looks (phone and tablet).** `MarketplaceScreen` has three pages (`SourcesPage`): Yours,
  Find more and Collections; each row in Settings opens its own. Yours says how many are ready, how
  they are asked, and offers to update or clear out ones marked `DOWN`; rows are carried by a handle
  (`rememberRowCarry`, shared with Home rows in Settings). Find more leaves out what is already added
  unless it is searched for, and folds the ones that stopped working away. A source's colour and shape
  come from its key (`sourceSeed`). The TV has its own screen and shares only the view model.

## Catalog

- **Catalog.** `extensions/index.json` is published; `app/src/main/assets/extensions/official-repo.json`
  must be a byte-identical copy (`OfficialCatalogTest` checks). Bundled and fetched copies are merged
  per entry by `versionCode`; official entries with `status: 0` are retired and dropped after the merge
  (`withoutRetired`). Contributor guide: `extensions/README.md`; format: `docs/EXTENSIONS.md`.

## Playback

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
  **Losing the connection.** A stream that has played and then drops is opened again at the same
  spot (`PlaybackSession.onPlayerError`), 3 attempts, or 12 on a network Android says does not reach
  the internet. With no network at all (`StreamDataGuard.online`) it waits as long as it takes,
  uses no attempts and never blames the source; `connection` tells the player what to say.
  **Stand-ins.** When a source does fail, `ServerChoice` picks the next one in the same language
  first, and the message says so when only another language is left. After 10 seconds of loading
  without an error, phones and tablets offer the next lower quality of the stream, else a lighter
  source in the same language; nothing changes unless it is tapped.
  The session also owns a `MediaSession`; `PlaybackService` (Media3 `MediaSessionService`) shows it
  as the media notification and keeps playback going in the background. The service is started
  with a plain `startService` and adds the session itself in `onCreate`: Media3 1.3 ignored a plain
  start intent, and `startForegroundService` crashes the app when `startForeground` doesn't follow.

## Casting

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
  sheet changes source, quality and audio by reloading at the TV's position. Downloads cast as stored.
  The view is a remote built from the player's own controls (`TransportGroup`, `HudGroup`, `Timeline`),
  and on a phone it is taller than the video it replaces. `CastDeviceSheet` stays open until the TV
  answers, so a failed connection is shown.

## Look and navigation

- **Phone and tablet look.** Three tabs (`DockTab`): Home, Search and Your stuff (`LibraryScreen`,
  the way into Saved, Downloads, History, lists, Upcoming and Stats). `AppDock` joins the tab bar and
  the mini player. A title's page and the player take their colours from its poster: `ArtworkColors`
  finds the seed, `ArtworkTheme` fades to it without changing the tree under it, so a video inside is
  never recreated. `PosterCard` remembers a `TitlePreview` when it is opened, so the page has artwork
  before anything loads and `Modifier.sharedArtwork` can move the poster across. Logos and clean
  artwork come from `TitleArtRepository`. Motion goes through `ExpressiveMotion`, which is instant
  when the device has animations off. Lists wait as skeletons (`SkeletonBox`, `ListSkeleton`).
  Under a video the dock's tabs fill its width; alone they stay close together and fold on scroll.
  On tablets a page lends its background to the side rail with `ShareTint`.
- **From the player to the dock.** `VideoFlight` carries the live picture from the player page to its slot in
  `MiniPlayer`. The page's exit drives it, so Back, a swipe down and a held back gesture are one motion, and letting
  go of the gesture runs it backwards. The page fades, `RisingDock` lifts the dock, and `VideoFlightOverlay` draws
  the picture above both. The flight lands at 65% of the exit; only then does the mini player take the stream, and
  the old picture covers it until it has a frame. HDR (a SurfaceView, which can't be shrunk or rounded) and a player
  with nothing loaded drop off the bottom instead. The TV has no `LocalVideoFlight`, so none of it applies there.
- **Artwork that moves with the phone.** `Tilt` reads the gravity sensor, only while something on
  screen uses it. `Modifier.floating` slides hero artwork behind its title; `Modifier.glossy` leans a
  card and moves a shine across it. Both do nothing without a sensor or with animations off.
- **Long seasons.** Past `LONG_SEASON` episodes a title's page shows only the next few, so the cast and
  the rest stay in reach. `AllEpisodesSheet` has them all: it opens on the next one, finds by number or
  name, and scrolls with a handle. The newest episode is a card that plays. TV still scrolls to it.
- **TV keeps its own look.** It uses none of the above. Its wording shares keys with the phone, so a
  key used in `presentation/tv` or a `Tv*` file is not reworded for the phone; the phone gets a new key.
- **Welcome.** `WelcomeScreen` covers everything once for everyone, new or updated. Its "seen" mark has
  its own file (`welcome`), which backups leave out, so a reinstall shows it too. It waits for "Who's
  watching?" and for a video that a link or the widget opened. First hello with the profile
  characters, then a name and picture for the active profile (left out for a kids profile under the
  parental PIN), then light or dark and what to expect of sources. It uses the profile editor's own
  `LivePicture`, `PhotoButtons` and `FaceMaker`. Skipping changes nothing. The TV never shows it.
- **Back on pages laid over another.** `rememberBackPeek` lifts the page off the one behind while a back
  gesture is held: the profile picker, Pick for me and Time to spare.
- **Back between screens.** A held gesture scrubs through `NavTransitions.predictivePopExit`: a title's page
  clears while its poster flies back to its card, the player follows `VideoFlight`, and every other page
  shrinks to 90% with round corners. Without these, Navigation 2.10 shrinks each page to 70% by itself.
  A card's printed poster and its page's clean one fade into each other on the way (`SharedArtwork`), and
  the words and buttons on the picture are lifted above it to fade too (`Modifier.overSharedArtwork`).
  So is whatever lies on a card's poster: `PosterCard`'s overlay, and the top ten's numbers, whose cut-out
  edge is painted in the page's colour until the poster has landed.

## Player UI

- **Player UI.** Controls in `PlayerControls`; settings and sources share `PlayerPanelHost`
  (bottom sheet inline, in-player side panel in fullscreen so immersive mode survives).
  `PlayerMoments` holds the touch-only parts: `SeekRipple` for a double tap (it only draws, so the next
  tap still lands), `EpisodeStrip` in fullscreen (its button or a swipe up) and `UpNextTakeover`, which
  counts down 8 seconds into the next episode. The TV uses `UpNextOverlay` and never counts down.
- **Controls on a phone or tablet.** `PlayerControls` shows, hides and holds them; `TouchControls` is
  how they look, fullscreen and in the page. A video at least 248dp tall gets the row of buttons.
  A shorter one (a phone held upright) keeps subtitles, Settings and the menu at the top, and the
  menu takes the rest. Source, quality and picture-in-picture are always in the menu. In the page
  the title is left out, because it is written right under the video.
  `TimelineTrack` draws the timeline: always a straight line, playing or not, with the intro, recap
  and credits marked. Everything but the timeline fades while it
  is dragged, with the time in `ScrubBubble`. Captions sit just above the footer whether or not the
  controls show, so a taller footer also lifts them. `VideoTheme` puts everything over the video in
  the night colours, since the light scheme's accents are too dark over a film; in the page the
  settings sheet goes back to the page's own.
- **Settings on a phone or tablet.** `TouchSettings` opens on a board of tiles, each saying how things
  stand, lit when changed from normal; a setting that only flips does so on its tile. Each page fits
  its subject: `Dial` for speed and volume, one card per choice for quality (with the data an hour
  uses, when the stream says), language, episodes and `TouchSourcesPage`, and a subtitle sample that
  stays put while its look changes. Choosing subtitles keeps the page open, so the timing buttons and
  a file that won't load are seen. The TV keeps its lists in `PlayerSettingsSheet` and `SourcesPage`;
  what a setting does is shared through `PlayerSettingsModel` and `PlayerSettingsActions`.

## Subtitles

- **Captions nobody chose.** Until the viewer picks a subtitle language or turns subtitles off, the
  playing audio decides (`parseTracksFromPlayer` in `ExoPlayerView`): English audio shows none, any
  other audio shows the track the player picks. The caption button shows what is really on.
- **Position.** On phones and tablets captions rest near their edge (`CAPTION_REST_SHARE`) and slide
  clear of the controls only while those are showing. `verticalOffset` moves the resting spot by a
  share of the player's height, 10% toward the edge (which reaches it) to 40% away. The TV keeps one
  spot above its control bar.
- **"What did they say?"** Phones and tablets, while captions are off (`CaptionReplay`): goes back 10
  seconds with captions on until the video is back where it was asked, then turns them off without
  saving a choice; "Keep on" saves it. `captionForReplay` takes the remembered language, else the one
  being spoken, else English, and the button hides when there is none. A caption file is waited for
  with the video paused, 6 seconds at most.
- **Subtitles.** `CombinedSubtitleRepository`: `OpenSubtitlesRepository` (keyless legacy REST API)
  and `SubSourceRepository` (keyless, mirrors subsource.net's own API: IMDb search -> list ->
  download token -> zip), then `AddonSubtitleRepository` (Stremio add-ons that serve `subtitles`; 8 s
  each, the last title's answer kept 10 minutes), plus any the stream carries. `SubtitleFetcher` downloads and unwraps
  them (gzip, zip, charset) for both the player and the cast proxy; promo cues are stripped.
  `SubtitleCharset` picks the charset: a BOM, else UTF-16 or valid UTF-8, else the usual Windows
  codepage of the subtitle's language (Turkish 1254, Cyrillic 1251...; 1252 for Western ones),
  else, with no language, a guess from the file's high bytes. Text is UTF-8 from there on.
  `SavedSubtitleRepository` keeps subtitles on the device (`filesDir/subtitles/<download id>/`, files
  plus `index.json`), saved from Downloads (any language, or an imported file). Downloads also
  record the stream's own subtitles there (`stream.json`) so the sheet can offer them; older
  downloads re-resolve the stream sources to find them. `DownloadSubtitleSaver` saves every
  subtitle in the languages chosen in Settings (default English) when a download starts: the
  stream's own, plus OpenSubtitles/SubSource and subtitle add-ons unless turned off. The player lists
  them first for that title/episode, online or offline; `SubtitleFetcher` reads `file:` URLs only
  from that folder because the cast proxy fetches whatever URL it is given. Deleting a download
  deletes its saved subtitles.

## Network

- **Network.** `AppDns` (DNS-over-HTTPS, default AdGuard, chosen in Settings) backs every OkHttp
  client and Coil's image loader (`OpenStreamApp`), because some ISPs block TMDB at the DNS level.
  Media3 playback/downloads and WebView sources still use the system resolver.

## Caching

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

## Settings

- **Settings.** `AppSettingsStore` (SharedPreferences) holds theme, dynamic color, Ignore safe areas
  (`WindowChrome`: bars hidden, cutout inset zeroed by a listener in `MainActivity`, re-hidden on
  window focus; the player restores it on leaving fullscreen), true-black dark theme
  (`amoledBlack`), the phone tab bar style
  (the floating dock or a fixed `ShortNavigationBar`), DNS,
  Wi-Fi-only and charging-only downloads, the subtitle languages saved with downloads, cache size and
  artwork preload, haptics (off: `MainActivity` provides a no-op `LocalHapticFeedback`), paused watch
  history (`PlaybackSession` records nothing), the start tab, Home's row order and hidden rows
  (`HomeRows`), and when watched downloads are deleted (`WatchedDownloadCleaner`); plus the kids lock,
  a parental PIN asked before a kids profile switches to a profile without its own PIN.
- **How Settings looks.** `SettingsScreen` lists every setting once, as `SettingsCategory` and
  `SettingEntry`; search, tiles and pages are all drawn from that by `SettingsLayout`. The first page
  is whose profile it is, then a tile per category with its `status`, how it stands right now. Beside
  an open page (tablets, a phone on its side) the tiles are rows. `SettingsBoard` has the parts that
  show rather than tell: `ThemeRow` (`ThemeLooks`, shared with the welcome), `SpaceRow` for downloads
  and the cache, `HomeRowItem`, which is dragged by its handle (`RowDrag`), and the sheets for
  languages and the kids lock. The TV has its own settings screen.
  `PlayerPreferences` keeps caption style and the preferred audio and subtitle language, shared by the
  player and Settings. `MainActivity` applies the theme. Cache size and preload are device settings
  and stay out of `LibraryBackup`. The phone screen is a list of categories (`SettingsLayout`: one
  pane in portrait, list and page side by side when wider) with a search over every setting
  (`SettingsSearch`) that opens the category and pulses the row; the catalogue is in `SettingsScreen`.

## Skip intro

- **Skip intro.** `SkipTimesRepository`: `AnimeEpisodeMapper` gives the MAL id and the episode within
  that entry (AniList title search only as a fallback), AniSkip v2 gives the intro/recap/credits
  times (anime only), and the player picks the submission timed on the closest file length. All
  keyless public APIs with no stability promise.

## Profiles

- **Profiles.** `profiles` table (seeded with profile 1); the active id is in `AppSettingsStore`.
  Watch Later, progress, hidden titles and custom lists carry `profileId`; their DAOs take it and
  the repositories follow the active id with `flatMapLatest`. Downloads are device-wide.
  Switching profile stops playback. A profile can have a PIN of 4 to 8 digits (`ProfilePin`, salted
  hash); too many wrong tries lock it for a minute, and the count survives a restart.
  The PIN is asked when the app opens on a locked profile and when switching to one, never when leaving it or
  picking the one already open (`ProfilesViewModel.access`); shortcuts and links wait behind it. Manage
  profiles asks for it too before it opens someone else's locked profile. A forgotten PIN is replaced after the
  phone's own screen lock (`PinSheet`, `KeyguardManager`), or left behind for a new profile, which a kids profile
  under the parental PIN isn't offered. The TV has no PIN page and doesn't ask. Kids profiles: `KidsContentFilter` adds TMDB certification
  filters to discover calls and checks everything else against the US rating (G/PG,
  TV-Y..TV-PG; unrated is hidden); Home hides Settings and leaving takes a hold on the avatar.
  `include_adult=false` is added to every TMDB request.
- **Profile pictures.** `profiles.avatar` holds a `ProfilePicture`: a drawn `StreamFace` (shape, colour,
  eyes, mouth, what it wears, blush) and optionally a photo over it. The face is six saved numbers, so
  its sets in `StreamFaceDrawing.kt` only grow at the end; the icons profiles used to have map to the
  ready-made characters. Its colours are its own in every theme; pages about someone use a scheme from
  the accent (`profileSeed`). Faces blink and look about (`FaceLife`) unless animations are off. A photo
  is a 512 px square copy in `noBackupFilesDir/profile_photos` (`ProfilePhotos`); it is never in a
  backup, which carries the face instead, and unused ones are deleted on launch and after an edit.
- **"Who's watching?"** (`WhoIsWatching.kt`). The tapped picture's shape grows over the screen, then
  fades into Home or becomes the PIN page (`PinPad`), where the face shuts its eyes while you type. The
  parental PIN uses the same page. Making and editing is one sheet (`ProfileEditor.kt`).

## Home rows

- **Home rows.** `HomeRows` holds every row's key and default order; a row added by an update goes
  beside its default neighbour in a Home the user reordered. `AnimeCatalog` lists load first; the per-service rows (`StreamingService`:
  Netflix, Prime Video, Disney+, Apple TV, HBO Max, Crunchyroll) load after Home is on screen and
  append below. Each is a movie + series `discover` with `with_watch_providers` (all of a service's
  regional provider ids), subscription titles only, in the device's country (`watch_region`, from
  the system locale rather than the app language; US when it has none). A service with nothing in
  that region gets no row. On phones and tablets a full-width hero (`HomeHero`) colours the page as it
  is swiped, and `PickForMe` deals titles Home already loaded, using only posters that have arrived.
- **Near the end of a show.** `LeftToWatch` counts what is out and unseen from TMDB's season sizes and
  last aired episode, and Continue Watching says so at 3 episodes or 3 hours to go. A show that is
  still running says "caught up" instead of "finish". Specials, and shows that number episodes on
  across seasons, are left out.
- **Short on time.** `TimeToSpare` lists what is already begun by the time left in it, then unseen
  films and series from `discoverByLength`. Each shelf shows as soon as its one search is answered;
  the lengths (`getShortDetails`) follow, and a title that turns out too long leaves the shelf, since
  TMDB's search by length is loose. The Anything / Anime choice narrows all of it to Japanese
  animation, with a shelf each for anime films and series. Anime films need fewer votes, and anime searches keep
  the shortest length low (20 minutes for an episode, 85 for a film), because a longer time would
  otherwise rule out nearly all anime. What is already begun is checked with `getShortDetails`, since
  watch progress does not record it. When the choice changes, the shelves on screen stay until the
  other ones are complete (lengths included, for up to 1.2 seconds), then fade over in one go.
- **How the phone and tablet app talks.** Where nothing is at stake (empty pages, loading, nothing
  found, picking something to watch) it sounds like a friend texting: lowercase, short, a small joke,
  still saying what to do next. Button names keep their capitals. Buttons, settings, errors in the
  player and anything that deletes stay plain. TV does not use these strings.
- **Search and genre pages (phone and tablet).** Genre names are written in fonts of their own
  (`GenreLettering`, cut to the letters needed; a new translation may need more). A genre's page
  (`GenrePage.kt`) opens with the title from its tile, plays the name's entrance once
  (`GenreEntrance`, skipped when animations are off), then its shelves (`BrowseGenre.shelves`, TMDB
  keyword ids, hidden under 4 titles), then everything, which is all the sort and filters apply to.
  A title opened from a search is remembered as a poster in place of the words, per profile
  (`search_opened_titles_<profile>`). A search that finds nothing tries parts of what was typed and
  compares the names (`SpellingGuess`); it only asks "Did you mean" from 0.78 up.

## Lists

- **Lists.** Watch Later plus user lists (`CustomListRepository`, `custom_lists` tables); Details has
  "Save" and "Mark all as seen"; Your stuff shows the lists.

## Calendar

- **Calendar.** `UpcomingRepository` builds a schedule from Watch Later and shows with progress:
  each title's next and last episode, their season lists, and saved films. TMDB dates carry no air
  time, so everything stops at the day. `CalendarScreen` (opened from Your stuff) and `TvCalendarScreen`
  (a drawer entry) share `CalendarViewModel`; relative dates come from the system (`CalendarFormat`).

## Backup / diagnostics

- **Backup / diagnostics.** `LibraryBackup` (JSON, merge on restore: every profile's
  Watch Later, progress, hidden titles and lists, plus app settings; likes, reminders, PINs and
  downloads are not in it) and `Diagnostics` (crash files
  in `filesDir/crashes`, recorder installed in `OpenStreamApp`) back the Settings entries.

## Deep links

- **Deep links.** `MainActivity` is `singleTask`; `DeepLinks` turns TMDB links (VIEW or shared text)
  into Details, `AppShortcut` handles launcher shortcuts.

## TV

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

## Downloads

- **Downloads.** Everything goes through Media3's `DownloadManager` (`DownloadRepositoryImpl`):
  queue resolves sources in the app scope, live progress from the manager, pause/resume/retry,
  one rendition up to 1080p from master playlists. Offline playback reads the same cache, which lives
  on internal storage or an SD card (`DownloadStorage`; a move copies, switches, deletes the old copy,
  then restarts the app because the cache opens its folder once per process).
  `DownloadBackgroundGate` pauses the manager while the app is in the background and downloads are
  waiting (for Wi-Fi, or after a sticky restart): Android 12+ forbids the foreground start they would
  need, and Media3 cannot catch that failure. They resume when the app comes to the foreground.
  `SmartDownloads` (off by default) keeps the next 1 to 3 unwatched episodes of up to 5 shows watched
  in the last three weeks, on unmetered networks only and with 500 MB left free. It deletes its own
  downloads half an hour or more after they are watched and never touches ones the user started.
  `DownloadStorageExporter` copies a finished download to the public Downloads/Openstream folder as
  one file, with its saved subtitles. HLS segments are joined; encrypted segments and playlists with
  separate audio are refused with a reason, because the joined file would not play.
- **How Downloads looks.** `DownloadsScreen` holds the page, the dialogs and which sheet is open;
  `DownloadCards` what is on its way (`ActiveDownload`), the posters of what is ready and the sheet
  behind each one (`ReadySheet`). A poster's play button starts `upNext`: the episode left half way,
  or the first unwatched one after the last finished. From 900dp what is on its way stays in a column
  of its own. My videos (`MyVideos`) shows a frame of each video, two read at a time and kept in
  memory. The TV has its own screen on the same view model.

## Picture and sound

- **Picture and sound.** Smooth motion (frame interpolation up to 60 or 120 fps, the SmoothMotion
  library) and the picture looks (`VideoShaderEffect`: presets, Anime4K Restore and Denoise, a custom
  shader, sharpen and picture sliders) are stages in the player's effect graph, which is fixed when the
  player is built. Turning a look on in a player built without the stage rebuilds the player
  (`playerGeneration` tells the view to attach again), or waits until playback ends when the change
  came from outside the player screen. A look that fails on a GPU is skipped and never stops playback.
  `VolumeBooster` raises volume to 300% through Android's `LoudnessEnhancer`. `DeviceDecoders` makes
  the player prefer H.264 on devices without an HEVC decoder.
  Two quality caps apply while streaming, and the stricter wins: `streamMaxHeight` everywhere and
  `meteredMaxHeight` on metered networks, where the player also asks before the first stream of a run
  (`StreamDataGuard`).
  `MatroskaSeekRecovery` wraps Media3's MKV extractor to find seek points in files that chain their
  index, and to read the newer language tag; without it seeks in those files restart from zero.
  `ExternalPlayer` hands the stream, position, headers and plain web subtitles to another app using
  MX Player's extras, which is a convention and not a contract.

- **How picture looks are shown.** `LookPainter` draws a still through `VideoShaderProgram`, the program
  the player uses, so a preview is the real effect. The still is from what was watched or is playing, or
  a drawn scene when there is none (`LookGallery.kt`). A look that moves (`moves`) moves in the big
  preview, unless animations are off. Settings and the player's Looks page share the gallery; the TV
  keeps its icon grid. A new preset needs a `LookGroup`, which the compiler asks for.
- **App updates.** `UpdateScreen` shows one card that carries an update from found to installed.
  `parseReleaseNotes` splits the GitHub notes: the first picture is the cover, a list whose points all
  start in bold becomes cards, and other headings fold.

## Files on the device

- **Files on the device.** Videos the user picks are listed in Downloads and play in the app's own
  player (`LocalMediaRepository`, `LocalMediaEntity`). Only the link and its read permission are kept.
  Removing one gives the permission back and never deletes the file.

## Notifications and reminders

- **Notifications and reminders.** `EpisodeAlarm` is a daily inexact `AlarmManager` alarm (no
  WorkManager), set again after a reboot by `BootReceiver`. `EpisodeNotifier` checks up to 40 followed
  shows (Watch Later plus anything with progress) within 45 seconds and posts at most 8 new-episode
  notifications a run. It reads TMDB's `next_episode_to_air` only. "Remind me" on Details
  (`ReminderRepository`) goes through the same check, fires once and is then removed.

## Likes and matches

- **Likes and matches.** Like and dislike on Details are stored per profile (`TitleRatingRepository`).
  Home's "Top matches" row scores titles already loaded in the other rows with `TitleMatcher`; it makes
  no requests of its own and stays empty until the first like. Watched, hidden, saved and disliked
  titles are left out.

## Languages

- **Languages.** UI text is in `strings.xml`, translated into 13 locales; `AppLocale` offers the choice
  in Settings and restarts the task to apply it. Text missing from a translation shows in English. A new
  locale must also be added to `localeFilters` in `app/build.gradle.kts` or its text is stripped out.

## Widget

- **Widget.** `ContinueWatchingWidget` (plain `RemoteViews`, no Glance) shows up to 4 titles from the
  active profile, as many as its height fits. `ContinueWatchingWidgetUpdater` redraws it while the app
  runs, in 5% progress steps; there is no timer because progress only changes in the app. A profile
  with a PIN shows no titles. A tapped row (`ResumeRequest`) carries its profile id and opens the player
  only if that profile is still active and has no PIN; it also answers "Who's watching?".

## Trailers

- **Trailers.** `TrailerPlayerDialog` plays them with YouTube's IFrame player in a WebView, after
  pausing local playback. The WebView needs MATCH_PARENT layout params, or the page gets no height
  and only the sound comes through. The page's base URL and `origin` are `https://<application id>`: YouTube
  refuses embeds without a referrer. The page reports back through fixed console messages, not a
  JavaScript bridge. Videos whose owner blocks embedding, load errors and 20 s without an answer offer
  "Open on YouTube". WebView uses the system resolver, not `AppDns`.

## Stats

- **Stats.** Opened from Your stuff or History (phones and tablets, not TV). `RecapCards` shows them as
  cards to swipe; sharing one sends the picture as drawn, through the FileProvider (`cache/shared`).
  `WatchStats` works from saved progress, one row per episode, so rewatching does not add up and clearing history resets it. Finished rows
  count at full length because saving stops at 90%; titles marked watched count too. Genres and
  finished shows look up at most 150 titles through the shared TMDB cache, 4 at a time. A show is
  finished when every aired regular episode is watched and no next episode is announced.
