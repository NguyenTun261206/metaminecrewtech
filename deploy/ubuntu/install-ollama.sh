#!/usr/bin/env bash
# =====================================================================
#  Cài AI Ollama ngay trên máy chủ Ubuntu cho Meta-mind-crew (miễn phí, dữ liệu không ra ngoài)
#     sudo bash deploy/ubuntu/install-ollama.sh            # cài + tải model theo RAM
#     sudo bash deploy/ubuntu/install-ollama.sh --models "qwen2.5:3b bge-m3"   # tự chọn model
#  - Ollama chỉ nghe 127.0.0.1:11434 (không mở ra Internet, không cần mở cổng AWS).
#  - Giữ model nạp sẵn để trả lời nhanh; backend tự dùng Ollama trước, khóa AI trên mạng làm dự phòng.
# =====================================================================
set -euo pipefail
MODELS=""; RESTART=1
while [[ $# -gt 0 ]]; do
  case "$1" in
    --models) MODELS="$2"; shift 2 ;;
    --no-restart) RESTART=0; shift ;;
    -h|--help) sed -n 2,8p "$0"; exit 0 ;;
    *) echo "Không hiểu tham số: $1"; exit 1 ;;
  esac
done
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo: sudo bash $0"; exit 1; }
say() { printf '\n\033[1;32m==> %s\033[0m\n' "$*"; }
ENV_FILE="/etc/metamindcrew/metamindcrew.env"
RAM_MB=$(awk '/MemTotal/ {print int($2/1024)}' /proc/meminfo)
CPUS=$(nproc)

say "1/4 Cài Ollama (bản chính thức từ ollama.com)"
if ! command -v ollama >/dev/null; then
  command -v zstd >/dev/null || apt-get install -y -qq zstd >/dev/null || true
  curl -fsSL https://ollama.com/install.sh -o /tmp/ollama-install.sh
  sh /tmp/ollama-install.sh
  rm -f /tmp/ollama-install.sh
else
  echo "Đã có: $(ollama --version 2>/dev/null | head -1)"
fi

say "2/4 Cấu hình: chỉ nghe nội bộ, giữ model trong bộ nhớ, chạy song song"
LOADED=2; PAR=2
(( RAM_MB >= 12000 )) && LOADED=3 && PAR=4
mkdir -p /etc/systemd/system/ollama.service.d
cat > /etc/systemd/system/ollama.service.d/override.conf <<CONF
[Service]
Environment="OLLAMA_HOST=127.0.0.1:11434"
Environment="OLLAMA_KEEP_ALIVE=30m"
Environment="OLLAMA_NUM_PARALLEL=$PAR"
Environment="OLLAMA_MAX_LOADED_MODELS=$LOADED"
Environment="OLLAMA_FLASH_ATTENTION=1"
Environment="OLLAMA_KV_CACHE_TYPE=q8_0"
CONF
systemctl daemon-reload
systemctl enable --now ollama >/dev/null 2>&1 || true
systemctl restart ollama
for i in $(seq 1 30); do curl -fsS http://127.0.0.1:11434/api/version >/dev/null 2>&1 && break; sleep 1; done
curl -fsS http://127.0.0.1:11434/api/version || { echo "!! Ollama chưa chạy: sudo journalctl -u ollama -n 50"; exit 1; }
echo

say "3/4 Tải model (RAM ${RAM_MB} MB, ${CPUS} CPU)"
if [[ -z $MODELS ]]; then
  if   (( RAM_MB >= 12000 )); then MODELS="qwen2.5:3b qwen2.5:1.5b bge-m3"
  elif (( RAM_MB >= 6000 ));  then MODELS="qwen2.5:3b bge-m3"          # 8 GB: 1 model trò chuyện dùng chung cho việc nhẹ
  elif (( RAM_MB >= 3500 ));  then MODELS="qwen2.5:1.5b bge-m3"
  else MODELS="qwen2.5:0.5b"; echo "RAM thấp: chỉ tải model rất nhỏ, chất lượng trả lời hạn chế."; fi
fi
for m in $MODELS; do echo "-- $m"; ollama pull "$m"; done

say "4/4 Nối với Meta-mind-crew"
if [[ -f $ENV_FILE ]]; then
  if grep -q '^OLLAMA_URL=' "$ENV_FILE"; then sed -i 's|^OLLAMA_URL=.*|OLLAMA_URL=http://127.0.0.1:11434|' "$ENV_FILE"
  else printf '\n# AI Ollama chạy trên chính máy này\nOLLAMA_URL=http://127.0.0.1:11434\n' >> "$ENV_FILE"; fi
  [[ $RESTART == 1 ]] && systemctl restart metamindcrew && echo "Đã khởi động lại metamindcrew."
else
  echo "Chưa thấy $ENV_FILE – chạy install.sh trước (hoặc cùng lúc: install.sh --ollama)."
fi
echo
echo "======================================================================"
echo " Ollama đang chạy nội bộ tại 127.0.0.1:11434 với: $MODELS"
echo " Quản lý trên web: Admin › Trí tuệ nhân tạo › AI trên máy chủ (Ollama)"
echo " Xem log: sudo journalctl -u ollama -f"
echo "======================================================================"
