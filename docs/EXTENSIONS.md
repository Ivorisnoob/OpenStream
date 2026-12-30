# Extension marketplace

OpenStream no longer hard-codes its sources. Sources are **extensions** published by
**repositories**, browsed in an in-app marketplace, and installed per user.

- Screen: `presentation/marketplace/MarketplaceScreen.kt` (Browse / Installed / Repositories)
- Catalog logic: `data/extensions/`
- Runtime binding: `data/streaming/ExtensionProviderRegistry.kt`
- Official catalog: [`extensions/index.json`](../extensions/index.json), also bundled at
  `app/src/main/assets/extensions/official-repo.json`

## How comparable apps do it

| App | Distribution unit | Discovery | Popularity signal |
| --- | --- | --- | --- |
| **Stremio** | Add-on **manifest** at an HTTP URL (`id`, `version`, `name`, `resources`, `types`, `idPrefixes`, `catalogs`, `behaviorHints`). The client owns the runtime; the add-on only answers protocol requests. | Official add-on catalog in-app, plus community directories that list, search, categorise and rank add-ons. | Community directory ranking / votes — not an app-internal count. |
| **CloudStream** | `.cs3` plugin **binaries** referenced from `repo.json` → `pluginLists` → `plugins.json` entries (`internalName`, `url`, `version`, `apiVersion`, `status`, `authors`, `tvTypes`, `iconUrl`, `fileSize`, `fileHash`). | Users paste a repository URL; the app lists every plugin from every linked list. | `status` health flag and curated repo lists; no install counts. |
| **Mihon / Aniyomi** | Extension **APKs** described by a flat `index.min.json` (`name`, `pkg`, `apk`, `lang`, `code`, `version`, `nsfw`, `sources[]`). | Users add repository URLs; extensions are filtered by language and NSFW flag. | None — plain alphabetical listing. |

