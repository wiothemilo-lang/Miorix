# Frida — bản KHÔNG ROOT (frida-gadget)

Bắt URL ảnh trang truyện từ app **Manga UP! (Japan)** mà không cần root: nhúng `frida-gadget`
vào APK, ký lại, cài đè. Ngân hàng và các app khác không thấy gì thay đổi.

## Khác bản root

| | bản này | `../root/` |
|---|---|---|
| Root | không | có |
| Đổi APK | có (chữ ký mới) | không |
| Ảnh hưởng máy | chỉ 1 app | toàn hệ thống |
| Auto-update | mất | còn |

## Yêu cầu

- Điện thoại bật **USB debugging**, không cần root
- Máy tính (hoặc Termux) có `adb`, `python3`, `java`
- `pip install -r requirements.txt` (frida, objection)
- **Frida python phải khớp gadget** (không phải bản mới nhất): `setup.sh` in ra `gadget frida: x.y.z`,
  nếu lệch thì `pip install "frida==x.y.z"`
- **APK universal** của app, không phải bundle nhiều phần
  (APKPure chọn "APK"; APKMirror chọn bản có nhãn "APK", không phải "BUNDLE")

## Các bước

```bash
cd frida-mangaup/noroot
pip install -r requirements.txt

./setup.sh /duong/dan/mangaup-universal.apk   # nhúng gadget, ký lại, cài đè
# hoặc ./setup.sh nếu muốn tự pull APK từ máy (chỉ khi máy cài bản single-APK)

python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

Trong lúc `capture.py` đang chờ, **mở app trên điện thoại và bấm vào một chương**. Script in
`ch<id>: N trang`, tải về `<out>/ch<id>/0001.webp…` và nén `ch<id>.cbz`.

Chỉ muốn xem URL, không tải ảnh: thêm `--dump-only` (ghi `pages.json`).

## Cảnh báo — đọc trước khi làm

**1. Mất dữ liệu cục bộ của app.** Cài APK ký lại buộc phải gỡ bản gốc ⇒ mất cache, cài đặt,
lịch sử đọc trong app. Tài khoản Manga UP không mất, đăng nhập lại là xong. `adb backup` không
đáng tin với app `targetSdk 36`, đừng trông vào nó.

**2. Mất auto-update.** Bản patch không nhận cập nhật từ Play. Mỗi lần app ra bản mới phải tải
APK universal mới và chạy lại `setup.sh`. Nếu bỏ quên, app cũ vẫn chạy nhưng có thể bị server
ép cập nhật.

**3. Play Protect sẽ cảnh báo** "app không rõ nguồn gốc"/"chưa được xác minh" vì chữ ký khác.
Đây là hệ quả của việc ký lại, không phải dấu hiệu APK hỏng. Nếu app tự kiểm tra chữ ký (bản
8.14.0 không thấy dấu hiệu), vài chức năng có thể lỗi.

**4. Nguồn APK là rủi ro thật.** Chỉ tải từ APKPure / APKMirror / Aurora Store. Kiểm tra tên
package phải đúng `com.square_enix.android_googleplay.mangaup_jp`. APK từ nguồn lạ có thể đã bị
chèn mã, và bạn đang cấp cho nó toàn bộ quyền của app gốc.

**5. Cổng gadget là kênh vào app.** Gadget lắng nghe `127.0.0.1:27042`, ra ngoài qua
`adb forward`. Ai nối được adb vào máy là điều khiển được tiến trình app ⇒ tắt
"Wireless debugging" và rút cáp khi xong, đừng để máy ở chế độ debug trong túi.

**6. Không phải bản backup chính thức.** Hook bám vào `okhttp3.ResponseBody`; nếu Square Enix
đổi network stack (sang Cronet/Ktor) thì `dump.js` sẽ không bắt được nữa — sửa hook, không sửa app.

**7. Giới hạn nội dung.** Chỉ lấy được trang **app đã nhận**: chương free tải đủ, chương khoá
vé vẫn chỉ 3 trang preview. URL ảnh có `expires` khoảng 24 giờ nên tải ngay trong phiên.

**8. Điều khoản & pháp lý.** Dùng cho cá nhân, đừng đăng lại. Điều khoản Manga UP hạn chế việc
tải và phân phối lại nội dung; rủi ro khoá tài khoản là thấp nhưng không bằng 0. Bạn tự chịu
trách nhiệm khi dùng.

## Xử lý sự cố

| Hiện tượng | Xử lý |
|---|---|
| `unable to connect to remote frida-server` | `adb forward tcp:27042 tcp:27042`, kiểm tra `adb forward --list` |
| `unable to communicate with remote frida-server` | lệch version: cài `frida==<gadget version>` như `setup.sh` in ra |
| `ProcessNotFoundError` | app chưa mở. Mở app **trước**, rồi chạy `capture.py` |
| Không thấy `Gadget` | `unzip -l patched.apk \| grep frida-gadget`; nếu trống thì APK nguồn không phải universal |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | chưa gỡ bản gốc: `adb uninstall <pkg>` |
| Chạy nhưng không bắt được gì | Mở chương rồi lướt 2–3 trang. Xem log hook: `frida -U -n Gadget` — dòng `[!]` cho biết hook nào fail |
| Bắt được JSON nhưng tải 0 ảnh | Xem `pages.json` có URL không; nếu có mà 403 thì thử VPN Nhật, hoặc chạy lại (URL đã hết hạn) |
| App crash sau khi patch | Thử patch lại từ APK universal sạch; kiểm tra ABI (arm64) |

## Gỡ hoàn toàn

```bash
adb uninstall com.square_enix.android_googleplay_mangaup_jp
# rồi cài lại từ Play Store
```

## Kiểm chứng nhanh

Mở một chương **đang mở** (`publishingStatus 3`) — script phải in 20+ trang và tạo `.cbz`
có ảnh `1080×1536`. Ví dụ đã kiểm: `title 1709` 第1話 = 60 trang, `title 1772` 第1話 = 51 trang.
