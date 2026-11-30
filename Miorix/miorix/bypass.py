from __future__ import annotations

import random
import socket
import threading
import time
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from typing import Any
from urllib.parse import urlparse, urlunparse

import requests

try:
    import cloudscraper
except ImportError:
    cloudscraper = None

CHALLENGE_MARKERS = (
    "<title>cf-browser-verification",
    "<title>just a moment",
    "<title>attention required",
    "cf-browser-verification",
)
BLOCK_STATUS = {401, 403, 429, 503}
DNS_TTL = 300.0
MIRROR_COOLDOWN = 60.0


class Blocked(Exception):
    """Every route in the bypass chain failed for a URL."""


class BypassSession:
    """Request layer that rotates identity, routes around blocks, and verifies DNS."""

    def __init__(self, cfg: dict[str, Any]):
        self.cfg = cfg
        self._local = threading.local()
        self._lock = threading.RLock()
        self._proxy_cursor = 0
        self._dns_cache: dict[str, tuple[float, list[str]]] = {}
        self._dns_check_cache: dict[str, tuple[float, bool]] = {}
        self._mirror_down: dict[str, float] = {}
        self.last_route = ""
        self.dns_warnings: list[str] = []

    def _scraper(self):
        session = getattr(self._local, "scraper", None)
        if session is None:
            if cloudscraper is not None:
                session = cloudscraper.create_scraper(
                    browser={"browser": "chrome", "platform": "windows", "desktop": True}
                )
            else:
                session = requests.Session()
            self._local.scraper = session
        return session

    def _plain(self) -> requests.Session:
        session = getattr(self._local, "plain", None)
        if session is None:
            session = requests.Session()
            self._local.plain = session
        return session

    def _headers(self) -> dict[str, str]:
        return {
            "User-Agent": random.choice(self.cfg["user_agents"]),
            "Accept": "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
            "Accept-Language": f"{self.cfg['language']},en;q=0.8",
            "Sec-Fetch-Dest": "document",
            "Sec-Fetch-Mode": "navigate",
            "Upgrade-Insecure-Requests": "1",
        }

    def _proxy(self) -> dict[str, str] | None:
        proxies = self.cfg.get("proxies") or []
        if not proxies:
            return None
        with self._lock:
            proxy = proxies[self._proxy_cursor % len(proxies)]
            self._proxy_cursor = (self._proxy_cursor + 1) % len(proxies)
        return {"http": proxy, "https": proxy}

    def dns_records(self, host: str) -> list[str]:
        now = time.monotonic()
        with self._lock:
            cached = self._dns_cache.get(host)
            if cached and now - cached[0] < DNS_TTL:
                return cached[1]
        providers = [self.cfg["doh_provider"]]
        providers.extend(
            p for p in (
                "https://dns.google/dns-query",
                "https://dns.cloudflare.com/dns-query",
            ) if p not in providers
        )
        records: list[str] = []
        for provider in providers:
            try:
                response = self._plain().get(
                    provider,
                    params={"name": host, "type": "A"},
                    headers={"accept": "application/dns-json"},
                    timeout=self.cfg["timeout"],
                )
                answers = response.json().get("Answer") or []
                records = [
                    str(item["data"])
                    for item in answers
                    if item.get("type") == 1 and item.get("data")
                ]
                if records:
                    break
            except Exception:
                continue
        with self._lock:
            if records:
                self._dns_cache[host] = (now, records)
            else:
                self._dns_cache.pop(host, None)
        return records

    def check_dns(self, url: str) -> bool:
        host = urlparse(url).hostname
        if not host:
            return False
        now = time.monotonic()
        with self._lock:
            cached = self._dns_check_cache.get(host)
            if cached and now - cached[0] < DNS_TTL:
                return cached[1]
        doh = set(self.dns_records(host))
        if not doh:
            return False
        try:
            local = set(socket.gethostbyname_ex(host)[2])
        except OSError:
            result = True
        else:
            result = local.isdisjoint(doh)
            if result:
                message = f"DNS mismatch for {host}: local={sorted(local)} doh={sorted(doh)}"
                with self._lock:
                    if message not in self.dns_warnings:
                        self.dns_warnings.append(message)
        with self._lock:
            self._dns_check_cache[host] = (now, result)
        return result

    def mirror_for(self, url: str) -> tuple[str, str] | None:
        parsed = urlparse(url)
        host = parsed.hostname or ""
        for original, replacement in (self.cfg.get("mirrors") or {}).items():
            if host == original or host.endswith("." + original):
                with self._lock:
                    if time.monotonic() < self._mirror_down.get(original, 0):
                        continue
                netloc = replacement
                if parsed.port:
                    netloc = f"{netloc}:{parsed.port}"
                if parsed.username:
                    netloc = f"{parsed.username}@{netloc}"
                return original, urlunparse(parsed._replace(netloc=netloc))
        return None

    def _direct(self, method: str, url: str, **kwargs: Any) -> requests.Response:
        headers = dict(self._headers())
        headers.update(kwargs.pop("headers", None) or {})
        return self._scraper().request(
            method,
            url,
            headers=headers,
            proxies=self._proxy(),
            timeout=self.cfg["timeout"],
            allow_redirects=True,
            **kwargs,
        )

    def _flaresolverr(self, url: str, headers: dict[str, str]) -> requests.Response | None:
        base = str(self.cfg.get("flaresolverr_url") or "").rstrip("/")
        if not base:
            return None
        response = self._plain().post(
            base + "/v1",
            json={
                "cmd": "request.get",
                "url": url,
                "maxTimeout": 60000,
                "headers": headers,
            },
            timeout=90,
        )
        payload = response.json()
        if payload.get("status") != "ok":
            return None
        solution = payload.get("solution") or {}
        result = requests.Response()
        result.status_code = int(solution.get("status") or 200)
        result._content = str(solution.get("response") or "").encode("utf-8", "replace")
        result.url = url
        result.headers["Content-Type"] = str(solution.get("contentType") or "text/html")
        return result

    def _challenged(self, response: requests.Response) -> bool:
        if response.status_code in BLOCK_STATUS:
            return True
        head = response.content[:8000].decode("utf-8", "ignore").lower()
        return any(marker in head for marker in CHALLENGE_MARKERS)

    def _retry_wait(self, response: requests.Response | None, attempt: int) -> float:
        wait = 0.4 * (attempt + 1) + random.uniform(0.0, 0.25)
        if response is not None:
            value = response.headers.get("Retry-After")
            if value:
                try:
                    wait = max(wait, float(value))
                except ValueError:
                    try:
                        when = parsedate_to_datetime(value)
                        if when.tzinfo is None:
                            when = when.replace(tzinfo=timezone.utc)
                        seconds = (when - datetime.now(timezone.utc)).total_seconds()
                        wait = max(wait, max(0.0, seconds))
                    except (TypeError, ValueError):
                        pass
        return min(wait, 15.0)

    def _pause(self) -> None:
        delay = float(self.cfg.get("delay") or 0)
        if delay > 0:
            time.sleep(delay)

    def request(self, method: str, url: str, **kwargs: Any) -> requests.Response:
        self.check_dns(url)
        headers = dict(self._headers())
        headers.update(kwargs.pop("headers", None) or {})
        direct_kwargs = dict(kwargs)
        direct_kwargs["headers"] = headers
        if method.upper() == "GET" and kwargs.get("params"):
            flare_url = requests.Request("GET", url, params=kwargs["params"]).prepare().url or url
        else:
            flare_url = url
        routes: list[tuple[str, Any]] = [("direct", lambda: self._direct(method, url, **direct_kwargs))]
        if self.cfg.get("flaresolverr_url") and method.upper() == "GET":
            routes.append(("flaresolverr", lambda: self._flaresolverr(flare_url, headers)))
        mirror = self.mirror_for(url)
        if mirror:
            original, mirrored = mirror
            routes.append(("mirror", lambda: self._direct(method, mirrored, **direct_kwargs)))
        else:
            original = None

        failure = "no route"
        for name, route in routes:
            for attempt in range(3):
                response: requests.Response | None = None
                try:
                    response = route()
                    if response is None:
                        break
                    if 200 <= response.status_code < 300 and not self._challenged(response):
                        self.last_route = name
                        self._pause()
                        return response
                    failure = f"HTTP {response.status_code}"
                    if response.status_code in BLOCK_STATUS:
                        break
                except Exception as exc:
                    failure = f"{type(exc).__name__}: {exc}"
                time.sleep(self._retry_wait(response, attempt))
            if name == "mirror" and original:
                with self._lock:
                    self._mirror_down[original] = time.monotonic() + MIRROR_COOLDOWN
        raise Blocked(f"all routes failed for {url} ({failure})")

    def get_text(self, url: str, **kwargs: Any) -> str:
        return self.request("GET", url, **kwargs).text

    def get_json(self, url: str, **kwargs: Any) -> Any:
        return self.request("GET", url, **kwargs).json()

    def get_bytes(self, url: str, **kwargs: Any) -> bytes:
        return self.request("GET", url, **kwargs).content
