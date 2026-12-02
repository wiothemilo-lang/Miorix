#!/usr/bin/env python3
"""capture.py — bản root: spawn app bằng Frida rồi bắt URL trang, tải ảnh, đóng gói CBZ.

Ví dụ:
    python capture.py --out ~/MangaUP              # spawn app rồi chờ bạn mở chương
    python capture.py --no-spawn --once            # bám vào app đang chạy

Ctrl-C để dừng.
"""

from __future__ import annotations

import argparse
import http.client
import json
import os
import re
import ssl
import sys
import time
import zipfile
from datetime import datetime

try:
    import frida
except ImportError:
    sys.exit("thiếu frida: pip install -r requirements.txt")

UA = (
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
)
IMAGE_HOST = "ja-img.manga-up.com"
URL_RE = re.compile(r"https://ja-img\.manga-up\.com/[^\"'\\\s]+")
CHAPTER_RE = re.compile(r"/chapters?/(\d{3,})")
SIGS = (
    (b"RIFF", "webp"),
    (b"\xff\xd8\xff", "jpg"),
    (b"\x89PNG", "png"),
    (b"GIF8", "gif"),
)


def extract_urls(body: str) -> list[str]:
    """Lấy URL trang theo thứ tự xuất hiện, bỏ thumbnail nếu có trang thật."""
    text = body.replace("\\u0026", "&").replace("\\/", "/").replace("\\", "")
    seen: list[str] = []
    for url in URL_RE.findall(text):
        url = url.rstrip('",')
        if url not in seen:
            seen.append(url)
    pages = [u for u in seen if "/manga/" in u]
    return pages if pages else seen


def chapter_key(body: str, last_url: str, urls: list[str] | None = None,
                recent: list[str] | None = None) -> str:
    """Tên thư mục cho một chương.

    Thứ tự ưu tiên: id trong URL request → id trong query `chapter_id=` → id trong body →
    tên thư mục chương trong URL ảnh (`/manga/high/<tên chương>/…`) → thời điểm chụp.
    """
    for url in [last_url or ""] + list(recent or []):
        match = CHAPTER_RE.search(url)
        if match:
            return f"ch{match.group(1)}"
        match = re.search(r"chapter[_-]?id[=\":]+(\d{3,})", url)
        if match:
            return f"ch{match.group(1)}"
    url = last_url or ""
    match = CHAPTER_RE.search(url)
    if match:
        return f"ch{match.group(1)}"
    match = re.search(r"chapter[_-]?id[=\":]+(\d{3,})", url)
    if match:
        return f"ch{match.group(1)}"
    match = re.search(r'"chapterId"\s*:\s*"?(\d{3,})', body)
    if match:
        return f"ch{match.group(1)}"
    for candidate in urls or []:
        match = re.search(r"/manga/[a-z]+/([^/?]+)/", candidate)
        if match:
            return "ch_" + match.group(1)
    return "ch" + datetime.now().strftime("%Y%m%d-%H%M%S")


def sniff(data: bytes) -> str | None:
    if len(data) >= 12 and data[4:8] == b"ftyp":
        brand = data[8:12]
        if brand in (b"avif", b"avis"):
            return "avif"
    for sig, ext in SIGS:
        if data.startswith(sig):
            return ext
    return None


def download(urls: list[str], folder: str, referer: str, extra: dict[str, str]) -> int:
    os.makedirs(folder, exist_ok=True)
    ctx = ssl.create_default_context()
    conn = http.client.HTTPSConnection(IMAGE_HOST, 443, timeout=30, context=ctx)
    saved = 0
    total = len(urls)
    for index, url in enumerate(urls, 1):
        path = "/" + url.split(IMAGE_HOST, 1)[1].lstrip("/")
        headers = {"User-Agent": UA, "Referer": referer, "Connection": "keep-alive"}
        headers.update(extra)
        for attempt in range(3):
            try:
                conn.request("GET", path, headers=headers)
                response = conn.getresponse()
                data = response.read()
                if response.status == 200 and sniff(data):
                    ext = sniff(data)
                    target = os.path.join(folder, f"{index:04d}.{ext}")
                    if not os.path.exists(target):
                        with open(target, "wb") as handle:
                            handle.write(data)
                    saved += 1
                    sys.stdout.write(f"\r  {index}/{total}  {len(data) // 1024} KB")
                    sys.stdout.flush()
                break
            except Exception:
                conn.close()
                conn = http.client.HTTPSConnection(IMAGE_HOST, 443, timeout=30, context=ctx)
                time.sleep(0.4 * (attempt + 1))
    conn.close()
    print()
    return saved


def make_cbz(folder: str) -> str | None:
    images = sorted(f for f in os.listdir(folder) if f.lower().endswith((".webp", ".jpg", ".png", ".gif")))
    if not images:
        return None
    target = folder.rstrip("/") + ".cbz"
    with zipfile.ZipFile(target, "w", zipfile.ZIP_STORED) as archive:
        for name in images:
            archive.write(os.path.join(folder, name), name)
    return target


def pick_target(device, package: str):
    processes = device.enumerate_processes()
    for proc in processes:
        if "gadget" in proc.name.lower():
            return proc.pid
    for proc in processes:
        if package in proc.name or proc.name in package:
            return proc.pid
    # Một số image (emulator, Android 14+) không liệt kê app trong enumerate_processes nhưng vẫn
    # có pid trong enumerate_applications. Trên emulator, enumerate_applications có thể bị từ chối
    # quyền với system process — khi đó dùng --pid.
    try:
        apps = device.enumerate_applications()
    except frida.PermissionDeniedError:
        apps = []
    for app in apps:
        if package in (app.identifier or ""):
            if app.pid:
                return app.pid
    return "Gadget"


