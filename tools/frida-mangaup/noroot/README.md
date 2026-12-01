# Bản không root — frida-gadget

Nhúng `frida-gadget` vào APK, ký lại, cài đè. Chỉ app Manga UP thay đổi; máy, ngân hàng và các app
khác không bị ảnh hưởng.

File của bản này (tính từ gốc repo): `tools/frida-mangaup/noroot/setup.sh`,
`tools/frida-mangaup/noroot/dump.js`, `tools/frida-mangaup/noroot/capture.py`,
`tools/frida-mangaup/noroot/requirements.txt`.

## Yêu cầu

| Thứ | Kiểm tra |
|---|---|
| `adb` | `adb devices` → thấy serial, trạng thái `device` |
| `python3` 3.9+ | `python3 --version` |
| `java` | `java -version` (cần để ký lại APK) |
| thư viện | `pip install -r requirements.txt` (frida, frida-tools, objection) — **ghim 16.x** |
| APK **universal** | `unzip -l mangaup.apk \| grep -c 'lib/arm64-v8a'` → phải > 0 |

Frida python phải khớp bản gadget (**không phải bản mới nhất**). `setup.sh` in ra `gadget frida:
x.y.z`; lệch thì `pip install "frida==x.y.z" --upgrade`.

## Các bước

```bash
cd tools/frida-mangaup/noroot
pip install -r requirements.txt
./setup.sh /duong/dan/mangaup-universal.apk     # thêm -y để khỏi hỏi
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

Mở app trên điện thoại **trước** khi chạy `capture.py`, rồi bấm vào một chương. Bản này không dùng
`--spawn` vì gadget chỉ nạp lúc app khởi động.

Output mong đợi từng bước, cách kiểm tra file, tuỳ chọn `capture.py` và cách gỡ:
[`../docs/quickstart.md`](../docs/quickstart.md). Lỗi thường gặp:
[`../docs/troubleshooting.md`](../docs/troubleshooting.md).

## Cảnh báo

**1. Mất dữ liệu cục bộ của app.** Cài APK ký lại buộc gỡ bản gốc ⇒ mất cache, cài đặt, lịch sử
đọc trong app. Tài khoản Manga UP không mất, đăng nhập lại là xong. `adb backup` không đáng tin với
app `targetSdk 36`.

**2. Mất auto-update.** Bản patch không nhận cập nhật từ Play. Mỗi bản app mới phải tải APK
universal mới rồi chạy lại `setup.sh`.

**3. Play Protect sẽ cảnh báo** "app không rõ nguồn gốc" vì chữ ký khác — hệ quả của việc ký lại,
không phải APK hỏng. App tự kiểm tra chữ ký (bản 8.14.0 không thấy dấu hiệu) thì vài chức năng có
thể lỗi.

**4. Nguồn APK là rủi ro thật.** Chỉ tải từ APKPure / APKMirror / Aurora. Kiểm tra đúng package
`com.square_enix.android_googleplay.mangaup_jp`. APK nguồn lạ có thể bị chèn mã, và bạn đang cấp cho
nó toàn bộ quyền của app gốc.

**5. Cổng gadget là kênh vào app.** Gadget nghe ở `127.0.0.1:27042`, ra ngoài qua `adb forward`.
Ai nối được adb vào máy là điều khiển được tiến trình app ⇒ tắt "Wireless debugging" và rút cáp
khi xong.

**6. Không phải bản backup chính thức.** Hook bám vào `okhttp3.ResponseBody`; app đổi network stack
thì phải sửa `dump.js`.

**7. Giới hạn nội dung.** Chỉ lấy trang app đã nhận; URL ảnh hết hạn ~24 giờ. Xem
[`../docs/limits.md`](../docs/limits.md).

**8. Điều khoản & pháp lý.** Dùng cá nhân, đừng đăng lại. Rủi ro khoá tài khoản thấp nhưng có.

## Gỡ

```bash
adb uninstall com.square_enix.android_googleplay_mangaup_jp
adb forward --remove tcp:27042
# rồi cài lại từ Play Store
```
