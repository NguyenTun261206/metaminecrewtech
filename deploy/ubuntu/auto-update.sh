#!/usr/bin/env bash
# =====================================================================
#  Tự cập nhật Meta-mind-crew trên Ubuntu mỗi khi bạn đẩy mã lên GitHub (deploy-git.bat)
#     sudo bash deploy/ubuntu/auto-update.sh --enable          # bật: kiểm tra GitHub mỗi 2 phút
#     sudo bash deploy/ubuntu/auto-update.sh --enable 5        # kiểm tra mỗi 5 phút
#     sudo bash deploy/ubuntu/auto-update.sh --status          # xem đang bật chưa, lần cập nhật gần nhất
#     sudo bash deploy/ubuntu/auto-update.sh --disable         # tắt
#     sudo bash deploy/ubuntu/auto-update.sh --run             # chạy ngay một lần (bộ hẹn giờ gọi lệnh này)
#  - Chỉ sửa giao diện (frontend) thì cập nhật ngay, không khởi động lại.
#  - Sửa backend/database thì biên dịch lại và khởi động lại (web gián đoạn khoảng 20–40 giây).
#  - Bản mới lỗi (biên dịch hỏng, không chạy được) thì tự quay về bản cũ và bỏ qua bản lỗi đó
#    cho tới khi bạn đẩy bản sửa.
# =====================================================================
set -euo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo: sudo bash $0 $*"; exit 1; }
APP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SELF="$APP_DIR/deploy/ubuntu/auto-update.sh"
STATE="/var/lib/metamindcrew/auto-update"
LOG="/var/log/metamindcrew-autoupdate.log"
UNIT="metamindcrew-autoupdate"
OWNER="$(stat -c %U "$APP_DIR")"
PORT="$(grep -E '^PORT=' /etc/metamindcrew/metamindcrew.env 2>/dev/null | cut -d= -f2 || true)"; PORT="${PORT:-8080}"
mkdir -p "$STATE"
log() { echo "$(date '+%F %T') $*" | tee -a "$LOG"; }
g() { sudo -u "$OWNER" git -C "$APP_DIR" "$@"; }

enable() {
  local min="${1:-2}"
  [[ $min =~ ^[0-9]+$ && $min -ge 1 && $min -le 60 ]] || { echo "Số phút phải từ 1 đến 60"; exit 1; }
  [[ -d $APP_DIR/.git ]] || { echo "Thư mục $APP_DIR không phải bản clone từ GitHub."; exit 1; }
  echo "==> Thử kết nối GitHub…"
  if ! timeout 60 sudo -u "$OWNER" env GIT_TERMINAL_PROMPT=0 git -C "$APP_DIR" fetch -q; then
    echo "!! Không lấy được mã từ GitHub mà không cần nhập mật khẩu."
    echo "   Nếu repo để riêng tư, chạy một lần (dán token GitHub khi được hỏi):"
    echo "     cd $APP_DIR && git config credential.helper store && git pull"
    exit 1
  fi
  cat > /etc/systemd/system/$UNIT.service <<EOF
[Unit]
Description=Meta-mind-crew: tự cập nhật từ GitHub
After=network-online.target
[Service]
Type=oneshot
ExecStart=/bin/bash $SELF --run
TimeoutStartSec=20min
EOF
  cat > /etc/systemd/system/$UNIT.timer <<EOF
[Unit]
Description=Meta-mind-crew: kiểm tra GitHub mỗi $min phút
[Timer]
OnBootSec=2min
OnUnitActiveSec=${min}min
Persistent=true
[Install]
WantedBy=timers.target
EOF
  systemctl daemon-reload
  systemctl enable --now $UNIT.timer >/dev/null
  log "Bật tự cập nhật, kiểm tra mỗi $min phút"
  echo "Đã bật. Từ giờ chạy deploy-git.bat trên Windows là máy chủ tự cập nhật trong vòng $min phút."
  echo "Xem nhật ký: sudo tail -f $LOG"
}

disable() {
  systemctl disable --now $UNIT.timer >/dev/null 2>&1 || true
  rm -f /etc/systemd/system/$UNIT.timer /etc/systemd/system/$UNIT.service
  systemctl daemon-reload
  log "Tắt tự cập nhật"; echo "Đã tắt tự cập nhật."
}

status() {
  if systemctl is-active -q $UNIT.timer; then echo "Tự cập nhật: ĐANG BẬT"; systemctl list-timers $UNIT.timer --no-pager | sed -n 1,2p
  else echo "Tự cập nhật: đang tắt (bật: sudo bash $SELF --enable)"; fi
  echo "Bản đang chạy: $(g log -1 --format='%h %cd %s' --date=format:'%d/%m %H:%M' 2>/dev/null)"
  [[ -f $STATE/bad ]] && echo "Đang bỏ qua bản lỗi: $(cat "$STATE/bad") – đẩy bản sửa lên GitHub là tự cập nhật lại."
  echo "--- 10 dòng nhật ký gần nhất ($LOG)"; tail -10 "$LOG" 2>/dev/null || true
}

health() { for i in $(seq 1 60); do curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1 && return 0; sleep 2; done; return 1; }

run() {
  exec 9>"$STATE/lock"
  flock -n 9 || { echo "Đang có lần cập nhật khác chạy."; exit 0; }
  timeout 90 sudo -u "$OWNER" env GIT_TERMINAL_PROMPT=0 git -C "$APP_DIR" fetch -q || { log "!! Không kết nối được GitHub"; exit 1; }
  local old new up
  old="$(g rev-parse HEAD)"; up="$(g rev-parse '@{u}')"
  [[ $old == "$up" ]] && exit 0
  [[ -f $STATE/bad && $(cat "$STATE/bad") == "$up" ]] && exit 0
  if ! g merge-base --is-ancestor HEAD '@{u}'; then log "!! Mã trên máy chủ bị sửa tay hoặc lệch GitHub – không tự cập nhật. Kiểm tra: cd $APP_DIR && git status"; exit 1; fi
  local files; files="$(g diff --name-only "$old" "$up")"
  log "Có bản mới ${up:0:7}: $(g log -1 --format=%s "$up")"
  g merge -q --ff-only '@{u}'
  chmod -R o+rX "$APP_DIR/frontend" 2>/dev/null || true
  if ! grep -qE '^(backend|database)/' <<<"$files"; then
    log "Chỉ đổi giao diện/tài liệu – đã cập nhật, không cần khởi động lại"
    rm -f "$STATE/bad"; exit 0
  fi
  log "Đổi backend – biên dịch và khởi động lại"
  if bash "$APP_DIR/deploy/ubuntu/update.sh" --no-pull >>"$LOG" 2>&1 && health; then
    log "Xong: đang chạy ${up:0:7}"; rm -f "$STATE/bad"; exit 0
  fi
  log "!! Bản ${up:0:7} lỗi – quay về bản cũ ${old:0:7}"
  echo "$up" > "$STATE/bad"
  g reset -q --hard "$old"
  if bash "$APP_DIR/deploy/ubuntu/update.sh" --no-pull >>"$LOG" 2>&1 && health; then log "Đã quay về ${old:0:7}, web vẫn chạy bản cũ"
  else log "!! Quay về bản cũ cũng lỗi – xem: sudo journalctl -u metamindcrew -n 80"; fi
  exit 1
}

case "${1:-}" in
  --enable) enable "${2:-2}" ;;
  --disable) disable ;;
  --status) status ;;
  --run) run ;;
  *) sed -n 2,13p "$0"; exit 1 ;;
esac
