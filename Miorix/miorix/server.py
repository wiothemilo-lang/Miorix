from __future__ import annotations

import json
import mimetypes
from functools import partial
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import quote, unquote, urlparse

from .config import download_root
from .library import Library

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".avif"}

READER_HTML = r"""<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Miorix Reader</title>
<style>
:root { color-scheme: dark; --bg:#0d0f12; --panel:#151920; --line:#262c36; --ink:#e8ebf0; --dim:#8b94a4; --hot:#ff5c8a; }
* { box-sizing:border-box }
body { margin:0; background:var(--bg); color:var(--ink); font:14px/1.5 system-ui,-apple-system,"Segoe UI",sans-serif; display:flex; height:100vh; overflow:hidden }
aside { width:290px; flex:none; background:var(--panel); border-right:1px solid var(--line); display:flex; flex-direction:column }
h1 { margin:0; padding:18px 20px 12px; font-size:18px; letter-spacing:.14em; text-transform:uppercase }
h1 span { color:var(--hot) }
#series, #chapters { overflow:auto; padding:0 10px 12px }
#chapters { flex:1 }
button { display:block; width:100%; text-align:left; border:0; border-radius:7px; background:transparent; color:var(--ink); padding:9px 11px; cursor:pointer; font:inherit }
button:hover { background:#202632 }
button.active { background:#2a1d27; color:#ffd7e4 }
.label { padding:12px 12px 5px; font-size:11px; letter-spacing:.16em; color:var(--dim); text-transform:uppercase }
main { flex:1; overflow:auto; scroll-behavior:smooth; position:relative }
#pages { width:min(100%, 1100px); margin:0 auto; padding:22px }
#pages img { display:block; width:100%; height:auto; margin:0 auto 6px; background:#111 }
#empty { padding:60px 20px; text-align:center; color:var(--dim) }
#bar { position:fixed; right:18px; bottom:18px; background:#000b; border:1px solid var(--line); border-radius:99px; padding:8px 14px; color:var(--dim); font-size:12px; backdrop-filter:blur(8px) }
</style>
</head>
<body>
<aside>
  <h1>miori<span>x</span></h1>
  <div class="label">Series</div>
  <div id="series"></div>
  <div class="label">Chapters</div>
  <div id="chapters"></div>
</aside>
<main id="main"><div id="pages"><div id="empty">pick a series on the left</div></div></main>
<div id="bar">← → to move · scroll to read</div>
<script>
const $ = (s) => document.querySelector(s);
let currentChapter = null;
let unlocking = true;

async function api(path) {
  const r = await fetch(path);
  if (!r.ok) throw new Error(await r.text());
  return r.json();
}

async function loadSeries() {
  const rows = await api('/api/series');
  const host = $('#series');
  host.innerHTML = '';
  if (!rows.length) { host.textContent = 'library empty'; return; }
  for (const s of rows) {
    const b = document.createElement('button');
    b.textContent = `${s.title}  ·  ${s.downloaded_count}/${s.chapter_count}`;
    b.onclick = () => loadChapters(s.id, b);
    host.appendChild(b);
  }
}

async function loadChapters(id, button) {
  document.querySelectorAll('#series button').forEach(b => b.classList.remove('active'));
  button.classList.add('active');
  const rows = await api('/api/series/' + encodeURIComponent(id) + '/chapters');
  const host = $('#chapters');
  host.innerHTML = '';
  for (const c of rows) {
    const b = document.createElement('button');
    b.textContent = `${c.number:g} — ${c.title}${c.downloaded ? '' : ' (not downloaded)'}${c.read ? ' ✓' : ''}`;
    b.onclick = () => openChapter(c, b);
    host.appendChild(b);
  }
}

async function openChapter(chapter, button) {
  document.querySelectorAll('#chapters button').forEach(b => b.classList.remove('active'));
  button.classList.add('active');
  if (!chapter.downloaded) return;
  const data = await api('/api/chapter/' + encodeURIComponent(chapter.id));
  currentChapter = chapter.id;
  unlocking = true;
  const host = $('#pages');
  host.innerHTML = '';
  for (const url of data.pages) {
    const img = document.createElement('img');
    img.loading = 'lazy';
    img.src = url;
    host.appendChild(img);
  }
  $('#main').scrollTop = 0;
  $('#bar').textContent = `${data.pages.length} pages · ← → to move`;
}

document.addEventListener('keydown', (e) => {
  if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
  e.preventDefault();
  $('#main').scrollBy({ top: e.key === 'ArrowRight' ? innerHeight * 0.9 : -innerHeight * 0.9, behavior: 'smooth' });
});

$('#main').addEventListener('scroll', () => {
  if (!currentChapter || !unlocking) return;
  const m = $('#main');
  if (m.scrollTop + m.clientHeight >= m.scrollHeight - 400) {
    unlocking = false;
    fetch('/api/read/' + encodeURIComponent(currentChapter), { method: 'POST' });
    $('#bar').textContent = 'marked read';
  }
});

loadSeries().catch(e => { $('#empty').textContent = String(e); });
</script>
</body>
</html>
"""


