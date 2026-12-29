"""Kiểm tra các API bản v2: ảnh, khu vực thành viên, đăng ký sự kiện, duyệt hồ sơ, trả lời tin nhắn, xóa toàn bộ dữ liệu.
Chạy sau api_smoke.py trên CSDL có dữ liệu mẫu: python tests/api_v2.py http://localhost:8080"""
import base64, json, sys, urllib.request, urllib.error
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
fails = 0
def call(m, p, b=None, t=None, expect=200):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, raw, ct = x.status, x.read(), x.headers.get("Content-Type")
    except urllib.error.HTTPError as e: s, raw, ct = e.code, e.read(), e.headers.get("Content-Type")
    ok = s == expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p, s, "" if ok else raw[:200])
    return json.loads(raw) if ct and "json" in ct else {"_raw": raw, "_type": ct}
A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
M = call("POST", "/api/auth/register", {"fullName": "Bạn Thử V2", "username": "banthu_v2", "email": "banthu@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
png = base64.b64encode(bytes.fromhex("89504e470d0a1a0a0000000d4948445200000001000000010806000000")+b"\0"*20).decode()
up = call("POST", "/api/media", {"dataBase64": png, "fileName": "a.png", "purpose": "AVATAR"}, M, expect=201)
img = call("GET", up["url"]); assert img["_type"] == "image/png"
call("POST", "/api/media", {"dataBase64": base64.b64encode(b"<svg onload=alert(1)>").decode()}, M, expect=400)
call("POST", "/api/media", {"dataBase64": png}, None, expect=401)
call("POST", "/api/me/profile-request", {"fullName": "Bạn Thử V2", "major": "CNTT", "school": "ĐH Thử", "avatarUrl": up["url"], "experiences": "Dòng 1\nDòng 2"}, M)
call("POST", "/api/me/profile-request", {"fullName": "x", "avatarUrl": "javascript:alert(1)"}, M, expect=400)
ov = call("GET", "/api/me/overview", t=M); assert ov["request"]["status"] == "PENDING"
pr = call("GET", "/api/admin/profile-requests", t=A)["requests"]; assert pr
call("POST", f"/api/admin/profile-requests/{pr[0]['id']}/approve", {"isKeyMember": True}, A)
ov = call("GET", "/api/me/overview", t=M); assert ov["profile"]["fullName"] == "Bạn Thử V2", ov
pub = call("GET", "/api/public/members"); assert any(m["fullName"] == "Bạn Thử V2" for m in pub["members"])
ev = call("POST", "/api/admin/events", {"title": "Sự kiện V2", "eventDate": "2027-05-01", "capacity": 1}, A, expect=201)
call("POST", f"/api/events/{ev['id']}/register", {"phone": "0912345678"}, M, expect=201)
call("POST", f"/api/events/{ev['id']}/register", {}, M, expect=409)
call("POST", f"/api/events/{ev['id']}/register", {}, A, expect=409)  # đủ chỗ
d = call("GET", f"/api/public/events/{ev['id']}", t=M); assert d["event"]["mine"] and d["event"]["registered"] == 1
assert call("GET", "/api/me/events", t=M)["events"]
regs = call("GET", f"/api/admin/events/{ev['id']}/registrations", t=A)["registrations"]; assert len(regs) == 1
x = call("GET", f"/api/admin/events/{ev['id']}/registrations/export", t=A); assert "spreadsheet" in x["_type"]
call("DELETE", f"/api/events/{ev['id']}/register", t=M)
call("POST", "/api/messages", {"content": "Cho em hỏi lịch sinh hoạt"}, M, expect=201)
msg = [m for m in call("GET", "/api/admin/messages", t=A)["messages"] if m["content"] == "Cho em hỏi lịch sinh hoạt"][0]
call("POST", f"/api/admin/messages/{msg['id']}/reply", {"reply": "Tối thứ 6 hằng tuần nhé"}, A)
assert call("GET", "/api/me/overview", t=M)["counts"]["newReplies"] == 1
mm = call("GET", "/api/me/messages", t=M)["messages"]; assert mm[0]["reply"] == "Tối thứ 6 hằng tuần nhé"
assert call("GET", "/api/me/overview", t=M)["counts"]["newReplies"] == 0
call("POST", "/api/articles/submit", {"title": "Bài V2", "source": "Báo V2"}, M, expect=201)
art = call("GET", "/api/me/articles", t=M)["articles"][0]
call("POST", f"/api/admin/articles/{art['id']}/request-revision", {"note": "Thêm link"}, A)
call("PUT", f"/api/me/articles/{art['id']}", {"url": "https://example.com/v2"}, M)
assert call("GET", "/api/me/articles", t=M)["articles"][0]["status"] == "PENDING"
s = call("GET", "/api/me/sessions", t=M)["sessions"]; assert any(x["current"] for x in s)
call("POST", "/api/admin/system/reset-data", {"confirm": "sai"}, A, expect=400)
call("POST", "/api/admin/system/reset-data", {"confirm": "XOA TOAN BO DU LIEU"}, M, expect=403)
r = call("POST", "/api/admin/system/reset-data", {"confirm": "XOA TOAN BO DU LIEU"}, A); print("   đã xóa:", r["counts"])
assert call("GET", "/api/public/members")["members"] == []
call("GET", "/api/me/overview", t=M, expect=401)  # tài khoản thành viên đã bị xóa
call("GET", "/api/auth/me", t=A)
print("\nTỔNG LỖI:", fails); sys.exit(1 if fails else 0)
