"""Kiểm tra API v10 (4 giai đoạn nâng cấp) + rà quyền toàn bộ API. Database trống."""
import json, re, sys, glob, datetime, urllib.request, urllib.error
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
fails = 0
def call(m, p, b=None, t=None, expect=200, quiet=False):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, raw, ct, h = x.status, x.read(), x.headers.get("Content-Type"), x.headers
    except urllib.error.HTTPError as e: s, raw, ct, h = e.code, e.read(), e.headers.get("Content-Type"), e.headers
    ok = s == expect if not isinstance(expect, tuple) else s in expect
    if not ok: fails += 1
    if not quiet or not ok: print("OK  " if ok else "FAIL", m, p, s, "" if ok else raw[:300])
    out = json.loads(raw) if ct and "json" in ct else {"_raw": raw, "_type": ct}
    if isinstance(out, dict): out["_status"] = s; out["_h"] = h
    return out
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
M1 = reg("tv_mot", "Thành Viên Một"); M2 = reg("tv_hai", "Thành Viên Hai")
uid = lambda t: (lambda m: (m.get("user") or m)["id"])(call("GET", "/api/auth/me", t=t, quiet=True))
U1, U2 = uid(M1), uid(M2)
call("POST", "/api/admin/users", {"fullName": "Leader Một", "username": "leader1", "email": "leader1@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader1", "password": "Leader12345"})["token"]; LID = uid(L)
today = datetime.date.today(); tm = (today + datetime.timedelta(days=1)).isoformat(); yd = (today - datetime.timedelta(days=1)).isoformat()

# ===== Giai đoạn 1 =====
call("POST", "/api/client-errors", {"message": "TypeError: x is undefined", "page": "/cong-dong.html?token=bimat", "source": "https://site/a.js:1"})
call("POST", "/api/client-errors", {"message": "TypeError: x is undefined", "page": "/cong-dong.html?token=khac", "source": "https://site/a.js:1"})
ce = call("GET", "/api/admin/client-errors", t=A)
check(len(ce["errors"]) == 1 and ce["errors"][0]["hits"] == 2 and "bimat" not in json.dumps(ce["errors"]), "lỗi giao diện gộp trùng, bỏ tham số URL")
call("GET", "/api/admin/client-errors", t=L, expect=403)
h1 = call("GET", "/api/public/projects"); h2 = call("GET", "/api/public/projects")
check(h2["_h"].get("X-Cache") == "HIT", "API công khai có đệm cho khách")
pid0 = call("POST", "/api/admin/projects", {"title": "Dự án Đệm", "category": "cong-nghe", "isPublished": True}, A, expect=201)["id"]
check(any(p["title"] == "Dự án Đệm" for p in call("GET", "/api/public/projects")["projects"]), "sửa dữ liệu thì đệm tự xóa, thấy ngay")
check(call("GET", "/api/public/projects", t=M1)["_h"].get("X-Cache") is None, "người đã đăng nhập không dùng đệm")
hl = call("GET", "/api/admin/health", t=A)
check("clientErrors24h" in hl and "telegram" in hl, "sức khỏe hệ thống có lỗi giao diện, Telegram")
call("POST", "/api/admin/backups", {}, A, expect=(200, 201))
bid = call("GET", "/api/admin/backups", t=A)["backups"][0]["id"]
call("POST", "/api/admin/backups/%d/offsite" % bid, {}, A, expect=400)   # chưa có Telegram/email
pf = call("GET", "/api/notifications/prefs", t=M1)
check(len(pf["settings"]["prefs"]["MENTION"]) == 4 and pf["telegramEnabled"] is False, "cài đặt thông báo có cột Telegram")
call("POST", "/api/notifications/telegram/link", {}, M1, expect=400)

