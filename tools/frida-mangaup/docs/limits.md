# Giới hạn

Công cụ này không phá hạn mức của Manga UP. Nó chỉ chuyển những trang **app đã nhận** ra file.

## Trạng thái chương

Mỗi chương trong payload có `publishingStatus`. Số trang server trả phụ thuộc trạng thái đó:

| `publishingStatus` | Ý nghĩa | Số trang |
|---|---|---|
| `3` | đang mở (đợt free, hoặc đã mở bằng vé) | đủ — thực tế 18, 20, 51, 60 trang |
| `2` | khoá bằng vé | vài trang đầu (đo được 3–5), không đủ chương |
| `1` | chưa tới ngày mở, có `daysToChangeStatus` | 1 trang |

Ví dụ đo trên bản 8.14.0: title 1709 第1話 = 60 trang, title 1772 第1話 = 51 trang, title 1069
第2話 = 3 trang. Trên title `1626`, `publishingStatus 2` trả 3, 4 và 5 trang ở ba chương khác nhau,
nên số trang preview phụ thuộc chương chứ không cố định.

Muốn biết trước khi tải: mở chương, xem terminal in `ch<id>: N trang`. Con số đó là sự thật của
server, không phải ước lượng — nếu thiếu trang thì chương đang khoá, không phải tool lỗi.

## App và web có thể trả **bản khác nhau**

Đo ngày 03/12 trên title `1626`, chương `316144` (第1話／第2話／第3話):

| Đường lấy | Thư mục ảnh | Số trang |
|---|---|---|
| web reader (`rsc: 1`) | `1963i1960_1` | **20** |
| app + Frida (nút 最初から読む) | `1363a6860_1` | **15** |

Hai thư mục khác tên nghĩa là hai bản nội dung khác nhau, không phải tool bỏ sót trang. Vì vậy khi
cần đủ nhất: chạy **cả hai** đường rồi giữ bản nhiều trang hơn — hoặc so `pages.json` của hai lần chạy.

## Hạn của URL

Mỗi URL ảnh có `hash` và `expires` (khoảng 24 giờ). Hệ quả:

- tải ngay trong phiên; `pages.json` để đối chiếu, không phải link lưu lâu;
- nếu vài hôm sau mới tải, phải bắt lại danh sách bằng cách mở lại chương;
- ảnh trả `403` thường là hết hạn, không phải bị chặn.

## Chất lượng

Trang lấy từ đường `manga/high`, đo thực tế **1080×1536 WebP**, 14 KB–230 KB mỗi trang. Tool không
resize, không nén lại: file ra đúng byte server trả. Chỉ có `high` là hợp lệ (`low`/`raw` trả 403).

## Những gì không lấy được

- **Chương khoá vé** khi bạn chưa mở: vài trang đầu (3–5 đo được). Không có mẹo URL nào (`?preview=1`, `?all=1`…)
  làm server trả thêm.
- **Chương chờ ngày**: 1 trang, kèm ngày mở; quay lại đúng ngày đó.
- **Trang bạn chưa lướt tới**: danh sách trang trả cả chương ngay khi mở chương (đã kiểm trên
  web reader dùng chung backend; app cũng nhận cùng payload), nên không cần lướt hết mới đủ trang.
- **Nội dung ngoài ảnh**: không có text, không có bản dịch; chỉ ảnh trang truyện.

## Giới hạn kỹ thuật

- Hook bám vào OkHttp; app đổi network stack thì phải sửa `dump.js`.
- `charStream`/`string`/`bytes` được thay bằng bản ghi lại: chi phí thêm không đáng kể với JSON vài
  chục KB, nhưng đừng bật log mức debug khi đang tải chương dài.
- Tải tuần tự một kết nối: 20 trang khoảng 6 giây, 60 trang khoảng 20 giây trên mạng tốt.

## File liên quan

Ngưỡng hiển thị `ch<id>: N trang` do `capture.py` in ra
(`tools/frida-mangaup/noroot/capture.py` hoặc `tools/frida-mangaup/root/capture.py`); danh sách URL
gốc lưu ở `ch<id>/pages.json` trong thư mục `--out`.

## Pháp lý

Dùng cá nhân. Điều khoản Manga UP hạn chế tải và phân phối lại nội dung; đừng đăng lại bản đã tải.
Rủi ro khoá tài khoản thấp nhưng không bằng 0.
