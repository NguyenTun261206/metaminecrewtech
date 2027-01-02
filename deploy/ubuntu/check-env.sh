#!/usr/bin/env bash
# Kiểm tra file cấu hình Meta-mind-crew trên Ubuntu (không in giá trị bí mật) và tình trạng dịch vụ.
#   sudo bash deploy/ubuntu/check-env.sh
set -uo pipefail
[[ $EUID -eq 0 ]] || { echo "Hãy chạy bằng sudo"; exit 1; }
F="${1:-/etc/metamindcrew/metamindcrew.env}"
[[ -f $F ]] || { echo "Không thấy $F – chạy sudo bash deploy/ubuntu/install.sh trước"; exit 1; }
python3 - "$F" <<'PY'
import re, sys
from urllib.parse import urlparse
f = sys.argv[1]
raw = open(f, "rb").read()
ok = lambda m: print("  \033[32mĐÚNG\033[0m  " + m)
warn = lambda m: print("  \033[33mLƯU Ý\033[0m " + m)
bad = lambda m: print("  \033[31mLỖI\033[0m   " + m)
print("Kiểm tra", f)
if b"\r" in raw: bad("file có ký tự xuống dòng Windows (CRLF): chạy  sudo sed -i 's/\\r$//' " + f)
env, seen = {}, {}
for n, line in enumerate(raw.decode("utf-8-sig").splitlines(), 1):
    s = line.strip()
    if not s or s.startswith("#"): continue
    if "=" not in s: bad(f"dòng {n} không có dấu ="); continue
    k, v = s.split("=", 1); k, v = k.strip(), v.strip()
    if k in seen: warn(f"{k} khai báo 2 lần (dòng {seen[k]} và {n}), dòng sau thắng")
    if len(v) >= 2 and v[0] == v[-1] and v[0] in "\"'": warn(f"{k} có dấu ngoặc kép bao quanh – systemd giữ nguyên dấu ngoặc, nên bỏ đi")
    seen[k] = n; env[k] = v

db = env.get("DATABASE_URL", "")
if not db.startswith("postgres"): bad("DATABASE_URL trống hoặc sai")
else:
    h = urlparse(db).hostname or ""
    if "neon.tech" in h: warn("DATABASE_URL đang trỏ tới Neon (máy này dự định dùng PostgreSQL trên máy)")
    elif h in ("127.0.0.1", "localhost"): ok("DATABASE_URL: PostgreSQL trên máy này")
    else: warn("DATABASE_URL trỏ tới máy chủ " + h)
s = env.get("APP_SECRET", "")
ok(f"APP_SECRET có {len(s)} ký tự") if len(s) >= 32 else bad("APP_SECRET trống hoặc quá ngắn (cần ≥ 32 ký tự)")
site = env.get("SITE_URL", "")
ok("SITE_URL = " + site) if re.match(r"^https?://[^/\s]+$", site) else bad("SITE_URL phải dạng http://IP hoặc https://ten-mien (không có / ở cuối)")
cors = [c.strip() for c in env.get("CORS_ORIGINS", "").split(",") if c.strip()]
badc = [c for c in cors if not re.match(r"^https?://", c)]
if badc: bad("CORS_ORIGINS thiếu http(s):// ở: " + ", ".join(badc))
if site and site not in cors: warn("CORS_ORIGINS chưa có SITE_URL (" + site + ")")
if not badc: ok(f"CORS_ORIGINS: {len(cors)} địa chỉ")
ok("BIND_HOST=127.0.0.1 (chỉ nhận qua nginx)") if env.get("BIND_HOST") == "127.0.0.1" else warn("BIND_HOST nên là 127.0.0.1")
sd = env.get("STATIC_DIR", "")
import os
ok("STATIC_DIR có index.html") if os.path.isfile(os.path.join(sd, "index.html")) else bad("STATIC_DIR không trỏ tới thư mục frontend (cần đường dẫn tuyệt đối): " + sd)
m = env.get("AI_MODEL", "")
if re.match(r"^gemini-(1\.|2\.0|2\.5)", m): bad(f"AI_MODEL={m} đã bị Google ngừng, đổi thành gemini-3.8-flash")
elif m: ok("AI_MODEL = " + m)
k = env.get("AI_API_KEY", "")
if not k: warn("AI_API_KEY trống – thêm khóa trong trang Quản lý AI, hoặc điền ở đây")
elif k.startswith("AIza"): ok("AI_API_KEY dạng khóa Gemini (AIza…)")
else: warn("AI_API_KEY không phải dạng AIza… – vào Quản lý AI bấm Thử khóa để chắc chắn")
r = env.get("RESEND_API_KEY", "")
if not r: warn("RESEND_API_KEY trống – web không gửi email")
elif not r.startswith("re_"): bad("RESEND_API_KEY phải bắt đầu bằng re_")
else:
    ok("RESEND_API_KEY đúng dạng")
    mf = env.get("MAIL_FROM", "")
    ok("MAIL_FROM = " + mf) if re.search(r"@[\w.-]+\.\w+", mf) else bad("MAIL_FROM thiếu hoặc sai, vd: Meta-mind-crew <no-reply@duannguyentuan.id.vn>")