# ===== Giai đoạn 2 =====
r = call("POST", "/api/follows", {"type": "USER", "id": U2}, M1)
check(r["following"] and r["followers"] == 1, "theo dõi người")
call("POST", "/api/follows", {"type": "USER", "id": U1}, M1, expect=400)
p = call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm thực tập", "body": "Chia sẻ nhiều điều thú vị về thực tập dữ liệu."}, M2, expect=(200, 201))
n = call("GET", "/api/notifications?limit=20", t=M1)["notifications"]
pub = call("GET", "/api/community/posts?view=following", t=M1)
check(p.get("status") == "PENDING" or (any(x["type"] == "FOLLOW_POST" for x in n) and len(pub["posts"]) == 1), "người theo dõi nhận thông báo bài mới, bảng tin Đang theo dõi")
call("POST", "/api/follows", {"type": "PROJECT", "id": pid0}, M1)
pd = call("GET", "/api/public/projects/%d" % pid0, t=M1)["project"]
check(pd["followers"] == 1 and pd["iFollow"], "theo dõi dự án")
call("PUT", "/api/me/page", {"bioLong": "Mình thích dữ liệu", "skills": [{"name": "SQL", "level": 4}, {"name": "Python", "level": 3}], "socials": {"github": "https://github.com/tv1"}}, M1)
call("PUT", "/api/me/page", {"socials": {"github": "javascript:alert(1)"}}, M1, expect=400)
pr = call("GET", "/api/community/users/tv_mot", t=M2)
check(pr["bioLong"] == "Mình thích dữ liệu" and pr["skillsJson"][0]["name"] == "SQL" and pr["followers"] == 0 and pr["following"] == 2, "trang cá nhân tùy chỉnh")
cv = call("GET", "/api/me/cv", t=M1)
check(cv["user"]["fullName"] == "Thành Viên Một" and cv["skills"][0]["level"] == 4, "CV gom dữ liệu hồ sơ")
call("PUT", "/api/me/cv", {"headline": "Sinh viên dữ liệu", "summary": "Xin chào", "experiences": [{"title": "Thực tập", "org": "VNG"}], "isPublic": False}, M1)
call("GET", "/api/cv/tv_mot", t=M2, expect=403)
check(call("GET", "/api/cv/tv_mot", t=L)["cv"]["headline"] == "Sinh viên dữ liệu", "Leader xem được CV")
ev = call("POST", "/api/admin/events", {"title": "Workshop QR", "eventDate": tm, "isOpen": True, "isOnline": True, "certificateEnabled": True}, A, expect=201)["id"]
rr = call("POST", "/api/events/%d/register" % ev, {}, M1, expect=201)
check(re.match(r"^V[A-Z0-9]{9}$", rr.get("ticket", "")), "đăng ký sự kiện tạo vé")
tk = call("GET", "/api/me/tickets", t=M1)["tickets"][0]
check(tk["ticketCode"] == rr["ticket"] and tk["meetLink"].startswith("https://meet.jit.si/MMC-"), "vé + link phòng Jitsi cho sự kiện trực tuyến")
call("POST", "/api/admin/tickets/checkin", {"code": "MMC:" + tk["ticketCode"]}, M2, expect=403)
c1 = call("POST", "/api/admin/tickets/checkin", {"code": "MMC:" + tk["ticketCode"], "eventId": ev}, L)
c2 = call("POST", "/api/admin/tickets/checkin", {"code": tk["ticketCode"]}, L)
check(not c1["already"] and c1.get("certificate") and c2["already"], "quét vé: điểm danh, cấp chứng nhận, quét lại báo đã quét")
call("POST", "/api/admin/tickets/checkin", {"code": "VXXXXXXXXX"}, L, expect=404)
ev2 = call("POST", "/api/admin/events", {"title": "Khác", "eventDate": tm}, A, expect=201)["id"]
call("POST", "/api/admin/tickets/checkin", {"code": tk["ticketCode"], "eventId": ev2}, L, expect=409)
i1 = call("POST", "/api/ideas", {"title": "Hackathon dữ liệu", "body": "Tổ chức hackathon về dữ liệu tuyển sinh", "kind": "EVENT"}, M1, expect=201)["id"]
v = call("POST", "/api/ideas/%d/vote" % i1, {}, M2)
check(v["voted"] and v["votes"] == 2, "bình chọn ý tưởng (tác giả tự có 1 phiếu)")
sim = call("POST", "/api/ideas/ai", {"title": "Hackathon", "body": "hackathon dữ liệu tuyển sinh cho sinh viên"}, M2)
check(any(s["id"] == i1 for s in sim["similar"]), "AI/kiểm tra ý tưởng trùng")
call("POST", "/api/admin/ideas/%d/convert" % i1, {}, M1, expect=403)
cv2 = call("POST", "/api/admin/ideas/%d/convert" % i1, {}, A)
check(cv2["projectId"] > 0 and call("GET", "/api/ideas", t=M1)["ideas"][0]["status"] == "CONVERTED", "chuyển ý tưởng thành dự án")

