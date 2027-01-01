"""Kiểm tra nâng cấp trợ lý (v14b): nút hành động, hiểu trang đang xem, dữ liệu cá nhân mới, chuyển cho người thật;
bot Telegram: lệnh, hỏi trợ lý có nhớ lịch sử, nút gợi ý, đánh dấu đã đọc, nhóm chat, giới hạn tốc độ.
Chạy với /tmp/run_tg.sh (Telegram giả ở cổng 9095, AI giả fakeai ở 9099). Database trống."""
import json, sys, time, subprocess, urllib.request, urllib.error, datetime
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
TG = "http://127.0.0.1:9095"
fails = 0
def call(m, p, b=None, t=None, expect=200):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, body, ct = x.status, x.read(), x.headers.get("Content-Type")
    except urllib.error.HTTPError as e: s, body, ct = e.code, e.read(), e.headers.get("Content-Type")
    ok = s == expect if not isinstance(expect, tuple) else s in expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p[:80], s, "" if ok else body[:300])
    return json.loads(body) if ct and "json" in ct and body else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def sql(q): return subprocess.run(["psql", "-h", "localhost", "-U", "mmc", "-d", "mmc", "-tAc", q], env={"PGPASSWORD": "mmc", "PATH": "/usr/bin:/bin"}, check=True, capture_output=True, text=True).stdout.strip()
def tg(path, body=None):
    r = urllib.request.Request(TG + path, data=json.dumps(body or {}).encode(), method="POST" if body is not None else "GET", headers={"Content-Type": "application/json"})
    return json.loads(urllib.request.urlopen(r).read())
def say(chat, text, typ="private"):
    tg("/_push", {"message": {"chat": {"id": chat, "type": typ}, "text": text}})
def press(chat, data):
    tg("/_push", {"callback_query": {"id": "cb%d" % time.time_ns(), "data": data, "message": {"chat": {"id": chat}}}})
