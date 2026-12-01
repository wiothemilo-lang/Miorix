#!/usr/bin/env bash
# setup.sh — bản ROOT: cài frida-server khớp version, mở cổng, kiểm tra.
#
# Dùng:
#   ./setup.sh              # cài hoặc khởi động lại frida-server
#   ./setup.sh --hide       # đổi tên binary cho khó bị dò theo đường dẫn mặc định
#   ./setup.sh --stop       # dừng server
#
# Yêu cầu: máy đã root (Magisk/KernelSU), USB debugging bật.
set -euo pipefail

PKG="com.square_enix.android_googleplay_mangaup_jp"
PORT=27042
BIN_NAME="fs-daemon"
HIDE=0
STOP=0
for arg in "$@"; do
  case "$arg" in
    --hide) HIDE=1; BIN_NAME=".${RANDOM}fs" ;;
    --stop) STOP=1 ;;
  esac
done

say() { printf '\n\033[1m%s\033[0m\n' "$*"; }
die() { printf '\033[31m%s\033[0m\n' "$*" >&2; exit 1; }

say "1/6 kiểm tra adb + root"
command -v adb >/dev/null || die "thiếu adb"
command -v python3 >/dev/null || die "thiếu python3"
adb shell true >/dev/null 2>&1 || die "không thấy thiết bị (adb devices)"
adb shell su -c id >/dev/null 2>&1 || die "chưa có root: 'adb shell su -c id' thất bại"
echo "  root: $(adb shell su -c id | tr -d '\r')"

say "2/6 xác định version frida"
HOST_VERSION="$(python3 -c 'import frida; print(frida.__version__)' 2>/dev/null || true)"
if [[ -z "$HOST_VERSION" ]]; then
  die "thiếu frida trên máy tính: pip install -r requirements.txt"
fi
echo "  frida host: $HOST_VERSION  (frida-server phải cùng version)"

ABI="$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
case "$ABI" in
  arm64-v8a) ARCH="android-arm64" ;;
  armeabi-v7a) ARCH="android-arm" ;;
  x86_64) ARCH="android-x86_64" ;;
  x86) ARCH="android-x86" ;;
  *) die "ABI lạ: $ABI" ;;
esac
echo "  abi: $ABI → $ARCH"

say "3/6 tải frida-server $HOST_VERSION"
URL="https://github.com/frida/frida/releases/download/${HOST_VERSION}/frida-server-${HOST_VERSION}-${ARCH}.xz"
tmp="$(mktemp -d)"
curl -fL --retry 3 -o "$tmp/server.xz" "$URL" || die "tải thất bại: $URL"
python3 - "$tmp/server.xz" "$tmp/server" <<'PY'
import lzma, sys, shutil
with lzma.open(sys.argv[1]) as src, open(sys.argv[2], 'wb') as dst:
    shutil.copyfileobj(src, dst)
PY
chmod 755 "$tmp/server"
echo "  $(du -h "$tmp/server" | cut -f1)"

say "4/6 đẩy lên máy"
adb push "$tmp/server" "/data/local/tmp/$BIN_NAME" >/dev/null
adb shell su -c "chmod 755 /data/local/tmp/$BIN_NAME"

if [[ "$STOP" == "1" ]]; then
  adb shell su -c "pkill -f $BIN_NAME" || true
  say "đã dừng"
  exit 0
fi

say "5/6 khởi động server"
adb shell su -c "pkill -f $BIN_NAME" >/dev/null 2>&1 || true
adb shell su -c "nohup /data/local/tmp/$BIN_NAME -l 127.0.0.1:$PORT >/dev/null 2>&1 &" || die "không chạy được server"
sleep 1
adb forward "tcp:$PORT" "tcp:$PORT" >/dev/null
if adb shell su -c "pidof $BIN_NAME" >/dev/null 2>&1; then
  echo "  server pid: $(adb shell su -c "pidof $BIN_NAME" | tr -d '\r')"
else
  echo "  không thấy tiến trình — kiểm tra logcat hoặc SELinux"
fi

say "6/6 kiểm tra kết nối"
python3 - <<PY || die "frida không kết nối được tới cổng $PORT"
import frida, sys
device = frida.get_device_manager().add_remote_device("127.0.0.1:$PORT")
names = [p.name for p in device.enumerate_processes()][:3]
print("  ok, thấy", len(names), "tiến trình; ví dụ:", ", ".join(names))
PY

cat <<EOF

  Chạy:
    pip install -r requirements.txt
    python capture.py --out ./MangaUP

  capture.py sẽ spawn $PKG; bạn mở một chương trong app, ảnh tự tải về.

  Dừng server:  ./setup.sh --stop
  Xoá hoàn toàn: adb shell su -c "rm /data/local/tmp/$BIN_NAME"
EOF
