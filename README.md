# Miorix

Công cụ cào truyện, lấy raw từ app Manga Up bản Nhật. Repo có hai client (Python CLI + Android) và
một bộ công cụ Frida để lấy trang truyện trực tiếp từ app Manga UP.

## Tải APK

Bản mới nhất: [Miorix v1.0.3](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.3/Miorix-v1.0.3.apk)
 ([trang release](https://github.com/wiothemilo-lang/Miorix/releases/tag/v1.0.3)).
 Các bản cũ: [v1.0.1](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.1/Miorix-v1.0.1.apk),
 [v1.0.0](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.0/Miorix-v1.0.0.apk).

## Có gì trong repo

| Thư mục | Nội dung | Đọc tiếp |
|---|---|---|
| `Miorix/` | Client Python: CLI + reader HTTP chạy local. Dùng API công khai MangaDex, source HTML theo selector, DNS-over-HTTPS, xoay proxy, mirror, FlareSolverr, tải song song, xuất CBZ. | [`Miorix/README.md`](Miorix/README.md) |
| `MiorixAndroid/` | Client Android native (Kotlin, Jetpack Compose, OkHttp). Không cần root; lưu trong bộ nhớ riêng của app; proxy HTTP/SOCKS trong app, DoH, mirror, reader local. | [`MiorixAndroid/README.md`](MiorixAndroid/README.md) |
| `tools/frida-mangaup/` | Bộ công cụ Frida lấy raw trang truyện từ app Manga UP JP, lưu WebP + đóng gói CBZ. Có hai bản: không root (gadget nhúng APK) và root (`frida-server`). | [`tools/frida-mangaup/README.md`](tools/frida-mangaup/README.md) |

Hai client dùng chung một dạng định nghĩa source (`sources.json`).

## Đường dẫn nhanh

| Việc | Đường dẫn |
|---|---|
| Đọc hướng dẫn client Python | `Miorix/README.md` |
| Đọc hướng dẫn client Android | `MiorixAndroid/README.md` |
| Cài đặt và dùng công cụ Frida | `tools/frida-mangaup/README.md` |
| Hướng dẫn Frida từng bước | `tools/frida-mangaup/docs/quickstart.md` |
| Cấu hình Python client | `~/.config/Miorix/config.json` (hoặc `%APPDATA%/Miorix/config.json`) |
| Source tự định nghĩa (Python) | `~/.config/Miorix/sources.json` |
| Source tự định nghĩa (Android) | dán vào tab Settings → Sources JSON, lưu vào `filesDir/sources.json` |
| APK build ra | `MiorixAndroid/app/build/outputs/apk/release/app-release.apk` |
| Script Frida | `tools/frida-mangaup/noroot/setup.sh`, `tools/frida-mangaup/root/setup.sh` |

## Nguyên tắc

Chỉ trỏ source vào endpoint bạn kiểm soát hoặc được phép dùng. Công cụ không phá khoá tài khoản hay
DRM của app có bản quyền — phần đó không thuộc phạm vi.

## Frida lấy raw từ app Manga UP

Chạy trong app, đọc đúng danh sách trang mà viewer đã nhận, nên kết quả khớp với thứ app hiển thị:
chương đang mở ra đủ trang (20–60 trang, 1080×1536 WebP), chương khoá bằng vé vẫn chỉ 3 trang preview.
Mỗi chương ra `ch<id>/0001.webp…` cộng `ch<id>.cbz`, kèm `pages.json` ghi URL gốc.

URL ảnh có chữ ký và hết hạn sau khoảng một ngày, nên tool tải ngay trong phiên. Mỗi bản có hướng dẫn
và danh sách rủi ro riêng: bản gadget đổi chữ ký APK và mất dữ liệu app; bản root đối mặt Play
Integrity, OTA và bootloop. Dùng cho cá nhân, đừng phân phối lại.
