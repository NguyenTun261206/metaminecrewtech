"""Kiểm tra nhanh API backend Meta-mind-crew. Chạy: python tests/api_smoke.py http://localhost:8080 admin <mật khẩu>"""
import json, sys, urllib.request, urllib.error

BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
USER = sys.argv[2] if len(sys.argv) > 2 else "admin"
PASS = sys.argv[3] if len(sys.argv) > 3 else "Admin12345"
TOKEN = None
fails = 0

def call(method, path, body=None, token=True, expect=200):
    global fails
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token and TOKEN: req.add_header("Authorization", "Bearer " + TOKEN)
    try:
        with urllib.request.urlopen(req) as r:
            status, raw = r.status, r.read(); txt = raw.decode("utf-8", "replace")
            if not raw[:1] in (b"{", b"["): return {"_raw": raw, "_type": r.headers.get("Content-Type")} if status == expect else txt
    except urllib.error.HTTPError as e:
        status, txt = e.code, e.read().decode()
    ok = status == expect
    if not ok: fails += 1
    print(("OK  " if ok else "FAIL"), method, path, status, "" if ok else txt[:200])
    try: return json.loads(txt)
    except Exception: return txt

call("GET", "/api/health")
call("GET", "/api/public/config")
h = call("GET", "/api/public/home")
call("GET", "/api/public/members")
p = call("GET", "/api/public/projects?category=kinh-te")
assert len(p["projects"]) == 1 and p["projects"][0]["members"][2]["initials"] == "MQ"
a = call("GET", "/api/public/articles?member=thao-vy")
assert len(a["articles"]) == 2
call("GET", "/api/public/articles?q=VnExpress")
call("GET", "/api/public/contact")
call("POST", "/api/public/visit", {"page": "du-an"})
call("POST", "/api/assistant/ask", {"question": "Làm sao để đăng ký?"})
call("POST", "/api/auth/login", {"username": USER, "password": "sai-mat-khau1"}, expect=401)
s = call("POST", "/api/auth/login", {"username": USER, "password": PASS})
TOKEN = s["token"]
call("GET", "/api/auth/me")
d = call("GET", "/api/admin/dashboard")
assert len(d["visits"]) == 7
call("POST", "/api/admin/reports/generate")
call("GET", "/api/admin/nominations")
u = call("GET", "/api/admin/users?role=MEMBER&status=all")
call("GET", "/api/admin/users?q=minhquan")
call("GET", "/api/admin/leaders")
new = call("POST", "/api/admin/users", {"fullName": "Kiểm Thử", "username": "kiemthu_01", "email": "kiemthu01@sv.edu.vn"}, expect=201)
nid = new["user"]["id"]; tmp = new["tempPassword"]
# Đăng nhập bằng mật khẩu tạm, rồi bị khóa -> phiên bị hủy ngay
ADMIN_TOKEN = TOKEN
s2 = call("POST", "/api/auth/login", {"username": "kiemthu_01", "password": tmp}, token=False)
TOKEN = s2["token"]; call("GET", "/api/auth/me"); call("GET", "/api/admin/users", expect=403); TOKEN = ADMIN_TOKEN
call("POST", f"/api/admin/users/{nid}/reset-password")
TOKEN = s2["token"]; call("GET", "/api/auth/me", expect=401); TOKEN = ADMIN_TOKEN
call("POST", f"/api/admin/users/{nid}/set-password", {"newPassword": "MatKhau2027x"})
call("POST", f"/api/admin/users/{nid}/set-password", {"newPassword": "ngan"}, expect=400)
for i in range(5): call("POST", "/api/auth/login", {"username": "kiemthu_01", "password": "sai" + str(i) + "abc123"}, token=False, expect=401 if i < 4 else 423)
call("POST", "/api/auth/login", {"username": "kiemthu_01", "password": "MatKhau2027x"}, token=False, expect=423)
call("POST", f"/api/admin/users/{nid}/clear-lockout")
call("POST", "/api/auth/login", {"username": "kiemthu_01", "password": "MatKhau2027x"}, token=False)
call("POST", f"/api/admin/users/{nid}/logout-all")
call("POST", f"/api/admin/users/{nid}/lock")
call("POST", "/api/auth/login", {"username": "kiemthu_01", "password": "MatKhau2027x"}, token=False, expect=403)
call("POST", f"/api/admin/users/{nid}/unlock")
call("POST", f"/api/admin/users/{nid}/promote", {"permissions": "Quản lý Sự kiện"})
call("POST", f"/api/admin/users/{nid}/demote")
call("PUT", f"/api/admin/users/{nid}", {"school": "ĐH Thử nghiệm"})
me = call("GET", "/api/auth/me")
call("DELETE", f"/api/admin/users/{me['user']['id']}", expect=400)
call("DELETE", f"/api/admin/users/{nid}")
noms = call("GET", "/api/admin/nominations")["nominations"]
call("POST", f"/api/admin/nominations/{noms[0]['id']}/approve")
call("POST", f"/api/admin/nominations/{noms[0]['id']}/approve", expect=409)
arts = call("GET", "/api/admin/articles?status=PENDING")["articles"]
call("POST", f"/api/admin/articles/{arts[0]['id']}/approve")
call("POST", f"/api/admin/articles/{arts[1]['id']}/request-revision", {"note": "Bổ sung liên kết nguồn"})
ev = call("POST", "/api/admin/events", {"title": "Sự kiện thử", "eventDate": "2027-03-01", "location": "Online"}, expect=201)
call("PUT", f"/api/admin/events/{ev['id']}", {"registrations": 10})
call("GET", "/api/admin/events")
call("DELETE", f"/api/admin/events/{ev['id']}")
c = call("GET", "/api/admin/candidates")["candidates"]
call("POST", f"/api/admin/candidates/{c[0]['id']}/invite")
dc = call("GET", "/api/admin/data-check?log=1")
assert any(x["key"] == "candidate_no_contact" for x in dc["checks"])
# Nhập dữ liệu theo lô: dán bảng -> xem trước -> nạp
paste = "Họ và tên\tTrường\tNgành\tEmail\nNguyễn Văn Bình\tĐH Bách Khoa\tTự động hóa\tbinh.nv@sv.edu.vn\nLê Thị Cúc\tĐH Thương mại\tKế toán\t\nTrần Đức Thịnh\tĐH Kiến trúc\tĐồ họa\tducthinh@sv.edu.vn"
bt = call("POST", "/api/admin/import/paste", {"text": paste, "title": "Danh sách thử"}, expect=201)
bid = bt["batch"]["id"]
assert bt["batch"]["tables"][0]["kind"] == "MEMBER", bt["batch"]["tables"][0]
acts = sorted(r["action"] for r in bt["rows"]); print("   hành động:", acts)
call("GET", "/api/admin/import")
call("GET", f"/api/admin/import/{bid}")
ap = call("POST", f"/api/admin/import/{bid}/apply")
print("   nạp:", ap.get("message"), "tài khoản mới:", len(ap.get("createdAccounts", [])))
assert len(ap.get("createdAccounts", [])) >= 2, ap
# Lô sự kiện dạng CSV tải file
import base64
csvf = "Tên sự kiện,Ngày,Địa điểm\nHội thảo AI,15/03/2027,Hội trường A\nNgày hội CLB,2027-04-02,Sân trường".encode()
fb = call("POST", "/api/admin/import/file", {"fileName": "su-kien.csv", "dataBase64": base64.b64encode(csvf).decode()}, expect=201)
assert fb["batch"]["tables"][0]["kind"] == "EVENT", fb["batch"]["tables"][0]
assert all(r["action"] == "CREATE" for r in fb["rows"]), fb["rows"]
call("DELETE", f"/api/admin/import/{fb['batch']['id']}")
call("POST", f"/api/admin/import/{fb['batch']['id']}/apply", expect=409)
# Thí sinh tiềm năng: giai đoạn
call("PUT", f"/api/admin/candidates/{c[0]['id']}", {"stage": "CONTACTED", "note": "Đã gọi điện"})
call("PUT", f"/api/admin/candidates/{c[0]['id']}", {"stage": "XYZ"}, expect=400)
x = call("GET", "/api/admin/candidates/export"); assert "spreadsheet" in x["_type"]
# Lượt truy cập & báo cáo lãnh đạo
call("POST", "/api/public/visit", {"page": "bai-bao", "visitorId": "v-abcdef1234567890", "sessionId": "s-abcdef1234567890", "isNew": True, "referrer": "https://www.google.com/"}, token=False)
v = call("GET", "/api/admin/visits?days=7"); assert any(x["source"] == "google" for x in v["sources"]), v["sources"]
lr = call("GET", "/api/admin/reports/leader?days=30"); assert len(lr["funnel"]) == 6
# Xuất Excel tài khoản
x = call("POST", "/api/admin/users/export", {"mode": "LIST"}); assert "spreadsheet" in x["_type"]
call("POST", "/api/admin/users/export", {"mode": "NEW_PASSWORDS", "ids": [nid]}, expect=400)
call("GET", "/api/admin/ai/status")
call("POST", "/api/admin/ai/test", expect=400)
call("POST", "/api/admin/ai/keys", {"apiKey": "khong-ro-nha-cung-cap"}, expect=400)
call("GET", "/api/admin/ai/keys")
ck = call("GET", "/api/admin/ai/check"); assert len(ck["questions"]) == 4
q = call("POST", "/api/admin/ai/check/questions", {"question": "Câu hỏi thử?", "mustInclude": ["thử"]}, expect=201)
rr = call("POST", "/api/admin/ai/check/run"); print("   kiểm tra AI:", rr["run"]["passed"], "/", rr["run"]["total"])
call("DELETE", f"/api/admin/ai/check/questions/{q['id']}")
st = call("GET", "/api/admin/settings"); assert any(i["key"] == "login_max_failed_attempts" for i in st["items"])
call("PUT", "/api/admin/settings", {"ai_daily_limit": 40, "ai_style": "Ngắn gọn, tập trung kỹ thuật"})
call("PUT", "/api/admin/settings", {"ai_daily_limit": 5000}, expect=400)
call("PUT", "/api/admin/settings", {"hacker": 1}, expect=400)
call("PUT", "/api/admin/settings", {"site_banner_enabled": True, "site_banner_text": "Bảo trì 22h tối nay", "site_banner_level": "WARN"})
cfg = call("GET", "/api/public/config", token=False); assert cfg.get("banner", {}).get("level") == "WARN", cfg
call("PUT", "/api/admin/settings", {"site_banner_enabled": False})
b = call("POST", "/api/admin/backups", expect=201)
call("GET", "/api/admin/backups")
call("POST", f"/api/admin/backups/{b['backup']['id']}/restore", expect=400)
call("POST", f"/api/admin/backups/{b['backup']['id']}/restore", {"confirm": True})
# Sau khôi phục mọi phiên bị hủy -> đăng nhập lại
TOKEN = call("POST", "/api/auth/login", {"username": USER, "password": PASS}, token=False)["token"]
call("GET", f"/api/admin/backups/{b['backup']['id']}/download")
lg = call("GET", "/api/admin/logs?limit=10&type=ACTION"); assert lg["logs"][0]["actionLabel"]
call("GET", "/api/admin/logs?action=STAFF_CREATE")
x = call("GET", "/api/admin/logs/export?type=SYSTEM"); assert "csv" in x["_type"]
# Lịch sử thay đổi: sửa sự kiện rồi khôi phục bản cũ
evs = call("GET", "/api/admin/events?scope=all")["events"]
call("PUT", f"/api/admin/events/{evs[0]['id']}", {"location": "Địa điểm đã sửa"})
rv = call("GET", "/api/admin/revisions?table=events")["revisions"]; assert rv
call("POST", f"/api/admin/revisions/{rv[0]['id']}/restore")
assert call("GET", "/api/admin/events?scope=all")["events"][0]["location"] != "Địa điểm đã sửa"
call("GET", "/api/admin/profiles")
pr = call("POST", "/api/admin/projects", {"title": "Dự án thử", "category": "cong-nghe", "year": 2027, "members": [{"memberName": "Lê Hoàng Nam", "responsibility": "Dữ liệu"}]}, expect=201)
call("DELETE", f"/api/admin/projects/{pr['id']}")
call("POST", "/api/admin/appointments", {"title": "Họp thử", "startAt": "2027-01-02T09:00"}, expect=201)
call("POST", "/api/messages", {"content": "Xin chào Admin"}, expect=201)
# Thành viên thường không vào được trang quản trị
TOKEN = None
r = call("POST", "/api/auth/register", {"fullName": "Thành Viên Mới", "username": "tvmoi_01", "email": "tvmoi01@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)
TOKEN = r["token"]
call("GET", "/api/admin/dashboard", expect=403)
call("POST", "/api/articles/submit", {"title": "Bài thử", "source": "Báo thử", "url": "https://example.com", "memberSlugs": ["gia-han"]}, expect=201)
call("POST", "/api/auth/change-password", {"currentPassword": "matkhau123", "newPassword": "matkhau456"})
TOKEN = None
call("GET", "/api/admin/dashboard", expect=401)
print("\nTỔNG LỖI:", fails)
sys.exit(1 if fails else 0)
