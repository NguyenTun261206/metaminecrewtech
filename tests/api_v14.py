"""Kiểm tra API v14: passkey (trình xác thực giả lập bằng khóa ES256), xuất dữ liệu, xóa tài khoản,
lộ trình học, ghép bạn học, portfolio, sự kiện trực tiếp, thành viên vắng lâu, Có gì mới,
trang trạng thái, sao lưu Google Drive (máy chủ Drive giả lập ở cổng 9096).
Chạy với /tmp/run_v14.sh (database trống). Có bước chờ bộ lập lịch (~2 phút)."""
import json, sys, time, subprocess, urllib.request, urllib.error, datetime, base64, hashlib, os, struct, io, zipfile
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import hashes
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
ORIGIN = "http://localhost:8080"
fails = 0
def call(m, p, b=None, t=None, expect=200, raw=False):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, body, ct = x.status, x.read(), x.headers.get("Content-Type")
    except urllib.error.HTTPError as e: s, body, ct = e.code, e.read(), e.headers.get("Content-Type")
    ok = s == expect if not isinstance(expect, tuple) else s in expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p[:90], s, "" if ok else body[:300])
    if raw: return body
    return json.loads(body) if ct and "json" in ct and body else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def sql(q): return subprocess.run(["psql", "-h", "localhost", "-U", "mmc", "-d", "mmc", "-tAc", q], env={"PGPASSWORD": "mmc", "PATH": "/usr/bin:/bin"}, check=True, capture_output=True, text=True).stdout.strip()
def login(u, p): return call("POST", "/api/auth/login", {"username": u, "password": p})["token"]

