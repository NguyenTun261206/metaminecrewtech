"""Kiểm tra API v12: danh mục trường (chuẩn hóa tên), xác thực email, gửi email thành viên, AI tự chuyển mô hình.
Chạy với máy chủ bật email giả lập: RESEND_API_KEY=re_test RESEND_API_BASE=http://127.0.0.1:9097 (mock12/server.py). Database trống."""
import json, sys, re, time, urllib.request, urllib.error, urllib.parse
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
MOCK = "http://127.0.0.1:9097"
fails = 0
def call(m, p, b=None, t=None, expect=200):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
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
def q(s): return urllib.parse.quote(s)
def emails(): return json.loads(urllib.request.urlopen(MOCK + "/_emails").read())

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
cfg = call("GET", "/api/public/config")
check(cfg.get("mailEnabled") is True and cfg.get("emailVerifyRequired") is True, "cấu hình công khai báo đã bật email và bắt buộc xác thực")

# ---- Danh mục trường ----
r = call("GET", "/api/schools?q=" + q("bach khoa ha noi"))
check(r["items"] and r["items"][0]["name"] == "Đại học Bách Khoa Hà Nội", "tìm không dấu ra đúng trường")
check(call("GET", "/api/schools?q=NEU")["items"][0]["name"] == "Đại học Kinh Tế Quốc Dân", "tìm theo tên viết tắt NEU")
check(call("GET", "/api/schools?q=KHA")["items"][0]["name"] == "Đại học Kinh Tế Quốc Dân", "tìm theo mã trường KHA")
check(len(call("GET", "/api/schools?q=ptit")["items"]) == 2, "viết tắt trùng (PTIT Bắc/Nam) vẫn hiện cả hai")
for raw in ["ĐH Bách khoa HN", "đại học bách khoa hà nội", "Trường Đại Học Bách Khoa Hà Nội", "HUST", "BKA"]:
    check(call("GET", "/api/schools/resolve?name=" + q(raw))["match"] == "Đại học Bách Khoa Hà Nội", "chuẩn hóa '%s'" % raw)
rs = call("GET", "/api/schools/resolve?name=" + q("Đại học Ngoại thương"))
check(rs["match"] is None and len(rs["suggestions"]) >= 2, "tên mơ hồ (2 cơ sở) không tự chọn, có gợi ý")

def reg(u, name, school=None, email=None):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": email or (u + "@sv.edu.vn"), "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True, "school": school, "major": "CNTT"}, expect=201)
s1 = reg("sv_mot", "Sinh Viên Một", "đh kinh tế quốc dân")
check(s1["user"]["school"] == "Đại học Kinh Tế Quốc Dân", "đăng ký: tên trường gõ tay được chuẩn hóa")
check(s1["user"]["emailVerified"] is False, "tài khoản mới chưa xác thực email")
M1 = s1["token"]
s2 = reg("sv_hai", "Sinh Viên Hai", "Trường Cao Đẳng Mới Toanh ABC")
s3 = reg("sv_ba", "Sinh Viên Ba", "cao đẳng mới toanh abc")
check(s2["user"]["school"] == s3["user"]["school"] == "Trường Cao Đẳng Mới Toanh ABC", "tên lạ gõ khác nhau vẫn gộp về một tên")
call("PUT", "/api/auth/me", {"school": "NEU"}, s2["token"])
check(call("GET", "/api/auth/me", t=s2["token"])["user"]["school"] == "Đại học Kinh Tế Quốc Dân", "sửa hồ sơ: viết tắt NEU → tên chuẩn")

# Quản trị danh mục
call("GET", "/api/admin/schools", t=M1, expect=403)
pend = call("GET", "/api/admin/schools?status=PENDING", t=A)
check(pend["pending"] >= 1 and any("Mới Toanh" in x["name"] for x in pend["items"]), "tên lạ vào mục chờ duyệt")
src = [x for x in pend["items"] if "Mới Toanh" in x["name"]][0]
tgt = call("GET", "/api/admin/schools?status=ACTIVE&q=" + q("cao dang cong nghe cao ha noi"), t=A)["items"][0]
check(tgt["name"] == "Cao đẳng Công nghệ cao Hà Nội", "tìm trong quản trị")
mg = call("POST", "/api/admin/schools/%d/merge" % src["id"], {"targetId": tgt["id"]}, A)
check(mg["updated"] >= 1, "gộp trường cập nhật hồ sơ")
check(call("GET", "/api/auth/me", t=s3["token"])["user"]["school"] == "Cao đẳng Công nghệ cao Hà Nội", "sau khi gộp, hồ sơ mang tên trường đích")
call("POST", "/api/admin/schools", {"name": "đại học kinh tế quốc dân"}, A, expect=409)
nw = call("POST", "/api/admin/schools", {"name": "Đại học Thử Nghiệm Số Một", "shortNames": "DHTN1 TNSM", "province": "Hà Nội"}, A, expect=201)
check(call("GET", "/api/schools/resolve?name=TNSM")["match"] == "Đại học Thử Nghiệm Số Một", "trường Admin thêm khớp được theo viết tắt")
call("PUT", "/api/admin/schools/%d" % nw["id"], {"name": "Đại học Thử Nghiệm Số Hai", "shortNames": "TNSM"}, A)
call("DELETE", "/api/admin/schools/%d" % tgt["id"], t=A, expect=400)
call("DELETE", "/api/admin/schools/%d" % nw["id"], t=A)
call("GET", "/api/admin/schools/duplicates", t=A)

