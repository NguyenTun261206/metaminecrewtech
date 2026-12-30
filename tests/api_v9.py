"""Kiểm tra API v9 (15 nâng cấp). Database trống."""
import base64, json, sys, time, urllib.request, urllib.error, urllib.parse
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
fails = 0
def call(m, p, b=None, t=None, expect=200):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json"})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, raw, ct, h = x.status, x.read(), x.headers.get("Content-Type"), x.headers
    except urllib.error.HTTPError as e: s, raw, ct, h = e.code, e.read(), e.headers.get("Content-Type"), e.headers
    ok = s == expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p, s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct else {"_raw": raw, "_type": ct, "_disp": h.get("Content-Disposition")}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)




import datetime, hmac, hashlib, struct
A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name, school=None):
    b = {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}
    if school: b["school"] = school
    return call("POST", "/api/auth/register", b, expect=201)["token"]
M1 = reg("tv_mot", "Thành Viên Một", "ĐH Bách Khoa"); M2 = reg("tv_hai", "Thành Viên Hai")
uid = lambda t: (lambda m: (m.get("user") or m)["id"])(call("GET", "/api/auth/me", t=t))
U1, U2 = uid(M1), uid(M2)
call("POST", "/api/admin/users", {"fullName": "Leader Dữ Liệu", "username": "leader_dl", "email": "leader_dl@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})["token"]; LID = uid(L)
call("POST", "/api/admin/groups", {"name": "Nhóm Dữ liệu", "leaderId": LID}, A)

# ---- 1, 9: dự án chi tiết, bảng việc, xin tham gia ----
p = call("POST", "/api/admin/projects", {"title": "HHT Tuyển Sinh AI", "category": "cong-nghe", "isPublished": True, "leaderUserId": LID, "content": "Mô tả dài của dự án",
         "links": [{"label": "Website", "url": "https://tvts.hht.edu.vn"}], "status": "DOING", "members": [{"memberName": "GV. Lưu Hải Nam", "responsibility": "Kỹ thuật"}]}, A, expect=201)
PID = p["id"]
call("POST", "/api/admin/projects", {"title": "HHT Tuyển Sinh AI", "category": "cong-nghe"}, A, expect=201)
slugs = sorted(x["slug"] for x in call("GET", "/api/admin/projects", t=A)["projects"])
check(slugs == ["hht-tuyen-sinh-ai", "hht-tuyen-sinh-ai-2"], "đường dẫn đẹp tự sinh, không trùng (%s)" % slugs)
call("POST", "/api/admin/projects", {"title": "Sai link", "category": "cong-nghe", "links": [{"url": "javascript:alert(1)"}]}, A, expect=400)
for t, st in (("Phân tích yêu cầu", "DONE"), ("Làm chatbot", "DOING"), ("Kiểm thử", "TODO")):
    tid = call("POST", "/api/admin/projects/%d/tasks" % PID, {"title": t, "isMilestone": t == "Kiểm thử", "dueDate": "2027-03-01"}, L, expect=201)["id"]
    call("PUT", "/api/admin/project-tasks/%d" % tid, {"status": st}, L)
call("POST", "/api/admin/projects/%d/tasks" % PID, {"title": "x"}, M1, expect=403)
d = call("GET", "/api/public/projects/hht-tuyen-sinh-ai")["project"]
check(d["progress"] == 33 and d["content"] == "Mô tả dài của dự án" and d["links"][0]["url"] == "https://tvts.hht.edu.vn" and len(d["milestones"]) == 1, "trang chi tiết: tiến độ 33%, mô tả, liên kết, mốc")
check(call("GET", "/api/public/projects")["projects"][0]["progress"] is not None, "danh sách dự án có tiến độ")
call("GET", "/api/public/projects/khong-co", expect=404)
call("POST", "/api/projects/%d/join" % PID, {"message": "Em muốn làm phần dữ liệu"}, M1, expect=201)
call("POST", "/api/projects/%d/join" % PID, {"message": "lần 2"}, M1, expect=409)
jr = call("GET", "/api/admin/projects/%d/join-requests" % PID, t=L)["requests"]
check(len(jr) == 1, "Leader dự án thấy yêu cầu")
call("GET", "/api/admin/projects/%d/join-requests" % PID, t=M2, expect=403)
call("POST", "/api/admin/join-requests/%d" % jr[0]["id"], {"accept": True, "responsibility": "Dữ liệu"}, L)
d = call("GET", "/api/public/projects/%d" % PID, t=M1)["project"]
check(any(m["memberName"] == "Thành Viên Một" for m in d["members"]) and d["myRequest"]["status"] == "ACCEPTED", "nhận -> tự vào danh sách người tham gia")
sh = call("GET", "/share/du-an/hht-tuyen-sinh-ai")
html = sh.get("_raw", b"").decode()
check('og:title" content="HHT Tuyển Sinh AI"' in html and "/du-an/hht-tuyen-sinh-ai" in html, "trang chia sẻ có thẻ Open Graph")
sm = call("GET", "/api/public/sitemap.xml").get("_raw", b"").decode()
check("/du-an/hht-tuyen-sinh-ai" in sm, "sitemap có dự án")

# ---- 2: thành viên chi tiết ----
call("POST", "/api/admin/profiles", {"fullName": "Lưu Hải Nam", "slug": "luu-hai-nam", "position": "Giảng viên", "isKeyMember": True}, A, expect=201)
call("PUT", "/api/admin/projects/%d" % PID, {"members": [{"memberName": "Lưu Hải Nam", "slug": "luu-hai-nam", "responsibility": "Kỹ thuật viên chính"}]}, A)
md = call("GET", "/api/public/members/luu-hai-nam")["member"]
check(md["fullName"] == "Lưu Hải Nam" and md["projects"][0]["slug"] == "hht-tuyen-sinh-ai", "trang thành viên có dự án đã làm")
check("og:image" in call("GET", "/share/thanh-vien/luu-hai-nam").get("_raw", b"").decode(), "chia sẻ thành viên")

# ---- 3: ứng tuyển ----
app = {"fullName": "Nguyễn Văn Mới", "email": "moi@gmail.com", "school": "ĐH Kinh tế", "skills": "Python, SQL, Excel", "motivation": "Em muốn học hỏi và cùng làm dự án dữ liệu thật với các anh chị trong cộng đồng.", "agree": True}
call("POST", "/api/public/apply", dict(app, motivation="ngắn"), expect=400)
r = call("POST", "/api/public/apply", app, expect=201)
call("POST", "/api/public/apply", app, expect=409)
apps = call("GET", "/api/admin/applications", t=A)["applications"]
check(len(apps) == 1 and apps[0]["aiScore"] is not None, "đơn có điểm sơ bộ (%s)" % apps[0]["aiScore"])
call("GET", "/api/admin/applications", t=L, expect=403)
ap = call("POST", "/api/admin/applications/%d/approve" % apps[0]["id"], {}, A)
check(ap["username"].startswith("moi") and ap.get("password"), "duyệt -> tạo tài khoản, trả mật khẩu tạm khi chưa có email")
lg = call("POST", "/api/auth/login", {"username": ap["username"], "password": ap["password"]})
check(lg["user"]["mustChangePw"] is True, "tài khoản mới phải đổi mật khẩu")

# ---- 5: hỏi đáp: thẻ + bình chọn ----
q = call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Học SQL bắt đầu từ đâu?", "body": "Mọi người gợi ý giúp em lộ trình SQL", "tags": "SQL, #co-so-du-lieu, sql"}, A)
QID = q["id"]
c1 = call("POST", "/api/community/posts/%d/comments" % QID, {"body": "Bắt đầu từ SELECT"}, M1)["id"]
c2 = call("POST", "/api/community/posts/%d/comments" % QID, {"body": "Học qua sqlbolt rất tốt"}, M2)["id"]
call("POST", "/api/community/comments/%d/vote" % c2, {"value": 1}, A)
call("POST", "/api/community/comments/%d/vote" % c2, {"value": 1}, M1)
call("POST", "/api/community/comments/%d/vote" % c1, {"value": -1}, M2)
call("POST", "/api/community/comments/%d/vote" % c1, {"value": 1}, M1, expect=400)
pd = call("GET", "/api/community/posts/%d" % QID, t=M1)
check(pd["tags"] == "sql,co-so-du-lieu" and pd["commentList"][0]["id"] == c2 and pd["commentList"][0]["score"] == 2, "thẻ chuẩn hóa, câu trả lời điểm cao lên đầu")
check(len(call("GET", "/api/community/posts?t=sql", t=M1)["posts"]) == 1, "lọc theo thẻ")
check(call("GET", "/api/community/tags", t=M1)["tags"][0]["tag"] in ("sql", "co-so-du-lieu"), "thẻ phổ biến")

# ---- 12: kiểm duyệt nâng cao ----
call("PUT", "/api/admin/settings", {"community_banned_words": "lừa gạt, spam link"}, A)
call("POST", "/api/community/posts/%d/comments" % QID, {"body": "đây là spam link nè"}, M1, expect=400)
call("POST", "/api/leader/users/%d/mute" % U2, {"hours": 2, "reason": "Spam kênh chung"}, L)
call("POST", "/api/community/posts/%d/comments" % QID, {"body": "Thử bình luận khi bị khóa"}, M2, expect=403)
call("POST", "/api/chat/channels/chung/messages", {"body": "xin chào"}, M2, expect=403)
v = call("GET", "/api/leader/users/%d/violations" % U2, t=L)
check(v["user"]["muted"] and v["actions"][0]["action"] == "MUTE", "lịch sử vi phạm có lần khóa")
call("POST", "/api/leader/users/%d/mute" % LID, {"hours": 2, "reason": "x"}, A, expect=400)
call("POST", "/api/leader/users/%d/unmute" % U2, {}, L)
call("POST", "/api/community/posts/%d/comments" % QID, {"body": "Đã được gỡ khóa"}, M2)

# ---- 6: mentor ----
call("PUT", "/api/mentors/me", {"skills": "SQL, Power BI", "bio": "Data analyst", "availability": "Tối thứ 3, 5"}, M1)
ms = call("GET", "/api/mentors", t=M2)["mentors"]
check(len(ms) == 1 and ms[0]["username"] == "tv_mot", "danh sách mentor")
when = (datetime.datetime.now() + datetime.timedelta(days=2)).replace(second=0, microsecond=0).strftime("%Y-%m-%dT%H:%M")
bk = call("POST", "/api/mentors/%d/book" % U1, {"startAt": when, "topic": "Hỏi về Power BI", "minutes": 45}, M2, expect=201)
call("POST", "/api/mentors/%d/book" % U1, {"startAt": when, "topic": "tự đặt"}, M1, expect=400)
call("POST", "/api/mentor-bookings/%d/reply" % bk["id"], {"action": "ACCEPT"}, M2, expect=403)
call("POST", "/api/mentor-bookings/%d/reply" % bk["id"], {"action": "ACCEPT", "meetLink": "https://meet.google.com/abc-defg-hij"}, M1)
cal = call("GET", "/api/calendar?from=%s&to=%s" % (datetime.date.today(), datetime.date.today() + datetime.timedelta(days=7)), t=M2)["items"]
check(any(i["type"] == "MENTOR" for i in cal), "lịch mentor đã nhận vào Lịch chung")

# ---- 7: thử thách ----
dl = (datetime.datetime.now() + datetime.timedelta(days=3)).strftime("%Y-%m-%dT%H:%M")
ch = call("POST", "/api/challenges", {"title": "Phân tích dữ liệu tuyển sinh", "body": "Dùng file mẫu, vẽ 3 biểu đồ", "deadline": dl, "maxScore": 10}, L, expect=201)
call("POST", "/api/challenges", {"title": "x", "body": "y", "deadline": dl}, M1, expect=403)
call("POST", "/api/challenges/%d/submit" % ch["id"], {"url": "https://github.com/a/b"}, M1)
call("POST", "/api/challenges/%d/submit" % ch["id"], {"note": "Bài làm của em ở trong ghi chú"}, M2)
subs = call("GET", "/api/challenges/%d/submissions" % ch["id"], t=L)["submissions"]
call("POST", "/api/challenge-submissions/%d/grade" % subs[0]["id"], {"score": 11}, L, expect=400)
call("POST", "/api/challenge-submissions/%d/grade" % subs[0]["id"], {"score": 9, "feedback": "Tốt"}, L)
call("POST", "/api/challenge-submissions/%d/grade" % subs[1]["id"], {"score": 6}, L)
lb = call("GET", "/api/challenges/leaderboard", t=M1)["leaders"]
check(len(lb) == 2 and lb[0]["total"] == 9, "bảng xếp hạng")
check(call("GET", "/api/challenges", t=M1)["challenges"][0]["mine"] is not None, "thấy bài đã nộp")

# ---- 8: khóa học ----
course = {"title": "SQL cơ bản", "description": "3 bài", "isPublished": True, "lessons": [
    {"title": "Bài 1: SELECT", "content": "SELECT * FROM bang", "quiz": {"question": "Lệnh lấy dữ liệu?", "options": ["SELECT", "DELETE"], "answer": 0}},
    {"title": "Bài 2: WHERE", "content": "Lọc dữ liệu", "videoUrl": "https://youtu.be/abc"}]}
cid = call("POST", "/api/admin/courses", course, L, expect=201)["id"]
call("POST", "/api/admin/courses", dict(course, lessons=[{"title": "x", "quiz": {"question": "q", "options": ["a"], "answer": 0}}]), L, expect=400)
cd = call("GET", "/api/courses/%d" % cid, t=M1)["course"]
check("answer" not in cd["lessons"][0]["quiz"], "không lộ đáp án")
l1, l2 = cd["lessons"][0]["id"], cd["lessons"][1]["id"]
check(call("POST", "/api/courses/lessons/%d/done" % l1, {"answer": 1}, M1)["correct"] is False, "trả lời sai không qua bài")
call("POST", "/api/courses/lessons/%d/done" % l1, {"answer": 0}, M1)
fin = call("POST", "/api/courses/lessons/%d/done" % l2, {}, M1)
check(fin["certificate"] and fin["certificate"].startswith("MMC-"), "học xong -> cấp chứng nhận")
check(call("GET", "/api/courses", t=M1)["courses"][0]["done"] == 2, "tiến độ khóa học")
course["lessons"][1]["title"] = "Bài 2: WHERE (sửa)"
call("PUT", "/api/admin/courses/%d" % cid, course, L)
check(call("GET", "/api/courses/%d" % cid, t=M1)["course"]["lessons"][1]["done"] is True, "sửa khóa học không mất tiến độ")

# ---- 10, 11, 15 ----
chs = call("GET", "/api/admin/charts?days=60", t=A)
check(len(chs["growth"]) >= 8 and chs["growth"][-1]["total"] >= 4 and "groups" in chs, "dữ liệu biểu đồ")
z = call("GET", "/api/admin/export/all", t=A)
check(z.get("_type") == "application/zip" and z["_raw"][:2] == b"PK", "xuất toàn bộ dữ liệu (zip Excel)")
call("GET", "/api/admin/export/all", t=L, expect=403)
hl = call("GET", "/api/admin/health", t=A)
check(hl["dbBytes"] > 0 and hl["storage"] == "Database" and isinstance(hl["warnings"], list), "sức khỏe hệ thống")
call("GET", "/api/admin/health", t=L, expect=403)

# ---- 13: xác thực 2 lớp ----
def b32d(s):
    import base64 as b; return b.b32decode(s + "=" * (-len(s) % 8))
def totp(sec, off=0):
    c = int(time.time() // 30) + off
    h = hmac.new(b32d(sec), struct.pack(">Q", c), hashlib.sha1).digest(); o = h[-1] & 15
    return "%06d" % ((struct.unpack(">I", h[o:o + 4])[0] & 0x7fffffff) % 1000000)
st = call("POST", "/api/auth/2fa/setup", {}, L)
check(st["otpauth"].startswith("otpauth://totp/Meta-mind-crew"), "tạo mã QR")
call("POST", "/api/auth/2fa/enable", {"code": "000000"}, L, expect=400)
en = call("POST", "/api/auth/2fa/enable", {"code": totp(st["secret"])}, L)
check(len(en["backupCodes"]) == 8, "8 mã dự phòng")
lg = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})
check(lg.get("need2fa") and "token" not in lg, "đăng nhập cần mã 2 lớp")
call("POST", "/api/auth/2fa/verify", {"ticket": lg["ticket"], "code": "123456"}, expect=400)
ok = call("POST", "/api/auth/2fa/verify", {"ticket": lg["ticket"], "code": totp(st["secret"])})
check("token" in ok, "đúng mã -> có phiên")
call("POST", "/api/auth/2fa/verify", {"ticket": lg["ticket"], "code": totp(st["secret"])}, expect=401)
lg2 = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})
ok2 = call("POST", "/api/auth/2fa/verify", {"ticket": lg2["ticket"], "code": en["backupCodes"][0]})
check("token" in ok2, "mã dự phòng dùng được")
lg3 = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})
call("POST", "/api/auth/2fa/verify", {"ticket": lg3["ticket"], "code": en["backupCodes"][0]}, expect=400)
call("POST", "/api/admin/users/%d/2fa/reset" % LID, {}, A)
check("token" in call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"}), "Admin tắt giúp -> đăng nhập bình thường")

# ---- AI chấm đơn (máy chủ AI giả) ----
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2)
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    call("POST", "/api/public/apply", dict(app, email="moi2@gmail.com"), expect=201)
    a2 = [x for x in call("GET", "/api/admin/applications", t=A)["applications"] if x["email"] == "moi2@gmail.com"][0]
    check(a2["aiScore"] == 82 and a2["aiGroup"] == "Nhóm Dữ liệu", "AI chấm đơn và gợi ý nhóm")
except urllib.error.URLError:
    print("Bỏ qua phần AI")
print("\nTỔNG LỖI:", fails)
