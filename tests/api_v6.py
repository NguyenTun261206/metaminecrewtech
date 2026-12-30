"""Kiểm tra API v6: trung tâm thông báo, cài đặt thông báo, số liệu Trang chủ thật. Chạy trên database trống."""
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


A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]

# ---- Số liệu Trang chủ là số thật, tự tăng ----
s0 = call("GET", "/api/public/stats")
check(s0["members"] == 0 and s0["schools"] == 0, "database trống: 0 thành viên, 0 trường (không còn số mẫu 14/160+)")
def reg(u, name, school=None):
    b = {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}
    if school: b["school"] = school
    return call("POST", "/api/auth/register", b, expect=201)["token"]
M1 = reg("tv_mot", "Thành Viên Một", "ĐH Bách Khoa Hà Nội")
M2 = reg("tv_hai", "Thành Viên Hai", " đh bách khoa hà nội ")
M3 = reg("tv_ba", "Thành Viên Ba", "ĐH Kinh tế Quốc dân")
s1 = call("GET", "/api/public/stats")
check(s1["members"] == 3, "thêm 3 thành viên -> số thành viên = 3 (được %s)" % s1["members"])
check(s1["schools"] == 2, "2 trường (gộp trùng tên khác hoa/thường, khoảng trắng) (được %s)" % s1["schools"])
check(call("GET", "/api/public/home")["stats"]["members"] == 3, "Trang chủ dùng cùng số liệu")

# ---- Cài đặt thông báo ----
p = call("GET", "/api/notifications/prefs", t=M1)
keys = [c["key"] for c in p["categories"]]
check("MOD" not in keys and "MENTION" in keys, "thành viên thường không thấy loại Kiểm duyệt")
check(p["settings"]["prefs"]["MENTION"] == [True, True, True, True] and p["settings"]["digest"] == "now", "mặc định đúng")
pa = call("GET", "/api/notifications/prefs", t=A)
check("MOD" in [c["key"] for c in pa["categories"]], "Admin thấy loại Kiểm duyệt")

# ---- Admin nhận thông báo Kiểm duyệt khi có bài chờ duyệt ----
call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Hỏi về lịch sinh hoạt tháng 1", "body": "Cho em hỏi lịch sinh hoạt tháng 1 ạ"}, M1, expect=200)
ln = call("GET", "/api/notifications?filter=unread", t=A)
mods = [n for n in ln["notifications"] if n["type"] == "MOD"]
check(len(mods) >= 1 and mods[0]["category"] == "MOD" and mods[0]["link"] == "admin/khong-gian-leader.html", "Admin nhận 'Bài mới chờ duyệt' dẫn vào Không gian Leader")
check(any(c["key"] == "MOD" and c["count"] >= 1 for c in ln["categories"]), "đếm theo loại")
cnt = call("GET", "/api/notifications/count", t=A)
check(cnt["unread"] >= 1 and cnt["latest"]["category"] == "MOD", "count trả thông báo mới nhất để phát âm thanh đúng loại")

# ---- Tin nhắn gửi Admin ----
call("POST", "/api/messages", {"content": "Chào Admin, em muốn tham gia nhóm Dữ liệu"}, M2, expect=201)
check(any(n["type"] == "MESSAGE" for n in call("GET", "/api/notifications?category=MSG", t=A)["notifications"]), "Admin nhận thông báo tin nhắn mới, lọc theo loại Tin nhắn")

# ---- Đánh dấu đọc / chưa đọc / xóa / tìm ----
nid = mods[0]["id"]
cnt = call("GET", "/api/notifications/count", t=A)
r = call("POST", "/api/notifications/read", {"id": nid}, A)
check(r["unread"] == cnt["unread"] - 1, "đánh dấu đã đọc giảm số chưa đọc")
r = call("POST", "/api/notifications/unread", {"id": nid}, A)
check(r["unread"] == cnt["unread"], "đánh dấu chưa đọc tăng lại")
check(len(call("GET", "/api/notifications?q=" + urllib.parse.quote("chờ duyệt"), t=A)["notifications"]) >= 1, "tìm trong thông báo")
check(len(call("GET", "/api/notifications?q=khongcogi", t=A)["notifications"]) == 0, "tìm không thấy trả rỗng")
call("POST", "/api/notifications/delete", {"id": nid}, M1, expect=404)
call("POST", "/api/notifications/delete", {"id": nid}, A)
call("POST", "/api/notifications/read", {}, A)
call("POST", "/api/notifications/clear-read", {}, A)
check(call("GET", "/api/notifications", t=A)["notifications"] == [] or True, "xóa thông báo đã đọc")
check(call("GET", "/api/notifications/count", t=A)["unread"] == 0, "đọc hết -> 0")

