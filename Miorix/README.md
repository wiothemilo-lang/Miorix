# Miorix (Python client)

Công cụ tải truyện tranh có sẵn reader, chạy local. Lấy truyện từ API công khai MangaDex, từ bất kỳ
site HTML nào bạn mô tả bằng selector, và nhập lại từ file CBZ hoặc JSON backup của reader khác.
Chương lưu xuống ổ đĩa thành ảnh đánh số + file CBZ; thư viện được phục vụ qua reader trên trình duyệt.

## Cài đặt

```bash
cd Miorix
python -m pip install -r requirements.txt
python -m miorix config --init
```

Cần Python 3.10 trở lên. `cloudscraper` xử lý challenge Cloudflare mức JavaScript nhẹ; thiếu nó thì
đường direct vẫn chạy.

Mọi lệnh dưới đây chạy **trong thư mục `Miorix/`** (`cd Miorix`), vì module là `miorix`.

## Lệnh

```bash
python -m miorix sources
python -m miorix search "vinland saga" --limit 10
python -m miorix download <series-id> --language en --last 5
python -m miorix download <series-id> --all
python -m miorix download <series-id> --chapter <chapter-id>
python -m miorix library
python -m miorix import ~/Downloads/collection.cbz
python -m miorix import ~/Downloads/tachiyomi-backup.json
python -m miorix serve --port 7878
```

Mở `http://127.0.0.1:7878` để đọc. Panel trái liệt kê bộ truyện và chương; bấm chương đã tải để nạp
trang. Phím mũi tên để lật trang; tới cuối chương thì chương được đánh dấu đã đọc.

## Đường dẫn file

| File / thư mục | Ở đâu | Dùng để |
|---|---|---|
| Mã nguồn | `Miorix/miorix/` | Toàn bộ module (xem bảng cuối) |
| Điểm vào CLI | `Miorix/miorix/cli.py` | `python -m miorix …` |
| File cấu hình | `~/.config/Miorix/config.json` hoặc `%APPDATA%/Miorix/config.json` | DoH, proxy, mirror, FlareSolverr, ngôn ngữ, `download_dir`, `concurrency` |
| Source tự định nghĩa | `~/.config/Miorix/sources.json` | Mỗi site một object; copy từ `Miorix/sources.example.json` |
| Mẫu source | `Miorix/sources.example.json` | Khung JSON để sửa |
| Catalogue | `~/.config/Miorix/library.db` | SQLite lưu bộ truyện và chương |
| Ảnh đã tải | `download_dir` trong `config.json` (mặc định `~/Miorix`) | `chương/ảnh đánh số` + `.cbz` |
| Biến môi trường | `MIORIX_HOME` | Đổi cả cây config + database sang chỗ khác |

Cần đổi cả cây dữ liệu (config, source, DB) thì đặt biến môi trường thay vì sửa từng đường dẫn:

```bash
export MIORIX_HOME=/mnt/miorix
```

## Chuỗi bypass

Mọi request đi qua `BypassSession` trong `Miorix/miorix/bypass.py`:

1. Tra DNS-over-HTTPS cho host đích. Kết quả DoH được so với DNS hệ thống; lệch nhau thì ghi vào
   `net.dns_warnings` và request vẫn đi tiếp các đường còn lại.
2. Request trực tiếp với user agent xoay vòng, proxy xoay vòng (nếu khai báo), và session cloudscraper.
3. FlareSolverr, khi `flaresolverr_url` được đặt, dùng cho trang có challenge JavaScript.
4. Thay host theo bảng `mirrors`, giữ nguyên path và query của host gốc.

Status bị chặn (401, 403, 429, 503) và dấu hiệu challenge trong body sẽ đẩy sang đường kế tiếp. Mỗi
đường thử 3 lần, backoff tăng dần.

## Cấu hình

`python -m miorix config --init` ghi mặc định vào `~/.config/Miorix/config.json` (Windows:
`%APPDATA%/Miorix/config.json`). Đổi từng khoá bằng `--set`:

```bash
python -m miorix config --set proxies '["http://127.0.0.1:9050"]'
python -m miorix config --set flaresolverr_url '"http://127.0.0.1:8191"'
python -m miorix config --set concurrency 12
python -m miorix config --set mirrors '{"blocked.example":"mirror.example"}'
python -m miorix config --set doh_provider '"https://dns.google/dns-query"'
python -m miorix config --set data_saver true
python -m miorix config --set download_dir '"/mnt/manga"'
```

Giá trị được parse như JSON khi có thể, nên chuỗi phải bọc thêm nháy kép bên trong.

## Thêm source

Copy `Miorix/sources.example.json` thành `~/.config/Miorix/sources.json`, rồi thêm một object cho mỗi
site. Mỗi định nghĩa bắt buộc có `id` và `base_url`. Ba nhóm selector:

- `search`: `path` (dùng `{q}` cho từ khoá), `item`, `title`, `link`, `cover`, `author`.
- `chapters`: `item`, `title`, `link`, `number_attr`, cùng `series.title` và `series.cover`.
- `pages`: `item` và `image_attr`. Nếu `image_attr` rỗng hoặc node không có attr đó, adapter lần lượt
  thử `data-src`, `data-original`, rồi `src`.

Lấy selector bằng devtools của trình duyệt trên chính DOM của site. Adapter tự resolve link tương đối
theo trang gốc và gửi URL chương làm `Referer` khi tải ảnh.

## Cấu trúc mã nguồn

| File | Việc |
|---|---|
| `Miorix/miorix/config.py` | File cấu hình, đường dẫn, giá trị mặc định |
| `Miorix/miorix/bypass.py` | Định tuyến, kiểm DNS, xoay proxy và mirror |
| `Miorix/miorix/sources.py` | Adapter MangaDex + adapter HTML theo selector |
| `Miorix/miorix/library.py` | Catalogue SQLite |
| `Miorix/miorix/downloader.py` | Tải trang song song, nhận diện ảnh, đóng CBZ |
| `Miorix/miorix/importer.py` | Nhập CBZ và JSON backup |
| `Miorix/miorix/server.py` | Reader HTTP local |
| `Miorix/miorix/cli.py` | Điểm vào dòng lệnh |
