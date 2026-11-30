from __future__ import annotations

import copy
import json
import os
from pathlib import Path
from typing import Any

APP_NAME = "Miorix"

USER_AGENTS: list[str] = [
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/123.0.0.0 Safari/537.36 Edg/123.0.0.0",
    "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36",
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Mobile/15E148 Safari/604.1",
]

DEFAULTS: dict[str, Any] = {
    "download_dir": str(Path.home() / "Miorix Library"),
    "database": "",
    "proxies": [],
    "doh_provider": "https://cloudflare-dns.com/dns-query",
    "flaresolverr_url": "",
    "mirrors": {},
    "user_agents": USER_AGENTS,
    "concurrency": 8,
    "timeout": 20,
    "delay": 0.15,
    "language": "en",
    "data_saver": False,
    "sources_file": "",
}


def app_dir() -> Path:
    override = os.environ.get("MIORIX_HOME")
    if override:
        return Path(override).expanduser()
    if os.name == "nt":
        base = Path(os.environ.get("APPDATA") or (Path.home() / "AppData" / "Roaming"))
    else:
        base = Path(os.environ.get("XDG_CONFIG_HOME") or (Path.home() / ".config"))
    return base / APP_NAME


def config_path() -> Path:
    return app_dir() / "config.json"


def load_config() -> dict[str, Any]:
    cfg = copy.deepcopy(DEFAULTS)
    path = config_path()
    if path.is_file():
        raw = json.loads(path.read_text(encoding="utf-8"))
        if isinstance(raw, dict):
            cfg.update(raw)
    return cfg


def save_config(cfg: dict[str, Any]) -> None:
    directory = app_dir()
    directory.mkdir(parents=True, exist_ok=True)
    target = config_path()
    temporary = target.with_name(target.name + ".tmp")
    temporary.write_text(
        json.dumps(cfg, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    os.replace(temporary, target)


def database_path(cfg: dict[str, Any]) -> Path:
    return Path(cfg["database"]).expanduser() if cfg.get("database") else app_dir() / "library.db"


def sources_path(cfg: dict[str, Any]) -> Path:
    return Path(cfg["sources_file"]).expanduser() if cfg.get("sources_file") else app_dir() / "sources.json"


def download_root(cfg: dict[str, Any]) -> Path:
    return Path(cfg["download_dir"]).expanduser()
