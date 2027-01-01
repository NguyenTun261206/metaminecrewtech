#!/usr/bin/env bash
# Gỡ dịch vụ Meta-mind-crew khỏi Ubuntu (GIỮ database, file cấu hình và bản sao lưu).
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo"; exit 1; }
systemctl disable --now metamindcrew 2>/dev/null || true
rm -f /etc/systemd/system/metamindcrew.service /etc/nginx/sites-enabled/metamindcrew /etc/nginx/sites-available/metamindcrew
systemctl daemon-reload; nginx -t -q && systemctl reload nginx || true
echo "Đã gỡ dịch vụ. Còn giữ: /etc/metamindcrew (cấu hình), database 'metamindcrew', /var/backups/metamindcrew."
