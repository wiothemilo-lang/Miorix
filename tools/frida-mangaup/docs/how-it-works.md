# Cách hoạt động

Ba file, ba việc: `setup.sh` đưa Frida vào tiến trình app, `dump.js` lấy danh sách trang, `capture.py`
tải và đóng gói. Không có proxy, không cài chứng chỉ.

| File | Đường dẫn | Vai trò |
|---|---|---|
| `setup.sh` | `tools/frida-mangaup/noroot/setup.sh` hoặc `…/root/setup.sh` | Đưa Frida vào app (gadget hoặc server) |
| `dump.js` | `tools/frida-mangaup/noroot/dump.js` hoặc `…/root/dump.js` | Chạy **trong** app, bắt body chứa URL trang |
| `capture.py` | `tools/frida-mangaup/noroot/capture.py` hoặc `…/root/capture.py` | Chạy trên máy tính, tải ảnh, nén CBZ |

## Luồng dữ liệu

```
app gọi API  ──►  OkHttp nhận response (protobuf nhị phân)
                        │
                        ▼
                 dump.js (hook trong tiến trình)
                        │  send({kind:'body', body:'…'})
                        ▼
                 capture.py (chạy trên máy tính)
                        │  lọc URL ja-img…/manga/high/…
                        ▼
                 tải ảnh  ──►  ch<id>/0001.webp  ──►  ch<id>.cbz
```

## `dump.js` bám vào đâu

| Điểm hook | Vì sao |
|---|---|
| `okhttp3.ResponseBody.byteStream` | **đường chính** — Retrofit ở bản app này đọc body qua `InputStream` |
| `okhttp3.ResponseBody.charStream` | dự phòng cho bản app cũ hơn đọc qua `Reader` |
| `okhttp3.ResponseBody.string` | vài converter gọi trực tiếp, và log interceptor |
| `okhttp3.ResponseBody.bytes` | dự phòng cho converter đọc mảng byte |
| `OkHttpClient.newCall` | lấy URL request (để biết chapter id) và header `Authorization` nếu cần |

`byteStream` được thay bằng `ByteArrayInputStream`: hook đọc hết body một lần, gửi bản sao ra host,
rồi trả một stream mới cho app đọc tiếp — app không thấy khác biệt.

Đo trên emulator (app 8.14.0), đường đọc body **duy nhất** được gọi là `byteStream`, trên lớp
`retrofit2.OkHttpCall$ExceptionCatchingResponseBody`. `charStream`/`string` không hề được gọi, nên
hook chỉ vào hai hàm đó sẽ im lặng hoàn toàn.

Body trùng được lọc bằng hash, nên một response không bị gửi hai lần dù đi qua nhiều đường hook.
Mỗi request tới `manga-up.com` được ghi header một lần; `capture.py` chỉ dùng lại `Authorization`
khi ảnh trả 403.

## Vì sao không cần chứng chỉ hay proxy

Hook nằm **bên trong** tiến trình, sau lớp TLS: dữ liệu đã được app giải mã. Vì vậy:

- không cần cài CA, không sợ certificate pinning;
- không cần `mitmproxy`/Reqable;
- không cần hiểu schema protobuf (xem mục dưới).

Đánh đổi: mỗi bản app mới có thể đổi network stack, khi đó phải sửa điểm hook. Nếu Square Enix
chuyển API sang Cronet/Ktor, `dump.js` sẽ không thấy body nữa.

## Body là protobuf, không phải JSON

Đo bằng `probe.js`/`byteStream` trên app 8.14.0: response của API app **không phải JSON**. Byte đầu
tiên là `0a` (field 1, length-delimited), chuỗi bên trong là protobuf; ví dụ nội dung một response
chứa `…https://ja-img.manga-up.com/secure/1761189988/chapter/1963i1960_2.avif?hash=…&expires=…`.

Vì vậy `dump.js` **không** parse JSON. Nó đọc hết bytes, đổi sang chuỗi latin1 (`charCodeAt`), rồi chỉ
kiểm tra xem body có chứa `/manga/high/` hay không. Cách này không cần biết schema, và vẫn đúng nếu
Square Enix đổi tên field.

Hệ quả khi tự sửa `dump.js`: đừng lọc theo `text[0] === '{'` — body protobuf sẽ bị bỏ qua toàn bộ.
Muốn xem mọi body mà app đọc, chạy `capture.py` với `--debug`.

## `capture.py` làm gì

1. Lọc URL: `https://ja-img.manga-up.com/…`; nếu có URL chứa `/manga/` (trang thật) thì bỏ
   thumbnail `/chapter/`.
2. Giải escape `\u0026` → `&`, `\/` → `/` để URL dùng được.
3. Đặt tên thư mục `ch<chapterId>` — lấy từ URL request, hoặc `chapterId` trong body, hoặc thời điểm.
4. Tải tuần tự trên **một** kết nối keep-alive (nhanh gấp nhiều lần mở kết nối mỗi ảnh), thử lại
   3 lần, nhận diện ảnh bằng magic bytes (`RIFF`, `\xff\xd8\xff`, `\x89PNG`, `GIF8`) và đặt đuôi đúng.
5. Ghi `pages.json` (URL gốc + thời điểm) và nén `.cbz` bằng `ZIP_STORED` (không nén lại ảnh).

Ảnh giữ nguyên byte server trả — không decode rồi encode lại, nên chất lượng không đổi.

## Khác biệt giữa hai bản

| | `noroot/` | `root/` |
|---|---|---|
| Đưa Frida vào | `frida-gadget` nhúng trong APK, nạp cùng app | `frida-server` chạy quyền root |
| Kênh nói chuyện | `adb forward tcp:27042` tới gadget | cùng cổng, tới server |
| App phải mở trước? | có (gadget nạp lúc khởi động) | không, `capture.py` tự spawn |
| Đổi APK? | có, ký lại | không |

Phần còn lại (`dump.js`, `capture.py`, định dạng output) giống nhau, nên kết quả và cách dùng y hệt.
