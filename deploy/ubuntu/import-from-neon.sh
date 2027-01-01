#!/usr/bin/env bash
# =====================================================================
#  Chuyển TOÀN BỘ dữ liệu từ Neon về PostgreSQL trên máy Ubuntu này (chạy một lần).
#  Cần chạy install.sh trước (chế độ database trên máy, mặc định).
#     sudo bash deploy/ubuntu/import-from-neon.sh "postgresql://user:pass@ep-xxx.neon.tech/neondb?sslmode=require"
#  Dữ liệu trên Neon KHÔNG bị xóa hay thay đổi (chỉ đọc). Database trên máy này sẽ bị GHI ĐÈ.
# =====================================================================
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo"; exit 1; }
SRC="${1:-}"
[[ -z $SRC ]] && { echo "Dán chuỗi kết nối Neon (postgresql://...):"; read -r SRC; }
[[ $SRC == postgres* ]] || { echo "Chuỗi kết nối không hợp lệ"; exit 1; }
ENV_FILE=/etc/metamindcrew/metamindcrew.env
[[ -f $ENV_FILE ]] || { echo "Chưa cài: chạy sudo bash deploy/ubuntu/install.sh trước"; exit 1; }
grep -q '^DATABASE_URL=postgresql://metamindcrew:.*@127.0.0.1' "$ENV_FILE" || { echo "Máy này đang không dùng database trên máy (DATABASE_URL khác). Dừng để an toàn."; exit 1; }
DUMP="/var/backups/metamindcrew/neon-$(date +%F-%H%M).dump"
mkdir -p /var/backups/metamindcrew

echo "==> Cài pg_dump cùng phiên bản với máy chủ Neon"
add_pgdg() {
  [[ -f /etc/apt/sources.list.d/pgdg.list ]] && return
  apt-get install -y -qq curl ca-certificates gnupg >/dev/null
  install -d /usr/share/postgresql-common/pgdg
  curl -fsSL https://www.postgresql.org/media/keys/ACCC4CF8.asc -o /usr/share/postgresql-common/pgdg/apt.postgresql.org.asc
  echo "deb [signed-by=/usr/share/postgresql-common/pgdg/apt.postgresql.org.asc] https://apt.postgresql.org/pub/repos/apt $(. /etc/os-release; echo "$VERSION_CODENAME")-pgdg main" > /etc/apt/sources.list.d/pgdg.list
  apt-get update -qq
}
PSQL="$(ls /usr/lib/postgresql/*/bin/psql 2>/dev/null | sort -V | tail -1)"
[[ -n $PSQL ]] || { add_pgdg; apt-get install -y -qq postgresql-client-17 >/dev/null; PSQL=/usr/lib/postgresql/17/bin/psql; }
VER="$("$PSQL" "$SRC" -tAc 'SHOW server_version_num' 2>/dev/null | tr -d ' ')"
[[ $VER =~ ^[0-9]+$ ]] || { echo "Không kết nối được Neon. Kiểm tra lại chuỗi kết nối (hoặc Neon đang tạm ngủ, thử lại sau vài giây)."; exit 1; }
MAJOR=$((VER / 10000))
echo "   Neon đang chạy PostgreSQL $MAJOR"
if [[ ! -x /usr/lib/postgresql/$MAJOR/bin/pg_dump ]]; then add_pgdg; apt-get install -y -qq "postgresql-client-$MAJOR" >/dev/null; fi
PGBIN=/usr/lib/postgresql/$MAJOR/bin

echo "==> Tải dữ liệu từ Neon về $DUMP (chỉ đọc, Neon giữ nguyên)"
"$PGBIN/pg_dump" --format=custom --no-owner --no-privileges --dbname="$SRC" --file="$DUMP"
ls -lh "$DUMP"

echo "Database 'metamindcrew' trên máy này sẽ bị XÓA và thay bằng dữ liệu Neon. Gõ CO để tiếp tục:"
read -r OK; [[ $OK == CO ]] || { echo "Đã hủy. Bản tải về vẫn ở $DUMP"; exit 0; }

echo "==> Sao lưu database hiện tại trên máy rồi ghi đè"
sudo -u postgres pg_dump -Fc metamindcrew > "/var/backups/metamindcrew/truoc-khi-nhap-$(date +%F-%H%M).dump" || true
systemctl stop metamindcrew
sudo -u postgres psql -q -d metamindcrew -c "DROP SCHEMA public CASCADE; CREATE SCHEMA public AUTHORIZATION metamindcrew;"
DB_URL="$(grep '^DATABASE_URL=' "$ENV_FILE" | cut -d= -f2-)"
# Neon có thể mới hơn PostgreSQL trên máy: bỏ qua vài lệnh SET chỉ bản mới có (không ảnh hưởng dữ liệu)
"$PGBIN/pg_restore" --no-owner --no-privileges --role=metamindcrew --dbname="$DB_URL" "$DUMP" 2>&1 | grep -v "extension\|COMMENT ON\|transaction_timeout\|unrecognized configuration parameter\|errors ignored on restore\|^pg_restore: error: could not execute query: ERROR:  unrecognized\|Command was: SET" || true
echo "Dán APP_SECRET đang đặt trên Render (Render › metamindcrew-api › Environment), Enter để bỏ qua."
echo "  Cần để giữ khóa AI đã lưu và xác thực 2 lớp (2FA) của các tài khoản:"
read -r SECRET || true
if [[ -n ${SECRET:-} ]]; then
  cp -p "$ENV_FILE" "$ENV_FILE.bak-$(date +%s)"
  sed -i "s|^APP_SECRET=.*|APP_SECRET=$SECRET|" "$ENV_FILE"
  echo "   Đã thay APP_SECRET (bản cũ lưu ở $ENV_FILE.bak-*)"
fi
systemctl start metamindcrew
PORT="$(grep -E '^PORT=' "$ENV_FILE" | cut -d= -f2)"; PORT="${PORT:-8080}"
for i in $(seq 1 60); do curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1 && break; sleep 2; done
echo
echo "Xong. Số thành viên trên máy này: $(sudo -u postgres psql -qtA -d metamindcrew -c 'SELECT COUNT(*) FROM users')"
echo "Mật khẩu đăng nhập của mọi người giữ nguyên (cần đăng nhập lại)."
[[ -z ${SECRET:-} ]] && echo "Chưa nhập APP_SECRET: vào Quản lý AI thêm lại khóa AI; ai bật 2FA thì Admin tắt giúp 2FA cho họ."
