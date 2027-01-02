#!/usr/bin/env bash
# =====================================================================
#  Cài Meta-mind-crew lên máy chủ Ubuntu 22.04 / 24.04 (AWS, Lightsail, VPS…)
#  Chạy từ thư mục mã nguồn đã clone:
#     sudo bash deploy/ubuntu/install.sh                       # database PostgreSQL ngay trên máy
#     sudo bash deploy/ubuntu/install.sh --db neon             # dùng Neon (hỏi chuỗi kết nối)
#     sudo bash deploy/ubuntu/install.sh --domain test.metamindcrew.tech --email ban@gmail.com   # kèm HTTPS
#     sudo bash deploy/ubuntu/install.sh --domain metamindcrew.tech --www --email ban@gmail.com  # cả www
#       thêm --redirect-from duannguyentuan.id.vn : tên miền cũ (và www) tự chuyển sang tên miền mới, giữ đường dẫn
#     sudo bash deploy/ubuntu/install.sh --ollama              # kèm AI Ollama chạy ngay trên máy (miễn phí)
#  Chạy lại lần nữa an toàn: giữ nguyên file cấu hình và database đã có.
# =====================================================================
set -euo pipefail

DB_MODE="local"; DOMAIN=""; EMAIL=""; PORT="8080"; WWW=0; OLLAMA=0; OLD=""
while [[ $# -gt 0 ]]; do
  case "$1" in
    --db) DB_MODE="$2"; shift 2 ;;
    --domain) DOMAIN="$2"; shift 2 ;;
    --email) EMAIL="$2"; shift 2 ;;
    --www) WWW=1; shift ;;
    --ollama) OLLAMA=1; shift ;;
    --redirect-from) OLD="$2"; shift 2 ;;
    --port) PORT="$2"; shift 2 ;;
    -h|--help) sed -n 2,12p "$0"; exit 0 ;;
    *) echo "Không hiểu tham số: $1"; exit 1 ;;
  esac
done