class ReaderHandler(BaseHTTPRequestHandler):
    server_version = "Miorix/1.0"

    def __init__(self, *args: Any, library: Library | None = None, root: Path | None = None, **kwargs: Any):
        self.library = library
        self.root = root.resolve() if root else None
        super().__init__(*args, **kwargs)

    def _send(self, body: bytes, content_type: str, status: int = 200) -> None:
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _json(self, payload: Any, status: int = 200) -> None:
        self._send(
            json.dumps(payload, ensure_ascii=False).encode("utf-8"),
            "application/json; charset=utf-8",
            status,
        )

    def _file(self, relative: str) -> None:
        if self.root is None:
            self._json({"error": "no library root"}, 500)
            return
        target = (self.root / unquote(relative)).resolve()
        if target != self.root and self.root not in target.parents:
            self._json({"error": "forbidden"}, 403)
            return
        if not target.is_file():
            self._json({"error": "not found"}, 404)
            return
        content_type = mimetypes.guess_type(target.name)[0] or "application/octet-stream"
        self._send(target.read_bytes(), content_type)

    def _chapter_pages(self, row: dict[str, Any] | None) -> list[str]:
        if not row or not row.get("path"):
            return []
        folder = Path(row["path"])
        if not folder.is_dir():
            return []
        images = [
            image for image in sorted(folder.iterdir())
            if image.suffix.lower() in IMAGE_SUFFIXES
        ]
        if self.root is None:
            return []
        urls: list[str] = []
        for image in images:
            try:
                relative = image.resolve().relative_to(self.root)
            except ValueError:
                continue
            urls.append("/library/" + quote(str(relative).replace("\\", "/")))
        return urls

    def do_GET(self) -> None:
        path = urlparse(self.path).path
        if self.library is None:
            self._json({"error": "library not ready"}, 500)
            return
        if path == "/":
            self._send(READER_HTML.encode("utf-8"), "text/html; charset=utf-8")
        elif path == "/api/series":
            self._json(self.library.list_series())
        elif path.startswith("/api/series/"):
            rest = path[len("/api/series/"):]
            if rest.endswith("/chapters"):
                rest = rest[:-len("/chapters")]
            self._json(self.library.list_chapters(unquote(rest)))
        elif path.startswith("/api/chapter/"):
            chapter_id = unquote(path[len("/api/chapter/"):])
            row = self.library.get_chapter(chapter_id)
            self._json({"chapter": row, "pages": self._chapter_pages(row)})
        elif path.startswith("/library/"):
            self._file(path[len("/library/"):])
        elif path == "/favicon.ico":
            self.send_response(204)
            self.end_headers()
        else:
            self._json({"error": "not found"}, 404)

    def do_POST(self) -> None:
        path = urlparse(self.path).path
        if self.library is None:
            self._json({"error": "library not ready"}, 500)
            return
        if path.startswith("/api/read/"):
            self.library.mark_read(unquote(path[len("/api/read/"):]))
            self._json({"ok": True})
        else:
            self._json({"error": "not found"}, 404)

    def log_message(self, fmt: str, *args: Any) -> None:
        pass


def serve(cfg: dict[str, Any], library: Library, host: str = "127.0.0.1", port: int = 7878) -> None:
    handler = partial(ReaderHandler, library=library, root=download_root(cfg))
    server = ThreadingHTTPServer((host, port), handler)
    print(f"Miorix reader: http://{host}:{port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
