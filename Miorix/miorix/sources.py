from __future__ import annotations

import json
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any
from urllib.parse import quote, urljoin

from bs4 import BeautifulSoup

from .bypass import BypassSession
from .config import sources_path


@dataclass
class SearchHit:
    id: str
    title: str
    source: str
    author: str = ""
    cover: str = ""
    summary: str = ""


@dataclass
class Chapter:
    id: str
    series_id: str
    source: str
    title: str
    number: float
    volume: str = ""
    language: str = ""
    group: str = ""


@dataclass
class Page:
    index: int
    url: str
    headers: dict[str, str] = field(default_factory=dict)


class MangaDexSource:
    """Public MangaDex API: search, feed, and at-home page server."""

    id = "mangadex"
    name = "MangaDex"
    api = "https://api.mangadex.org"
    covers = "https://uploads.mangadex.org/covers"

    def __init__(self, net: BypassSession):
        self.net = net

    def search(self, query: str, limit: int = 20) -> list[SearchHit]:
        data = self.net.get_json(
            f"{self.api}/manga",
            params={
                "title": query,
                "limit": limit,
                "includes[]": ["cover_art", "author"],
                "order[relevance]": "desc",
            },
        )
        return [self._hit(item) for item in data.get("data") or []]

    def _hit(self, item: dict[str, Any]) -> SearchHit:
        attrs = item.get("attributes") or {}
        titles = attrs.get("title") or {}
        title = titles.get("en") or next(iter(titles.values()), "Untitled")
        description = attrs.get("description") or {}
        summary = description.get("en") or next(iter(description.values()), "")
        cover = ""
        author = ""
        for rel in item.get("relationships") or []:
            rel_attrs = rel.get("attributes") or {}
            if rel.get("type") == "cover_art" and rel_attrs.get("fileName"):
                cover = f"{self.covers}/{item['id']}/{rel_attrs['fileName']}.256.jpg"
            elif rel.get("type") == "author" and not author:
                author = str(rel_attrs.get("name") or "")
        return SearchHit(
            id=str(item.get("id") or ""),
            title=str(title),
            source=self.id,
            author=author,
            cover=cover,
            summary=str(summary)[:600],
        )

    def series(self, series_id: str) -> SearchHit:
        data = self.net.get_json(
            f"{self.api}/manga/{series_id}",
            params={"includes[]": ["cover_art", "author"]},
        )
        return self._hit(data.get("data") or {})

    def chapters(self, series_id: str, language: str = "en") -> list[Chapter]:
        result: list[Chapter] = []
        offset = 0
        while True:
            data = self.net.get_json(
                f"{self.api}/manga/{series_id}/feed",
                params={
                    "translatedLanguage[]": [language],
                    "order[chapter]": "asc",
                    "limit": 500,
                    "offset": offset,
                    "includes[]": ["scanlation_group"],
                },
            )
            items = data.get("data") or []
            for item in items:
                attrs = item.get("attributes") or {}
                group = ""
                for rel in item.get("relationships") or []:
                    if rel.get("type") == "scanlation_group":
                        group = str((rel.get("attributes") or {}).get("name") or "")
                        break
                try:
                    number = float(attrs.get("chapter") or 0)
                except (TypeError, ValueError):
                    number = 0.0
                label = attrs.get("title") or f"Chapter {attrs.get('chapter') or '?'}"
                result.append(
                    Chapter(
                        id=str(item["id"]),
                        series_id=series_id,
                        source=self.id,
                        title=str(label),
                        number=number,
                        volume=str(attrs.get("volume") or ""),
                        language=str(attrs.get("translatedLanguage") or language),
                        group=group,
                    )
                )
            offset += len(items)
            if not items or offset >= int(data.get("total") or 0):
                break
        return result

    def pages(self, chapter_id: str, data_saver: bool = False) -> list[Page]:
        data = self.net.get_json(f"{self.api}/at-home/server/{chapter_id}")
        base = str(data.get("baseUrl") or "").rstrip("/")
        if not base:
            base = self.api
        chapter = data.get("chapter") or {}
        hashed = chapter.get("hash") or ""
        files = chapter.get("dataSaver" if data_saver else "data") or []
        mode = "data-saver" if data_saver else "data"
        return [
            Page(index=i, url=f"{base}/{mode}/{hashed}/{name}")
            for i, name in enumerate(files)
        ]


