# Sự cố

Đọc theo triệu chứng. Lệnh chẩn đoán dùng `-H 127.0.0.1:27042` sau `adb forward`; `frida` và
`frida-ps` chỉ nhận **một** trong `-D/-U/-R/-H` nên đừng ghép `-U` với `-H`.

## Trước khi chạy

| Hiện tượng | Xử lý |
|---|---|
| `adb: no devices/emulators found` | cắm lại cáp, chọn "Truyền tệp", xác nhận hộp thoại cấp quyền |
| `objection: command not found` | `pip install --user objection`, mở terminal mới |
| `chưa có root: 'adb shell su -c id' thất bại` | cấp quyền root cho Shell trong Magisk/KernelSU |
| `setup.sh` báo APK là bundle | tải APK universal (APKPure "APK", APKMirror "APK" không phải "BUNDLE") |

## Cài đặt (bản không root)

| Hiện tượng | Xử lý |
|---|---|
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | chưa gỡ bản gốc: `adb uninstall com.square_enix.android_googleplay.mangaup_jp` |
| `INSTALL_FAILED_NO_MATCHING_ABIS` | APK không có arm64 — tải lại bản universal đúng kiến trúc |
| `INSTALL_FAILED_VERIFICATION_FAILURE` | Play Protect chặn: tắt "Quét app bằng Play Protect" tạm thời |
| `APK ra không có libfrida-gadget.so` | APK nguồn là bundle, không phải universal |

## Kết nối Frida

| Hiện tượng | Xử lý |
|---|---|
| `unable to connect to remote frida-server` | `adb forward tcp:27042 tcp:27042`; kiểm `adb forward --list` |
| `unable to communicate with remote frida-server` | lệch version: cài `frida==<số setup.sh in ra>` (noroot) hoặc chạy lại `./setup.sh` (root) |
| `ProcessNotFoundError` (noroot) | app chưa mở — mở app trước rồi chạy `capture.py` |
| `unable to find process` (root) | kiểm package: `frida-ps -H 127.0.0.1:27042 \| grep -i manga` |
| `ServerNotRunningError` | chạy foreground để xem lỗi: `adb shell su -c "/data/local/tmp/fs-daemon -l 127.0.0.1:27042"` |
| `permission denied` khi chạy server | `adb shell su -c "chmod 755 /data/local/tmp/fs-daemon"`; SELinux: `chcon u:object_r:su_exec:s0 …` |
| Spawn xong app trắng/crash | dùng `--no-spawn`, tự mở app rồi chạy `python capture.py --no-spawn` |
| `PermissionDeniedError: unable to access process with pid …` | server chạy bằng shell chứ không phải root: `adb shell su 0 /data/local/tmp/fs-daemon -l 127.0.0.1:27042` (`adb root` một mình không đủ trên emulator) |
| `ReferenceError: 'Java' is not defined` | đang dùng Frida 17 — bản này bỏ `Java` khỏi runtime. Hạ xuống 16.x: `pip install "frida==16.7.19"` và dùng `frida-server-16.7.19` |
| Emulator không liệt kê app trong process list | truyền pid thủ công: `python capture.py --no-spawn --pid $(adb shell pidof com.square_enix.android_googleplay.mangaup_jp)` |

## Không bắt được trang

| Hiện tượng | Xử lý |
|---|---|
| Chạy nhưng không in gì khi mở chương | mở chương rồi lướt 2–3 trang; sau đó chạy lại với `--debug` (bên dưới) |
| `--debug` in `[dbg]` nhưng không có body nào | app chưa gọi API (trang đã cache) → mở một chương/title khác, hoặc tắt hẳn app rồi mở lại **trước khi** attach |
| `--debug` in body mà `capture.py` không nhận | body không chứa `/manga/high/` — đó là response khác (danh sách chương, thumbnail); bỏ qua được |
| Log có dòng `[!]` | hook đó không gắn được — đọc tên class trong thông báo; nếu `byteStream` fail, app đã đổi network stack |
| In `ch…: N trang` nhưng 0 ảnh | URL hết hạn 24 giờ → mở lại chương, chạy lại |
| Ảnh tải về toàn `403` | hết hạn, hoặc cần VPN Nhật; chạy lại để lấy URL mới |
| Chỉ ra vài trang (3–5) cho chương dài | chương đang khoá vé — xem [`limits.md`](limits.md) |
| Tải chậm, đứt giữa chừng | giữ màn hình sáng, kiểm tra mạng; chạy lại sẽ tải tiếp, file đã có được giữ nguyên |

### `--debug`: xem app thật sự nhận gì

```bash
.venv/bin/python capture.py --remote 127.0.0.1:27042 --debug --once      # bản không root
.venv/bin/python capture.py -U --debug --once                            # bản root
```

`--debug` in **mọi** body OkHttp đọc được, kể cả body không dùng cho ảnh:

```
[dbg#1 byteStream] len=3749 url=https://ja-android.manga-up.com/v2/api/... head=…/chapter/1963i1960_2.avif…
[dbg#2 byteStream] len=19270 url=https://ja-android.manga-up.com/v2/api/... head=…
```

Đọc dòng này để biết: app có gọi API không (`len=`), API trả gì (`head=`), và `dump.js` có bỏ sót
không. Body của app là **protobuf nhị phân** — `head=` hiện ký tự lạ là bình thường.

## Lệnh chẩn đoán

```bash
# xem hook gắn được những gì
frida -H 127.0.0.1:27042 -n Gadget                                     # noroot
frida -H 127.0.0.1:27042 -n com.square_enix.android_googleplay.mangaup_jp   # root

# danh sách tiến trình Frida thấy
frida-ps -H 127.0.0.1:27042 | head

# kiểm tra forward
adb forward --list

# kiểm tra server còn sống (root)
adb shell su -c "pidof fs-daemon"
```

Trong `frida` console, mở chương rồi xem các dòng bắt đầu bằng `[!]` (hook lỗi) và `send`
(body bắt được). Dùng `Ctrl-D` để thoát.

## Khi nào cần sửa code

File cần sửa nằm trong bản bạn đang dùng: hook ở `tools/frida-mangaup/noroot/dump.js` (hoặc
`tools/frida-mangaup/root/dump.js`), phần lọc URL ở `…/capture.py` cùng thư mục. Log của `frida`
chỉ hiện trên terminal, không ghi ra file, nên muốn giữ lại thì chạy
`python capture.py … 2>&1 | tee capture.log`.

- App đổi package → `--package`.
- App đổi host/API → `dump.js` vẫn bắt theo URL `manga-up.com`; nếu host đổi, sửa điều kiện trong
  `OkHttpClient.newCall`.
- App chuyển sang Cronet/Ktor → phải thêm hook mới; các hook OkHttp sẽ im lặng.
- Ảnh đổi đường dẫn (không còn `/manga/`) → `capture.py` vẫn lấy URL, chỉ mất bước lọc thumbnail.