def wait_msgs(chat, n, timeout=12):
    end = time.time() + timeout
    while time.time() < end:
        m = [x for x in tg("/_state")["sent"] if str(x["chat_id"]) == str(chat)]
        if len(m) >= n: return m
        time.sleep(0.3)
    return [x for x in tg("/_state")["sent"] if str(x["chat_id"]) == str(chat)]

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
call("POST", "/api/admin/users", {"fullName": "Bot Tester", "username": "tgtv", "email": "tgtv@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE")
T = call("POST", "/api/auth/login", {"username": "tgtv", "password": "Matkhau123"})["token"]
tm = (datetime.date.today() + datetime.timedelta(days=3)).isoformat()
ev = call("POST", "/api/admin/events", {"title": "Workshop Robot tự hành", "eventDate": tm, "startTime": "18:00", "location": "Phòng B2", "isOpen": True, "description": "Lập trình robot tự hành cơ bản"}, A, expect=201)["id"]
call("POST", "/api/admin/paths", {"title": "Lộ trình Robot", "description": "Từ Arduino tới robot tự hành", "isPublished": True, "steps": [{"kind": "LINK", "title": "Arduino cơ bản", "url": "https://arduino.cc"}]}, A)
call("POST", "/api/events/%d/register" % ev, {}, T, expect=201)

# ---------- Trợ lý web (chưa có AI: trả lời theo quy tắc) ----------
r = call("POST", "/api/assistant/ask", {"question": "robot tự hành", "page": "su-kien.html"})
labels = [a["label"] for a in r.get("actions", [])]
check(any(l.startswith("Đăng ký: Workshop Robot") for l in labels), "nút hành động đăng ký sự kiện")
check(any(l.startswith("Bắt đầu lộ trình: Lộ trình Robot") for l in labels), "nút hành động bắt đầu lộ trình")
r = call("POST", "/api/assistant/ask", {"question": "làm sao đăng nhập bằng vân tay"})
check("passkey" in r["answer"].lower() and any(s["link"] == "tai-khoan.html#bao-mat" for s in r["sources"]), "sổ tay có hướng dẫn passkey")
r = call("POST", "/api/assistant/ask", {"question": "tôi muốn tìm bạn học cùng"})
check("tai-khoan.html#ban-hoc" in json.dumps(r), "sổ tay có gợi ý bạn học")

# ---------- Chuyển cho người thật ----------
call("POST", "/api/assistant/handoff", {"question": "Cho mình hỏi lịch phỏng vấn?"}, expect=400)          # khách thiếu tên, email
call("POST", "/api/assistant/handoff", {"question": "Cho mình hỏi lịch phỏng vấn?", "name": "Lan", "email": "sai"}, expect=400)
r = call("POST", "/api/assistant/handoff", {"question": "Cho mình hỏi lịch phỏng vấn?", "name": "Lan", "email": "lan@gmail.com",
        "history": [{"role": "user", "text": "lịch phỏng vấn"}, {"role": "assistant", "text": "Mình chưa có thông tin"}]})
check("lan@gmail.com" in r["message"], "khách chuyển câu hỏi, báo trả lời qua email")
r = call("POST", "/api/assistant/handoff", {"question": "Mình cần đổi nhóm sinh hoạt"}, T)
msgs = call("GET", "/api/admin/messages", t=A)
flat = json.dumps(msgs, ensure_ascii=False)
check("[Từ khung trợ lý] Cho mình hỏi lịch phỏng vấn" in flat and "Trợ lý: Mình chưa có thông tin" in flat and "Mình cần đổi nhóm" in flat, "Admin nhận câu hỏi kèm đoạn trò chuyện")
check("Lan (khách)" in flat and "lan@gmail.com" in flat, "ghi tên và email khách")

# ---------- Bot Telegram ----------
time.sleep(2)
st = tg("/_state")
check(any(c["command"] == "sukien" for c in st["commands"]) and any(c["command"] == "ve" for c in st["commands"]), "đặt danh sách lệnh cho bot")
tg("/_reset", {})
CH = 7001
say(CH, "/help")
m = wait_msgs(CH, 1)
check(m and "/sukien" in m[0]["text"] and "Chưa kết nối" in m[0]["text"] and "/baocao" not in m[0]["text"], "/help cho khách")
say(CH, "/sukien")
m = wait_msgs(CH, 2)
check(len(m) >= 2 and "Workshop Robot tự hành" in m[1]["text"] and m[1]["reply_markup"]["inline_keyboard"][0][0]["url"].endswith("/su-kien.html"), "/sukien liệt kê sự kiện kèm nút mở web")
say(CH, "/ve")
m = wait_msgs(CH, 3)
check("Cần kết nối tài khoản" in m[2]["text"], "/ve yêu cầu kết nối tài khoản")
# Kết nối tài khoản
code = call("POST", "/api/notifications/telegram/link", {}, T).get("code") or sql("SELECT telegram_code FROM users WHERE username = 'tgtv'")
if not code:
    sql("UPDATE users SET telegram_code = 'ABCD2345', telegram_code_at = NOW() WHERE username = 'tgtv'"); code = "ABCD2345"
say(CH, "/start " + code)
m = wait_msgs(CH, 4)
check("Đã kết nối tài khoản <b>Bot Tester</b>" in m[3]["text"], "kết nối tài khoản bằng mã")
say(CH, "/ve")
m = wait_msgs(CH, 5)
tk = sql("SELECT ticket_code FROM event_registrations WHERE event_id = %d" % ev)
check(tk and tk in m[4]["text"] and "Workshop Robot" in m[4]["text"], "/ve trả mã vé thật")
sql("INSERT INTO notifications(user_id, type, category, title) SELECT id, 'SYSTEM', 'SYSTEM', 'Thông báo thử ' || g FROM users, generate_series(1,3) g WHERE username = 'tgtv'")
say(CH, "/thongbao")
m = wait_msgs(CH, 6)
check("thông báo chưa đọc" in m[5]["text"] and any(b.get("callback_data") == "read:all" for b in m[5]["reply_markup"]["inline_keyboard"][0]), "/thongbao có nút đánh dấu đã đọc")
press(CH, "read:all")
m = wait_msgs(CH, 7)
check("Đã đánh dấu đã đọc" in m[6]["text"] and sql("SELECT COUNT(*) FROM notifications n JOIN users u ON u.id = n.user_id WHERE u.username = 'tgtv' AND n.read_at IS NULL") == "0", "bấm nút đánh dấu đã đọc")
say(CH, "/baocao")
m = wait_msgs(CH, 8)
check("dành cho Admin và Leader" in m[7]["text"], "/baocao chặn thành viên thường")
say(CH, "/tim robot")
m = wait_msgs(CH, 9)
check("Workshop Robot" in m[8]["text"] and len(m[8]["reply_markup"]["inline_keyboard"]) >= 1, "/tim tìm nhanh")
say(CH, "làm sao đăng nhập bằng vân tay?")
m = wait_msgs(CH, 10)
check("passkey" in m[9]["text"].lower() and "<b>" in m[9]["text"], "nhắn câu hỏi: trợ lý trả lời, định dạng HTML")
check(any("url" in b and "tai-khoan.html#bao-mat" in b["url"] for row in m[9]["reply_markup"]["inline_keyboard"] for b in row), "nút mở trang nguồn trên web")
check(sql("SELECT COUNT(*) FROM telegram_history WHERE chat_id = '%d'" % CH) == "2", "lưu lịch sử trò chuyện Telegram")
# Nhóm chat: không trả lời tin không nhắc bot
say(-500, "chào cả nhà", "group")
say(-500, "@mmc_test_bot sự kiện robot?", "group")
m = wait_msgs(-500, 1, 15)
time.sleep(1)
m = wait_msgs(-500, 1)
check(len(m) == 1 and "Robot" in m[0]["text"], "trong nhóm chỉ trả lời khi được nhắc tên")
say(CH, "/moi")
m = wait_msgs(CH, 11)
check("cuộc trò chuyện mới" in m[10]["text"] and sql("SELECT COUNT(*) FROM telegram_history WHERE chat_id = '%d'" % CH) == "0", "/moi xóa lịch sử")
# Thông báo web -> Telegram có nút
call("PUT", "/api/notifications/settings", {"prefs": {"SYSTEM": {"web": True, "telegram": True}}}, T, expect=(200, 400, 404))

# ---------- AI thật (máy chủ AI giả): có nút gợi ý, bấm nút hỏi tiếp ----------
ai_up = True
try: urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2)
except Exception: ai_up = False
if ai_up:
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    tg("/_reset", {})
    say(CH, "tuần này có sự kiện gì về robot?")
    m = wait_msgs(CH, 1, 20)
    kb = m[0]["reply_markup"]["inline_keyboard"] if m else []
    q = [b for row in kb for b in row if b.get("callback_data", "").startswith("q:")]
    check(m and len(q) >= 1, "trả lời AI có nút câu hỏi gợi ý")
    if q:
        press(CH, q[0]["callback_data"])
        m = wait_msgs(CH, 3, 20)
        check(len(m) >= 3 and m[1]["text"].startswith("💬"), "bấm nút gợi ý để hỏi tiếp")
        check(sql("SELECT COUNT(*) FROM telegram_history WHERE chat_id = '%d'" % CH) == "4", "lịch sử giữ 2 lượt hỏi đáp")
else:
    print("(bỏ qua phần AI: chưa chạy fakeai)")

# Giới hạn tốc độ
tg("/_reset", {})
for i in range(22): say(8002, "/help")
m = wait_msgs(8002, 21, 20)
check(any("nhắn hơi nhanh" in x["text"] for x in m), "giới hạn 20 tin / 10 phút mỗi cuộc trò chuyện")
print("TỔNG LỖI:", fails)