def handle_body(payload, args, state) -> bool:
    """Xử lý một body JSON: ghi pages.json, tải ảnh, đóng gói. Trả về True nếu có trang."""
    body = payload.get("body", "")
    urls = extract_urls(body)
    if not urls:
        if getattr(args, "debug", False):
            head = " ".join(body.split())[:200]
            print(f"  [body lạ] len={len(body)} url={payload.get('url', '')[:90]} head={head}")
        return False
    key = chapter_key(body, payload.get("url", ""), urls, payload.get("recent") or [])
    folder = os.path.join(args.out, key)
    os.makedirs(folder, exist_ok=True)
    meta = {
        "chapter": key,
        "captured": datetime.now().isoformat(timespec="seconds"),
        "source": payload.get("url", ""),
        "pages": urls,
    }
    with open(os.path.join(folder, "pages.json"), "w", encoding="utf-8") as handle:
        json.dump(meta, handle, ensure_ascii=False, indent=2)
    print(f"{key}: {len(urls)} trang")
    if args.dump_only:
        return True

    saved = download(urls, folder, "https://www.manga-up.com/", {})
    if not saved:
        auth = {k: v for k, v in state.get("auth", {}).items() if k.lower() in ("authorization", "cookie")}
        if auth:
            print("  thử lại với header của app")
            saved = download(urls, folder, "https://www.manga-up.com/", auth)
    if not saved:
        print("  không tải được ảnh nào — URL có thể đã hết hạn, mở lại chương")
        return False
    archive = make_cbz(folder)
    print(f"  đã lưu {saved} trang → {os.path.abspath(folder)}")
    if archive:
        print(f"  cbz → {os.path.abspath(archive)}")
    return True


def run(args) -> None:
    manager = frida.get_device_manager()
    if args.remote:
        device = manager.add_remote_device(args.remote)
    else:
        device = frida.get_usb_device(timeout=10)

    session: frida.core.Session
    pid = None
    if args.spawn:
        pid = device.spawn([args.package])
        session = device.attach(pid)
        print(f"spawn {args.package} (pid {pid})")
    else:
        target = args.pid or pick_target(device, args.package)
        session = device.attach(target)
        print(f"attach {target}")

    with open(args.script, encoding="utf-8") as handle:
        source = handle.read()
    script = session.create_script(source)
    state = {"auth": {}, "done": 0, "stop": False}

    def on_message(message, data):
        if message.get("type") == "log":
            print("  " + str(message.get("payload") or "").strip())
            return
        if message.get("type") == "error":
            print("frida error:", message.get("stack") or message.get("description"))
            return
        payload = message.get("payload") or {}
        kind = payload.get("kind")
        if kind == "ready":
            print("hook sẵn sàng — mở một chương trong app")
            return
        if kind == "auth":
            state["auth"] = {}
            for line in str(payload.get("headers", "")).splitlines():
                if ":" in line:
                    key, _, value = line.partition(":")
                    state["auth"][key.strip()] = value.strip()
            interesting = {k: v for k, v in state["auth"].items() if k.lower() in ("authorization", "cookie")}
            if interesting:
                print("header:", ", ".join(interesting))
            return
        if kind != "body":
            return
        if handle_body(payload, args, state):
            state["done"] += 1
            if args.once:
                state["stop"] = True

    script.on("message", on_message)
    script.load()
    if getattr(args, "debug", False):
        try:
            script.exports.debug(True)
        except Exception:
            try:
                script.exports_sync.debug(True)
            except Exception as exc:      # noqa: BLE001
                print("  không bật được chế độ gỡ lỗi:", exc)

    if pid is not None:
        device.resume(pid)

    if not state["stop"]:
        print("Ctrl-C để dừng")
    try:
        while not state["stop"]:
            time.sleep(0.5)
    except KeyboardInterrupt:
        print("\nstop")
    finally:
        try:
            script.unload()
            session.detach()
        except Exception:
            pass


def main() -> None:
    here = os.path.dirname(os.path.abspath(__file__))
    parser = argparse.ArgumentParser(description="Bắt trang Manga UP từ Frida")
    parser.add_argument("--remote", help="host:port của gadget, ví dụ 127.0.0.1:27042 (bản không root)")
    parser.add_argument("--package", default="com.square_enix.android_googleplay.mangaup_jp")
    parser.add_argument("--pid", type=int, help="pid có sẵn của app (bỏ qua bước tự tìm tiến trình)")
    parser.add_argument("--script", default=os.path.join(here, "dump.js"))
    parser.add_argument("--out", default=os.path.join(os.getcwd(), "MangaUP"))
    parser.add_argument("--spawn", dest="spawn", action="store_true", default=True,
                        help="khởi động app bằng Frida (mặc định ở bản root)")
    parser.add_argument("--no-spawn", dest="spawn", action="store_false",
                        help="bám vào app đang chạy thay vì spawn")
    parser.add_argument("--debug", action="store_true", help="in mọi body OkHttp đọc được (gỡ lỗi)")
    parser.add_argument("--dump-only", action="store_true", help="chỉ ghi pages.json, không tải ảnh")
    parser.add_argument("--once", action="store_true", help="dừng sau chương đầu tiên")
    args = parser.parse_args()
    if not os.path.isfile(args.script):
        sys.exit(f"không thấy {args.script}")
    os.makedirs(args.out, exist_ok=True)
    try:
        run(args)
    except frida.ProcessNotFoundError:
        sys.exit("không thấy tiến trình. Bản không root: app phải đang mở và đã forward cổng 27042.")
    except frida.ServerNotRunningError:
        sys.exit("frida-server/gadget chưa chạy hoặc sai cổng.")


if __name__ == "__main__":
    main()
