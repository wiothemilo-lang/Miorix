# Miorix Android

Tải APK đã ký mới nhất: [Miorix v1.0.3](https://github.com/wiothemilo-lang/Miorix/releases/download/v1.0.3/Miorix-v1.0.3.apk).
Updater trong app kiểm tra release trên GitHub và xác minh SHA-256 trước khi cài.

Client Android native cho hệ Miorix: Kotlin, Jetpack Compose, OkHttp. Không root, không Xposed, không
ghi vào phân vùng hệ thống. Mọi thứ nằm trong bộ nhớ riêng của app (`filesDir`), nên chạy trên máy
nguyên bản.

## Build

Mở thư mục này trong Android Studio (Hedgehog trở lên) và để Gradle sync. Nếu thiếu wrapper jar, chạy
`gradle wrapper --gradle-version 8.7` một lần ở terminal có Gradle, rồi sync lại. Build module `app`
và cài APK.

| Yêu cầu | Giá trị |
|---|---|
| Android SDK | 35 |
| JDK | 17 hoặc 21 (Gradle 8.7 không chạy trên JDK 25) |
| Kotlin | 1.9.24 |
| AGP | 8.6.1 |

Build bằng dòng lệnh:

```bash
cd MiorixAndroid
echo 'sdk.dir=/duong/dan/android-sdk' > local.properties
JAVA_HOME=/duong/dan/jdk21 ./gradlew assembleDebug      # JDK 17/21; hoặc assembleRelease
```

## Đường dẫn file

| File / thư mục | Đường dẫn | Nội dung |
|---|---|---|
| Mã nguồn UI | `MiorixAndroid/app/src/main/java/com/miorix/app/MainActivity.kt` | Màn hình, điều hướng, reader |
| Trạng thái và hành động | `MiorixAndroid/app/src/main/java/com/miorix/app/MainViewModel.kt` | State, gọi source, tải chương |
| Theme | `MiorixAndroid/app/src/main/java/com/miorix/app/ui/Theme.kt` | Màu, typography |
| Component dùng lại | `MiorixAndroid/app/src/main/java/com/miorix/app/ui/Components.kt` | Nút, field, card, toggle |
| Cấu hình + source | `MiorixAndroid/app/src/main/java/com/miorix/app/data/Config.kt` | Đọc/ghi `config.json`, `sources.json` |
| Model | `MiorixAndroid/app/src/main/java/com/miorix/app/data/Models.kt` | `SearchHit`, `ChapterInfo`, `PageInfo` |
| Catalogue | `MiorixAndroid/app/src/main/java/com/miorix/app/data/LibraryStore.kt` | `library.json` |
| Tải chương | `MiorixAndroid/app/src/main/java/com/miorix/app/data/ChapterDownloader.kt` | Tải song song, nhận diện ảnh |
| Mạng | `MiorixAndroid/app/src/main/java/com/miorix/app/network/BypassClient.kt` | DoH, proxy, mirror, FlareSolverr, retry |
| Source | `MiorixAndroid/app/src/main/java/com/miorix/app/network/Sources.kt` | MangaDex + adapter jsoup |
| Updater | `MiorixAndroid/app/src/main/java/com/miorix/app/network/UpdateManager.kt` | Kiểm tra release, tải APK, SHA-256 |
| Mẫu source | `MiorixAndroid/sources.example.json` | JSON mẫu để dán vào Settings |
| Manifest | `MiorixAndroid/app/src/main/AndroidManifest.xml` | Quyền, activity, launcher alias |
| Build script | `MiorixAndroid/app/build.gradle.kts` | `applicationId`, SDK, signing |
| APK build ra | `MiorixAndroid/app/build/outputs/apk/release/app-release.apk` | File để cài/chia sẻ |
| Config trên máy | `/data/data/com.miorix.app/files/config.json` | Cấu hình đã lưu (xem trong app, không cần root) |
| Source trên máy | `/data/data/com.miorix.app/files/sources.json` | Source đã lưu |
| Catalogue trên máy | `/data/data/com.miorix.app/files/library.json` | Danh sách bộ truyện, chương, cờ đã đọc |
| Ảnh đã tải | `/data/data/com.miorix.app/files/downloads/chapters/<tên truyện>/<số>_<tên chương>_<hash>/` | `0001.webp…` |

Đường dẫn `/data/data/...` chỉ đọc được bằng app hoặc `adb`. Với bản **debug**:
`adb shell run-as com.miorix.app ls files`. Bản **release** không debuggable nên `run-as` không dùng
được — xem trong app hoặc dùng công cụ có root.

## Giao diện

Hệ bench-dark: nền than `#0B0D0E`, panel `#121516`, ember `#FF6B35`, acid `#C8FF5A`. Card vuông, viền
mảnh, nhãn in hoa có tracking, thanh điều hướng ba tab tự vẽ thay cho Material mặc định. Icon launcher
là ô ember thích ứng với ba mắt tối và một đường bench. Chế độ stealth đổi alias launcher thành
"Device Care" và bật `FLAG_SECURE`.

## App có gì

- Tab **Search / Library / Settings**, màn chi tiết chương và reader local.
- Adapter **MangaDex** qua API công khai: search, feed, at-home page server.
- **Source HTML tổng quát** điều khiển bằng `sources.json`, parse bằng jsoup.
- **Chuỗi bypass**: resolver DNS-over-HTTPS, proxy HTTP/SOCKS trong app, thay mirror, phát hiện
  challenge kiểu cloudscraper, và FlareSolverr tuỳ chọn.
- **Tải chương**: tải song song, nhận diện ảnh bằng magic bytes, đánh số file trên ổ, catalogue JSON
  (không cần SQLite), mở chương là đánh dấu đã đọc.

## Thiết lập bypass

Tab Settings có:

| Trường | Tác dụng |
|---|---|
| Proxy host / port / type | Đẩy OkHttp qua proxy HTTP hoặc SOCKS của bạn |
| DNS-over-HTTPS URL | Phân giải host qua DoH thay vì DNS nhà mạng |
| FlareSolverr URL | Bộ giải challenge JS đặt từ xa (tuỳ chọn) |
| Mirrors | Khai trong `config.json`; thay host nhưng giữ path và query |
| Chapter language | Truyền vào feed của source |
| Data saver | Dùng biến thể ảnh nhỏ hơn khi source có |
| Concurrent fetches | Số request song song (bị kẹp 1–16) |

Không cần root: network stack chuẩn của Android cộng OkHttp là đủ.

## Thêm source

Dán một object JSON vào ô **Sources JSON** trong Settings rồi bấm **Save sources**. Cấu trúc khớp
`MiorixAndroid/sources.example.json`:

```json
{
  "my-site": {
    "id": "my-site",
    "name": "My Site",
    "baseUrl": "https://example.org",
    "search": {
      "path": "/search?q={q}",
      "item": ".search-result",
      "title": "a.result-title",
      "link": "a.result-title",
      "cover": "img.cover",
      "author": ".author"
    },
    "chapters": {
      "item": "ul.chapter-list li",
      "title": "a",
      "link": "a",
      "numberAttr": "data-chapter",
      "series": { "title": "h1.title", "cover": "img.cover" }
    },
    "pages": {
      "item": ".reader-container img",
      "imageAttr": "data-src"
    }
  }
}
```

Link tương đối được resolve theo trang gốc. Attr ảnh lần lượt thử `imageAttr`, `data-src`,
`data-original`, rồi `src`. Lưu xong app tự chọn lại source hợp lệ; JSON sai sẽ báo lỗi ngay trong
Settings.

## Về app có bản quyền

Client đi kèm source công khai và source do bạn định nghĩa. Hãy trỏ source vào endpoint bạn kiểm soát
hoặc được phép dùng. Bypass không can thiệp vào bước kiểm tra tài khoản hay DRM của app có bản quyền.

## Raw trang truyện từ app Manga UP

Hai bản Frida nằm trong [`../tools/frida-mangaup`](../tools/frida-mangaup/README.md): bản không root
nhúng `frida-gadget` vào APK ký lại, bản root chạy `frida-server`. Cả hai bắt URL trang mà app đã
nhận, lưu WebP và đóng gói CBZ; mỗi bản có hướng dẫn và danh sách rủi ro riêng.

## Cấu trúc mã nguồn

```text
MiorixAndroid/app/src/main/java/com/miorix/app/
├── MainActivity.kt          UI, điều hướng, reader
├── MainViewModel.kt         state và hành động
├── data/
│   ├── Config.kt            config + định nghĩa source
│   ├── Models.kt            model serialize
│   ├── LibraryStore.kt      catalogue JSON
│   └── ChapterDownloader.kt tải song song + nhận diện ảnh
└── network/
    ├── BypassClient.kt      DoH, proxy, mirror, FlareSolverr, retry
    └── Sources.kt           adapter MangaDex + jsoup
```
