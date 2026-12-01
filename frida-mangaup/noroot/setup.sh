#!/usr/bin/env bash
# setup.sh — bản KHÔNG ROOT: nhúng frida-gadget vào APK, ký lại, cài đè.
#
# Dùng:
#   ./setup.sh                       # tự pull APK từ máy đang cắm
#   ./setup.sh /duong/dan/mangaup.apk
#   ./setup.sh mangaup.apk -y        # không hỏi xác nhận
#
# Cảnh báo: cài bản đã ký lại buộc phải gỡ app gốc → mất dữ liệu cục bộ (đăng nhập lại).
set -euo pipefail

PKG="com.square_enix.android_googleplay_mangaup_jp"
PORT=27042
APK="${1:-}"
CONFIRM="ask"
for arg in "$@"; do [[ "$arg" == "-y" ]] && CONFIRM="yes"; done

say() { printf '\n\033[1m%s\033[0m\n' "$*"; }
die() { printf '\033[31m%s\033[0m\n' "$*" >&2; exit 1; }

say "1/6 kiểm tra công cụ"
command -v adb >/dev/null || die "thiếu adb (Android platform-tools)"
command -v python3 >/dev/null || die "thiếu python3"
command -v java >/dev/null || die "thiếu java (cần cho apksigner/zipalign)"
if ! python3 -c 'import objection' >/dev/null 2>&1 && ! command -v objection >/dev/null; then
  say "chưa có objection — cài bằng: pip install --user objection"
  die "cài objection rồi chạy lại"
fi

say "2/6 xác định APK nguồn"
if [[ -z "$APK" ]]; then
  mapfile -t paths < <(adb shell pm path "$PKG" | tr -d '\r' | sed 's/^package://')
  [[ ${#paths[@]} -gt 0 ]] || die "app chưa cài trên máy, hoặc chưa bật USB debugging"
  APK="./mangaup-base.apk"
  adb pull "${paths[0]}" "$APK" >/dev/null
  splits=$(printf '%s\n' "${paths[@]}" | grep -c 'split_config' || true)
  if [[ "$splits" -gt 0 ]]; then
    cat <<'WARN'
APK trên máy là bundle nhiều phần (base + split_config).
Thư viện native (nơi gadget cần nằm) ở phần config.<abi>.apk, không phải base.
Cách gọn nhất: tải APK universal (APKPure "APK" / APKMirror bản "APK", không phải BUNDLE)
rồi chạy lại:  ./setup.sh /duong/dan/universal.apk
WARN
    die "cần APK universal để nhúng gadget"
  fi
fi
[[ -f "$APK" ]] || die "không thấy file $APK"
echo "  nguồn: $APK ($(du -h "$APK" | cut -f1))"

say "3/6 nhúng frida-gadget"
work="$(mktemp -d)"
cp "$APK" "$work/input.apk"
( cd "$work" && objection patchapk --source input.apk ) || die "objection patchapk thất bại"
patched="$(find "$work" -maxdepth 1 -name '*.apk' ! -name 'input.apk' | head -n1)"
[[ -n "$patched" ]] || die "không thấy APK đầu ra của objection"
mkdir -p "$(dirname "$APK")/patched"
out="$(dirname "$APK")/patched/mangaup-noroot.apk"
mv "$patched" "$out"
unzip -l "$out" | grep -qi 'libfrida-gadget' || die "APK ra không có libfrida-gadget.so"
echo "  xong: $out"
gver="$(unzip -p "$out" 'lib/*/libfrida-gadget.so' 2>/dev/null | strings | grep -oE '^[0-9]+\.[0-9]+\.[0-9]+$' | sort -V | tail -1)"
if [[ -n "$gver" ]]; then
  echo "  gadget frida: $gver"
  if ! python3 -c "import frida,sys; sys.exit(0 if frida.__version__=='$gver' else 1)" >/dev/null 2>&1; then
    echo "  lưu ý: frida python đang khác bản → pip install 'frida==$gver' 'frida-tools' để khớp"
  fi
fi

say "4/6 cài đặt (sẽ gỡ bản gốc)"
if [[ "$CONFIRM" == "ask" ]]; then
  read -r -p "Gỡ app gốc và cài bản patch? Dữ liệu cục bộ sẽ mất. [y/N] " answer
  [[ "$answer" == "y" || "$answer" == "Y" ]] || die "huỷ"
fi
adb uninstall "$PKG" >/dev/null 2>&1 || true
adb install -r "$out" >/dev/null || die "cài thất bại — kiểm tra 'Play Protect' có đang chặn không"
echo "  đã cài"

say "5/6 forward cổng gadget"
adb forward "tcp:$PORT" "tcp:$PORT" >/dev/null

say "6/6 chạy"
cat <<EOF
  1. Mở app Manga UP trên điện thoại (app sẽ chờ, gadget lắng nghe ở 127.0.0.1:$PORT)
  2. Trên máy tính/termux:
       pip install -r requirements.txt
       python capture.py --remote 127.0.0.1:$PORT --out ./MangaUP
  3. Mở một chương trong app → ảnh tự tải về.

  Gỡ hoàn toàn: adb uninstall $PKG && cài lại bản từ Play Store.
EOF
