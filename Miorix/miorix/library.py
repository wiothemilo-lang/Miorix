from __future__ import annotations

import sqlite3
import threading
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

from .sources import Chapter, SearchHit

SCHEMA = """
CREATE TABLE IF NOT EXISTS series (
    id TEXT PRIMARY KEY,
    source TEXT NOT NULL,
    title TEXT NOT NULL,
    author TEXT NOT NULL DEFAULT '',
    cover TEXT NOT NULL DEFAULT '',
    summary TEXT NOT NULL DEFAULT '',
    favorite INTEGER NOT NULL DEFAULT 0,
    added_at TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS chapters (
    id TEXT PRIMARY KEY,
    series_id TEXT NOT NULL,
    source TEXT NOT NULL,
    title TEXT NOT NULL,
    number REAL NOT NULL DEFAULT 0,
    volume TEXT NOT NULL DEFAULT '',
    language TEXT NOT NULL DEFAULT '',
    group_name TEXT NOT NULL DEFAULT '',
    downloaded INTEGER NOT NULL DEFAULT 0,
    read INTEGER NOT NULL DEFAULT 0,
    path TEXT NOT NULL DEFAULT '',
    page_count INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS chapters_by_series ON chapters(series_id, number);
"""


class Library:
    """SQLite catalogue of series and downloaded chapters."""

    def __init__(self, db_path: Path):
        db_path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.RLock()
        self.conn = sqlite3.connect(db_path, check_same_thread=False)
        self.conn.row_factory = sqlite3.Row
        with self._lock:
            self.conn.executescript(SCHEMA)
            self.conn.commit()

    @staticmethod
    def _now() -> str:
        return datetime.now(timezone.utc).isoformat(timespec="seconds")

    def upsert_series(self, hit: SearchHit) -> None:
        with self._lock:
            self.conn.execute(
                """INSERT INTO series (id, source, title, author, cover, summary, added_at)
                   VALUES (?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                     title=excluded.title, author=excluded.author,
                     cover=excluded.cover, summary=excluded.summary""",
                (hit.id, hit.source, hit.title, hit.author, hit.cover, hit.summary, self._now()),
            )
            self.conn.commit()

    def upsert_chapter(self, chapter: Chapter) -> None:
        with self._lock:
            self.conn.execute(
                """INSERT INTO chapters
                   (id, series_id, source, title, number, volume, language, group_name)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                   ON CONFLICT(id) DO UPDATE SET
                     title=excluded.title, number=excluded.number,
                     volume=excluded.volume, language=excluded.language,
                     group_name=excluded.group_name""",
                (
                    chapter.id,
                    chapter.series_id,
                    chapter.source,
                    chapter.title,
                    chapter.number,
                    chapter.volume,
                    chapter.language,
                    chapter.group,
                ),
            )
            self.conn.commit()

    def get_series(self, series_id: str) -> dict[str, Any] | None:
        with self._lock:
            row = self.conn.execute("SELECT * FROM series WHERE id=?", (series_id,)).fetchone()
        return dict(row) if row else None

    def list_series(self) -> list[dict[str, Any]]:
        with self._lock:
            rows = self.conn.execute(
                """SELECT s.*,
                          (SELECT COUNT(*) FROM chapters c WHERE c.series_id=s.id) AS chapter_count,
                          (SELECT COUNT(*) FROM chapters d WHERE d.series_id=s.id AND d.downloaded=1) AS downloaded_count
                   FROM series s ORDER BY s.title COLLATE NOCASE"""
            ).fetchall()
        return [dict(row) for row in rows]

    def list_chapters(self, series_id: str) -> list[dict[str, Any]]:
        with self._lock:
            rows = self.conn.execute(
                "SELECT * FROM chapters WHERE series_id=? ORDER BY number, title",
                (series_id,),
            ).fetchall()
        return [dict(row) for row in rows]

    def get_chapter(self, chapter_id: str) -> dict[str, Any] | None:
        with self._lock:
            row = self.conn.execute("SELECT * FROM chapters WHERE id=?", (chapter_id,)).fetchone()
        return dict(row) if row else None

    def mark_downloaded(self, chapter_id: str, path: str, page_count: int) -> None:
        with self._lock:
            self.conn.execute(
                "UPDATE chapters SET downloaded=1, path=?, page_count=? WHERE id=?",
                (path, page_count, chapter_id),
            )
            self.conn.commit()

    def mark_read(self, chapter_id: str, read: bool = True) -> None:
        with self._lock:
            self.conn.execute(
                "UPDATE chapters SET read=? WHERE id=?", (int(read), chapter_id)
            )
            self.conn.commit()

    def set_favorite(self, series_id: str, value: bool) -> None:
        with self._lock:
            self.conn.execute(
                "UPDATE series SET favorite=? WHERE id=?", (int(value), series_id)
            )
            self.conn.commit()

    def delete_chapter(self, chapter_id: str) -> None:
        with self._lock:
            self.conn.execute("DELETE FROM chapters WHERE id=?", (chapter_id,))
            self.conn.commit()

    def close(self) -> None:
        with self._lock:
            self.conn.close()
