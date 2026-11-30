from __future__ import annotations

import re
import zipfile
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from typing import Any

from .bypass import BypassSession
from .library import Library
from .sources import Chapter, Page, SearchHit

IMAGE_EXTENSIONS = {
    b"\xff\xd8\xff": "jpg",
    b"\x89PNG\r\n\x1a\n": "png",
    b"GIF87a": "gif",
    b"GIF89a": "gif",
    b"RIFF": "webp",
    b"BM": "bmp",
    b"\x00\x00\x01\x00": "ico",
}


def safe_name(value: str) -> str:
    cleaned = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", value)
    cleaned = re.sub(r"\s+", " ", cleaned).strip().strip(".")
    return cleaned[:120] or "untitled"


def detect_extension(data: bytes) -> str | None:
    for signature, extension in IMAGE_EXTENSIONS.items():
        if data.startswith(signature):
            return extension
    if data[4:8] == b"ftyp":
        return "webp"
    return None


def chapter_folder(root: Path, title: str, chapter: Chapter) -> Path:
    label = f"{chapter.number:07.1f}_{safe_name(chapter.title)}"
    return root / safe_name(title) / label


def fetch_page(net: BypassSession, page: Page, destination: Path) -> Path:
    data = net.get_bytes(page.url, headers=page.headers)
    extension = detect_extension(data)
    if extension is None:
        raise ValueError(f"page {page.index} is not a recognised image")
    target = destination.with_suffix(f".{extension}")
    partial = target.with_suffix(target.suffix + ".part")
    partial.write_bytes(data)
    partial.replace(target)
    return target


def download_chapter(
    net: BypassSession,
    source: Any,
    chapter: Chapter,
    series_title: str,
    cfg: dict[str, Any],
    library: Library,
) -> Path:
    pages = source.pages(chapter.id, bool(cfg.get("data_saver")))
    if not pages:
        raise ValueError(f"no pages found for chapter {chapter.id}")
    folder = chapter_folder(download_root(cfg), series_title, chapter)
    folder.mkdir(parents=True, exist_ok=True)
    library.upsert_chapter(chapter)
    workers = max(1, min(32, int(cfg.get("concurrency") or 4)))
    with ThreadPoolExecutor(max_workers=workers) as pool:
        futures = [
            pool.submit(fetch_page, net, page, folder / f"{page.index:04d}")
            for page in pages
        ]
        saved: list[Path] = []
        for future in as_completed(futures):
            saved.append(future.result())
    saved.sort()
    cbz = folder.with_suffix(".cbz")
    with zipfile.ZipFile(cbz, "w", zipfile.ZIP_DEFLATED) as archive:
        for image in saved:
            archive.write(image, image.name)
    library.mark_downloaded(chapter.id, str(folder), len(saved))
    return cbz


def download_series(
    net: BypassSession,
    source: Any,
    hit: SearchHit,
    cfg: dict[str, Any],
    library: Library,
    language: str | None = None,
    limit: int | None = None,
) -> list[Path]:
    library.upsert_series(hit)
    chapters = source.chapters(hit.id, language or str(cfg["language"]))
    selected = chapters[-limit:] if limit else chapters
    shipped: list[Path] = []
    for chapter in selected:
        row = library.get_chapter(chapter.id)
        if row and row.get("downloaded") and Path(row.get("path") or "").is_dir():
            continue
        shipped.append(download_chapter(net, source, chapter, hit.title, cfg, library))
    return shipped


def download_root(cfg: dict[str, Any]) -> Path:
    return Path(cfg["download_dir"]).expanduser()
