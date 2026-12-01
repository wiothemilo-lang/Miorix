# Frida — bản ROOT (frida-server)

Bắt URL ảnh trang truyện từ app **Manga UP! (Japan)** bằng `frida-server` chạy quyền root.
APK giữ nguyên chữ ký, vẫn nhận cập nhật Play, vẫn dùng được tài khoản cũ.

## Khác bản không root

| | bản này | `../noroot/` |
|---|---|---|
| Root | có (Magisk/KernelSU) | không |
| Đổi APK | không | có (chữ ký mới, mất data) |
| Ảnh hưởng máy | toàn hệ thống | chỉ 1 app |
| Rủi ro chính | bank/Play Integrity, OTA, Widevine | mất data app, mất auto-update |

Nếu máy **chưa** root và bạn không muốn root vì ngân hàng → dùng `../noroot/`.

## Yêu cầu

- Máy đã root, bật USB debugging
- Máy tính (hoặc Termux) có `adb`, `python3`
- `pip install -r requirements.txt` — **frida trên máy tính phải cùng version với frida-server**;
  `setup.sh` tự tải đúng bản theo version host nên không cần nhớ.

## Các bước

```bash
cd frida-mangaup/root
pip install -r requirements.txt

./setup.sh              # tải frida-server khớp version, đẩy lên, chạy, forward cổng
python capture.py --out ./MangaUP
```

`capture.py` sẽ spawn app; bạn bấm vào một chương, script in `ch<id>: N trang` rồi tải về
`<out>/ch<id>/0001.webp…` và nén `ch<id>.cbz`.

Tuỳ chọn: `--dump-only` (chỉ ghi URL), `--once` (dừng sau chương đầu), `--no-spawn` (bám vào app
đang chạy thay vì spawn), `./setup.sh --stop` (dừng server), `./setup.sh --hide` (đổi tên binary).

## Cảnh báo — đọc trước khi làm

**1. Root là thay đổi toàn hệ thống, không phải một app.** Điều bạn lo — ngân hàng — là rủi ro
thật: Google Wallet, app ngân hàng, VNeID, Momo… có thể báo "thiết bị không an toàn" hoặc chặn
tính năng. Giảm bằng Zygisk DenyList + Shamiko và thêm app vào danh sách ẩn, nhưng **không có gì
đảm bảo 100%**, và mỗi bản app ngân hàng mới lại có thể dò kiểu mới.

**2. Unlock bootloader (lần đầu root) xoá sạch dữ liệu máy**, mất bảo hành ở một số hãng, và có
thể tụt Widevine L1 → Netflix/Amazon Prime chỉ còn SD. Root xong không hoàn tác được bằng cách
gỡ app; muốn về nguyên trạng phải flash lại rom gốc và khoá bootloader (lại xoá dữ liệu).

**3. OTA hệ thống dễ làm mất root hoặc bootloop.** Cập nhật OTA có thể ghi đè boot image đã patch;
một số máy A/B cần patch lại slot còn lại trước khi reboot. Luôn biết cách vào fastboot/recovery
trước khi bấm cập nhật.

**4. Module Magisk xung đột → bootloop.** Cài ít module, giữ một bản recovery dự phòng, và biết
cách `adb shell magisk --remove-modules` khi máy không lên.

**5. `frida-server` chạy bằng root là bề mặt tấn công.** Nó là một tiến trình root lắng nghe cổng;
bất kỳ thứ gì nối được adb (kể cả máy tính lạ qua USB) đều điều khiển được. Vì vậy `setup.sh`
bind `127.0.0.1` chứ không phải `0.0.0.0`. Tắt bằng `./setup.sh --stop` khi không dùng, và đừng
bật "Wireless debugging" ở nơi công cộng.

**6. Lệch version frida là lỗi khó hiểu.** Host frida và frida-server phải trùng version; sau khi
`pip install -U frida frida-tools` phải chạy lại `./setup.sh`. Triệu chứng: kết nối được nhưng
`script.load()` treo hoặc lỗi protocol.

**7. Một số app không thích root/debug.** App có thể chậm, crash, hoặc tự thoát khi thấy frida
trong `/proc/self/maps`. Manga UP 8.14.0 không thấy dấu hiệu dò, nhưng bản sau có thể khác.

**8. Giới hạn nội dung và pháp lý.** Chỉ lấy được trang app đã nhận (chương free đủ, chương khoá
3 trang), URL ảnh hết hạn ~24 h. Dùng cá nhân, đừng phân phối lại; điều khoản Manga UP hạn chế
tải nội dung, rủi ro khoá tài khoản thấp nhưng có.

## Xử lý sự cố

| Hiện tượng | Xử lý |
|---|---|
| `ServerNotRunningError` | `adb shell su -c "/data/local/tmp/fs-daemon -l 127.0.0.1:27042"` chạy foreground để xem lỗi |
| `unable to find process` khi spawn | kiểm tra package: `frida-ps -U \| grep -i manga`; nếu đổi tên thì dùng `--package` |
| `permission denied` khi chạy server | `chmod 755` lại; nếu SELinux chặn, thử `su -c "chcon u:object_r:su_exec:s0 /data/local/tmp/fs-daemon"` |
| Spawn xong app trắng/crash | dùng `--no-spawn`, tự mở app, rồi chạy `capture.py --no-spawn` |
| Kết nối OK nhưng không bắt được body | lướt 2–3 trang trong chương; chạy `frida -U -H 127.0.0.1:27042 -n <pkg>` để xem log hook (`[!]` = hook fail) |
| Bank app báo root | bật DenyList/Shamiko cho app đó, hoặc chuyển sang bản `../noroot/` |
| Tải 0 ảnh | `pages.json` có URL? nếu 403 thì URL hết hạn → chạy lại; thử VPN Nhật nếu bị chặn vùng |

## Gỡ hoàn toàn bản ghi trên máy

```bash
./setup.sh --stop
adb shell su -c "rm -f /data/local/tmp/fs-daemon"
```

Root hệ thống vẫn còn — muốn hết root thì phải unroot/flash lại boot image gốc.

## Kiểm chứng nhanh

Mở chương **đang mở** (`publishingStatus 3`): phải ra 20+ trang, ảnh `1080×1536`, `.cbz` mở được.
Đã kiểm trên bản 8.14.0: `title 1709` 第1話 = 60 trang, `title 1772` 第1話 = 51 trang.