# ---------- trình xác thực passkey giả lập ----------
def b64u(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
def cbor(o):
    def head(major, n):
        if n < 24: return bytes([major << 5 | n])
        if n < 256: return bytes([major << 5 | 24, n])
        if n < 65536: return bytes([major << 5 | 25]) + struct.pack(">H", n)
        return bytes([major << 5 | 26]) + struct.pack(">I", n)
    if isinstance(o, bool): return bytes([0xf5 if o else 0xf4])
    if isinstance(o, int): return head(0, o) if o >= 0 else head(1, -1 - o)
    if isinstance(o, bytes): return head(2, len(o)) + o
    if isinstance(o, str): e = o.encode(); return head(3, len(e)) + e
    if isinstance(o, list): return head(4, len(o)) + b"".join(cbor(x) for x in o)
    if isinstance(o, dict): return head(5, len(o)) + b"".join(cbor(k) + cbor(v) for k, v in o.items())
class Authenticator:
    def __init__(self):
        self.key = ec.generate_private_key(ec.SECP256R1()); self.cred = os.urandom(16); self.count = 0
    def rp_hash(self, rp="localhost"): return hashlib.sha256(rp.encode()).digest()
    def create(self, ch, origin=ORIGIN, rp="localhost"):
        cd = json.dumps({"type": "webauthn.create", "challenge": ch, "origin": origin}).encode()
        n = self.key.public_key().public_numbers()
        cose = {1: 2, 3: -7, -1: 1, -2: n.x.to_bytes(32, "big"), -3: n.y.to_bytes(32, "big")}
        ad = self.rp_hash(rp) + bytes([0x45]) + struct.pack(">I", 0) + b"\0" * 16 + struct.pack(">H", len(self.cred)) + self.cred + cbor(cose)
        return {"clientDataJSON": b64u(cd), "attestationObject": b64u(cbor({"fmt": "none", "attStmt": {}, "authData": ad}))}
    def get(self, ch, origin=ORIGIN, count=None, rp="localhost"):
        self.count = self.count + 1 if count is None else count
        cd = json.dumps({"type": "webauthn.get", "challenge": ch, "origin": origin}).encode()
        ad = self.rp_hash(rp) + bytes([0x05]) + struct.pack(">I", self.count)
        sig = self.key.sign(ad + hashlib.sha256(cd).digest(), ec.ECDSA(hashes.SHA256()))
        return {"id": b64u(self.cred), "clientDataJSON": b64u(cd), "authenticatorData": b64u(ad), "signature": b64u(sig)}

A = login("admin", "Admin12345")
for u, n, s, m in [("tv14", "Lan Anh Mười Bốn", "Đại học Bách Khoa Hà Nội", "Công nghệ thông tin"), ("tv14b", "Minh Đức", "Đại học Bách Khoa Hà Nội", "Công nghệ thông tin"), ("tv14c", "Hoa Vắng", "Đại học Kinh tế Quốc dân", "Kinh tế")]:
    call("POST", "/api/admin/users", {"fullName": n, "username": u, "email": u + "@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": s, "major": m}, A, expect=201)
call("POST", "/api/admin/users", {"fullName": "Leader Mười Bốn", "username": "ld14", "email": "ld14@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE")
T = login("tv14", "Matkhau123"); TB = login("tv14b", "Matkhau123"); L = login("ld14", "Leader12345")

# ---------- Passkey ----------
call("POST", "/api/auth/passkey/register/options", {}, expect=401)
op = call("POST", "/api/auth/passkey/register/options", {}, T)
check(op["user"]["name"] == "tv14" and op["authenticatorSelection"]["residentKey"] == "required", "tùy chọn tạo passkey")
au = Authenticator()
bad = au.create(op["challenge"], origin="https://ke-gia-mao.com")
call("POST", "/api/auth/passkey/register", bad, T, expect=403)                       # trang lạ
op = call("POST", "/api/auth/passkey/register/options", {}, T)
call("POST", "/api/auth/passkey/register", dict(au.create(op["challenge"]), name="Laptop của Lan"), T)
call("POST", "/api/auth/passkey/register", dict(au.create(op["challenge"])), T, expect=400)   # challenge đã dùng
pks = call("GET", "/api/me/passkeys", t=T)["passkeys"]
check(len(pks) == 1 and pks[0]["name"] == "Laptop của Lan", "danh sách passkey")
lo = call("POST", "/api/auth/passkey/login/options", {})
r = call("POST", "/api/auth/passkey/login", au.get(lo["challenge"]))
check(r.get("token") and r["user"]["username"] == "tv14", "đăng nhập bằng passkey")
lo = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", au.get(lo["challenge"]))                      # lần 2, bộ đếm tăng
call("POST", "/api/auth/passkey/login", au.get(lo["challenge"]), expect=401)          # dùng lại challenge cũ
lo2 = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", au.get(lo2["challenge"], count=1), expect=401)  # bộ đếm lùi = bị sao chép
other = Authenticator(); other.cred = au.cred
lo3 = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", other.get(lo3["challenge"], count=99), expect=401)   # sai chữ ký
lo4 = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", au.get(lo4["challenge"], rp="example.com", count=50), expect=400)  # sai rpId
lo5 = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", au.get(lo5["challenge"], count=60))
call("DELETE", "/api/me/passkeys/%d" % pks[0]["id"], t=TB, expect=404)
call("DELETE", "/api/me/passkeys/%d" % pks[0]["id"], t=T)
lo6 = call("POST", "/api/auth/passkey/login/options", {})
call("POST", "/api/auth/passkey/login", au.get(lo6["challenge"], count=70), expect=401)   # đã xóa

# ---------- Xuất dữ liệu ----------
z = zipfile.ZipFile(io.BytesIO(call("GET", "/api/me/export", t=T, raw=True)))
names = z.namelist()
acc = json.loads(z.read("tai-khoan.json"))
check("tai-khoan.json" in names and "nhat-ky-dang-nhap.json" in names and acc[0]["username"] == "tv14", "gói dữ liệu có tài khoản, nhật ký đăng nhập")
check(b"password" not in z.read("tai-khoan.json") and b"totp" not in z.read("tai-khoan.json"), "không có mật khẩu hay mã 2 lớp")
call("GET", "/api/me/export", expect=401)

# ---------- Lộ trình học ----------
call("POST", "/api/admin/paths", {"title": "Web", "steps": [{"kind": "LINK", "title": "x"}]}, T, expect=403)
pid = call("POST", "/api/admin/paths", {"title": "Web cơ bản đến React", "description": "Từ HTML tới dự án thật", "level": "BASIC", "isPublished": True,
        "steps": [{"kind": "LINK", "title": "HTML & CSS", "url": "https://developer.mozilla.org/"}, {"kind": "COURSE", "title": "JavaScript nền tảng"}, {"kind": "PROJECT", "title": "Làm dự án nhóm"}]}, L)["id"]
call("POST", "/api/admin/paths", {"title": "Sai link", "steps": [{"kind": "LINK", "title": "x", "url": "javascript:alert(1)"}]}, L, expect=400)
pl = call("GET", "/api/paths")["paths"]
check(len(pl) == 1 and pl[0]["steps"] == 3 and pl[0]["levelLabel"] == "Cơ bản", "danh sách lộ trình công khai")
p = call("GET", "/api/paths/%d" % pid, t=T)
check(p["steps"][0]["next"] and p["steps"][0]["link"] == "https://developer.mozilla.org/", "bước tiếp theo và liên kết")
for s in p["steps"][:2]: call("POST", "/api/paths/steps/%d/done" % s["id"], {}, T)
r = call("POST", "/api/paths/steps/%d/done" % p["steps"][2]["id"], {}, T)
check(r["finished"] and r["done"] == 3, "hoàn thành lộ trình")
steps = [{"id": s["id"], "kind": s["kind"], "title": s["title"], "url": s.get("url")} for s in p["steps"]][:2] + [{"kind": "LINK", "title": "Bước mới", "url": "https://react.dev/"}]
call("PUT", "/api/admin/paths/%d" % pid, {"title": "Web cơ bản đến React", "isPublished": True, "steps": steps}, L)
p2 = call("GET", "/api/paths/%d" % pid, t=T)
check(p2["steps"][0]["done"] and p2["steps"][1]["done"] and not p2["steps"][2]["done"], "sửa lộ trình giữ tiến độ bước cũ")
call("PUT", "/api/admin/paths/%d" % pid, {"title": "Nháp", "isPublished": False, "steps": steps}, L)
call("GET", "/api/paths/%d" % pid, t=T, expect=404)
call("PUT", "/api/admin/paths/%d" % pid, {"title": "Web cơ bản đến React", "isPublished": True, "steps": steps}, L)

# ---------- Ghép bạn học ----------
sql("UPDATE users SET skills_json = '[{\"name\":\"Java\",\"level\":3},{\"name\":\"React\",\"level\":2}]', free_time = 'Tối thứ 3, chủ nhật', last_seen_at = NOW() WHERE username = 'tv14'")
sql("UPDATE users SET skills_json = '[{\"name\":\"java\",\"level\":4},{\"name\":\"Docker\",\"level\":2}]', free_time = 'tối T3', last_seen_at = NOW() WHERE username = 'tv14b'")
bd = call("GET", "/api/me/buddies", t=T)
top = bd["buddies"][0] if bd["buddies"] else {}
check(top.get("username") == "tv14b" and any("Java" in x for x in top["reasons"]) and any("rảnh" in x for x in top["reasons"]), "gợi ý bạn học cùng kỹ năng, cùng giờ rảnh")
check(any("trường" in x for x in top.get("reasons", [])), "lý do cùng trường")
g = call("POST", "/api/me/buddies/%d/greeting" % top["id"], {}, T)
check(len(g["text"]) > 20 and g["username"] == "tv14b", "soạn lời chào")
call("POST", "/api/me/buddies/%d/dismiss" % top["id"], {}, T)
check(all(b["username"] != "tv14b" for b in call("GET", "/api/me/buddies", t=T)["buddies"]), "ẩn gợi ý")
call("GET", "/api/me/buddies", expect=401)

p3 = call("GET", "/api/paths/%d" % pid, t=T)
call("POST", "/api/paths/steps/%d/done" % p3["steps"][2]["id"], {}, T)

# ---------- Portfolio ----------
call("GET", "/api/public/portfolio/tv14", expect=404)
call("GET", "/api/public/portfolio/tv14", t=T)
call("PUT", "/api/me/portfolio", {"isPublic": True, "freeTime": "Tối thứ 3"}, T)
pf = call("GET", "/api/public/portfolio/@tv14")
check(pf["user"]["username"] == "tv14" and pf["isPublic"] and any(x["title"] == "Web cơ bản đến React" for x in pf["paths"]), "portfolio công khai, có lộ trình đã xong")
check("phone" not in json.dumps(pf.get("cv", {})) and "passwordHash" not in json.dumps(pf), "portfolio không lộ số điện thoại, mật khẩu")
call("PUT", "/api/me/portfolio", {"freeTime": "x" * 201}, T, expect=400)

# ---------- Sự kiện trực tiếp ----------
today = datetime.date.today().isoformat()
ev = call("POST", "/api/admin/events", {"title": "Sinh hoạt tháng", "eventDate": today, "startTime": "08:00", "location": "Hội trường", "isOpen": True}, A, expect=201)["id"]
call("POST", "/api/events/%d/register" % ev, {}, T, expect=201)
call("POST", "/api/events/%d/register" % ev, {}, TB, expect=201)
tk = call("GET", "/api/me/tickets", t=T)["tickets"][0]["ticketCode"]
call("POST", "/api/admin/tickets/checkin", {"code": tk, "eventId": ev}, L)
lv = call("GET", "/api/admin/events/%d/live" % ev, t=L)
check(lv["registered"] == 2 and lv["checkedIn"] == 1 and lv["rate"] == 50 and lv["notArrived"][0]["username"] == "tv14b", "số liệu điểm danh trực tiếp")
check(len(lv["timeline"]) == 1 and lv["timeline"][0]["value"] == 1, "biểu đồ người tới theo 10 phút")
call("GET", "/api/admin/events/%d/live" % ev, t=T, expect=403)
nd = call("POST", "/api/admin/events/%d/nudge" % ev, {}, L)
check(nd["count"] == 1, "nhắn người chưa tới")
call("POST", "/api/admin/events/%d/nudge" % ev, {}, L, expect=429)
noti = call("GET", "/api/notifications", t=TB)
check(any("Đang diễn ra" in x["title"] for x in noti.get("items", noti.get("notifications", []))), "người chưa tới nhận thông báo")

# ---------- Thành viên vắng lâu ----------
sql("UPDATE users SET last_seen_at = NOW() - INTERVAL '40 days' WHERE username = 'tv14c'")
ina = call("GET", "/api/admin/inactive?days=21", t=L)["members"]
hoa = [m for m in ina if m["username"] == "tv14c"]
check(len(hoa) == 1 and hoa[0]["days"] >= 39, "Leader thấy thành viên vắng 40 ngày")
check(all(m["username"] != "tv14" for m in ina), "không liệt kê người vừa hoạt động")
call("GET", "/api/admin/inactive", t=T, expect=403)
d = call("POST", "/api/admin/inactive/%d/draft" % hoa[0]["id"], {}, L)
check("Hoa" in d["text"] or "Vắng" in d["text"], "gợi ý lời hỏi thăm có tên người nhận")
s = call("POST", "/api/admin/inactive/%d/send" % hoa[0]["id"], {"text": d["text"]}, L)
TC = login("tv14c", "Matkhau123")
nc = call("GET", "/api/notifications", t=TC)
check(any("hỏi thăm" in x["title"] for x in nc.get("items", nc.get("notifications", []))), "người vắng nhận lời hỏi thăm")
check(int(sql("SELECT COUNT(*) FROM chat_messages m JOIN chat_channels c ON c.id = m.channel_id WHERE c.slug = '%s'" % s["slug"])) == 1, "tin nhắn riêng được tạo trong Chat")

# ---------- Có gì mới ----------
call("POST", "/api/admin/changelog", {"title": "Đăng nhập bằng vân tay", "body": "- Thêm passkey ở Tài khoản › Bảo mật"}, L, expect=403)
c1 = call("POST", "/api/admin/changelog", {"version": "v14", "title": "Đăng nhập bằng vân tay", "body": "- Thêm passkey ở Tài khoản › Bảo mật\n- Tải dữ liệu của bạn"}, A)["id"]
c2 = call("POST", "/api/admin/changelog", {"title": "Bảng điều khiển sự kiện", "body": "Chỉ ban điều phối thấy tin này", "audience": "STAFF"}, A)["id"]
cm = call("GET", "/api/changelog", t=T)
check(len(cm["entries"]) == 1 and cm["seen"] == 0 and cm["latest"] == c1, "thành viên thấy tin công khai, chưa đọc")
check(len(call("GET", "/api/changelog", t=L)["entries"]) == 2, "Leader thấy cả tin nội bộ")
check(len(call("GET", "/api/changelog")["entries"]) == 1, "khách thấy tin công khai")
call("POST", "/api/changelog/seen", {"id": c1}, T)
check(call("GET", "/api/changelog", t=T)["seen"] == c1, "đánh dấu đã xem")
call("POST", "/api/admin/changelog/ai", {"notes": "ngắn"}, A, expect=400)

# ---------- Xóa tài khoản ----------
call("POST", "/api/me/delete-request", {"password": "sai"}, TB, expect=400)
call("POST", "/api/me/delete-request", {"password": "Admin12345"}, A, expect=400)     # Admin duy nhất
call("POST", "/api/me/delete-request", {"password": "Matkhau123"}, TB)
call("DELETE", "/api/me/delete-request", t=TB)
check(sql("SELECT delete_requested_at IS NULL FROM users WHERE username = 'tv14b'") == "t", "hủy yêu cầu xóa")
call("POST", "/api/me/delete-request", {"password": "Matkhau123"}, TB)
sql("UPDATE users SET delete_requested_at = NOW() - INTERVAL '8 days' WHERE username = 'tv14b'")
uidB = sql("SELECT id FROM users WHERE username = 'tv14b'")

# ---------- Trạng thái + sao lưu Drive ----------
st = call("GET", "/api/public/status")
check([c["key"] for c in st["components"]][:2] == ["API", "DB"] and len(st["days"]) == 30, "trang trạng thái: thành phần và 30 ngày")
check("@" not in json.dumps(st) and "key" in st["components"][0], "trạng thái không lộ thông tin riêng")
bk = call("POST", "/api/admin/backups", {}, A, expect=(200, 201))
bid = bk.get("id") or bk.get("backup", {}).get("id")
call("POST", "/api/admin/backups/%s/offsite" % bid, {}, A)
ds = json.loads(urllib.request.urlopen("http://127.0.0.1:9096/_state").read())
check(len(ds["files"]) >= 1 and ds["files"][0]["name"].startswith("meta-mind-crew") and ds["files"][0]["parents"] == ["folder1"], "bản sao lưu lên thư mục Google Drive")
check(any("refresh_token=rtok" in t for t in ds["tokens"]), "lấy quyền Drive bằng refresh token")

print("… chờ bộ lập lịch (tối đa ~150 giây)")
deadline = time.time() + 170
while time.time() < deadline:
    if sql("SELECT status FROM users WHERE id = %s" % uidB) == "DELETED" and int(sql("SELECT COUNT(*) FROM status_checks")) > 0: break
    time.sleep(5)
row = sql("SELECT status || '|' || username || '|' || COALESCE(email,'-') || '|' || full_name FROM users WHERE id = %s" % uidB).split("|")
check(row[0] == "DELETED" and row[1].startswith("da-roi-") and row[2].endswith("@deleted.invalid") and row[3] == "Thành viên đã rời", "quá 7 ngày: xóa thông tin cá nhân")
call("POST", "/api/auth/login", {"username": "tv14b", "password": "Matkhau123"}, expect=401)
st = call("GET", "/api/public/status")
check(st["days"][-1]["state"] == "OK", "ghi lần đo trạng thái hôm nay")
print("TỔNG LỖI:", fails)