[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo: sudo bash $0 $*"; exit 1; }
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
[[ -f "$APP_DIR/backend/pom.xml" && -d "$APP_DIR/frontend" ]] || { echo "Không thấy backend/ và frontend/ trong $APP_DIR"; exit 1; }
SVC_USER="metamindcrew"
ENV_DIR="/etc/metamindcrew"; ENV_FILE="$ENV_DIR/metamindcrew.env"
DATA_DIR="/var/lib/metamindcrew"
say() { printf '\n\033[1;32m==> %s\033[0m\n' "$*"; }

say "1/7 Cài gói hệ thống (Java 21, Maven, nginx$([[ $DB_MODE == local ]] && echo ', PostgreSQL'))"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
PKGS="openjdk-21-jdk-headless maven nginx curl openssl git"
[[ $DB_MODE == local ]] && PKGS="$PKGS postgresql"
[[ -n $DOMAIN && -n $EMAIL ]] && PKGS="$PKGS certbot python3-certbot-nginx"
apt-get install -y -qq $PKGS >/dev/null
timedatectl set-timezone Asia/Ho_Chi_Minh 2>/dev/null || true

say "2/7 Tạo người dùng hệ thống '$SVC_USER'"
id "$SVC_USER" >/dev/null 2>&1 || useradd --system --home "$DATA_DIR" --create-home --shell /usr/sbin/nologin "$SVC_USER"
mkdir -p "$DATA_DIR" && chown -R "$SVC_USER:$SVC_USER" "$DATA_DIR"
# Người dùng dịch vụ cần đọc được mã nguồn (nếu clone trong /home/ubuntu thì mở quyền đi qua thư mục)
chmod o+rx "$APP_DIR"; d="$APP_DIR"; while [[ "$d" != "/" ]]; do d="$(dirname "$d")"; chmod o+x "$d" 2>/dev/null || true; done
chmod -R o+rX "$APP_DIR/frontend" "$APP_DIR/backend" "$APP_DIR/database" 2>/dev/null || true

if [[ -n $DOMAIN ]]; then SITE_URL="https://$DOMAIN"; else
  IP="$(curl -fsS --max-time 3 https://checkip.amazonaws.com 2>/dev/null || hostname -I | awk '{print $1}')"; IP="${IP//[$'\r\n ']/}"
  SITE_URL="http://$IP"
fi

say "3/7 File cấu hình $ENV_FILE"
mkdir -p "$ENV_DIR"; chmod 750 "$ENV_DIR"; chown root:"$SVC_USER" "$ENV_DIR"
if [[ ! -f $ENV_FILE ]]; then
  ADMIN_PW="Mmc-$(openssl rand -hex 5)"
  if [[ $DB_MODE == local ]]; then
    DB_PW="$(openssl rand -hex 16)"
    systemctl enable --now postgresql >/dev/null
    sudo -u postgres psql -qtc "SELECT 1 FROM pg_roles WHERE rolname='metamindcrew'" | grep -q 1 \
      && sudo -u postgres psql -qc "ALTER ROLE metamindcrew WITH LOGIN PASSWORD '$DB_PW'" \
      || sudo -u postgres psql -qc "CREATE ROLE metamindcrew WITH LOGIN PASSWORD '$DB_PW'"
    sudo -u postgres psql -qtc "SELECT 1 FROM pg_database WHERE datname='metamindcrew'" | grep -q 1 \
      || sudo -u postgres createdb -O metamindcrew metamindcrew
    DB_URL="postgresql://metamindcrew:$DB_PW@127.0.0.1:5432/metamindcrew"
  else
    echo "Dán chuỗi kết nối Neon (postgresql://...?sslmode=require), Enter để điền sau:"
    read -r DB_URL || true
    DB_URL="${DB_URL:-postgresql://DIEN_CHUOI_NEON_VAO_DAY}"
  fi
  umask 077
  cat > "$ENV_FILE" <<EOF
# Cấu hình Meta-mind-crew trên Ubuntu. Sửa xong: sudo systemctl restart metamindcrew
# KHÔNG đổi APP_SECRET sau khi đã chạy (khóa AI đã lưu sẽ không giải mã được).
DATABASE_URL=$DB_URL
APP_SECRET=$(openssl rand -hex 32)
PORT=$PORT
BIND_HOST=127.0.0.1
STATIC_DIR=$APP_DIR/frontend
SITE_URL=$SITE_URL
CORS_ORIGINS=$SITE_URL$([[ -n $DOMAIN && $WWW == 1 ]] && echo ",https://www.$DOMAIN")
APP_TIMEZONE=Asia/Ho_Chi_Minh
ADMIN_USERNAME=admin
ADMIN_EMAIL=
ADMIN_INITIAL_PASSWORD=$ADMIN_PW
# Trí tuệ nhân tạo (có thể thêm khóa trong trang Quản lý AI thay vì ở đây)
AI_API_URL=https://generativelanguage.googleapis.com/v1beta/openai
AI_API_KEY=
AI_MODEL=gemini-3.8-flash
# Email (Resend) – để trống là tắt gửi email
RESEND_API_KEY=
MAIL_FROM=
MAIL_REPLY_TO=
# Đăng nhập Google – thêm $SITE_URL vào "Authorized JavaScript origins" trên Google Cloud
GOOGLE_CLIENT_ID=
# Lưu ảnh ra ngoài database (tùy chọn)
CLOUDINARY_URL=
# Bot Telegram (tùy chọn)
TELEGRAM_BOT_TOKEN=
TELEGRAM_ADMIN_CHAT_ID=
EOF
  chown root:"$SVC_USER" "$ENV_FILE"; chmod 640 "$ENV_FILE"
  NEW_ENV=1
else
  echo "Đã có file cấu hình, giữ nguyên."
  if [[ -n $DOMAIN ]]; then
    # Gắn tên miền cho máy đã cài: đổi SITE_URL và thêm vào CORS_ORIGINS
    cp -p "$ENV_FILE" "$ENV_FILE.bak-$(date +%s)"
    sed -i "s|^SITE_URL=.*|SITE_URL=$SITE_URL|" "$ENV_FILE"
    grep -q "^CORS_ORIGINS=.*$SITE_URL" "$ENV_FILE" || sed -i "s|^CORS_ORIGINS=|CORS_ORIGINS=$SITE_URL,$([[ $WWW == 1 ]] && echo "https://www.$DOMAIN,")|" "$ENV_FILE"
    echo "   Đã đặt SITE_URL=$SITE_URL"
  fi
  NEW_ENV=0
fi

say "4/7 Biên dịch backend (lần đầu tải thư viện Maven mất vài phút)"
# Máy ít RAM (< 2 GB): thêm 2 GB swap để Maven và Java không bị hết bộ nhớ
MEM_MB=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
if [[ $MEM_MB -lt 2000 ]] && ! swapon --show | grep -q .; then
  echo "   RAM ${MEM_MB} MB: tạo swap 2 GB"
  fallocate -l 2G /swapfile 2>/dev/null || dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
  chmod 600 /swapfile && mkswap /swapfile >/dev/null && swapon /swapfile
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi
BUILD_LOG=/var/log/metamindcrew-build.log
mkdir -p "$DATA_DIR/.m2"
if ! (cd "$APP_DIR/backend" && MAVEN_OPTS="-Xmx512m" mvn -B -Dmaven.repo.local="$DATA_DIR/.m2" package -DskipTests > "$BUILD_LOG" 2>&1); then
  echo "!! Biên dịch lỗi. 30 dòng cuối của $BUILD_LOG:"; tail -30 "$BUILD_LOG"; exit 1
fi
JAR="$APP_DIR/backend/target/metamindcrew-backend.jar"
[[ -f $JAR ]] || { echo "Biên dịch lỗi: không thấy $JAR (xem $BUILD_LOG)"; exit 1; }
chmod -R o+rX "$APP_DIR/backend/target"

say "5/7 Dịch vụ systemd 'metamindcrew' (tự chạy lại khi lỗi hoặc khởi động máy)"
cat > /etc/systemd/system/metamindcrew.service <<EOF
[Unit]
Description=Meta-mind-crew (backend Java + giao diện)
After=network-online.target postgresql.service
Wants=network-online.target

[Service]
User=$SVC_USER
Group=$SVC_USER
WorkingDirectory=$DATA_DIR
EnvironmentFile=$ENV_FILE
ExecStart=/usr/bin/java -XX:MaxRAMPercentage=$([[ $MEM_MB -lt 1500 ]] && echo 55 || echo 65) -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -jar $JAR
Restart=always
RestartSec=5
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=full
ProtectHome=read-only
ReadWritePaths=$DATA_DIR

[Install]
WantedBy=multi-user.target
EOF
systemctl daemon-reload
systemctl enable metamindcrew >/dev/null
systemctl restart metamindcrew

say "6/7 nginx (cổng 80/443 → backend 127.0.0.1:$PORT)"
V6=""; [[ -s /proc/net/if_inet6 ]] && V6="listen [::]:80;"
cat > /etc/nginx/sites-available/metamindcrew <<EOF
server {
    listen 80;
    $V6
    server_name ${DOMAIN:-_}$([[ -n $DOMAIN && $WWW == 1 ]] && echo " www.$DOMAIN");
    client_max_body_size 20m;

    # Thông báo, chat thời gian thực (Server-Sent Events): không đệm, giữ kết nối lâu
    location = /api/live {
        proxy_pass http://127.0.0.1:$PORT;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_buffering off;
        proxy_cache off;
        proxy_read_timeout 1h;
    }
    # Trợ lý trả lời dần từng chữ (AI Ollama): không đệm để chữ hiện ngay
    location = /api/assistant/stream {
        proxy_pass http://127.0.0.1:$PORT;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_buffering off;
        proxy_cache off;
        proxy_read_timeout 300s;
    }
    location / {
        proxy_pass http://127.0.0.1:$PORT;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Forwarded-For \$remote_addr;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_read_timeout 300s;
    }
}
EOF
ln -sf /etc/nginx/sites-available/metamindcrew /etc/nginx/sites-enabled/metamindcrew
rm -f /etc/nginx/sites-enabled/default
nginx -t -q && systemctl reload nginx
if command -v ufw >/dev/null && ufw status | grep -q "Status: active"; then ufw allow 'Nginx Full' >/dev/null; fi
if [[ -n $DOMAIN && -n $EMAIL ]]; then
  say "   Xin chứng chỉ HTTPS cho $DOMAIN (tên miền phải trỏ về IP máy này)"
  certbot --nginx -d "$DOMAIN" $([[ $WWW == 1 ]] && echo "-d www.$DOMAIN") --non-interactive --agree-tos -m "$EMAIL" --redirect || echo "!! Chưa xin được HTTPS. Kiểm tra bản ghi DNS rồi chạy: sudo certbot --nginx -d $DOMAIN"
  # Bật HTTP/2 cho HTTPS: tải nhiều file JS/CSS song song trên một kết nối (web nhanh hơn rõ khi máy chủ ở xa)
  if nginx -v 2>&1 | grep -qE '1\.(2[5-9]|[3-9][0-9])'; then
    grep -q 'http2 on;' /etc/nginx/sites-available/metamindcrew || sed -i '0,/listen 443 ssl;/s//listen 443 ssl;\n    http2 on;/' /etc/nginx/sites-available/metamindcrew
  else
    sed -i 's/listen 443 ssl;/listen 443 ssl http2;/; s/listen \[::\]:443 ssl;/listen [::]:443 ssl http2;/' /etc/nginx/sites-available/metamindcrew
  fi
  # Vào bằng IP (http://IP) thì chuyển sang tên miền, thay vì trang 404 của nginx
  cat > /etc/nginx/sites-available/metamindcrew-ip <<IPCONF
server {
    listen 80 default_server;
    $([[ -s /proc/net/if_inet6 ]] && echo "listen [::]:80 default_server;")
    server_name _;
    return 301 https://$DOMAIN\$request_uri;
}
IPCONF
  ln -sf /etc/nginx/sites-available/metamindcrew-ip /etc/nginx/sites-enabled/metamindcrew-ip
  nginx -t -q && systemctl reload nginx
  # Tên miền cũ → tên miền mới (liên kết cũ trong email, mã QR, bài đăng vẫn dùng được)
  if [[ -n $OLD ]]; then
    say "   Chuyển $OLD (và www.$OLD) sang https://$DOMAIN"
    cat > /etc/nginx/sites-available/metamindcrew-old <<OLDCONF
server {
    listen 80;
    $([[ -s /proc/net/if_inet6 ]] && echo "listen [::]:80;")
    server_name $OLD www.$OLD;
    return 301 https://$DOMAIN\$request_uri;
}
OLDCONF
    ln -sf /etc/nginx/sites-available/metamindcrew-old /etc/nginx/sites-enabled/metamindcrew-old
    nginx -t -q && systemctl reload nginx
    OLD_NAMES="-d $OLD"
    # chỉ xin cho www.<cũ> khi nó trỏ cùng máy với <cũ> (nếu còn trỏ Render thì bỏ qua để không hỏng cả lần xin)
    A1="$(getent ahostsv4 "$OLD" | awk 'NR==1{print $1}')"; A2="$(getent ahostsv4 "www.$OLD" | awk 'NR==1{print $1}')"
    [[ -n $A2 && $A2 == "$A1" ]] && OLD_NAMES="$OLD_NAMES -d www.$OLD"
    certbot --nginx $OLD_NAMES --non-interactive --agree-tos -m "$EMAIL" --no-redirect \
      || echo "!! Chưa xin được HTTPS cho $OLD: kiểm tra bản ghi A của $OLD trỏ về IP máy này (http vẫn tự chuyển)."
    nginx -t -q && systemctl reload nginx
  fi
fi

if [[ $DB_MODE == local ]]; then
  # Sao lưu database mỗi đêm, giữ 7 bản trong /var/backups/metamindcrew
  cat > /etc/cron.daily/metamindcrew-db <<'EOF'
#!/bin/sh
mkdir -p /var/backups/metamindcrew
sudo -u postgres pg_dump -Fc metamindcrew > /var/backups/metamindcrew/mmc-$(date +%F).dump 2>/dev/null
find /var/backups/metamindcrew -name 'mmc-*.dump' -mtime +7 -delete
EOF
  chmod 755 /etc/cron.daily/metamindcrew-db
fi

if [[ $OLLAMA == 1 ]]; then bash "$APP_DIR/deploy/ubuntu/install-ollama.sh" --no-restart; systemctl restart metamindcrew; fi

say "7/7 Chờ backend khởi động"
for i in $(seq 1 60); do curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1 && break; sleep 2; done
if curl -fsS "http://127.0.0.1:$PORT/api/health"; then
  echo
  echo "======================================================================"
  echo " Đã chạy: $SITE_URL"
  [[ $NEW_ENV == 1 ]] && echo " Đăng nhập Admin: admin / $(grep ^ADMIN_INITIAL_PASSWORD= "$ENV_FILE" | cut -d= -f2)   (đổi ngay sau lần đầu)"
  echo " Cấu hình: sudo nano $ENV_FILE   rồi   sudo systemctl restart metamindcrew"
  echo " Xem log:  sudo journalctl -u metamindcrew -f"
  echo " Cập nhật: sudo bash $APP_DIR/deploy/ubuntu/update.sh"
  echo " Nhớ mở cổng 80 (và 443 nếu có HTTPS) trong Security Group / Networking của AWS."
  echo "======================================================================"
else
  echo "!! Backend chưa chạy. Xem lỗi: sudo journalctl -u metamindcrew -n 80 --no-pager"
  exit 1
fi
