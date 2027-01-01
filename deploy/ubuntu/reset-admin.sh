#!/usr/bin/env bash
# Đặt lại mật khẩu (và gỡ tạm khóa) khi quên mật khẩu hoặc đăng nhập báo sai.
#   sudo bash deploy/ubuntu/reset-admin.sh            # Admin đầu tiên
#   sudo bash deploy/ubuntu/reset-admin.sh lananh      # tài khoản khác (tên đăng nhập hoặc email)
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo"; exit 1; }
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
JAR="$APP_DIR/backend/target/metamindcrew-backend.jar"
[[ -f $JAR ]] || { echo "Chưa biên dịch: chạy sudo bash deploy/ubuntu/install.sh"; exit 1; }
DATABASE_URL="$(grep -E '^DATABASE_URL=' /etc/metamindcrew/metamindcrew.env | cut -d= -f2-)" \
  java -Dstdout.encoding=UTF-8 -cp "$JAR" vn.metamindcrew.tools.ResetAdmin "$@"