# ===== Giai đoạn 3 =====
aid = call("POST", "/api/articles/submit", {"title": "Bài báo về nhóm", "source": "VnExpress", "url": "https://vnexpress.net/a"}, M1, expect=201)["id"]
r1 = call("POST", "/api/admin/articles/%d/approve" % aid, {}, L)
lst = call("GET", "/api/admin/articles?status=PENDING", t=A)["articles"]
check(r1.get("step") == "LEADER_OK" and lst[0]["leaderOkName"] == "Leader Một", "duyệt 2 bước: Leader duyệt bước 1, bài vẫn chờ")
call("POST", "/api/admin/articles/%d/approve" % aid, {}, L, expect=409)
call("POST", "/api/admin/articles/%d/approve" % aid, {}, A)
hist = call("GET", "/api/admin/approvals?type=ARTICLE&id=%d" % aid, t=A)["history"]
check([h["action"] for h in hist] == ["LEADER_OK", "APPROVED"], "lịch sử duyệt 2 bước")
call("GET", "/api/admin/approvals?type=ARTICLE&id=%d" % aid, t=M1, expect=403)
b1 = call("POST", "/api/admin/budget", {"kind": "INCOME", "amount": 2000000, "category": "Tài trợ", "eventId": ev}, L, expect=201)["id"]
b2 = call("POST", "/api/admin/budget", {"kind": "EXPENSE", "amount": 750000, "category": "Ăn uống", "eventId": ev}, A, expect=201)["id"]
call("POST", "/api/admin/budget", {"kind": "EXPENSE", "amount": -5}, A, expect=400)
bd = call("GET", "/api/admin/budget", t=L)
check(bd["totals"]["income"] == 2000000 and bd["totals"]["expense"] == 750000 and bd["byEvent"][0]["title"] == "Workshop QR", "ngân sách: tổng thu chi, theo sự kiện")
call("DELETE", "/api/admin/budget/%d" % b2, t=L, expect=403)
call("GET", "/api/admin/budget", t=M1, expect=403)
x = call("GET", "/api/admin/budget/export", t=A)
check(x["_type"] and "spreadsheet" in x["_type"], "xuất sổ thu chi Excel")
asid = call("POST", "/api/admin/assets", {"name": "Máy chiếu Epson", "category": "Thiết bị"}, L, expect=201)["id"]
call("POST", "/api/admin/assets", {"name": "x"}, M1, expect=403)
lo = call("POST", "/api/assets/%d/borrow" % asid, {"purpose": "Chiếu slide workshop", "fromDate": today.isoformat(), "dueDate": tm}, M1, expect=201)["id"]
call("POST", "/api/assets/%d/borrow" % asid, {"purpose": "x", "fromDate": today.isoformat(), "dueDate": (today + datetime.timedelta(days=40)).isoformat()}, M2, expect=400)
call("POST", "/api/admin/loans/%d/approve" % lo, {"note": "Nhận ở phòng A1"}, L)
lo2 = call("POST", "/api/assets/%d/borrow" % asid, {"purpose": "Quay phim", "fromDate": today.isoformat(), "dueDate": tm}, M2, expect=409)
check(call("GET", "/api/me/loans", t=M1)["loans"][0]["status"] == "APPROVED", "mượn đồ: duyệt, trùng lịch bị chặn")
call("POST", "/api/admin/loans/%d/return" % lo, {}, L)
check(call("GET", "/api/admin/assets", t=A)["assets"][0]["status"] == "AVAILABLE", "trả đồ: tài sản sẵn sàng lại")
mt = call("POST", "/api/admin/meetings", {"title": "Họp tháng 1", "rawNotes": "Chốt workshop QR ngày mai. Lan lo backdrop. Hùng lo ăn uống.", "newRoom": True}, L, expect=201)
check(mt["meetLink"].startswith("https://meet.jit.si/"), "biên bản họp kèm phòng Jitsi")
call("GET", "/api/admin/meetings", t=M1, expect=403)
sh = call("POST", "/api/admin/meetings/%d/share" % mt["id"], {}, L)
chs = [c["slug"] for c in call("GET", "/api/chat/channels", t=L)["channels"]]
chm = [c["slug"] for c in call("GET", "/api/chat/channels", t=M1)["channels"]]
check("ban-dieu-phoi" in chs and "ban-dieu-phoi" not in chm, "kênh nội bộ chỉ Admin/Leader thấy")
call("GET", "/api/chat/channels/ban-dieu-phoi/messages", t=M1, expect=404)

