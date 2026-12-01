# Bản KHÔNG ROOT — frida-gadget

Lấy raw trang truyện từ app Manga UP JP mà không cần root. Cách làm: nhúng `frida-gadget` vào
APK, ký lại, cài đè. Chỉ app này thay đổi; máy, ngân hàng và các app khác không bị ảnh hưởng.

## TL;DR

```bash
cd frida-mangaup/noroot
pip install -r requirements.txt
./setup.sh /duong/dan/mangaup-universal.apk     # nhúng gadget, ký lại, cài
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

Mở app trên điện thoại → bấm vào một chương. Xong thì `Ctrl-C`.

## Bạn cần gì

| Thứ | Kiểm tra |
|---|---|
| `adb` | `adb devices` → thấy serial, trạng thái `device` |
| `python3` 3.9+ | `python3 --version` |
| `java` | `java -version` (cần để ký lại APK) |
| `pip install -r requirements.txt` | cài `frida`, `frida-tools`, `objection` |
| APK **universal** của app | xem bước 0 |

Frida python phải khớp bản gadget, **không phải bản mới nhất**. `setup.sh` in ra dòng
`gadget frida: x.y.z`; nếu `python3 -c "import frida; print(frida.__version__)"` khác số đó thì:

```bash
pip install "frida==x.y.z" --upgrade
```

## Bước 0 — lấy APK universal

Vào APKPure (chọn **APK**) hoặc APKMirror (chọn bản ghi **APK**, không phải **BUNDLE**), tải
`com.square_enix.android_googleplay.mangaup_jp`.

Phân biệt nhanh:

```bash
unzip -l mangaup.apk | grep -c 'lib/arm64-v8a'   # >0 là universal, =0 là bundle
```

Bundle nhiều phần thì thư viện native nằm ở `config.arm64_v8a.apk`, không nằm trong `base.apk`,
nên gadget nhúng vào sẽ không được nạp. `setup.sh` phát hiện trường hợp này và báo, không patch
nhầm.

## Bước 1 — nhúng gadget và cài

```bash
./setup.sh mangaup-universal.apk
```

Script làm lần lượt: kiểm tra công cụ → nhúng `frida-gadget` (`objection patchapk`) → ký lại →
**gỡ bản gốc** → cài bản patch → `adb forward tcp:27042`.

Đầu ra mong đợi:

```
2/6 xác định APK nguồn
  nguồn: mangaup-universal.apk (108M)
3/6 nhúng frida-gadget
  xong: ./patched/mangaup-noroot.apk
  gadget frida: 17.2.1
4/6 cài đặt (sẽ gỡ bản gốc)
  đã cài
...
```

Muốn khỏi bị hỏi xác nhận: thêm `-y`. Nếu `4/6` báo cài thất bại, xem bảng sự cố bên dưới.

## Bước 2 — bắt và tải trang

1. Trên điện thoại, **mở app Manga UP** và để yên ở màn hình chính.
2. Trên máy tính:

```bash
python capture.py --remote 127.0.0.1:27042 --out ./MangaUP
```

3. Trong app, bấm vào một bộ truyện rồi **bấm vào một chương**.

Terminal sẽ chạy như sau:

```
attach <pid của Gadget>
hook sẵn sàng — mở một chương trong app
ch210092: 20 trang
  1/20  29 KB  …  20/20  100 KB
  đã lưu 20 trang → /home/you/MangaUP/ch210092
  cbz → /home/you/MangaUP/ch210092.cbz
