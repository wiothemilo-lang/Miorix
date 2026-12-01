# FAQ

**Có bắt buộc root không?**
Không. `noroot/` nhúng `frida-gadget` vào APK nên chạy trên máy stock. `root/` chỉ dành cho máy đã
root và muốn giữ nguyên APK.

**Máy không root, ngân hàng có bị ảnh hưởng không?**
Không. Bản `noroot/` chỉ đổi đúng app Manga UP; hệ thống không có `su`, Play Integrity của máy vẫn
bình thường. Đổi lại bạn mất dữ liệu app khi cài bản ký lại và phải tự cập nhật.

**Vì sao không dùng proxy như các tool khác?**
App Manga UP 8.14.0 có `targetSdk 36` và không khai báo `networkSecurityConfig`, nên chứng chỉ người
dùng không được tin — cài CA vào máy vẫn lỗi TLS. Hook trong tiến trình nằm sau lớp TLS nên không
cần CA, cũng không sợ pinning.

**Có phải giải mã protobuf không?**
Không. App trả JSON (`model/Page$MainPage`), cùng hình dạng với web reader. `dump.js` chỉ chuyển
nguyên body.

**Vì sao chỉ được vài trang đầu?**
Chương đang khoá bằng vé (`publishingStatus 2`): mở bằng vé trong app rồi bắt lại, hoặc chờ đợt free.
Chương chưa tới ngày mở (`publishingStatus 1`) chỉ có 1 trang, payload ghi kèm ngày dùng được vé. Xem
[`limits.md`](limits.md).

**URL tải được hôm nay, mai lại 403?**
Ảnh có chữ ký hạn ~24 giờ. Mở lại chương để lấy danh sách mới.

**Tải xong file ở đâu?**
Mặc định `./MangaUP` — tức thư mục bạn đang đứng khi chạy `capture.py` (thường
`tools/frida-mangaup/noroot/MangaUP` hoặc `tools/frida-mangaup/root/MangaUP`), mỗi chương một thư mục
`ch<id>/` và một file `ch<id>.cbz`. Đổi bằng `--out /duong/dan/khac`.

**Có đọc được trên điện thoại không?**
Có. Chép `.cbz` vào máy rồi mở bằng Mihon, Perfect Viewer, CDisplayEx…

**Tải cả bộ một lúc được không?**
Được, theo cách thủ công: bấm lần lượt từng chương, script tự tạo thư mục cho mỗi chương. Chưa có
chế độ quét cả danh sách vì app chỉ trả danh sách trang khi bạn mở chương.

**App cập nhật thì sao?**

- `noroot/`: tải APK universal mới, chạy lại `setup.sh` (mất data app một lần nữa).
- `root/`: không cần làm gì với APK; chỉ cần chạy lại `setup.sh` nếu reboot.

**Gỡ thế nào?**
`noroot/`: gỡ app, cài lại từ Play. `root/`: `./setup.sh --stop` rồi xoá binary trong
`/data/local/tmp`. Chi tiết ở [`quickstart.md`](quickstart.md#gỡ).

**Có an toàn về bảo mật không?**
Bản `noroot/` mở cổng gadget qua `adb forward` — ai nối được adb vào máy là điều khiển được tiến
trình app, nên tắt "Wireless debugging" khi xong. Bản `root/` chạy server bằng root nhưng bind
`127.0.0.1`, và nên `--stop` khi không dùng.

**Có vi phạm điều khoản không?**
Điều khoản Manga UP hạn chế tải và phân phối lại nội dung. Dùng cá nhân, đừng đăng lại. Rủi ro
khoá tài khoản thấp nhưng không bằng 0.

**Sửa code thì sửa file nào?**
Hook: `tools/frida-mangaup/noroot/dump.js` hoặc `tools/frida-mangaup/root/dump.js`. Phần lọc URL và
đóng gói: `capture.py` cùng thư mục. Cài đặt Frida: `setup.sh` cùng thư mục.

**Sao không dùng thẳng web reader cho nhanh?**
Web trả sẵn danh sách trang trong payload, tải bằng vài dòng Python, không cần cài gì — phù hợp khi
chỉ cần chương đang mở. Frida đáng dùng khi bạn muốn đúng thứ app đang hiển thị (kể cả chương đã mở
bằng vé mà web không trả), hoặc muốn một quy trình ổn định trên máy không root.
