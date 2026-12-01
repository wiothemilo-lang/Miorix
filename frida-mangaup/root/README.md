# Bản ROOT — frida-server

Lấy raw trang truyện từ app Manga UP JP bằng `frida-server` chạy quyền root. APK giữ nguyên chữ
ký: vẫn nhận cập nhật Play, vẫn dùng tài khoản cũ, không mất dữ liệu app.

## TL;DR

```bash
cd frida-mangaup/root
pip install -r requirements.txt
./setup.sh                 # tải frida-server khớp version, chạy, forward cổng
python capture.py          # tự mở app, bạn bấm vào chương
```

## Bạn cần gì

| Thứ | Kiểm tra |
|---|---|
| Root (Magisk/KernelSU) | `adb shell su -c id` → `uid=0(root)` |
| `adb` | `adb devices` → thấy serial, trạng thái `device` |
| `python3` 3.9+ | `python3 --version` |
| `pip install -r requirements.txt` | cài `frida`, `frida-tools` |

Frida trên máy tính phải **cùng version** với `frida-server`. Không cần nhớ số: `setup.sh` đọc
version host rồi tải đúng bản server tương ứng và in ra `frida host: x.y.z → server x.y.z`.

## Các bước

### Bước 1 — cài và chạy server

```bash
./setup.sh
```

Script: kiểm tra adb + root → xác định version frida + ABI của máy → tải
`frida-server-<version>-android-<abi>.xz` → giải nén → `adb push` → `chmod 755` → chạy nền ở
`127.0.0.1:27042` → `adb forward` → thử kết nối và liệt kê tiến trình.

Đầu ra mong đợi:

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

Cờ phụ: `./setup.sh --hide` (đổi tên binary cho khó bị dò), `./setup.sh --stop` (dừng server).

### Bước 2 — bắt và tải trang

```bash
python capture.py
```

`capture.py` spawn app rồi chờ. Trên điện thoại, bấm vào một bộ truyện → **bấm vào một chương**.

```
spawn com.square_enix.android_googleplay.mangaup_jp (pid 4242)
hook sẵn sàng — mở một chương trong app
ch210092: 20 trang
  1/20  29 KB  …  20/20  100 KB
  đã lưu 20 trang → /home/you/MangaUP/ch210092
  cbz → /home/you/MangaUP/ch210092.cbz
```

Bấm chương tiếp theo để tải thêm; `Ctrl-C` để dừng.

Nếu không muốn Frida tự mở app (ví dụ app đang đăng nhập dở), chạy `python capture.py --no-spawn`
rồi tự bấm icon app.

### Bước 3 — kiểm tra thành quả

```bash
ls MangaUP/ch210092 | head -3        # 0001.webp 0002.webp …
file MangaUP/ch210092/0001.webp      # RIFF … WebP 1080x1536
unzip -l MangaUP/ch210092.cbz | tail -2
```

Mỗi thư mục kèm `pages.json` ghi URL gốc + thời điểm bắt.

## Sau khi khởi động lại máy

`frida-server` không tự chạy lại. Sau mỗi lần reboot:

```bash
cd frida-mangaup/root && ./setup.sh      # chỉ cần bước này, không cần patch gì
```

`setup.sh` idempotent: nó dừng server cũ (nếu còn), đẩy lại binary nếu thiếu, chạy lại, forward lại.

## Tuỳ chọn của `capture.py`

| Cờ | Tác dụng |
|---|---|
| `--out DIR` | thư mục lưu, mặc định `./MangaUP` |
| `--no-spawn` | bám vào app đang chạy thay vì tự mở |
| `--dump-only` | chỉ ghi `pages.json`, không tải ảnh |
| `--once` | tự thoát sau chương đầu tiên |
| `--remote host:port` | trỏ tới cổng khác nếu bạn đổi cổng server |
| `--package` | đổi package nếu app đổi tên |

## Cảnh báo — những rủi ro khác với bản không root

