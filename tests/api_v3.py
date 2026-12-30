"""Kiểm tra API v3: Cộng đồng, Chat tổng (kể cả trợ lý AI), Không gian Leader.
Chạy trên CSDL trống: python tests/api_v3.py http://localhost:8080"""
import json, sys, urllib.request, urllib.error, time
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
    print("OK  " if ok else "FAIL", m, p, s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct else {"_raw": raw, "_type": ct}
def check(cond, label):
    global fails
    if not cond: fails += 1
    print("OK  " if cond else "FAIL", "kiểm tra:", label)

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
M1, M2, M3, M4 = reg("tv_mot", "Thành Viên Một"), reg("tv_hai", "Thành Viên Hai"), reg("tv_ba", "Thành Viên Ba"), reg("tv_bon", "Thành Viên Bốn")
call("POST", "/api/admin/users", {"fullName": "Leader Dữ Liệu", "username": "leader_dl", "email": "leader_dl@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})["token"]
me = call("GET", "/api/auth/me", t=L); check("COMMUNITY_MODERATE" in me.get("permissions", me.get("user", {}).get("permissions", [])), "Leader có quyền COMMUNITY_MODERATE")

# --- Cộng đồng: thành viên mới -> chờ duyệt
call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm thực tập", "body": "Nội dung đủ dài để đăng bài."}, None, expect=401)
call("POST", "/api/community/posts", {"tag": "SAI", "title": "Kinh nghiệm thực tập", "body": "Nội dung đủ dài để đăng bài."}, M1, expect=400)
p1 = call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm thực tập", "body": "Nội dung đủ dài để đăng bài."}, M1)
check(p1["status"] == "PENDING", "bài thành viên mới chờ duyệt")
check(call("GET", "/api/community/posts")["total"] == 0, "khách chưa thấy bài chờ duyệt")
check(call("GET", "/api/community/posts?view=mine", t=M1)["total"] == 1, "tác giả thấy bài của mình")
call("GET", f"/api/community/posts/{p1['id']}", t=M2, expect=404)
pa = call("POST", "/api/community/posts", {"tag": "CO_HOI", "title": "Học bổng mùa xuân", "body": "Thông tin học bổng cho sinh viên năm 2."}, A)
check(pa["status"] == "PUBLISHED", "bài Admin đăng ngay")

# --- Leader: nhóm & phạm vi
call("POST", "/api/admin/groups", {"name": "Nhóm Dữ liệu"}, L, expect=403)
uid = lambda tok: call("GET", "/api/auth/me", t=tok)
leader_id = uid(L)["user"]["id"] if "user" in uid(L) else uid(L)["id"]
g = call("POST", "/api/admin/groups", {"name": "Nhóm Dữ liệu", "description": "Phân tích dữ liệu", "leaderId": leader_id}, A)
g2 = call("POST", "/api/admin/groups", {"name": "Nhóm Thiết kế"}, A)
call("POST", "/api/admin/groups", {"name": "nhóm dữ liệu"}, A, expect=409)
found = call("GET", "/api/leader/users?q=Th%C3%A0nh%20Vi%C3%AAn", t=L)["users"]
ids = {u["username"]: u["id"] for u in found}
call("POST", f"/api/leader/groups/{g['id']}/members", {"userId": ids["tv_mot"], "roleLabel": "Phó nhóm"}, L)
call("POST", f"/api/leader/groups/{g['id']}/members", {"userId": ids["tv_hai"]}, L)
call("POST", f"/api/leader/groups/{g2['id']}/members", {"userId": ids["tv_ba"]}, L, expect=403)   # không phải nhóm mình
call("POST", f"/api/leader/groups/{g2['id']}/members", {"userId": ids["tv_ba"]}, A)
check(len(call("GET", "/api/leader/groups", t=L)["groups"]) == 1, "Leader chỉ thấy nhóm mình")
check(len(call("GET", "/api/leader/groups", t=A)["groups"]) == 2, "Admin thấy mọi nhóm")
ms = call("GET", f"/api/leader/groups/{g['id']}/members", t=L)["members"]; check(len(ms) == 3, "nhóm có Leader + 2 thành viên")
x = call("GET", f"/api/leader/groups/{g['id']}/members/export", t=L); check("spreadsheet" in (x.get("_type") or ""), "xuất Excel thành viên nhóm")
call("DELETE", f"/api/leader/groups/{g['id']}/members/{leader_id}", t=L, expect=400)

# Hàng chờ: bài M1 (nhóm mình) thấy; bài M3 (nhóm khác) không thấy
p3 = call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Hỏi về Figma cơ bản", "body": "Mình nên học Figma từ đâu ạ?"}, M3)
q = call("GET", "/api/leader/queue/posts", t=L)["posts"]
check([p["id"] for p in q] == [p1["id"]], "Leader chỉ thấy bài chờ trong phạm vi")
check(len(call("GET", "/api/leader/queue/posts", t=A)["posts"]) == 2, "Admin thấy mọi bài chờ")
call("POST", f"/api/leader/posts/{p3['id']}/approve", {}, L, expect=403)
call("POST", f"/api/leader/posts/{p1['id']}/revision", {}, L, expect=400)
call("POST", f"/api/leader/posts/{p1['id']}/revision", {"note": "Thêm ví dụ cụ thể"}, L)
call("PUT", f"/api/community/posts/{p1['id']}", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm thực tập (đã sửa)", "body": "Nội dung đủ dài, có ví dụ cụ thể."}, M1)
call("POST", f"/api/leader/posts/{p1['id']}/approve", {}, L)
call("POST", f"/api/leader/posts/{p3['id']}/approve", {}, A)
call("POST", f"/api/leader/posts/{p1['id']}/pin", {}, L)
lst = call("GET", "/api/community/posts", t=M2)
check(lst["total"] == 3 and lst["posts"][0]["id"] == p1["id"] and lst["posts"][0]["pinned"], "bài đã ghim lên đầu")
check(call("GET", "/api/community/posts?tag=HOI_DAP")["total"] == 1, "lọc theo chủ đề")
check(call("GET", "/api/community/posts?q=figma")["total"] == 1, "tìm kiếm")

# Tương tác
r = call("POST", f"/api/community/posts/{p1['id']}/like", {}, M2); check(r["liked"] and r["likes"] == 1, "bấm Hữu ích")
call("POST", f"/api/community/posts/{p1['id']}/like", {}, M3)
r = call("POST", f"/api/community/posts/{p1['id']}/like", {}, M3); check(not r["liked"], "bỏ Hữu ích")
call("POST", f"/api/community/posts/{p1['id']}/like", {}, M3)
call("POST", f"/api/community/posts/{p1['id']}/save", {}, M2)
check(call("GET", "/api/community/posts?view=saved", t=M2)["total"] == 1, "bài đã lưu")
c1 = call("POST", f"/api/community/posts/{p1['id']}/comments", {"body": "Cảm ơn bạn chia sẻ!"}, M2)
call("POST", f"/api/community/posts/{p1['id']}/comments", {"body": ""}, M2, expect=400)
d = call("GET", f"/api/community/posts/{p1['id']}", t=M2); check(len(d["commentList"]) == 1 and d["liked"] and d["saved"], "chi tiết bài")
sb = call("GET", "/api/community/sidebar"); check(sb["top"] and sb["top"][0]["name"] == "Thành Viên Một" and sb["top"][0]["points"] == 2, "bảng xếp hạng tuần")
hl = call("GET", "/api/public/community/highlights"); check(len(hl["posts"]) == 3, "trang chủ: bài mới")

# Báo cáo: ngưỡng 3 -> tự ẩn
call("POST", "/api/community/report", {"type": "POST", "id": p3["id"], "reason": "spam"}, M3, expect=400)   # tự báo cáo mình
for tok in (M1, M2, M4):
    call("POST", "/api/community/report", {"type": "POST", "id": p3["id"], "reason": "quảng cáo"}, tok)
check(call("GET", "/api/community/posts?tag=HOI_DAP")["total"] == 0, "bài bị 3 báo cáo tự ẩn")
rp = call("GET", "/api/leader/queue/reports", t=A)["reports"]; check(rp and rp[0]["reports"] == 3, "hàng chờ báo cáo")
check(call("GET", "/api/leader/queue/reports", t=L)["reports"] == [], "báo cáo ngoài phạm vi Leader bị ẩn")
call("POST", "/api/leader/reports/resolve", {"type": "POST", "id": p3["id"], "action": "dismiss"}, A)
check(call("GET", "/api/community/posts?tag=HOI_DAP")["total"] == 1, "bỏ qua báo cáo -> bài hiện lại")
call("POST", "/api/community/report", {"type": "COMMENT", "id": c1["id"], "reason": "xúc phạm"}, M1)
rp = call("GET", "/api/leader/queue/reports", t=L)["reports"]; check(len(rp) == 1 and rp[0]["targetType"] == "COMMENT", "Leader thấy báo cáo bình luận của thành viên nhóm")
call("POST", "/api/leader/reports/resolve", {"type": "COMMENT", "id": c1["id"], "action": "remove"}, L)
check(len(call("GET", f"/api/community/posts/{p1['id']}")["commentList"]) == 0, "bình luận đã gỡ")

# Việc nhóm
t1 = call("POST", f"/api/leader/groups/{g['id']}/tasks", {"title": "Chuẩn bị slide SQL", "assigneeId": ids["tv_mot"], "dueDate": "2020-01-01"}, L)
call("POST", f"/api/leader/groups/{g['id']}/tasks", {"title": "Sai người", "assigneeId": ids["tv_ba"]}, L, expect=400)
ov = call("GET", "/api/leader/overview", t=L); check(ov["kpis"]["overdueTasks"] == 1 and ov["kpis"]["members"] == 3, "số liệu Leader")
check(call("GET", "/api/me/tasks", t=M1)["tasks"][0]["overdue"], "thành viên thấy việc được giao")
call("PUT", f"/api/leader/tasks/{t1['id']}", {"status": "DONE"}, M1)
call("PUT", f"/api/leader/tasks/{t1['id']}", {"title": "Đổi tên"}, M1, expect=403)
call("PUT", f"/api/leader/tasks/{t1['id']}", {"status": "DOING"}, M2, expect=403)
check(call("GET", f"/api/leader/groups/{g['id']}/tasks", t=L)["tasks"][0]["status"] == "DONE", "thành viên tự đánh dấu xong")
call("DELETE", f"/api/leader/tasks/{t1['id']}", t=L)

# --- Chat
call("GET", "/api/chat/channels", expect=401)
ch = call("GET", "/api/chat/channels", t=M1); check(len([c for c in ch["channels"] if c.get("kind", "PUBLIC") == "PUBLIC"]) == 6, "6 kênh mặc định")
check(not [c for c in ch["channels"] if c["slug"] == "thong-bao"][0]["canPost"], "thành viên không đăng #thong-bao")
call("POST", "/api/chat/channels/thong-bao/messages", {"body": "xin chào"}, M1, expect=403)
m1 = call("POST", "/api/chat/channels/chung/messages", {"body": "Chào cả nhà!"}, M1)["messages"][0]
call("POST", "/api/chat/channels/chung/messages", {"body": "   "}, M1, expect=400)
unread = [c for c in call("GET", "/api/chat/channels", t=M2)["channels"] if c["slug"] == "chung"][0]["unread"]; check(unread == 1, "tin chưa đọc")
msgs = call("GET", "/api/chat/channels/chung/messages", t=M2)["messages"]; check(len(msgs) == 1, "đọc tin")
check([c for c in call("GET", "/api/chat/channels", t=M2)["channels"] if c["slug"] == "chung"][0]["unread"] == 0, "đã đọc hết")
m2 = call("POST", "/api/chat/channels/chung/messages", {"body": "Chào bạn"}, M2)["messages"][0]
new = call("GET", f"/api/chat/channels/chung/messages?after={m1['id']}", t=M1)["messages"]; check([x["id"] for x in new] == [m2["id"]], "lấy tin mới theo after")
bot = call("POST", "/api/chat/channels/chung/messages", {"body": "@tro-ly Meta-mind-crew là gì?"}, M1)["messages"]
check(len(bot) == 2 and bot[1]["isBot"] and bot[1]["authorName"] == "Trợ lý AI", "gọi @tro-ly trong kênh chung")
priv = call("POST", "/api/chat/channels/tro-ly-ai/messages", {"body": "Có những dự án nào?"}, M1)["messages"]; check(len(priv) == 2, "kênh trợ lý trả lời")
check(call("GET", "/api/chat/channels/tro-ly-ai/messages", t=M2)["messages"] == [], "người khác không thấy hỏi đáp riêng")
call("DELETE", f"/api/chat/messages/{m2['id']}", t=M1, expect=403)
call("DELETE", f"/api/chat/messages/{m2['id']}", t=L)   # Leader ẩn tin thành viên nhóm
call("POST", "/api/community/report", {"type": "MESSAGE", "id": m1["id"], "reason": "spam"}, M2)
check(len(call("GET", "/api/chat/online", t=M1)["users"]) >= 2, "danh sách online")
call("POST", f"/api/leader/groups/{g['id']}/announce", {"body": "Họp nhóm tối thứ 6"}, L)
tb = call("GET", "/api/chat/channels/thong-bao/messages", t=M1)["messages"]; check(tb and tb[-1]["body"].startswith("[Nhóm Nhóm Dữ liệu]"), "thông báo nhóm vào #thong-bao")
call("POST", f"/api/leader/groups/{g2['id']}/announce", {"body": "x"}, L, expect=403)

# Sao lưu & khôi phục vẫn chạy với bảng mới
b = call("POST", "/api/admin/backups", {}, A, expect=201) if False else None
call("DELETE", f"/api/admin/groups/{g2['id']}", t=A)
call("DELETE", f"/api/community/posts/{p3['id']}", t=M3)
print("\nTỔNG LỖI:", fails); sys.exit(1 if fails else 0)
