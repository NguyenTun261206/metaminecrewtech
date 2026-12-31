"""Kiểm tra API v11: thời gian thực (SSE), tìm kiếm thông minh, thống kê, điểm thưởng & đổi quà, Google Sheets. Database trống."""
import json, sys, socket, threading, time, urllib.request, urllib.error
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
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
    print("OK  " if ok else "FAIL", m, p, s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct and raw else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
M1 = reg("sv_mot", "Sinh Viên Một"); M2 = reg("sv_hai", "Sinh Viên Hai")
call("POST", "/api/admin/users", {"fullName": "Leader Hai", "username": "leader2", "email": "leader2@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader2", "password": "Leader12345"})["token"]

# ---- Thời gian thực (SSE) ----
call("GET", "/api/live?t=sai", expect=401)
tk = call("POST", "/api/live/ticket", {}, M1)["ticket"]
events = []
def listen(ticket):
    req = urllib.request.Request(BASE + "/api/live?t=" + ticket)
    with urllib.request.urlopen(req, timeout=15) as r:
        check("text/event-stream" in r.headers.get("Content-Type", ""), "luồng sự kiện đúng loại text/event-stream")
        buf = ""
        start = time.time()
        while time.time() - start < 8:
            line = r.readline().decode()
            if line.startswith("event:"): events.append(line.split(":", 1)[1].strip())
            if len(events) >= 3: break
th = threading.Thread(target=listen, args=(tk,), daemon=True); th.start(); time.sleep(1.2)
call("GET", "/api/live?t=" + tk, expect=401)   # vé dùng 1 lần
call("POST", "/api/chat/channels/chung/messages", {"body": "Xin chào thời gian thực"}, M2, expect=(200, 201))
call("POST", "/api/follows", {"type": "USER", "id": call("GET", "/api/auth/me", t=M1).get("user", {}).get("id")}, M2)
th.join(10)
check(events[:1] == ["hello"] and "chat" in events and "noti" in events, "SSE: nhận hello, tin chat mới và thông báo mới ngay %s" % events)
tk2 = call("POST", "/api/live/ticket", {}, L)["ticket"]
ev2 = []
def listen2():
    with urllib.request.urlopen(urllib.request.Request(BASE + "/api/live?t=" + tk2), timeout=10) as r:
        start = time.time()
        while time.time() - start < 4:
            line = r.readline().decode()
            if line.startswith("data:") and "ban-dieu-phoi" in line: ev2.append(line)
            if line.startswith("event:"): pass
threading.Thread(target=listen2, daemon=True).start(); time.sleep(1)
call("POST", "/api/chat/channels/ban-dieu-phoi/messages", {"body": "Họp lúc 8h"}, A, expect=(200, 201))
time.sleep(2.5)
check(len(ev2) == 1, "Leader nhận sự kiện kênh nội bộ")
check(all("ban-dieu-phoi" not in e for e in events), "thành viên không nhận sự kiện kênh nội bộ")

# ---- Tìm kiếm thông minh ----
call("POST", "/api/admin/projects", {"title": "Ứng dụng Trí tuệ nhân tạo tuyển sinh", "category": "cong-nghe", "year": 2026, "description": "Lập trình chatbot AI hỗ trợ thí sinh", "isPublished": True}, A, expect=201)
call("POST", "/api/admin/projects", {"title": "Thiết kế đồ họa poster", "category": "thiet-ke", "year": 2025, "isPublished": True}, A, expect=201)
call("POST", "/api/admin/events", {"title": "Workshop Lập trình Python", "eventDate": "2026-03-01"}, A, expect=201)
r = call("GET", "/api/search?q=lap%20trinh")
titles = [x["title"] for x in r["results"]]
check("Ứng dụng Trí tuệ nhân tạo tuyển sinh" in titles and "Workshop Lập trình Python" in titles, "tìm không dấu: 'lap trinh' ra dự án và sự kiện có dấu")
r = call("GET", "/api/search?q=" + urllib.request.quote("thiết kê đồ hoa"))
check(any(x["title"] == "Thiết kế đồ họa poster" for x in r["results"]), "gõ sai dấu vẫn tìm ra")
r = call("GET", "/api/search?q=" + urllib.request.quote("dự án nào về chatbot năm 2026") + "&ai=0", t=M1)
check([x["kind"] for x in r["results"]] == ["PROJECT"] and "năm 2026" in r.get("understood", ""), "hiểu 'dự án ... năm 2026': chỉ lọc dự án năm 2026 %s" % r.get("understood"))
r = call("GET", "/api/search?q=" + urllib.request.quote("poster chatbotx"))
check(r.get("relaxed") and any(x["title"] == "Thiết kế đồ họa poster" for x in r["results"]), "gõ sai một từ: hiện kết quả gần đúng")

# ---- Thống kê cá nhân ----
call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Chia sẻ kinh nghiệm học", "body": "Mình học mỗi ngày một ít, đều đặn là quan trọng nhất."}, M1, expect=(200, 201))
call("POST", "/api/chat/channels/chung/messages", {"body": "Chào mọi người"}, M1, expect=(200, 201))
call("PUT", "/api/me/goals", {"posts": 3, "events": 1}, M1)
call("PUT", "/api/me/goals", {"posts": 9999}, M1, expect=400)
st = call("GET", "/api/me/stats", t=M1)
g = {x["key"]: x for x in st["goals"]}
check(st["streak"]["current"] == 1 and st["streak"]["activeDays"] == 1 and sum(d["n"] for d in st["days"]) >= 2, "chuỗi ngày hoạt động, bản đồ hoạt động")
check(g["posts"]["target"] == 3 and g["posts"]["done"] in (0, 1), "mục tiêu tháng có tiến độ")

# ---- Điểm thưởng & đổi quà ----
pts = call("GET", "/api/rewards", t=M1)["points"]
check(pts["balance"] in (0, 5), "điểm tự tính từ hoạt động (bài chờ duyệt chưa tính)")
call("POST", "/api/admin/points", {"username": "sv_mot", "points": 120, "reason": "Thưởng ban tổ chức"}, M1, expect=403)
call("POST", "/api/admin/points", {"username": "@sv_mot", "points": 120, "reason": "Thưởng ban tổ chức"}, L)
rid = call("POST", "/api/admin/rewards", {"name": "Áo Meta-mind-crew", "cost": 100, "stock": 1}, A, expect=201)["id"]
rid2 = call("POST", "/api/admin/rewards", {"name": "Bình nước", "cost": 500}, A, expect=201)["id"]
call("POST", "/api/rewards/%d/redeem" % rid2, {}, M1, expect=400)   # không đủ điểm
x = call("POST", "/api/rewards/%d/redeem" % rid, {}, M1, expect=201)
p2 = call("GET", "/api/rewards", t=M1)
check(p2["points"]["spent"] == 100 and p2["points"]["balance"] == p2["points"]["total"] - 100, "đổi quà trừ điểm")
call("POST", "/api/admin/points", {"username": "sv_hai", "points": 200, "reason": "Thưởng"}, A)
call("POST", "/api/rewards/%d/redeem" % rid, {}, M2, expect=409)   # hết hàng (stock 1)
call("POST", "/api/admin/redemptions/%d/reject" % x["id"], {"note": "Hết size"}, L)
p3 = call("GET", "/api/rewards", t=M1)
check(p3["points"]["spent"] == 0, "từ chối thì hoàn điểm")
top = call("GET", "/api/admin/points/leaderboard", t=A)["top"]
check(top[0]["username"] == "sv_hai" and top[0]["total"] == 200, "bảng xếp hạng điểm")
st2 = call("GET", "/api/me/stats", t=M2)
check(st2["rank"]["rank"] == 1, "thứ hạng cá nhân")

# ---- Google Sheets ----
call("POST", "/api/admin/import/sheets", {"url": "https://example.com/x"}, A, expect=400)
call("POST", "/api/admin/import/sheets", {"url": "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz012345/edit#gid=0"}, M1, expect=403)
sh = call("POST", "/api/admin/import/sheets", {"url": "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz012345/edit#gid=0"}, A)
check(sh.get("rows") == 3 and "Nguyễn Văn A" in sh.get("csv", ""), "lấy CSV từ Google Sheets")
call("POST", "/api/admin/import/sheets", {"url": "https://docs.google.com/spreadsheets/d/PRIVATE0123456789abcdefghij/edit"}, A, expect=400)

# ---- Nén gzip, PWA ----
rq = urllib.request.Request(BASE + "/api/admin/rewards", headers={"Accept-Encoding": "gzip", "Authorization": "Bearer " + A})
with urllib.request.urlopen(rq) as resp: check(resp.headers.get("Content-Encoding") == "gzip", "API nén gzip (phản hồi > 1KB)")
with urllib.request.urlopen(BASE + "/manifest.webmanifest") as resp: check("manifest" in resp.headers.get("Content-Type") and json.loads(resp.read())["short_name"] == "MMC", "manifest PWA")
with urllib.request.urlopen(BASE + "/sw.js") as resp: check(resp.headers.get("Cache-Control") == "no-cache" and b"mmc-static-" in resp.read(), "service worker")
print("TỔNG LỖI:", fails)
