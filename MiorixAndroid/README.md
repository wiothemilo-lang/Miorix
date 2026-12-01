# Miorix Android

Download the latest signed APK: [Miorix v1.0.3](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.3/Miorix-v1.0.3.apk). The in-app updater checks GitHub releases and verifies the SHA-256 digest before install.

Native Android client for the Miorix stack. Kotlin, Jetpack Compose, OkHttp.
No root, no Xposed, no system partition writes. Everything lands in the app's
private storage (`filesDir`), so it runs on a stock phone.

## Design

The UI uses a bench-dark system: charcoal `#0B0D0E`, panel `#121516`, ember
`#FF6B35`, acid `#C8FF5A`. Square-ish cards, hairline borders, tracked uppercase
labels, and a custom three-tab rail replace stock Material navigation. The
launcher icon is an adaptive ember tile with three dark eyes and a bench line.
Stealth mode swaps the launcher alias to "Device Care" and sets `FLAG_SECURE`.

## Build

Open this folder in Android Studio (Hedgehog or newer) and let Gradle sync.
If the wrapper jar is missing, run `gradle wrapper --gradle-version 8.7` once
from a terminal with Gradle installed, then sync. Build the `app` module and
install the APK.

Requirements: Android SDK 35, JDK 17, Kotlin 1.9.24, AGP 8.6.1.

## What ships

- **Search / library / settings** tabs plus a chapter detail screen and a local reader.
- **MangaDex** adapter over the public API: search, feed, at-home page server.
- **Generic HTML source** driven by `sources.json`, parsed with jsoup.
- **Bypass chain**: DNS-over-HTTPS resolver, in-app HTTP/SOCKS proxy, mirror
  substitution, cloudscraper-style challenge detection, and optional FlareSolverr.
- **Downloads**: concurrent page fetch with image sniffing, numbered images on
  disk, SQLite-free JSON catalogue, mark-as-read on open.

## Bypass settings

Settings tab exposes:

| Field | Effect |
|---|---|
| Proxy host / port / type | Routes OkHttp through your HTTP or SOCKS proxy. |
| DNS-over-HTTPS URL | Resolves hosts through DoH instead of the carrier DNS. |
| FlareSolverr URL | Optional remote solver for JS challenge pages. |
| Mirrors | Set in `sources.json` config through the app's config file; host replacement preserves path and query. |
| Chapter language | Passed to the source feed. |
| Data saver | Uses smaller page variants where the source offers them. |

No root is involved: Android's standard network stack plus OkHttp does the work.

## Adding a source

Paste a JSON object into the **Sources JSON** field in Settings and tap
**Save sources**. Shape matches `sources.example.json`:

```json
{
  "my-site": {
    "id": "my-site",
    "name": "My Site",
    "baseUrl": "https://example.org",
    "search": {
      "path": "/search?q={q}",
      "item": ".search-result",
      "title": "a.result-title",
      "link": "a.result-title",
      "cover": "img.cover",
      "author": ".author"
    },
    "chapters": {
      "item": "ul.chapter-list li",
      "title": "a",
      "link": "a",
      "numberAttr": "data-chapter",
      "series": { "title": "h1.title", "cover": "img.cover" }
    },
    "pages": {
      "item": ".reader-container img",
      "imageAttr": "data-src"
    }
  }
}
```

Relative links resolve against the page they came from. Image attrs fall back
through `data-src`, `data-original`, then `src`.

## On licensed apps

The client ships with public and user-defined sources. Point a source profile at
an endpoint you control or are authorised to use. I'm not wiring a bypass into a
licensed app's account checks or DRM — that lock isn't mine to pick. Everything
else on the bench is yours.

## Raw pages from the Manga UP app

Two Frida variants live in [`../tools/frida-mangaup`](../tools/frida-mangaup/README.md): a no-root build that
embeds `frida-gadget` in a re-signed APK, and a root build that runs `frida-server`. Both capture
the page URLs the app itself received, save WebP pages, and pack a CBZ. Each variant has its own
guide and risk notes.

## Layout

```text
app/src/main/java/com/miorix/app/
├── MainActivity.kt          UI, navigation, reader
├── MainViewModel.kt         state and actions
├── data/
│   ├── Config.kt            config + source definitions
│   ├── Models.kt            serialisable models
│   ├── LibraryStore.kt      JSON catalogue
│   └── ChapterDownloader.kt concurrent fetch + image sniffing
└── network/
    ├── BypassClient.kt      DoH, proxy, mirrors, FlareSolverr, retries
    └── Sources.kt           MangaDex + jsoup adapters
```
