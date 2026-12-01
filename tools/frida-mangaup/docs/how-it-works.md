# Cách hoạt động

Ba file, ba việc: `setup.sh` đưa Frida vào tiến trình app, `dump.js` lấy danh sách trang, `capture.py`
tải và đóng gói. Không có proxy, không cài chứng chỉ, không giải mã protobuf.

| File | Đường dẫn | Vai trò |
|---|---|---|
| `setup.sh` | `tools/frida-mangaup/noroot/setup.sh` hoặc `…/root/setup.sh` | Đưa Frida vào app (gadget hoặc server) |
| `dump.js` | `tools/frida-mangaup/noroot/dump.js` hoặc `…/root/dump.js` | Chạy **trong** app, bắt body JSON |
| `capture.py` | `tools/frida-mangaup/noroot/capture.py` hoặc `…/root/capture.py` | Chạy trên máy tính, tải ảnh, nén CBZ |

## Luồng dữ liệu

```
app gọi API  ──►  OkHttp nhận response JSON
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
| `okhttp3.ResponseBody.charStream` | Retrofit + Gson đọc body qua `Reader`, đây là đường chính |
| `okhttp3.ResponseBody.string` | vài converter gọi trực tiếp, và log interceptor |
| `okhttp3.ResponseBody.bytes` | dự phòng cho converter đọc mảng byte; chỉ xử lý khi byte đầu là `{` hoặc `[` |
| `OkHttpClient.newCall` | lấy URL request (để biết chapter id) và header `Authorization` nếu cần |

`charStream` được thay bằng `StringReader`: hook đọc hết body một lần, gửi bản sao ra host, rồi trả
một reader mới cho app đọc tiếp — app không thấy khác biệt.

Body trùng được lọc bằng hash, nên một response không bị gửi hai lần dù đi qua nhiều đường hook.
Mỗi request tới `manga-up.com` được ghi header một lần; `capture.py` chỉ dùng lại `Authorization`
khi ảnh trả 403.

## Vì sao không cần chứng chỉ hay proxy

Hook nằm **bên trong** tiến trình, sau lớp TLS: dữ liệu đã được app giải mã. Vì vậy:

- không cần cài CA, không sợ certificate pinning;
- không cần `mitmproxy`/Reqable;
- không phải đọc protobuf — API của app trả JSON (`model/Page$MainPage`), cùng hình dạng với web.

Đánh đổi: mỗi bản app mới có thể đổi network stack, khi đó phải sửa điểm hook. Nếu Square Enix
chuyển API sang Cronet/Ktor, `dump.js` sẽ không thấy body nữa.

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
