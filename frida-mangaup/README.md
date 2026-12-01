# Lấy raw Manga UP JP bằng Frida — hướng dẫn dùng

Công cụ này bám vào app **Manga UP! (Japan)** để lấy đúng danh sách ảnh trang mà app vừa nhận,
tải về dạng `webp` và đóng gói `.cbz`. Không chụp màn hình, không nén lại ảnh, không cần proxy.

Kết quả một chương:

```
MangaUP/
├── ch210092/
│   ├── pages.json      # danh sách URL gốc + thời điểm bắt
│   ├── 0001.webp
│   ├── 0002.webp
│   └── …               # mỗi file là một trang, 1080×1536
└── ch210092.cbz        # cùng các trang đó, đóng gói để đọc bằng app truyện
```

## Chọn bản nào

Trả lời 1 câu là xong:

- Máy **đã root** (Magisk/KernelSU) và bạn không ngại root → dùng [`root/`](root/README.md).
- Máy **chưa root**, hoặc muốn giữ app ngân hàng sạch → dùng [`noroot/`](noroot/README.md).
- Máy chưa root mà **không muốn sửa APK** → công cụ này không phù hợp; xem mục
  [Khi nào không cần Frida](#khi-nào-không-cần-frida).

| | [`noroot/`](noroot/README.md) | [`root/`](root/README.md) |
|---|---|---|
| Root | không | có |
| Cách chạy Frida | `frida-gadget` nhúng trong APK ký lại | `frida-server` chạy bằng `su` |
| Đổi APK | có → mất data app, mất auto-update | không → giữ nguyên mọi thứ |
| Ảnh hưởng phần còn lại của máy | không | toàn hệ thống |
| Rủi ro chính | chữ ký mới, Play Protect cảnh báo | bank/Play Integrity, OTA, bootloop |
| Lắp lần đầu | ~5 phút, cần APK universal | ~2 phút, cần root sẵn |
| Thời gian mỗi lần dùng sau đó | mở app + chạy 1 lệnh | chạy `setup.sh` (sau reboot) + 1 lệnh |

## Chuẩn bị chung

Cần trên máy tính (hoặc Termux):

```bash
adb version          # Android platform-tools
python3 --version    # 3.9+
java -version        # bản noroot cần java để ký lại APK
```

Điện thoại: bật **Tùy chọn nhà phát triển → Gỡ lỗi USB**, cắm cáp, và xác nhận hộp thoại cấp
quyền trên máy. Kiểm tra:

```bash
adb devices          # phải thấy serial của máy, trạng thái "device"
```

Cài thư viện Python trong thư mục bản bạn chọn:

```bash
cd frida-mangaup/noroot    # hoặc frida-mangaup/root
pip install -r requirements.txt
```

## Bắt đầu nhanh

**Bản không root** — 3 lệnh:

```bash
cd frida-mangaup/noroot
./setup.sh /duong/dan/mangaup-universal.apk   # nhúng gadget, ký lại, cài đè
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

Trong lúc lệnh cuối đang chờ: **mở app trên điện thoại → bấm vào một chương**. Terminal sẽ in
`ch210092: 20 trang` rồi tải từng trang. Chi tiết + cảnh báo: [`noroot/README.md`](noroot/README.md).

**Bản root** — 2 lệnh:

```bash
cd frida-mangaup/root
./setup.sh            # cài frida-server khớp version, forward cổng
python capture.py --out ./MangaUP
```

`capture.py` tự mở app; bạn bấm vào một chương là ảnh chạy về. Chi tiết + cảnh báo:
[`root/README.md`](root/README.md).

## Dùng hằng ngày

| Việc | Lệnh |
|---|---|
| Tải một chương | chạy `capture.py`, bấm vào chương, xong thì `Ctrl-C` |
| Tải nhiều chương liên tiếp | cứ bấm chương tiếp theo, script tự tạo thư mục mới |
| Chỉ lấy URL, không tải ảnh | thêm `--dump-only` (ra `pages.json`) |
| Dừng sau chương đầu | thêm `--once` |
| Đổi thư mục lưu | `--out /duong/dan/khac` |
| Đọc thành quả | mở file `.cbz` bằng Mihon, Perfect Viewer, CDisplayEx… hoặc giải nén xem ảnh |

Mẹo: tên thư mục và file `.cbz` là `ch<chapterId>`; muốn tên dễ đọc thì đổi tên sau khi tải,
hoặc giữ `pages.json` cạnh đó để tra lại nguồn.

## Chuyện gì xảy ra bên trong

`dump.js` gắn vào OkHttp của app (`okhttp3.ResponseBody` qua `charStream`/`string`/`bytes`, và
`OkHttpClient.newCall` để lấy header). Khi app nhận JSON danh sách trang, hook chuyển nguyên body
sang `capture.py`. Script lọc URL `ja-img.manga-up.com/.../manga/high/...`, tải bằng một kết nối
keep-alive, nhận diện ảnh bằng magic bytes (webp/jpg/png), ghi `0001.webp…` rồi nén `.cbz`.

Vì hook nằm sau lớp TLS nên không cần cài chứng chỉ, không sợ certificate pinning, và không phải
decode protobuf.

## Giới hạn — đọc để không bất ngờ

- **Chỉ lấy được trang app đã nhận.** Chương đang mở (`publishingStatus 3`) ra đủ trang; chương
  khoá bằng vé (`2`) chỉ có 3 trang preview; chương chờ ngày (`1`) có 1 trang.
- **URL ảnh có hạn ~24 giờ** (`expires` trong query). Vì vậy script tải ngay trong phiên; đừng
  lưu `pages.json` rồi mai mới tải.
- **Không phải bản backup chính thức.** Square Enix đổi API/network stack thì hook có thể hỏng —
  khi đó cần sửa `dump.js`, không phải sửa app.
- **Dùng cá nhân.** Điều khoản Manga UP hạn chế tải và phân phối lại nội dung; đừng đăng lại.

## Khi nào không cần Frida

Nếu chỉ cần chương đang mở và không cần app: web reader `www.manga-up.com` đã trả sẵn danh sách
trang trong payload, tải bằng vài dòng Python là xong — nhanh hơn Frida và không đụng gì tới máy.
Frida đáng dùng khi bạn muốn lấy **đúng thứ app đang hiển thị**, kể cả chương đã mở bằng vé mà
web không trả, hoặc khi muốn một công cụ chạy ổn định trên máy không root.

## Sự cố

Bảng chi tiết nằm trong README từng bản. Ba lỗi hay gặp nhất:

| Hiện tượng | Nguyên nhân thường gặp |
|---|---|
| `ProcessNotFoundError` | app chưa mở (bản noroot), hoặc package đổi tên |
| `unable to connect to remote frida-server` | chưa `adb forward tcp:27042 tcp:27042`, hoặc server chưa chạy |
| Bắt được JSON nhưng 0 ảnh | URL đã hết hạn 24 giờ → mở lại chương rồi chạy lại |

Nếu terminal không in gì sau khi mở chương: xem log hook bằng
`frida -H 127.0.0.1:27042 -n Gadget` (bản noroot) hoặc `frida -H 127.0.0.1:27042 -n com.square_enix.android_googleplay.mangaup_jp` (bản root); các dòng
bắt đầu bằng `[!]` cho biết hook nào không gắn được.

## Cấu trúc thư mục

```
frida-mangaup/
├── README.md          # file này
├── noroot/
│   ├── README.md      # hướng dẫn + cảnh báo cho bản không root
│   ├── setup.sh       # pull APK → nhúng gadget → ký lại → cài → forward cổng
│   ├── dump.js        # hook OkHttp, gom URL ảnh
│   ├── capture.py     # nhận URL, tải ảnh, đóng gói CBZ
│   └── requirements.txt
└── root/
    ├── README.md      # hướng dẫn + cảnh báo cho bản root
    ├── setup.sh       # tải frida-server khớp version, chạy, forward cổng
    ├── dump.js        # giống bản noroot
    ├── capture.py     # giống bản noroot, mặc định spawn app
    └── requirements.txt
```