**1. Root là thay đổi toàn hệ thống.** Điều bạn lo — ngân hàng — là rủi ro thật: Google Wallet,
app ngân hàng, VNeID, Momo… có thể báo "thiết bị không an toàn" hoặc chặn tính năng. Giảm bằng
Zygisk DenyList + Shamiko cho từng app, nhưng không có gì đảm bảo 100%, và bản app ngân hàng mới
có thể dò kiểu mới. Nếu ưu tiên sạch máy → dùng [`../noroot/`](../noroot/README.md).

**2. Unlock bootloader (lần đầu root) xoá sạch dữ liệu máy**, mất bảo hành ở một số hãng, có thể
tụt Widevine L1 (Netflix/Prime còn SD). Về nguyên trạng phải flash rom gốc + khoá bootloader, lại
xoá dữ liệu.

**3. OTA hệ thống dễ làm mất root hoặc bootloop.** Cập nhật có thể ghi đè boot image đã patch;
máy A/B cần patch lại slot trước khi reboot. Luôn biết cách vào fastboot/recovery trước khi cập nhật.

**4. Module Magisk xung đột → bootloop.** Cài ít module, giữ recovery dự phòng, biết cách
`adb shell magisk --remove-modules` khi máy không lên.

**5. `frida-server` chạy bằng root là bề mặt tấn công.** Nó là tiến trình root đang lắng nghe
cổng; ai nối được adb là điều khiển được. Vì vậy `setup.sh` bind `127.0.0.1` chứ không `0.0.0.0`.
Dùng xong `./setup.sh --stop`; đừng bật "Wireless debugging" ở nơi công cộng.

**6. Lệch version frida là lỗi khó hiểu.** Sau khi `pip install -U frida frida-tools` phải chạy
lại `./setup.sh`. Triệu chứng: kết nối được nhưng `script.load()` treo hoặc lỗi protocol.

**7. Một số app không thích root/debug.** App có thể chậm, crash, hoặc tự thoát khi thấy frida
trong `/proc/self/maps`. Manga UP 8.14.0 chưa thấy dò, bản sau có thể khác.

**8. Giới hạn nội dung & pháp lý.** Chỉ lấy trang app đã nhận (chương mở đủ, chương khoá 3 trang),
URL ảnh hết hạn ~24 h. Dùng cá nhân, đừng phân phối lại.

## Sự cố

| Hiện tượng | Xử lý |
|---|---|
| `chưa có root: 'adb shell su -c id' thất bại` | cấp quyền root cho Shell trong Magisk/KernelSU |
| `ServerNotRunningError` | chạy foreground để xem lỗi: `adb shell su -c "/data/local/tmp/fs-daemon -l 127.0.0.1:27042"` |
| `permission denied` khi chạy server | `adb shell su -c "chmod 755 /data/local/tmp/fs-daemon"`; nếu SELinux chặn: `chcon u:object_r:su_exec:s0 …` |
| `unable to find process` khi spawn | kiểm tra package: `frida-ps -H 127.0.0.1:27042 \| grep -i manga`; đổi tên thì dùng `--package` |
| Spawn xong app trắng/crash | dùng `--no-spawn`, tự mở app rồi chạy `capture.py --no-spawn` |
| Kết nối OK nhưng không bắt được body | lướt 2–3 trang; xem log hook `frida -H 127.0.0.1:27042 -n com.square_enix.android_googleplay.mangaup_jp`, dòng `[!]` = hook fail |
| `unable to communicate with remote frida-server` | lệch version host/server → chạy lại `./setup.sh` sau khi update pip |
| In `ch…: N trang` nhưng 0 ảnh | URL hết hạn 24 giờ → mở lại chương, chạy lại |
| Bank app báo root | bật DenyList/Shamiko cho app đó, hoặc chuyển sang bản `../noroot/` |

## Gỡ công cụ

```bash
./setup.sh --stop
adb forward --remove tcp:27042
adb shell su -c "rm -f /data/local/tmp/fs-daemon"
```

Root hệ thống vẫn còn; muốn hết root phải unroot/flash lại boot image gốc.

## Kiểm chứng

Mở chương **đang mở** (`publishingStatus 3`): 20+ trang, `file` báo `WebP 1080x1536`, `.cbz` mở
được. Đã đối chiếu trên bản 8.14.0: title 1709 第1話 = 60 trang, title 1772 第1話 = 51 trang.