Sources: [Stremio manifest format](https://stremio.github.io/stremio-addon-sdk/api/responses/manifest.html),
[Stremio add-on protocol](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md),
[CloudStream JSON repositories](https://recloudstream.github.io/csdocs/devs/create-your-own-json-repository/),
[CloudStream `plugins.json`](https://github.com/recloudstream/extensions),
[Aniyomi/Mihon repository publishing](https://deepwiki.com/yuzono/aniyomi-extensions/7.5-repository-publishing),
[Stremio community add-on directory](https://stremio-addons.net/addons).

## What OpenStream took from each

- **From Stremio:** extensions are *declarative data*, not code. A manifest selects an engine that
  already ships in the APK and configures it. A third-party repository therefore cannot execute
  anything on the device — the biggest safety problem with the CloudStream/Mihon binary model.
- **From CloudStream:** the repository shape (`name`, `description`, `manifestVersion`,
  `extensionLists` indirection), the `status` health codes (0 down, 1 ok, 2 slow, 3 beta), the
  `apiVersion` compatibility gate, and "paste a URL to add a repository".
- **From Mihon/Aniyomi:** a bare JSON array is also a valid index, and language is a first-class
  filter.
- **New here:** store-style discovery — top charts, popularity/trending/rating/recency sorts,
  category chips, search, update badges with *Update all*, and a per-device reliability signal.

## Repository format (`manifestVersion: 1`)

```json
{
  "manifestVersion": 1,
  "name": "OpenStream Official",
  "description": "Sources maintained alongside the app",
  "website": "https://github.com/Ivorisnoob/OpenStream",
  "extensionLists": ["https://example.com/more-extensions.json"],
  "extensions": [
    {
      "id": "yoru",
      "name": "Yoru",
      "description": "Primary route with the broadest episode coverage.",
      "version": "1.1.0",
      "versionCode": 2,
      "apiVersion": 1,
      "authors": ["OpenStream"],
      "language": "Multi",
      "iconUrl": "https://example.com/yoru.png",
      "tags": ["movies", "series", "fast"],
      "status": 1,
      "nsfw": false,
      "installs": 0,
      "installsLast7Days": 0,
      "rating": 0,
      "ratingCount": 0,
      "updatedAt": "2026-08-29",
      "homepage": "https://example.com",
      "fallback": false,
      "installedByDefault": true,
      "engine": {
        "type": "vidking-direct",
        "endpoint": "cdn/sources-with-title",
        "priority": 0,
        "language": null,
        "qualityFilter": null
      }
    }
  ]
}
```

Accepted document shapes:

1. the object above (inline `extensions`, and/or `extensionLists` pointing at more files);
2. `{ "extensions": [ … ] }`;
3. a bare `[ … ]` array of entries.

A malformed entry is skipped rather than failing the whole index. Repository URLs are normalised —
a `github.com/…/blob/…` link becomes a `raw.githubusercontent.com` link, and a bare project link
falls back to `main/extensions/index.json`.

### Engines

| `engine.type` | Backed by | Required fields |
| --- | --- | --- |
| `vidking-direct` | `VidkingDirectProvider` | `endpoint`; optional `language`, `qualityFilter`, `priority` |
| `vidking-webview` | `WebEmbedResolver` with the built-in Vidking page (slow compatibility resolver) | none |
| `web-embed` | `WebEmbedResolver` (hidden WebView that records the player's media requests) | `movieUrl` and/or `tvUrl` (https templates using `{tmdbId}`, `{imdbId}`, `{season}`, `{episode}`); optional `priority` |
| `anikoto` | `AnikotoProvider` (site search, MAL-id check, megaplay embeds via `MegaplayExtractor`) | `endpoint`: the site origin (`https://…`) |
| `reanime` | `ReAnimeProvider` (megaplay by AniList id; the site is the Referer) | `endpoint`: the site origin |
| `animepahe` | `AnimePaheProvider` (Cloudflare cleared in a hidden WebView by `CloudflareClearance`, kwik packed-script unpacking) | `endpoint`: the site origin |
| `stremio` | `StremioAddonProvider` (the Stremio add-on protocol over HTTPS) | `endpoint`: the add-on's base URL, i.e. its manifest URL without `/manifest.json` (a configured add-on's URL includes its settings, in the path or a query); optional `resources`: `["stream", "subtitles"]`, what to use it for (streams when left out) |

The three anime engines resolve only titles that `AnimeEpisodeMapper` can map to an AniList
episode (ani.zip by TMDB id, then AniList sequels, matched by TVDB season/episode or air date);
everything else returns no servers. Each returns sub and dub streams when the site has them.

`web-embed` entries should be published with `"fallback": true`: they load third-party pages in an
off-screen browser, which is slow, so they run only when the direct routes return nothing or every
direct link fails to play. They depend on undocumented pages that change without notice, which is
why they live in the catalog (status `3`, Beta, until proven) rather than in code.

Anything else parses but is listed as **Unsupported** and cannot be installed, which is how the
catalog stays forward-compatible: publishing an entry for a future engine does not break old builds.
`apiVersion` above `EXTENSION_API_VERSION` is gated the same way.

### Ranking

`MarketplaceRanker` blends publisher signals with local evidence:

- `installs` (log-scaled) and `rating` when the publisher reports them;
- `status`, as a multiplier — a source flagged **down** sinks below a healthy one (in the official
  repository `status: 0` means retired, and the entry is dropped before ranking);
- `engine.priority` as curation order, so a repository that publishes **no** telemetry still ranks
  sensibly. The official repository publishes no install counts, because the app collects none;
- the device's own success rate per extension, recorded by `StreamingRepositoryImpl` on every
  resolve and decayed so recent behaviour dominates.

Trending additionally weights `installsLast7Days` and how recently the entry was updated.

### Stremio add-ons

The `stremio` engine speaks the public
[Stremio add-on protocol](https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/protocol.md):
it reads `{base}/manifest.json` once for the content types and id prefixes, then asks
`{base}/stream/movie/{imdbId}.json` or `{base}/stream/series/{imdbId}:{season}:{episode}.json`
(or `tmdb:` ids when the add-on lists that prefix). Only streams with a direct `url` are used, with
the add-on's `behaviorHints.proxyHeaders.request` headers and any `subtitles`. Headers that govern the
transfer itself (`Range`, `Host`, ...) and ones that are not plain text are dropped. A manifest that
can't be read is assumed to serve everything by IMDb id for that search, and is read again next time. Torrent (`infoHash`),
YouTube and external-link streams are skipped: there is no torrent engine, and debrid services need
user API keys, which the app doesn't ask for.

Add-ons often list one release several times, once per file host, and some of those links are dead
when they are handed out (expired signed URLs, hosts asking for a captcha, redirects to a 404). The
engine groups mirrors by release name and size, then keeps the first mirror per release that answers
a 16-byte range request with video bytes (or `#EXTM3U` for HLS), checking releases in parallel within
8 s. Without this the player fails over through dead links one by one.

One exception: links on the add-on's own server, for add-ons that are not in the official catalog, are
listed unchecked. Opening such a link makes the add-on fetch the file, on the viewer's own account
when it is set up with one, so checking thirty of them would start thirty fetches. The player still
checks the one it picks and moves on when it is dead.

An add-on whose manifest lists the `subtitles` resource is asked for those too, at
`{base}/subtitles/{movie|series}/{id}.json` (`AddonSubtitleRepository`), and they appear beside
OpenSubtitles and SubSource under the add-on's name. One that serves only subtitles never takes part
in the search for streams.

Add-ons name streams however they like (host tags, emoji, scene file names), so
`StremioStreamLabels` rebuilds each name from what it says, in a fixed order:
`1080p · BluRay · HEVC 10-bit · Hindi + English · 1.98 GB`. Streams that say too little get a
cleaned-up remainder of their own text first (`kisskh`, `Source 2 · Dubbed`).

A Stremio `manifest.json` link (or a `stremio://` link, or an add-on's `/configure` page link) pasted
into **Add repository** becomes a one-entry repository: `ExtensionIndexParser` maps the manifest to
an entry, installed right away when it serves streams or subtitles and doesn't require configuring
first. A link to this device or the home network (`localhost`, `.local`, private IPv4) stays on plain
`http`; every other link is moved to `https`. Its
`versionCode` comes from the add-on's semver, so a new add-on version shows as an update.

Add-ons listed in the official catalog were checked to return direct streams without an account
or key for a movie and an episode when they were added (status `3`, Beta). Public add-on hosts move
often; when one stops answering, retire it with status `0`.

## Runtime

Installed sources are ranked by the user (Marketplace > Installed, arrows on each source), falling
back to `engine.priority` for anything not ranked yet; a provider's priority at resolve time is its
position in that order. In the default "All at once" search mode every source runs together and
streams are sorted by quality with the order breaking ties; in "In my order" sources run one at a
time from the top and the search stops at the first that finds streams.

`ExtensionProviderRegistry` turns installed + enabled manifests into `StreamProvider`s at resolve
time, so adding a source is a data change in an index — no Dagger module edit, no app release.
Provider ids are unchanged (`vidking-<extension id>`), so saved server preferences and existing
download records keep working, and the pre-marketplace on/off state is migrated on first launch.

For the official repository the APK's bundled copy is reconciled with the fetched one per entry:
the higher `versionCode` wins and entries only the APK knows are kept, so a new build's sources work
before the published index catches up. To retire a bundled entry, publish it with a higher
`versionCode`.

## Contributing to the official catalog

Step-by-step instructions, catalog rules and the review checklist are in
[`extensions/README.md`](../extensions/README.md).

## Publishing a repository

1. Host a JSON document in one of the shapes above (GitHub raw is fine).
2. In the app: **Settings → Extension marketplace → Repositories → Add repository**.
3. Bump `versionCode` when an entry changes; installed users get an **Update** badge.
