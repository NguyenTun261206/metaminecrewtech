#!/usr/bin/env bash
# Cập nhật Meta-mind-crew trên Ubuntu: lấy mã mới từ GitHub, biên dịch, khởi động lại.
#   sudo bash deploy/ubuntu/update.sh            # git pull rồi cập nhật
#   sudo bash deploy/ubuntu/update.sh --no-pull  # đã chép mã mới bằng tay, chỉ biên dịch lại
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo: sudo bash $0"; exit 1; }
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SVC_USER="metamindcrew"; DATA_DIR="/var/lib/metamindcrew"
PORT="$(grep -E '^PORT=' /etc/metamindcrew/metamindcrew.env 2>/dev/null | cut -d= -f2 || true)"; PORT="${PORT:-8080}"
OWNER="$(stat -c %U "$APP_DIR")"
if [[ "${1:-}" != "--no-pull" && -d "$APP_DIR/.git" ]]; then
  echo "==> Lấy mã mới (git pull)"
  sudo -u "$OWNER" git -C "$APP_DIR" pull --ff-only
fi
chmod -R o+rX "$APP_DIR/frontend" "$APP_DIR/backend" "$APP_DIR/database" 2>/dev/null || true
echo "==> Biên dịch backend"
if ! (cd "$APP_DIR/backend" && MAVEN_OPTS="-Xmx512m" mvn -B -Dmaven.repo.local="$DATA_DIR/.m2" package -DskipTests > /var/log/metamindcrew-build.log 2>&1); then
  echo "!! Biên dịch lỗi:"; tail -30 /var/log/metamindcrew-build.log; exit 1
fi
chmod -R o+rX "$APP_DIR/backend/target"
echo "==> Khởi động lại dịch vụ"
systemctl restart metamindcrew
for i in $(seq 1 60); do curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1 && break; sleep 2; done
curl -fsS "http://127.0.0.1:$PORT/api/health" && echo && echo "Xong." || { echo "!! Lỗi khởi động: sudo journalctl -u metamindcrew -n 80 --no-pager"; exit 1; }
