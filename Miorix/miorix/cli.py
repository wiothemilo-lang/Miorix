from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

from .bypass import Blocked, BypassSession
from .config import config_path, database_path, load_config, save_config
from .downloader import download_chapter, download_series
from .importer import import_path
from .library import Library
from .server import serve
from .sources import build_sources, find_source


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(prog="miorix", description="Miorix manga and comics grabber")
    commands = parser.add_subparsers(dest="command", required=True)

    commands.add_parser("sources", help="list available sources")

    search = commands.add_parser("search", help="search a source")
    search.add_argument("query")
    search.add_argument("--source", default="mangadex")
    search.add_argument("--limit", type=int, default=20)

    download = commands.add_parser("download", help="download a series or one chapter")
    download.add_argument("series_id")
    download.add_argument("--source", default="mangadex")
    download.add_argument("--chapter", default="", help="download a single chapter id")
    download.add_argument("--language", default=None)
    download.add_argument("--last", type=int, default=0, help="only the last N chapters")
    download.add_argument("--all", action="store_true", help="every chapter")

    commands.add_parser("library", help="list the local catalogue")

    imports = commands.add_parser("import", help="import a CBZ or a JSON backup")
    imports.add_argument("path")

    web = commands.add_parser("serve", help="start the local reader")
    web.add_argument("--host", default="127.0.0.1")
    web.add_argument("--port", type=int, default=7878)

    settings = commands.add_parser("config", help="show or edit configuration")
    settings.add_argument("--init", action="store_true", help="write defaults to disk")
    settings.add_argument("--set", nargs=2, action="append", default=[], metavar=("KEY", "VALUE"))

    return parser


def _coerce(value: str) -> Any:
    try:
        return json.loads(value)
    except json.JSONDecodeError:
        return value


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    library: Library | None = None
    try:
        cfg = load_config()
        if args.command == "config":
            if args.init:
                save_config(cfg)
                print(f"config written: {config_path()}")
            for key, value in args.set:
                cfg[key] = _coerce(value)
            if args.set:
                save_config(cfg)
            if not args.init and not args.set:
                print(json.dumps(cfg, indent=2, ensure_ascii=False))
            return 0

        library = Library(database_path(cfg))
        net = BypassSession(cfg)
        sources = build_sources(net, cfg)

        if args.command == "sources":
            for source in sources:
                print(f"{source.id:16} {source.name}")
        elif args.command == "search":
            source = find_source(sources, args.source)
            for hit in source.search(args.query, args.limit):
                print(f"{hit.id}\t{hit.title}\t{hit.author}\t[{hit.source}]")
        elif args.command == "download":
            if args.last < 0:
                raise ValueError("--last must be zero or greater")
            source = find_source(sources, args.source)
            if args.chapter:
                hit = source.series(args.series_id)
                library.upsert_series(hit)
                chapter = next(
                    (c for c in source.chapters(hit.id, args.language or cfg["language"]) if c.id == args.chapter),
                    None,
                )
                if chapter is None:
                    print(f"chapter not found: {args.chapter}", file=sys.stderr)
                    return 1
                path = download_chapter(net, source, chapter, hit.title, cfg, library)
                print(path)
            else:
                hit = source.series(args.series_id)
                paths = download_series(net, source, hit, cfg, library, args.language, args.last or None)
                print(f"downloaded {len(paths)} chapter(s) for {hit.title}")
        elif args.command == "library":
            for row in library.list_series():
                print(
                    f"{row['id']}\t{row['title']}\t"
                    f"{row['downloaded_count']}/{row['chapter_count']} chapters\t[{row['source']}]"
                )
        elif args.command == "import":
            for hit in import_path(args.path, cfg, library):
                print(f"imported: {hit.title} [{hit.id}]")
        elif args.command == "serve":
            serve(cfg, library, args.host, args.port)
    except Exception as exc:
        print(f"miorix: {exc}", file=sys.stderr)
        return 1
    finally:
        if library is not None and args.command != "serve":
            library.close()
    return 0