```

Bấm chương tiếp theo nếu muốn tải thêm; mỗi chương ra một thư mục mới. `Ctrl-C` để dừng.

> Bản này **không dùng `--spawn`**: gadget chỉ nạp khi app khởi động, nên app phải đang mở trước
> khi chạy `capture.py`. Nếu bạn chạy script trước rồi mới mở app, script báo `ProcessNotFoundError`
> — chỉ cần chạy lại lệnh sau khi app đã mở.

## Bước 3 — kiểm tra thành quả

```bash
ls MangaUP/ch210092 | head -3        # 0001.webp 0002.webp …
file MangaUP/ch210092/0001.webp      # RIFF … WebP 1080x1536
unzip -l MangaUP/ch210092.cbz | tail -2
```

Mở file `.cbz` bằng Mihon, Perfect Viewer hoặc CDisplayEx. Kèm theo luôn có `pages.json` ghi
danh sách URL gốc và thời điểm bắt — dùng khi cần tải lại hoặc đối chiếu.

## Tuỳ chọn của `capture.py`

| Cờ | Tác dụng |
|---|---|
| `--remote host:port` | địa chỉ gadget, mặc định dùng `127.0.0.1:27042` sau khi forward |
| `--out DIR` | thư mục lưu, mặc định `./MangaUP` |
| `--dump-only` | chỉ ghi `pages.json`, không tải ảnh |
| `--once` | tự thoát sau chương đầu tiên |
| `--package` | đổi package nếu app đổi tên |

## Cảnh báo — đọc trước khi làm

**1. Mất dữ liệu cục bộ của app.** Cài APK ký lại buộc gỡ bản gốc ⇒ mất cache, cài đặt, lịch sử
đọc trong app. Tài khoản Manga UP không mất, đăng nhập lại là xong. `adb backup` không đáng tin
với app `targetSdk 36`.

**2. Mất auto-update.** Bản patch không nhận cập nhật từ Play. Mỗi bản app mới phải tải APK
universal mới rồi chạy lại `setup.sh`.

**3. Play Protect sẽ cảnh báo** "app không rõ nguồn gốc" vì chữ ký khác. Đó là hệ quả của việc ký
lại, không phải APK hỏng. Nếu app tự kiểm tra chữ ký (bản 8.14.0 không thấy dấu hiệu), vài chức
năng có thể lỗi.

**4. Nguồn APK là rủi ro thật.** Chỉ tải từ APKPure / APKMirror / Aurora. Kiểm tra đúng package
`com.square_enix.android_googleplay.mangaup_jp`. APK từ nguồn lạ có thể bị chèn mã, và bạn đang
cấp cho nó toàn bộ quyền của app gốc.

**5. Cổng gadget là kênh vào app.** Gadget nghe ở `127.0.0.1:27042`, ra ngoài qua `adb forward`.
Ai nối được adb vào máy là điều khiển được tiến trình app ⇒ tắt "Wireless debugging" và rút cáp
khi xong, đừng để máy ở chế độ debug trong túi.

**6. Không phải bản backup chính thức.** Hook bám vào `okhttp3.ResponseBody`; nếu Square Enix đổi
network stack thì `dump.js` không bắt được nữa — phải sửa hook.

**7. Giới hạn nội dung.** Chỉ lấy trang **app đã nhận**: chương đang mở đủ trang, chương khoá vé
chỉ 3 trang preview. URL ảnh hết hạn khoảng 24 giờ nên tải ngay trong phiên.

**8. Điều khoản & pháp lý.** Dùng cá nhân, đừng đăng lại. Điều khoản Manga UP hạn chế tải và phân
phối lại; rủi ro khoá tài khoản thấp nhưng không bằng 0.

## Sự cố

| Hiện tượng | Xử lý |
|---|---|
| `adb: no devices/emulators found` | cắm lại cáp, chọn "Truyền tệp", xác nhận hộp thoại cấp quyền |
| `objection: command not found` | `pip install --user objection`, mở terminal mới |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | chưa gỡ bản gốc: `adb uninstall com.square_enix.android_googleplay.mangaup_jp` |
| `INSTALL_FAILED_NO_MATCHING_ABIS` | APK không có arm64; tải lại bản universal đúng kiến trúc |
| `INSTALL_FAILED_VERIFICATION_FAILURE` | Play Protect chặn: tắt "Quét app bằng Play Protect" tạm thời rồi cài lại |
| `APK ra không có libfrida-gadget.so` | APK nguồn là bundle — xem bước 0 |
| `ProcessNotFoundError` | app chưa mở. Mở app trước, rồi chạy `capture.py` |
| `unable to connect to remote frida-server` | `adb forward tcp:27042 tcp:27042`; kiểm tra `adb forward --list` |
| `unable to communicate with remote frida-server` | lệch version frida python với gadget: cài đúng `frida==x.y.z` như `setup.sh` in |
| Chạy nhưng không in gì khi mở chương | xem log hook: `frida -H 127.0.0.1:27042 -n Gadget`; dòng `[!]` cho biết hook nào fail. Nếu `charStream` fail, app có thể đã đổi network stack |
| In `ch…: N trang` nhưng 0 ảnh | URL hết hạn 24 giờ → mở lại chương, chạy lại |
| Ảnh tải về toàn 403 | thử VPN Nhật; hoặc chạy lại để lấy URL mới |
| App crash sau khi patch | patch lại từ APK universal sạch; kiểm tra đúng ABI (arm64) |

## Gỡ hoàn toàn

```bash
adb uninstall com.square_enix.android_googleplay_mangaup_jp
adb forward --remove tcp:27042
# rồi cài lại từ Play Store
```

## Kiểm chứng

Mở chương **đang mở** (`publishingStatus 3`): phải ra 20+ trang, `file` báo `WebP 1080x1536`, `.cbz`
mở được. Số liệu đã đối chiếu trên bản 8.14.0: title 1709 第1話 = 60 trang, title 1772 第1話 = 51 trang.
