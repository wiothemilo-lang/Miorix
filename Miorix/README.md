# Miorix

A local manga and comics grabber with a built-in reader. It pulls from the MangaDex
public API, from any HTML source you describe with selectors, and from CBZ or JSON
backups exported by other readers. Chapters land on disk as numbered images plus a
CBZ, and the library is served to a keyboard-driven browser reader.

## Setup

```bash
cd Miorix
python -m pip install -r requirements.txt
python -m miorix config --init
```

Python 3.10 or newer. `cloudscraper` handles JavaScript-lite Cloudflare
challenges; without it the direct route still works.

## Commands

```bash
python -m miorix sources
python -m miorix search "vinland saga" --limit 10
python -m miorix download <series-id> --language en --last 5
python -m miorix download <series-id> --all
python -m miorix download <series-id> --chapter <chapter-id>
python -m miorix library
python -m miorix import ~/Downloads/collection.cbz
python -m miorix import ~/Downloads/tachiyomi-backup.json
python -m miorix serve --port 7878
```

Open `http://127.0.0.1:7878` for the reader. Left panel lists series and chapters;
click a downloaded chapter to load pages. Arrow keys page through, and reaching the
bottom marks the chapter read.

## Bypass chain

Every request goes through `BypassSession` in `miorix/bypass.py`:

1. DNS-over-HTTPS lookup for the target host. System DNS is compared with the
   DoH answer; a mismatch is recorded in `net.dns_warnings` and the request keeps
   moving through the remaining routes.
2. Direct request with a rotating user agent, rotating proxy (when configured),
   and a cloudscraper session.
3. FlareSolverr, when `flaresolverr_url` is set, for JavaScript challenges.
4. Mirror substitution from the `mirrors` map, with the original host's path and
   query preserved.

Block statuses (401, 403, 429, 503) and challenge markers in the response body
advance the chain. Three attempts per route, exponential-ish backoff.

## Configuration

`python -m miorix config --init` writes the defaults to `~/.config/Miorix/config.json`
(or `%APPDATA%/Miorix/config.json`). Override values with `--set`:

```bash
python -m miorix config --set proxies '["http://127.0.0.1:9050"]'
python -m miorix config --set flaresolverr_url '"http://127.0.0.1:8191"'
python -m miorix config --set concurrency 12
python -m miorix config --set mirrors '{"blocked.example":"mirror.example"}'
python -m miorix config --set doh_provider '"https://dns.google/dns-query"'
python -m miorix config --set data_saver true
python -m miorix config --set download_dir '"/mnt/manga"'
```

Values are parsed as JSON when possible, so strings need quotes. Set `MIORIX_HOME`
to move the whole config and database tree.

## Adding sources

Copy `sources.example.json` to `~/.config/Miorix/sources.json`, then add one object
per site. Every definition needs `id` and `base_url`. The three selector groups:

- `search`: `path` (use `{q}` for the query), `item`, `title`, `link`, `cover`, `author`.
- `chapters`: `item`, `title`, `link`, `number_attr`, plus `series.title` and `series.cover`.
- `pages`: `item` and `image_attr`. When `image_attr` is empty or missing on a node,
  the adapter falls back to `data-src`, `data-original`, then `src`.

Derive selectors from the site's DOM in browser devtools. The adapter resolves all
relative links against the page it came from and sends the chapter URL as `Referer`
on image requests.

## Layout

- `miorix/config.py` — config file, paths, defaults.
- `miorix/bypass.py` — routing, DNS check, proxy and mirror rotation.
- `miorix/sources.py` — MangaDex adapter and the selector-driven HTML adapter.
- `miorix/library.py` — SQLite catalogue.
- `miorix/downloader.py` — concurrent page fetch, image detection, CBZ packing.
- `miorix/importer.py` — CBZ and JSON backup import.
- `miorix/server.py` — local HTTP reader.
- `miorix/cli.py` — command line entry point.