# ---- Xác thực email ----
before = len(emails())
time.sleep(1.5)
check(len(emails()) > before or any("sv_mot@sv.edu.vn" in e["to"] for e in emails()), "đăng ký tự gửi mã xác thực")
call("POST", "/api/community/posts", {"title": "Xin chào mọi người", "body": "Mình mới vào cộng đồng, rất vui được làm quen.", "tag": "KINH_NGHIEM"}, M1, expect=403)
call("POST", "/api/auth/verify-email/send", {}, M1, expect=429)   # vừa gửi lúc đăng ký
mails = [e for e in emails() if "sv_mot@sv.edu.vn" in e["to"]]
code = re.search(r">(\d{6})<", mails[-1]["html"]).group(1)
token = re.search(r"token=([0-9a-f]{48})", mails[-1]["html"]).group(1)
call("POST", "/api/auth/verify-email", {"code": "000000" if code != "000000" else "111111"}, M1, expect=400)
call("POST", "/api/auth/verify-email", {"code": code}, M1)
check(call("GET", "/api/auth/me", t=M1)["user"]["emailVerified"] is True, "nhập mã đúng → đã xác thực")
call("POST", "/api/community/posts", {"title": "Xin chào mọi người", "body": "Mình mới vào cộng đồng, rất vui được làm quen.", "tag": "KINH_NGHIEM"}, M1, expect=(200, 201))
call("POST", "/api/auth/verify-email", {"token": token}, expect=400)   # mã đã dùng
# Liên kết trong email (không cần đăng nhập)
M3 = s3["token"]
time.sleep(1)
m3 = [e for e in emails() if "sv_ba@sv.edu.vn" in e["to"]][-1]
t3 = re.search(r"token=([0-9a-f]{48})", m3["html"]).group(1)
call("POST", "/api/auth/verify-email", {"token": t3})
check(call("GET", "/api/auth/me", t=M3)["user"]["emailVerified"] is True, "bấm liên kết trong email → đã xác thực")
# Đổi email → cần xác thực lại; email trùng bị chặn
call("PUT", "/api/auth/me", {"email": "sv_mot@sv.edu.vn"}, M3, expect=409)
call("PUT", "/api/auth/me", {"email": "ba.moi@sv.edu.vn"}, M3)
check(call("GET", "/api/auth/me", t=M3)["user"]["emailVerified"] is False, "đổi email → phải xác thực lại")
# Admin/Leader được miễn; Admin có sẵn đã xác thực
check(call("GET", "/api/auth/me", t=A)["user"]["emailVerified"] is True, "tài khoản có sẵn (Admin) được coi là đã xác thực")

# ---- Gửi email thành viên ----
call("GET", "/api/admin/email/preview?audience=ALL", t=M1, expect=403)
pv = call("GET", "/api/admin/email/preview?audience=ALL", t=A)
check(pv["recipients"] >= 2 and pv["unverified"] >= 1, "xem trước: đếm người nhận, bỏ email chưa xác thực")
call("POST", "/api/admin/email/send", {"audience": "ALL", "subject": "", "body": "x"}, A, expect=400)
n0 = len(emails())
sent = call("POST", "/api/admin/email/send", {"audience": "ALL", "subject": "Thư chung tháng 1", "body": "Chào cả nhà.\n\n**Lịch họp** thứ 6. Xem https://example.com"}, A)
time.sleep(1.5 + 0.6 * sent["recipients"])
got = [e for e in emails()[n0:] if e["subject"] == "Thư chung tháng 1"]
check(len(got) == sent["recipients"] and all("ba.moi@" not in e["to"][0] for e in got), "chỉ gửi tới email đã xác thực")
check("<b>Lịch họp</b>" in got[0]["html"] and 'href="https://example.com"' in got[0]["html"], "nội dung có in đậm và liên kết")
hist = call("GET", "/api/admin/email/history", t=A)["items"]
check(hist and hist[0]["sent"] == sent["recipients"], "lịch sử gửi ghi đủ số đã gửi")
notis = call("GET", "/api/notifications", t=M1)
check(any(n.get("title") == "Thư chung tháng 1" for n in notis.get("items", notis.get("notifications", []))), "người nhận cũng có thông báo trên web")
call("POST", "/api/admin/email/send", {"audience": "USER:khongtontai", "subject": "a", "body": "b"}, A, expect=400)

# ---- AI: mô hình đã ngừng → tự tìm mô hình còn dùng được ----
k = call("POST", "/api/admin/ai/keys", {"apiKey": "test-key-0123456789", "provider": "CUSTOM", "baseUrl": MOCK, "model": "gemini-2.5-flash", "label": "Mock"}, A, expect=(200, 201))
keys = call("GET", "/api/admin/ai/keys", t=A)["keys"]
kid = [x for x in keys if x["label"] == "Mock"][0]["id"]
mods = call("GET", "/api/admin/ai/keys/%d/models" % kid, t=A)
check("text-embedding-004" not in mods["models"] and "gemini-3.8-flash-tts" not in mods["models"] and mods["suggested"] == "gemini-3.8-flash", "danh sách mô hình lọc bỏ embedding/tts, gợi ý bản mới nhất")
t = call("POST", "/api/admin/ai/keys/%d/test" % kid, t=A)
check(t["ok"] is True and t["model"] == "gemini-2.5-flash-lite", "thử khóa: tự chuyển sang mô hình còn hoạt động (%s)" % t.get("model"))
dr = call("POST", "/api/ai/assist", {"kind": "email_draft", "idea": "mời workshop Git tối thứ 6"}, A)
check(dr.get("subject") == "Mời workshop Git", "AI soạn email giúp Admin")

# ---- Google: chưa cấu hình thì báo rõ ----
call("POST", "/api/auth/google/link", {"credential": "x"}, M1, expect=503)
call("POST", "/api/auth/google/unlink", {}, M1)

print("TỔNG LỖI:", fails)
