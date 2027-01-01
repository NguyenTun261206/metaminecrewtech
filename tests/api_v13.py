"""Kiểm tra API v13: nhật ký đăng nhập, đăng xuất từng thiết bị, cảnh báo tạm khóa, số liệu cộng đồng,
bản tin tuần, xem trước email, email nhắc sự kiện (chờ bộ lập lịch chạy lần đầu, khoảng 2 phút).
Chạy với máy chủ bật email giả lập (/tmp/run_mail.sh, mock12 ở cổng 9097). Database trống."""
import json, sys, time, subprocess, urllib.request, urllib.error, datetime
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
MOCK = "http://127.0.0.1:9097"
fails = 0
def call(m, p, b=None, t=None, expect=200, ua=None):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    if ua: r.add_header("User-Agent", ua)
    try:
        with urllib.request.urlopen(r) as x: s, raw, ct = x.status, x.read(), x.headers.get("Content-Type")
    except urllib.error.HTTPError as e: s, raw, ct = e.code, e.read(), e.headers.get("Content-Type")
    ok = s == expect if not isinstance(expect, tuple) else s in expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p[:90], s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct and raw else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def emails(): return json.loads(urllib.request.urlopen(MOCK + "/_emails").read())
def sql(q): subprocess.run(["psql", "-h", "localhost", "-U", "mmc", "-d", "mmc", "-qc", q], env={"PGPASSWORD": "mmc", "PATH": "/usr/bin:/bin"}, check=True)

