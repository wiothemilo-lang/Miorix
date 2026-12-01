# Manga UP Frida tooling

Lấy raw trang truyện từ app **Manga UP! (Japan)** bằng Frida: bám vào OkHttp của app, đọc danh sách
trang mà viewer vừa nhận, tải về `webp` và đóng gói `.cbz`. Không chụp màn hình, không nén lại ảnh,
không cần proxy hay chứng chỉ.

```
MangaUP/
├── ch210092/
│   ├── pages.json      # URL gốc + thời điểm bắt
│   ├── 0001.webp
│   └── …               # 1080×1536 mỗi trang
└── ch210092.cbz
```

## Chọn bản

| | [`noroot/`](noroot/README.md) | [`root/`](root/README.md) |
|---|---|---|
| Root | không | có (Magisk/KernelSU) |
| Frida | `frida-gadget` nhúng trong APK ký lại | `frida-server` chạy bằng `su` |
| APK | đổi chữ ký, mất data app, mất auto-update | giữ nguyên |
| Ảnh hưởng máy | không | toàn hệ thống |
| Rủi ro | Play Protect cảnh báo, cập nhật thủ công | bank/Play Integrity, OTA, bootloop |

Máy chưa root, hoặc muốn app ngân hàng sạch → `noroot/`. Máy đã root và không ngại → `root/`.

## Chạy thử nhanh

```bash
# không root
cd tools/frida-mangaup/noroot
pip install -r requirements.txt
./setup.sh /duong/dan/mangaup-universal.apk
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP

# root
cd tools/frida-mangaup/root
pip install -r requirements.txt
./setup.sh && python capture.py --out ./MangaUP
```

Sau lệnh cuối: mở app trên điện thoại → bấm vào một chương → ảnh tải về. Chi tiết từng bước, kèm
output mong đợi: [`docs/quickstart.md`](docs/quickstart.md).

## Tài liệu

| File | Nội dung |
|---|---|
| [`docs/quickstart.md`](docs/quickstart.md) | Cài đặt và chạy từng bước, output mẫu, kiểm tra thành quả |
| [`docs/how-it-works.md`](docs/how-it-works.md) | Hook điểm nào, dữ liệu đi qua đâu, vì sao không cần CA |
| [`docs/limits.md`](docs/limits.md) | `publishingStatus`, hạn URL 24 giờ, giới hạn của bypass |
| [`docs/troubleshooting.md`](docs/troubleshooting.md) | Bảng lỗi gộp cả hai bản + lệnh chẩn đoán |
| [`docs/faq.md`](docs/faq.md) | Câu hỏi thường gặp: root, ngân hàng, mất data, cập nhật app |
| [`noroot/README.md`](noroot/README.md) | Yêu cầu, các bước, cảnh báo riêng của bản không root |
| [`root/README.md`](root/README.md) | Yêu cầu, các bước, cảnh báo riêng của bản root |

## Cấu trúc

```
tools/frida-mangaup/
├── README.md            # file này
├── docs/                # hướng dẫn dùng chung
├── noroot/              # setup.sh · dump.js · capture.py · requirements.txt
└── root/                # setup.sh · dump.js · capture.py · requirements.txt
```

`dump.js` gắn hook, `capture.py` tải và đóng gói, `setup.sh` lo phần cài đặt Frida cho từng bản.
Hai bản dùng chung `dump.js` và `capture.py`; chỉ khác cách đưa Frida vào tiến trình app.

## Giới hạn

Chỉ lấy được trang **app đã nhận**: chương đang mở ra đủ trang, chương khoá bằng vé vẫn chỉ 3 trang
preview. URL ảnh có hạn khoảng 24 giờ nên tải ngay trong phiên. Xem [`docs/limits.md`](docs/limits.md).

Dùng cho cá nhân; điều khoản Manga UP hạn chế tải và phân phối lại nội dung.