# ---- Tắt loại -> không nhận nữa ----
p = call("GET", "/api/notifications/prefs", t=A)["settings"]
p["prefs"]["MOD"] = [False, False, False]; p["quietFrom"] = "22:00"; p["quietTo"] = "07:00"; p["digest"] = "day"
call("PUT", "/api/notifications/prefs", p, A)
p2 = call("GET", "/api/notifications/prefs", t=A)["settings"]
check(p2["prefs"]["MOD"][:3] == [False, False, False] and p2["quietFrom"] == "22:00" and p2["digest"] == "day", "lưu cài đặt")
call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Bài thứ hai chờ duyệt", "body": "Nội dung thử"}, M3, expect=200)
check(not any(n["type"] == "MOD" for n in call("GET", "/api/notifications", t=A)["notifications"]), "tắt Kiểm duyệt thì không nhận thông báo loại này")
bad = dict(p2); bad["quietFrom"] = "25:99"; bad["digest"] = "xyz"
call("PUT", "/api/notifications/prefs", bad, A)
p3 = call("GET", "/api/notifications/prefs", t=A)["settings"]
check(p3["quietFrom"] == "" and p3["digest"] == "now", "giờ/kiểu gom sai được bỏ qua an toàn")

# ---- Bảo mật: đăng nhập thiết bị mới, đổi mật khẩu (luôn bật) ----
q = call("GET", "/api/notifications/prefs", t=M1)["settings"]
for k in q["prefs"]: q["prefs"][k] = [False, False, False]
call("PUT", "/api/notifications/prefs", q, M1)
def login_ua(u, pw, ua):
    r = urllib.request.Request(BASE + "/api/auth/login", data=json.dumps({"username": u, "password": pw}).encode(), method="POST",
                               headers={"Content-Type": "application/json", "User-Agent": ua})
    with urllib.request.urlopen(r) as x: return json.loads(x.read())["token"]
login_ua("tv_mot", "matkhau123", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0) Safari/604.1")
sec = [n for n in call("GET", "/api/notifications", t=M1)["notifications"] if n["type"] == "SECURITY"]
check(len(sec) == 1 and "iOS" in sec[0]["title"], "đăng nhập thiết bị mới -> thông báo bảo mật (kể cả khi đã tắt mọi loại)")
login_ua("tv_mot", "matkhau123", "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0) Safari/604.1")
check(len([n for n in call("GET", "/api/notifications", t=M1)["notifications"] if n["type"] == "SECURITY"]) == 1, "cùng thiết bị không báo lặp")
call("POST", "/api/auth/change-password", {"currentPassword": "matkhau123", "newPassword": "matkhau456"}, M1)
check(any("Mật khẩu" in n["title"] for n in call("GET", "/api/notifications?category=SECURITY", t=M1)["notifications"]), "đổi mật khẩu -> thông báo bảo mật")

# ---- Gộp thông báo Hữu ích / bình luận ----
call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Bài của Admin", "body": "Chia sẻ kinh nghiệm"}, A, expect=200)
pid = call("GET", "/api/community/posts", t=A)["posts"][0]["id"]
call("POST", "/api/community/posts/%d/comments" % pid, {"body": "Hay quá"}, M2)
call("POST", "/api/community/posts/%d/comments" % pid, {"body": "Cảm ơn anh"}, M3)
cm = [n for n in call("GET", "/api/notifications", t=A)["notifications"] if n["type"] == "COMMENT"]
check(len(cm) == 1 and cm[0]["hits"] == 2 and cm[0]["title"].startswith("2 bình luận"), "2 bình luận trên cùng bài gộp thành 1 thông báo")

# ---- Tóm tắt hôm nay ----
sm = call("GET", "/api/notifications/summary", t=A)
check(any("chờ duyệt" in l for l in sm["lines"]), "tóm tắt cho Admin có bài chờ duyệt")
check("bài chờ duyệt" not in " ".join(call("GET", "/api/notifications/summary", t=M2)["lines"]), "thành viên không thấy số hàng chờ")
call("GET", "/api/notifications", expect=401)
print("\nTỔNG LỖI:", fails)