WIN = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0 Safari/537.36"
IPH = "Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.0 Mobile/15E148 Safari/604.1"
A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
call("POST", "/api/admin/users", {"fullName": "Thành Viên Mười Ba", "username": "tv13", "email": "tv13@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": "Đại học Bách Khoa Hà Nội"}, A, expect=201)
call("POST", "/api/admin/users", {"fullName": "Bạn Hai", "username": "tv13b", "email": "tv13b@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": "Đại học Bách Khoa Hà Nội"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE WHERE username IN ('tv13','tv13b')")

# ---- Nhật ký đăng nhập + đăng xuất từng thiết bị ----
call("POST", "/api/auth/login", {"username": "tv13", "password": "sai-mat-khau1"}, expect=401, ua=IPH)
T1 = call("POST", "/api/auth/login", {"username": "tv13", "password": "Matkhau123"}, ua=WIN)["token"]
T2 = call("POST", "/api/auth/login", {"username": "tv13", "password": "Matkhau123"}, ua=IPH)["token"]
lg = call("GET", "/api/me/logins", t=T1)
check(lg["failed7d"] == 1, "đếm 1 lần đăng nhập sai trong 7 ngày")
check(len(lg["events"]) == 3 and lg["events"][0]["success"] and lg["events"][0]["device"] == "Safari trên iOS", "nhật ký có 3 lượt, mới nhất là Safari trên iOS")
check(any(e["reason"] == "WRONG_PASSWORD" for e in lg["events"]), "ghi lý do sai mật khẩu")
call("GET", "/api/me/logins", expect=401)
ss = call("GET", "/api/me/sessions", t=T1)["sessions"]
cur = [s for s in ss if s["current"]][0]; other = [s for s in ss if not s["current"]][0]
call("DELETE", "/api/me/sessions/%d" % cur["id"], t=T1, expect=400)
TB = call("POST", "/api/auth/login", {"username": "tv13b", "password": "Matkhau123"})["token"]
call("DELETE", "/api/me/sessions/%d" % other["id"], t=TB, expect=404)          # phiên của người khác
call("DELETE", "/api/me/sessions/%d" % other["id"], t=T1)
call("GET", "/api/auth/me", t=T2, expect=401)                                    # thiết bị kia đã bị đăng xuất
call("GET", "/api/auth/me", t=T1)

# ---- Tạm khóa: báo bảo mật + email cho chủ tài khoản ----
n0 = len(emails())
for i in range(5): call("POST", "/api/auth/login", {"username": "tv13b", "password": "sai%d-abc" % i}, expect=(401, 423))
time.sleep(2)
mails = emails()[n0:]
check(any("tạm khóa" in m["subject"] and m["to"][0] == "tv13b@sv.edu.vn" for m in mails), "email cảnh báo tài khoản bị tạm khóa")
sql("UPDATE users SET locked_until = NULL, failed_login_attempts = 0 WHERE username = 'tv13b'")
TB = call("POST", "/api/auth/login", {"username": "tv13b", "password": "Matkhau123"})["token"]
noti = call("GET", "/api/notifications", t=TB)
check(any("tạm khóa" in x["title"] for x in noti.get("items", noti.get("notifications", []))), "thông báo bảo mật trong chuông")
check(any(e["reason"] == "LOCKED" for e in call("GET", "/api/me/logins", t=TB)["events"]), "nhật ký ghi lần tạm khóa")

# ---- Số liệu cộng đồng công khai ----
st = call("GET", "/api/public/community-stats")
check(st["totals"]["members"] >= 3 and st["totals"]["schools"] >= 1, "tổng thành viên và số trường")
check(st["bySchool"][0]["label"] == "Đại học Bách Khoa Hà Nội" and st["bySchool"][0]["value"] == 2, "thống kê theo trường")
check(len(st["growth"]) == 12 and st["growth"][-1]["total"] >= 3, "tăng trưởng 12 tháng, tháng cuối cộng dồn đúng")
check(any(p["label"] == "Hà Nội" for p in st["byProvince"]), "thống kê theo tỉnh/thành từ danh mục trường")
check("@" not in json.dumps(st), "số liệu công khai không chứa email")

# ---- Xem trước email ----
call("POST", "/api/admin/email/render", {"subject": "Họp tháng", "body": "Chào cả nhà\n\n**Họp** thứ 6"}, T1, expect=403)
rd = call("POST", "/api/admin/email/render", {"subject": "Họp tháng", "body": "Chào cả nhà\n\n**Họp** thứ 6"}, A)
check("Tên thành viên" in rd["page"] and "<b>Họp</b>" in rd["page"] and "Cài đặt thông báo" in rd["page"], "xem trước có lời chào, định dạng đậm, chân thư")
call("POST", "/api/admin/email/render", {"subject": "x", "body": ""}, A, expect=400)

# ---- Bản tin tuần ----
pv = call("GET", "/api/admin/newsletter/preview", t=A)
check(pv["empty"] is True, "chưa có hoạt động thì bản tin trống")
call("POST", "/api/admin/newsletter/send", {}, A, expect=400)
call("GET", "/api/admin/newsletter/preview", t=T1, expect=403)
call("POST", "/api/admin/projects", {"title": "Robot giao hàng", "category": "cong-nghe", "description": "Robot tự hành giao hàng trong khuôn viên trường.", "isPublished": True}, A, expect=(200, 201))
call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm phỏng vấn thực tập", "body": "Chuẩn bị portfolio, luyện trả lời câu hỏi hành vi và tìm hiểu kỹ công ty trước buổi phỏng vấn."}, T1, expect=(200, 201))
tm = (datetime.date.today() + datetime.timedelta(days=1)).isoformat()
ev = call("POST", "/api/admin/events", {"title": "Workshop bản tin", "eventDate": tm, "startTime": "18:30", "endTime": "20:00", "location": "Phòng A1", "isOpen": True}, A, expect=201)["id"]
pv = call("GET", "/api/admin/newsletter/preview", t=A)
check(not pv["empty"] and pv["counts"]["projects"] == 1 and pv["counts"]["events"] == 1, "bản tin có dự án và sự kiện mới")
check("Robot giao hàng" in pv["page"] and "Workshop bản tin" in pv["page"] and pv["recipients"] >= 2, "xem trước bản tin đầy đủ, đếm người nhận")
n0 = len(emails())
call("POST", "/api/admin/newsletter/send", {"test": True}, A, expect=(200, 400))   # Admin chưa xác thực email -> có thể báo lỗi
sql("UPDATE users SET email = 'admin13@sv.edu.vn', email_verified_at = NOW() WHERE username = 'admin'")
r = call("POST", "/api/admin/newsletter/send", {"test": True}, A)
time.sleep(1)
check(any(m["subject"].startswith("[Thử] Bản tin tuần") for m in emails()[n0:]), "gửi bản thử cho Admin")
r = call("POST", "/api/admin/newsletter/send", {}, A)
check(r["recipients"] >= 2, "gửi bản tin tới thành viên")
call("POST", "/api/admin/newsletter/send", {}, A, expect=409)                  # tuần này đã gửi
time.sleep(4)
got = [m for m in emails() if m["subject"].startswith("Bản tin tuần")]
check(any(m["to"][0] == "tv13@sv.edu.vn" for m in got) and "text" in got[0], "thành viên nhận bản tin, có bản chữ thuần")
hist = call("GET", "/api/admin/email/history", t=A)
check(any("Bản tin tuần" in (h.get("audience") or "") for h in hist.get("items", hist.get("history", []))), "bản tin nằm trong lịch sử gửi")

# ---- Email nhắc sự kiện ----
call("POST", "/api/events/%d/register" % ev, {}, T1, expect=201)
rp = call("POST", "/api/admin/events/%d/reminder-preview" % ev, {}, A)
check("calendar.google.com" in rp["page"] and "18:30" in rp["page"] and "VABCD12345" in rp["page"], "xem trước email nhắc: giờ, Google Calendar, mã vé")
base = len(emails())
print("… chờ bộ lập lịch (tối đa ~150 giây)")
deadline = time.time() + 170
hit = None
while time.time() < deadline and not hit:
    hit = next((m for m in emails()[base:] if m["subject"] == "Ngày mai diễn ra: Workshop bản tin"), None)
    if not hit: time.sleep(5)
check(hit is not None and hit["to"][0] == "tv13@sv.edu.vn", "gửi email nhắc sự kiện cho người đăng ký")
if hit:
    tk = call("GET", "/api/me/tickets", t=T1)["tickets"][0]["ticketCode"]
    check(tk in hit["html"] and "calendar.google.com" in hit["html"] and "dates=" in hit["html"], "email nhắc có đúng mã vé và nút Google Calendar")
print("TỔNG LỖI:", fails)
