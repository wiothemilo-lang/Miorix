# Manga UP JP — lấy raw bằng Frida

Hai bản độc lập, chọn một:

| | [`noroot/`](noroot/README.md) | [`root/`](root/README.md) |
|---|---|---|
| Cần root | không | có |
| Cách chạy Frida | `frida-gadget` nhúng trong APK đã patch | `frida-server` chạy bằng `su` |
| Ảnh hưởng máy | **không**, chỉ đổi 1 app | toàn hệ thống |
| Rủi ro chính | đổi chữ ký APK, mất data app, mất auto-update | bank/Play Integrity, OTA, bootloop, Widevine |
| Gỡ sạch | gỡ app, cài lại bản Play | phải unroot |
| Công lắp | patch + ký lại APK | cài server 1 lần |

## Cấu trúc

```
frida-mangaup/
├── README.md          # file này
├── noroot/
│   ├── README.md      # hướng dẫn + cảnh báo riêng cho bản không root
│   ├── setup.sh       # pull APK → nhúng gadget → ký lại → cài
│   ├── dump.js        # hook OkHttp, gom URL ảnh
│   ├── capture.py     # nhận URL, tải ảnh, đóng gói CBZ
│   └── requirements.txt
└── root/
    ├── README.md      # hướng dẫn + cảnh báo riêng cho bản root
    ├── setup.sh       # cài frida-server khớp version, forward cổng
    ├── dump.js        # hook giống hệt bản noroot
    ├── capture.py     # nhận URL, tải ảnh, đóng gói CBZ
    └── requirements.txt
```

## Nguyên lý

App gọi API JSON (`ja-android.manga-up.com`), model `Page$MainPage` giống web: mỗi trang là
`ja-img.manga-up.com/secure/<ts>/manga/high/<...>.webp?hash=…&expires=…`.

`dump.js` bám vào `okhttp3.ResponseBody` của app, thấy body chứa `imageUrl` thì gửi nguyên JSON ra
cho `capture.py`. `capture.py` lọc URL, tải bằng keep-alive, ghi `0001.webp…` và nén `.cbz`.

Không decode protobuf, không cần proxy, không cần CA — vì hook nằm sau lớp TLS.

## Giới hạn chung

- Chỉ lấy được **trang app đã nhận**: chương free tải đủ, chương khoá vẫn 3 trang preview.
- URL ảnh có `expires` ~24 h → tải trong phiên, đừng lưu link sang hôm sau.
- Dùng cho cá nhân. Điều khoản của Manga UP không cho phép phân phối lại; đừng re-upload.
