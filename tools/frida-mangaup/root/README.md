# Bản root — frida-server

Chạy `frida-server` quyền root. APK giữ nguyên chữ ký: vẫn nhận cập nhật Play, vẫn dùng tài khoản
cũ, không mất dữ liệu app.

File của bản này (tính từ gốc repo): `tools/frida-mangaup/root/setup.sh`,
`tools/frida-mangaup/root/dump.js`, `tools/frida-mangaup/root/capture.py`,
`tools/frida-mangaup/root/requirements.txt`. Binary trên máy: `/data/local/tmp/fs-daemon`.

## Yêu cầu

| Thứ | Kiểm tra |
|---|---|
| root | `adb shell su -c id` → `uid=0(root)` |
| `adb` | `adb devices` → thấy serial, trạng thái `device` |
| `python3` 3.9+ | `python3 --version` |
| thư viện | `pip install -r requirements.txt` (frida, frida-tools) — **ghim 16.x**, bản 17 bỏ `Java` |

Frida trên máy tính phải cùng version với `frida-server`. Không cần nhớ số: `setup.sh` đọc version
host rồi tải đúng bản tương ứng và in ra cả hai.

## Các bước

```bash
cd tools/frida-mangaup/root
pip install -r requirements.txt
./setup.sh          # tải frida-server, chạy nền, forward cổng
python capture.py   # tự spawn app, bạn bấm vào chương
```

`./setup.sh --hide` đổi tên binary cho khó bị dò; `./setup.sh --stop` dừng server. Không muốn Frida
tự mở app thì `python capture.py --no-spawn` rồi tự bấm icon.

**Sau mỗi lần reboot phải chạy lại `./setup.sh`** — server không tự sống lại. Script idempotent nên
chạy lại vô hại.

Output mong đợi, tuỳ chọn `capture.py`, cách kiểm tra file và cách gỡ:
[`../docs/quickstart.md`](../docs/quickstart.md). Lỗi thường gặp:
[`../docs/troubleshooting.md`](../docs/troubleshooting.md).

## Cảnh báo

**1. Root là thay đổi toàn hệ thống.** Điều bạn lo — ngân hàng — là rủi ro thật: Google Wallet, app
ngân hàng, VNeID, Momo… có thể báo "thiết bị không an toàn" hoặc chặn tính năng. Giảm bằng Zygisk
DenyList + Shamiko, nhưng không có gì đảm bảo 100%; bản app ngân hàng mới có thể dò kiểu mới. Muốn
máy sạch tuyệt đối → dùng [`../noroot/`](../noroot/README.md).

**2. Unlock bootloader (lần đầu root) xoá sạch dữ liệu máy**, mất bảo hành ở một số hãng, có thể
tụt Widevine L1 (Netflix/Prime còn SD). Về nguyên trạng phải flash rom gốc + khoá bootloader, lại xoá
dữ liệu.

**3. OTA hệ thống dễ làm mất root hoặc bootloop.** Cập nhật có thể ghi đè boot image đã patch; máy
A/B cần patch lại slot trước khi reboot. Luôn biết cách vào fastboot/recovery trước khi cập nhật.

**4. Module Magisk xung đột → bootloop.** Cài ít module, giữ recovery dự phòng, biết cách
`adb shell magisk --remove-modules` khi máy không lên.

**5. `frida-server` chạy bằng root là bề mặt tấn công.** Nó là tiến trình root đang lắng nghe cổng;
ai nối được adb là điều khiển được. `setup.sh` bind `127.0.0.1` chứ không `0.0.0.0`; dùng xong
`--stop`, đừng bật "Wireless debugging" ở nơi công cộng.

**6. Lệch version frida là lỗi khó hiểu.** Sau khi `pip install -U frida frida-tools` phải chạy lại
`./setup.sh`. Triệu chứng: kết nối được nhưng `script.load()` treo hoặc lỗi protocol.

**7. Một số app không thích root/debug.** App có thể chậm, crash, hoặc tự thoát khi thấy frida
trong `/proc/self/maps`. Manga UP 8.14.0 chưa thấy dò, bản sau có thể khác.

**8. Giới hạn nội dung & pháp lý.** Chỉ lấy trang app đã nhận, URL hết hạn ~24 giờ; dùng cá nhân,
đừng phân phối lại. Xem [`../docs/limits.md`](../docs/limits.md).

## Gỡ

```bash
./setup.sh --stop
adb forward --remove tcp:27042
adb shell su -c "rm -f /data/local/tmp/fs-daemon"
```

Root hệ thống vẫn còn; muốn hết root phải unroot/flash lại boot image gốc.
