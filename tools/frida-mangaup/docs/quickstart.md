# Quickstart

Hướng dẫn từ số 0 tới lúc có file `.cbz`. Chọn bản theo máy:

- **[Không root](#bản-không-root)** — nhúng gadget vào APK, cài đè.
- **[Root](#bản-root)** — cài `frida-server`, giữ nguyên APK.

Cả hai cần máy tính (hoặc Termux) có `adb` và `python3` 3.9+.

## File bạn sẽ dùng

| File | Đường dẫn (từ gốc repo) |
|---|---|
| Script cài bản không root | `tools/frida-mangaup/noroot/setup.sh` |
| Hook bản không root | `tools/frida-mangaup/noroot/dump.js` |
| Script tải bản không root | `tools/frida-mangaup/noroot/capture.py` |
| Script cài bản root | `tools/frida-mangaup/root/setup.sh` |
| Hook bản root | `tools/frida-mangaup/root/dump.js` |
| Script tải bản root | `tools/frida-mangaup/root/capture.py` |
| Kết quả | `tools/frida-mangaup/MangaUP/ch<id>/` và `…/ch<id>.cbz` |

## Chuẩn bị chung

> **Dùng Frida 16.x, không dùng 17.** Frida 17 bỏ đối tượng `Java` khỏi runtime nên `dump.js` báo
> `ReferenceError: 'Java' is not defined`. Ghim `frida==16.7.19` và tải đúng `frida-server-16.7.19`.
> Chạy `frida-server` bằng `su 0`, không bằng `adb shell` thường — thiếu quyền sẽ ra
> `PermissionDeniedError`. Trên emulator, nếu app không hiện trong danh sách process, thêm
> `--pid $(adb shell pidof com.square_enix.android_googleplay.mangaup_jp)` vào `capture.py`.

```bash
adb devices              # thấy serial, trạng thái "device"
python3 --version        # 3.9+
```

Trên điện thoại: **Tùy chọn nhà phát triển → Gỡ lỗi USB**, cắm cáp, xác nhận hộp thoại cấp quyền.

---

## Bản không root

### 0. Lấy APK universal

Tải từ APKPure (chọn **APK**) hoặc APKMirror (chọn bản ghi **APK**, không phải **BUNDLE**), app
`com.square_enix.android_googleplay.mangaup_jp`.

Kiểm tra nhanh:

```bash
unzip -l mangaup.apk | grep -c 'lib/arm64-v8a'   # >0 là universal
```

Bundle nhiều phần (`base.apk` + `config.arm64_v8a.apk`) thì thư viện native không nằm trong
`base.apk`, gadget nhúng vào sẽ không được nạp. `setup.sh` phát hiện và báo thay vì patch nhầm.

### 1. Cài thư viện và patch APK

```bash
cd tools/frida-mangaup/noroot
pip install -r requirements.txt
./setup.sh /duong/dan/mangaup-universal.apk
```

Output mong đợi:

```
1/6 kiểm tra công cụ
2/6 xác định APK nguồn
  nguồn: mangaup-universal.apk (108M)
3/6 nhúng frida-gadget
  xong: ./patched/mangaup-noroot.apk
  gadget frida: 17.2.1
4/6 cài đặt (sẽ gỡ bản gốc)
  đã cài
5/6 forward cổng gadget
6/6 chạy
```

`setup.sh` sẽ **gỡ app gốc** (mất dữ liệu cục bộ, tài khoản không mất). Thêm `-y` để khỏi hỏi.

Nếu dòng `gadget frida:` khác bản `frida` trong Python, cài đúng bản:

```bash
pip install "frida==17.2.1" --upgrade     # thay bằng số script in ra
```

### 2. Bắt trang

1. Mở app Manga UP trên điện thoại, để yên ở màn hình chính.
2. Trên máy tính:

```bash
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

3. Trong app: chọn bộ truyện → **bấm vào một chương**.

```
attach <pid của Gadget>
hook sẵn sàng — mở một chương trong app
ch210092: 20 trang
  1/20  29 KB  …  20/20  100 KB
  đã lưu 20 trang → /home/you/MangaUP/ch210092
  cbz → /home/you/MangaUP/ch210092.cbz
```

Bấm chương tiếp theo để tải thêm. `Ctrl-C` để dừng.

Bản này **không dùng `--spawn`**: gadget chỉ nạp lúc app khởi động, nên app phải mở trước. Chạy
script trước rồi mới mở app sẽ báo `ProcessNotFoundError` — chỉ cần chạy lại lệnh.

### 3. Kiểm tra

```bash
ls MangaUP/ch210092 | head -3        # 0001.webp 0002.webp …
file MangaUP/ch210092/0001.webp      # RIFF … WebP 1080x1536
unzip -l MangaUP/ch210092.cbz | tail -2
```

---

## Bản root

### 1. Cài frida-server

```bash
cd tools/frida-mangaup/root
pip install -r requirements.txt
./setup.sh
```

Script: kiểm tra adb + root → lấy version frida và ABI → tải `frida-server` khớp → `adb push` →
chạy nền ở `127.0.0.1:27042` → `adb forward` → thử kết nối.

```
1/6 kiểm tra adb + root
  root: uid=0(root) gid=0(root) …
2/6 xác định version frida
  frida host: 17.30.0  (frida-server phải cùng version)
  abi: arm64-v8a → android-arm64
5/6 khởi động server
  server pid: 12345
6/6 kiểm tra kết nối
  ok, thấy 3 tiến trình; ví dụ: …
```

Tuỳ chọn: `./setup.sh --hide` (đổi tên binary), `./setup.sh --stop` (dừng server).

### 2. Bắt trang

```bash
python capture.py --out ./MangaUP
```

`capture.py` tự mở app rồi chờ; bạn bấm vào một chương:

```
spawn com.square_enix.android_googleplay.mangaup_jp (pid 4242)
hook sẵn sàng — mở một chương trong app
ch210092: 20 trang
  …
  cbz → /home/you/MangaUP/ch210092.cbz
```

Không muốn Frida tự mở app (app đang đăng nhập dở, hoặc spawn làm app khởi động nguội):

```bash
python capture.py --no-spawn
```

### 3. Kiểm tra

Giống bản không root: `ls`, `file`, `unzip -l`.

---

## Sau khi reboot (chỉ bản root)

`frida-server` không tự chạy lại:

```bash
cd tools/frida-mangaup/root && ./setup.sh
```

Script idempotent: dừng server cũ, đẩy lại binary nếu thiếu, chạy lại, forward lại.

## Tuỳ chọn `capture.py`

| Cờ | Tác dụng |
|---|---|
| `--out DIR` | thư mục lưu (mặc định `./MangaUP`) |
| `--remote host:port` | cổng gadget/server khác mặc định |
| `--pid` | pid app đã biết, bỏ bước tự tìm tiến trình (emulator) |
| `--dump-only` | chỉ ghi `pages.json`, không tải ảnh |
| `--debug` | in **mọi** body OkHttp đọc được (URL, độ dài, 200 byte đầu) — dùng khi hook im lặng |
| `--once` | thoát sau chương đầu tiên |
| `--no-spawn` | (bản root) bám vào app đang chạy |
| `--package` | đổi package nếu app đổi tên |
| `--script` | đổi file hook (mặc định `dump.js` cạnh script) |

## Gỡ

```bash
# không root
adb uninstall com.square_enix.android_googleplay_mangaup_jp
adb forward --remove tcp:27042
# rồi cài lại từ Play Store

# root
./setup.sh --stop
adb forward --remove tcp:27042
adb shell su -c "rm -f /data/local/tmp/fs-daemon"
```