class GenericHtmlSource:
    """Selector-driven adapter for any site whose pages can be parsed as HTML."""

    def __init__(self, net: BypassSession, definition: dict[str, Any]):
        self.net = net
        self.definition = definition
        self.id = str(definition["id"])
        self.name = str(definition.get("name") or self.id)
        self.base = str(definition["base_url"]).rstrip("/")
        self.search_spec = definition.get("search") or {}
        self.chapter_spec = definition.get("chapters") or {}
        self.page_spec = definition.get("pages") or {}

    def _soup(self, url: str) -> BeautifulSoup:
        return BeautifulSoup(self.net.get_text(url), "html.parser")

    @staticmethod
    def _text(node: Any, selector: str) -> str:
        if not selector:
            return node.get_text(" ", strip=True)
        found = node.select_one(selector)
        return found.get_text(" ", strip=True) if found else ""

    @staticmethod
    def _attr(node: Any, selector: str, attribute: str) -> str:
        target = node if not selector else node.select_one(selector)
        if target is None:
            return ""
        return str(target.get(attribute) or "")

    @staticmethod
    def _select(soup: Any, selector: str) -> list[Any]:
        if not selector:
            return []
        return soup.select(selector)

    def search(self, query: str, limit: int = 20) -> list[SearchHit]:
        path = str(self.search_spec.get("path") or "").replace("{q}", quote(query))
        soup = self._soup(urljoin(self.base + "/", path.lstrip("/")))
        hits: list[SearchHit] = []
        for node in self._select(soup, str(self.search_spec.get("item") or ""))[:limit]:
            href = self._attr(node, str(self.search_spec.get("link") or ""), "href")
            if not href:
                continue
            cover = self._attr(node, str(self.search_spec.get("cover") or ""), "src")
            if cover:
                cover = urljoin(self.base + "/", cover)
            hits.append(
                SearchHit(
                    id=urljoin(self.base + "/", href),
                    title=self._text(node, str(self.search_spec.get("title") or "")),
                    source=self.id,
                    author=self._text(node, str(self.search_spec.get("author") or "")),
                    cover=cover,
                )
            )
        return hits

    def series(self, series_id: str) -> SearchHit:
        soup = self._soup(series_id)
        title_selector = str((self.chapter_spec.get("series") or {}).get("title") or "h1")
        cover_selector = str((self.chapter_spec.get("series") or {}).get("cover") or "")
        cover = self._attr(soup, cover_selector, "src") if cover_selector else ""
        if cover:
            cover = urljoin(series_id, cover)
        return SearchHit(
            id=series_id,
            title=self._text(soup, title_selector) or series_id.rsplit("/", 1)[-1],
            source=self.id,
            cover=cover,
        )

    def chapters(self, series_id: str, language: str = "en") -> list[Chapter]:
        soup = self._soup(series_id)
        result: list[Chapter] = []
        nodes = self._select(soup, str(self.chapter_spec.get("item") or ""))
        for position, node in enumerate(nodes):
            href = self._attr(node, str(self.chapter_spec.get("link") or ""), "href")
            if not href:
                continue
            raw = self._attr(node, "", str(self.chapter_spec.get("number_attr") or "")) or self._text(
                node, str(self.chapter_spec.get("title") or "")
            )
            digits = "".join(ch for ch in raw if ch.isdigit() or ch == ".")
            try:
                number = float(digits.strip(".")) if digits.strip(".") else float(position + 1)
            except ValueError:
                number = float(position + 1)
            result.append(
                Chapter(
                    id=urljoin(series_id, href),
                    series_id=series_id,
                    source=self.id,
                    title=self._text(node, str(self.chapter_spec.get("title") or "")) or f"Chapter {number:g}",
                    number=number,
                    language=language,
                )
            )
        return result

    def pages(self, chapter_id: str, data_saver: bool = False) -> list[Page]:
        soup = self._soup(chapter_id)
        attribute = str(self.page_spec.get("image_attr") or "src")
        nodes = self._select(soup, str(self.page_spec.get("item") or ""))
        pages: list[Page] = []
        for index, node in enumerate(nodes):
            url = str(node.get(attribute) or "")
            if not url:
                for candidate in ("data-src", "data-original", "src"):
                    if node.get(candidate):
                        url = str(node.get(candidate))
                        break
            if not url:
                continue
            pages.append(
                Page(
                    index=index,
                    url=urljoin(chapter_id, url),
                    headers={"Referer": chapter_id},
                )
            )
        return pages


def build_sources(net: BypassSession, cfg: dict[str, Any]) -> list[Any]:
    sources: list[Any] = [MangaDexSource(net)]
    path = sources_path(cfg)
    if path.is_file():
        definitions = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(definitions, dict):
            seen = {source.id for source in sources}
            for definition in definitions.values():
                if not isinstance(definition, dict):
                    continue
                source_id = str(definition.get("id") or "")
                if not source_id or not definition.get("base_url") or source_id in seen:
                    continue
                seen.add(source_id)
                sources.append(GenericHtmlSource(net, definition))
    return sources


def find_source(sources: list[Any], source_id: str) -> Any:
    for source in sources:
        if source.id == source_id:
            return source
    raise KeyError(f"unknown source: {source_id}")