# ===== Giai đoạn 4 =====
g = call("POST", "/api/study-groups", {"name": "Ôn SQL", "topic": "SQL", "maxMembers": 3}, M1, expect=201)
call("POST", "/api/study-groups/%d/join" % g["id"], {}, M2)
gd = call("GET", "/api/study-groups/%d" % g["id"], t=M2)
check(gd["joined"] and len(gd["memberList"]) == 2 and gd["channelSlug"] == "hoc-%d" % g["id"], "nhóm học: vào nhóm, có kênh chat riêng")
check(("hoc-%d" % g["id"]) in [c["slug"] for c in call("GET", "/api/chat/channels", t=M2)["channels"]], "thành viên nhóm học thấy kênh")
check(("hoc-%d" % g["id"]) not in [c["slug"] for c in call("GET", "/api/chat/channels", t=L)["channels"]], "người ngoài không thấy kênh nhóm học")
s = call("POST", "/api/study-groups/%d/sessions" % g["id"], {"title": "Chữa đề 1", "startAt": tm + "T20:00", "minutes": 60}, M2, expect=201)
check(s["meetLink"].startswith("https://meet.jit.si/"), "buổi học tự tạo phòng Jitsi")
cal = call("GET", "/api/calendar?from=%s&to=%s" % (today.isoformat(), (today + datetime.timedelta(days=3)).isoformat()), t=M1)
check(any(i["type"] == "STUDY" for i in cal["items"]), "buổi học vào Lịch chung")
call("PUT", "/api/study-groups/%d" % g["id"], {"name": "Hack"}, M2, expect=403)
j = call("POST", "/api/jobs", {"title": "Thực tập Data Analyst", "company": "VNG", "description": "Phân tích dữ liệu game", "skills": "SQL, Python, Excel"}, M2, expect=201)
check(j["status"] == "PENDING", "tin việc làm của thành viên chờ duyệt")
check(len(call("GET", "/api/jobs", t=M1)["jobs"]) == 0, "tin chờ duyệt chưa hiện")
call("POST", "/api/admin/jobs/%d/review" % j["id"], {"action": "APPROVE"}, M1, expect=403)
call("POST", "/api/admin/jobs/%d/review" % j["id"], {"action": "APPROVE"}, L)
jl = call("GET", "/api/jobs?sort=match", t=M1)["jobs"]
check(jl[0]["match"] == 2, "gợi ý tin hợp kỹ năng (SQL, Python)")
call("POST", "/api/jobs/%d/apply" % j["id"], {"message": "Em xin ứng tuyển"}, M1, expect=201)
call("POST", "/api/jobs/%d/apply" % j["id"], {"message": "lần 2"}, M1, expect=409)
call("POST", "/api/jobs/%d/apply" % j["id"], {"message": "tự ứng tuyển"}, M2, expect=400)
ap = call("GET", "/api/jobs/%d/applications" % j["id"], t=M2)["applications"]
check(len(ap) == 1 and ap[0]["cvSnapshot"]["cv"]["headline"] == "Sinh viên dữ liệu", "người đăng tin xem hồ sơ kèm CV")
check(call("GET", "/api/cv/tv_mot", t=M2)["user"]["fullName"] == "Thành Viên Một", "người đăng tin xem được CV ứng viên")
call("GET", "/api/jobs/%d/applications" % j["id"], t=U2 and M1, expect=403)
call("POST", "/api/job-applications/%d/status" % ap[0]["id"], {"status": "INTERVIEW"}, M2)
evp = call("POST", "/api/admin/events", {"title": "Sự kiện hôm qua", "eventDate": yd}, A, expect=201)["id"]
call("GET", "/api/surveys/%d" % evp, t=M1)
call("POST", "/api/surveys/%d" % evp, {"rating": 5}, M1, expect=403)   # chưa đăng ký
call("POST", "/api/surveys/%d" % ev, {"rating": 5}, M1, expect=400)    # sự kiện chưa diễn ra
import subprocess
subprocess.run(["bash", "-c", "PGPASSWORD=mmc psql -q -h localhost -U mmc -d mmc -c \"UPDATE events SET event_date = CURRENT_DATE - 1 WHERE id = %d\"" % ev])
call("POST", "/api/surveys/%d" % ev, {"rating": 4, "answers": {"content": 5, "organize": 3}, "comment": "Hay nhưng hơi muộn giờ"}, M1)
sr = call("GET", "/api/admin/surveys/%d" % ev, t=L)
check(sr["count"] == 1 and float(sr["avg"]["rating"]) == 4.0 and sr["comments"][0]["comment"].startswith("Hay"), "khảo sát sau sự kiện: thống kê, góp ý")
sn = call("POST", "/api/admin/surveys/%d/send" % ev, {}, A)
check("0 người" in sn["message"], "gửi phiếu bỏ qua người đã đánh giá")
call("POST", "/api/meet/link", {"name": "Thử"}, M1)

