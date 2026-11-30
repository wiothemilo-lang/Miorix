from __future__ import annotations

import hashlib
import json
import zipfile
from pathlib import Path
from typing import Any

from .downloader import detect_extension, safe_name
from .library import Library
from .sources import Chapter, SearchHit


def _identity(value: str) -> str:
    digest = hashlib.sha1(value.encode("utf-8")).hexdigest()[:16]
    return digest


def import_cbz(path: Path, cfg: dict[str, Any], library: Library) -> SearchHit:
    path = path.expanduser().resolve()
    if not path.is_file():
        raise FileNotFoundError(path)
    title = path.stem
    series_id = "local:" + _identity(str(path))
    target = Path(cfg["download_dir"]).expanduser() / "Imported" / safe_name(title)
    if target.is_dir():
        for stale in target.iterdir():
            if stale.is_file():
                stale.unlink()
    else:
        target.mkdir(parents=True, exist_ok=True)
    count = 0
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            if info.is_dir() or info.filename.startswith("."):
                continue
            data = archive.read(info)
            extension = detect_extension(data)
            if extension is None:
                continue
            name = f"{count:04d}.{extension}"
            (target / name).write_bytes(data)
            count += 1
    if count == 0:
        raise ValueError(f"no images found in {path}")
    hit = SearchHit(id=series_id, title=title, source="local")
    chapter = Chapter(
        id=series_id + ":1",
        series_id=series_id,
        source="local",
        title="Imported archive",
        number=1.0,
    )
    library.upsert_series(hit)
    library.upsert_chapter(chapter)
    library.mark_downloaded(chapter.id, str(target), count)
    return hit


def import_backup(path: Path, library: Library) -> list[SearchHit]:
    path = path.expanduser().resolve()
    payload = json.loads(path.read_text(encoding="utf-8"))
    if isinstance(payload, dict):
        entries: list[Any] = []
        for key in ("manga", "series", "library", "items"):
            if isinstance(payload.get(key), list):
                entries = payload[key]
                break
    elif isinstance(payload, list):
        entries = payload
    else:
        raise ValueError("backup is not a list or an object with manga entries")
    hits: list[SearchHit] = []
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        title = str(entry.get("title") or entry.get("name") or "")
        if not title:
            continue
        key = str(entry.get("url") or entry.get("id") or title)
        source = str(entry.get("source") or "imported")
        hit = SearchHit(
            id=source + ":" + _identity(key),
            title=title,
            source=source,
            author=str(entry.get("author") or ""),
        )
        library.upsert_series(hit)
        hits.append(hit)
    return hits


def import_path(path: str, cfg: dict[str, Any], library: Library) -> list[SearchHit]:
    target = Path(path).expanduser()
    suffix = target.suffix.lower()
    if suffix in (".cbz", ".zip"):
        return [import_cbz(target, cfg, library)]
    if suffix == ".json":
        return import_backup(target, library)
    raise ValueError(f"unsupported import format: {suffix or 'none'}")