g = env.get("GOOGLE_CLIENT_ID", "")
if g: ok("GOOGLE_CLIENT_ID đúng dạng") if g.endswith(".apps.googleusercontent.com") else bad("GOOGLE_CLIENT_ID sai dạng")
t = env.get("TELEGRAM_BOT_TOKEN", "")
if t: ok("TELEGRAM_BOT_TOKEN đúng dạng") if re.match(r"^\d+:[\w-]{30,}$", t) else bad("TELEGRAM_BOT_TOKEN sai dạng")
c = env.get("TELEGRAM_ADMIN_CHAT_ID", "")
if c and not c.lstrip("-").isdigit(): bad("TELEGRAM_ADMIN_CHAT_ID phải là số")
cl = env.get("CLOUDINARY_URL", "")
if cl and not cl.startswith("cloudinary://"): bad("CLOUDINARY_URL phải bắt đầu bằng cloudinary://")
PY
echo
echo "Quyền file: $(stat -c '%A %U:%G' "$F")   (nên là -rw-r----- root:metamindcrew)"
echo "Dịch vụ:   $(systemctl is-active metamindcrew 2>/dev/null)   | nginx: $(systemctl is-active nginx 2>/dev/null)   | PostgreSQL: $(systemctl is-active postgresql 2>/dev/null)"
PORT="$(grep -E '^PORT=' "$F" | cut -d= -f2)"; PORT="${PORT:-8080}"
echo "Backend:   $(curl -fsS --max-time 5 "http://127.0.0.1:$PORT/api/health" 2>/dev/null || echo 'KHÔNG phản hồi – xem: sudo journalctl -u metamindcrew -n 80 --no-pager')"
if [[ ! -f /etc/systemd/system/metamindcrew.service ]]; then
  echo "Qua nginx: (bỏ qua)"
  echo
  echo "!! Chưa có dịch vụ metamindcrew: lần cài trước dừng giữa chừng (thường ở bước biên dịch)."
  echo "   Chạy lại: sudo bash deploy/ubuntu/install.sh   (giữ nguyên file cấu hình này)"
  [[ -f /var/log/metamindcrew-build.log ]] && { echo "   Lỗi biên dịch lần trước:"; tail -15 /var/log/metamindcrew-build.log; }
  exit 0
fi
SITE="$(grep -E '^SITE_URL=' "$F" | cut -d= -f2-)"
if [[ $SITE == https://* ]]; then
  H="${SITE#https://}"
  # Thử HTTPS ngay trên máy (không qua Internet): nếu được mà ngoài vào không được thì là chưa mở cổng 443 trên AWS
  HOME_HTML="$(curl -sS --max-time 8 --resolve "$H:443:127.0.0.1" "https://$H/" 2>/dev/null || true)"
  R="$(curl -sS --max-time 5 -o /dev/null -w '%{http_code} %{redirect_url}' http://127.0.0.1/ -H "Host: $H" 2>/dev/null || true)"
  echo "HTTP → HTTPS: $R"
else
  HOME_HTML="$(curl -sS --max-time 5 http://127.0.0.1/ 2>/dev/null || true)"
fi
if [[ $HOME_HTML == *"Welcome to nginx"* ]]; then echo "Qua nginx: đang hiện trang mặc định của nginx, chưa trỏ vào web – chạy lại install.sh"
elif [[ $HOME_HTML == *"Meta-mind-crew"* ]]; then echo "Qua nginx: trang chủ Meta-mind-crew OK${H:+ (HTTPS trên máy chạy tốt – nếu từ ngoài không vào được: mở cổng 443 trên AWS)}"
else echo "Qua nginx: lỗi – kiểm tra: sudo nginx -t"; fi
# AI Ollama (nếu đã cài)
if command -v ollama >/dev/null 2>&1; then
  V="$(curl -fsS --max-time 3 http://127.0.0.1:11434/api/version 2>/dev/null || true)"
  if [[ -n $V ]]; then echo "Ollama:    đang chạy $V · model: $(ollama list 2>/dev/null | awk 'NR>1{print $1}' | paste -sd' ' -)"
  else echo "Ollama:    đã cài nhưng chưa chạy – sudo systemctl restart ollama"; fi
else
  echo "Ollama:    chưa cài (tùy chọn) – sudo bash deploy/ubuntu/install-ollama.sh"
fi