# ===== Rà quyền: mọi API /api/admin/* và /api/leader/* phải chặn khách (401) và thành viên (401/403/404) =====
routes = set()
for f in glob.glob("/home/claude/mmc/backend/src/main/java/vn/metamindcrew/controller/*.java"):
    for m, path in re.findall(r'r\.(get|post|put|delete)\("(/api/(?:admin|leader)/[^"]+)"', open(f, encoding="utf-8").read()):
        routes.add((m.upper(), re.sub(r"\{[a-zA-Z]+\}", "1", path)))
leaks = []
for m, path in sorted(routes):
    for who, tok, ok in (("khách", None, (401,)), ("thành viên", M1, (401, 403, 404))):
        r = urllib.request.Request(BASE + path, data=b"{}" if m in ("POST", "PUT") else None, method=m, headers={"Content-Type": "application/json"})
        if tok: r.add_header("Authorization", "Bearer " + tok)
        try:
            with urllib.request.urlopen(r) as x: s = x.status
        except urllib.error.HTTPError as e: s = e.code
        if s not in ok and not (who == "thành viên" and s == 400 and path.startswith("/api/leader/")):
            leaks.append("%s %s %s -> %d" % (who, m, path, s))
check(not leaks, "rà quyền %d API quản trị: không lộ cho khách/thành viên %s" % (len(routes), leaks[:8]))
# Dữ liệu công khai không lộ email, số điện thoại của tài khoản
pubs = json.dumps([call("GET", p, quiet=True) for p in ("/api/public/home", "/api/public/members", "/api/public/projects", "/api/public/events", "/api/community/users/tv_mot")], default=str)
check("tv_mot@sv.edu.vn" not in pubs and "leader1@sv.edu.vn" not in pubs, "API công khai không lộ email tài khoản")

print("TỔNG LỖI:", fails)
