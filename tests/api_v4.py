"""Kiểm tra API v4: thông báo, @nhắc tên, lời giải hay nhất, hồ sơ, huy hiệu, kênh nhóm, tin nhắn riêng, cảm xúc, trả lời,
bình chọn, điểm danh, báo cáo tuần, thư viện, AI hỗ trợ (cần máy chủ AI giả ở http://127.0.0.1:9099 cho phần AI).
Chạy trên database trống: python tests/api_v4.py http://localhost:8080"""
import base64, json, sys, time, urllib.request, urllib.error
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
def reg(u, name):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
M1, M2, M3 = reg("tv_mot", "Thành Viên Một"), reg("tv_hai", "Thành Viên Hai"), reg("tv_ba", "Thành Viên Ba")
call("POST", "/api/admin/users", {"fullName": "Leader Dữ Liệu", "username": "leader_dl", "email": "leader_dl@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})["token"]
me = lambda t: call("GET", "/api/auth/me", t=t)
uid = lambda t: (me(t).get("user") or me(t))["id"]
id1, id2, id3, idL = uid(M1), uid(M2), uid(M3), uid(L)
# Thành viên "cũ" để đăng bài không cần duyệt
call("PUT", "/api/admin/settings", {"community_review_new_days": 0}, A) if False else None
import subprocess
subprocess.run(["bash", "-c", "PGPASSWORD=mmc psql -q -h localhost -U mmc -d mmc -c \"UPDATE users SET created_at = NOW() - INTERVAL '30 days'\""], check=True)

# ---- Thông báo & @nhắc tên & lời giải hay nhất (chưa có AI)
q = call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Học SQL từ đâu?", "body": "Mọi người gợi ý giúp mình với @tv_hai nhé"}, M1)
check(q["status"] == "PUBLISHED", "bài đăng ngay")
n = call("GET", "/api/notifications", t=M2); check(n["unread"] == 1 and n["notifications"][0]["type"] == "MENTION", "@nhắc tên trong bài -> thông báo")
c = call("POST", f"/api/community/posts/{q['id']}/comments", {"body": "Bạn xem W3Schools trước, @tv_ba bổ sung giúp"}, M2)
call("POST", f"/api/community/posts/{q['id']}/comments", {"body": "đm bài này"}, M3, expect=400)
check(call("GET", "/api/notifications/count", t=M1)["unread"] == 1, "tác giả nhận thông báo bình luận")
check(call("GET", "/api/notifications/count", t=M3)["unread"] == 1, "người được nhắc trong bình luận")
call("POST", f"/api/community/posts/{q['id']}/like", {}, M2)
call("POST", f"/api/community/posts/{q['id']}/like", {}, M2); call("POST", f"/api/community/posts/{q['id']}/like", {}, M2)
check(call("GET", "/api/notifications/count", t=M1)["unread"] == 2, "Hữu ích lặp lại không dồn thông báo")
call("POST", f"/api/community/posts/{q['id']}/solve", {"commentId": c["id"]}, M2, expect=403)
call("POST", f"/api/community/posts/{q['id']}/solve", {"commentId": c["id"]}, M1)
d = call("GET", f"/api/community/posts/{q['id']}", t=M1); check(d["solvedCommentId"] == c["id"] and d["commentList"][0]["solved"] and d["canSolve"], "lời giải hay nhất")
check(call("GET", "/api/community/posts?unsolved=1")["total"] == 0, "lọc chưa có lời giải")
call("POST", "/api/notifications/read", {}, M1); check(call("GET", "/api/notifications/count", t=M1)["unread"] == 0, "đánh dấu đã đọc")
sb = call("GET", "/api/community/sidebar?period=month"); check(sb["period"] == "month" and sb["top"][0]["name"] == "Thành Viên Hai" and sb["top"][0]["points"] == 5, "xếp hạng tháng (+5 lời giải)")
pf = call("GET", "/api/community/users/tv_mot", t=M2); check(pf["stats"]["posts"] == 1 and any(b["code"] == "first_post" for b in pf["badges"]), "hồ sơ + huy hiệu")
call("GET", "/api/community/users/khongco", expect=404)
check(len(call("GET", "/api/community/mention?q=tv", t=M1)["users"]) == 3, "gợi ý @")
spam = call("POST", "/api/community/posts", {"tag": "CO_HOI", "title": "Việc nhẹ lương cao", "body": "Kiếm tiền online mỗi ngày 2 triệu, liên hệ ngay"}, M3)
check(spam["status"] == "PENDING", "bộ lọc quy tắc giữ bài spam")

# ---- Nhóm, kênh nhóm, tin nhắn riêng, trả lời, cảm xúc, bình chọn
g = call("POST", "/api/admin/groups", {"name": "Nhóm Dữ liệu", "leaderId": idL}, A)
call("POST", f"/api/leader/groups/{g['id']}/members", {"userId": id1}, L)
check(any(x["type"] == "GROUP" for x in call("GET", "/api/notifications", t=M1)["notifications"]), "thông báo được thêm vào nhóm")
chs = {c["slug"]: c for c in call("GET", "/api/chat/channels", t=M1)["channels"]}
gslug = f"nhom-{g['id']}"; check(gslug in chs, "thành viên thấy kênh nhóm")
check(gslug not in {c["slug"] for c in call("GET", "/api/chat/channels", t=M2)["channels"]}, "người ngoài không thấy kênh nhóm")
call("GET", f"/api/chat/channels/{gslug}/messages", t=M2, expect=404)
gm = call("POST", f"/api/chat/channels/{gslug}/messages", {"body": "Chào nhóm!"}, M1)["messages"][0]
rp = call("POST", f"/api/chat/channels/{gslug}/messages", {"body": "Chào bạn", "replyToId": gm["id"]}, L)["messages"][0]
check(rp["replyTo"]["id"] == gm["id"], "trả lời trích dẫn")
r = call("POST", f"/api/chat/messages/{gm['id']}/react", {"emoji": "🎉"}, L); check(r["reactions"][0]["n"] == 1, "thả cảm xúc")
call("POST", f"/api/chat/messages/{gm['id']}/react", {"emoji": "x"}, L, expect=400)
call("POST", f"/api/chat/messages/{gm['id']}/react", {"emoji": "🎉"}, M2, expect=404)
pl = call("POST", f"/api/chat/channels/{gslug}/polls", {"question": "Họp hôm nào?", "options": ["Thứ 6", "Thứ 7"]}, M1)["messages"][0]
call("POST", "/api/chat/channels/chung/polls", {"question": "Hỏi chung?", "options": ["A", "B"]}, M1, expect=403)
v = call("POST", f"/api/chat/polls/{pl['poll']['id']}/vote", {"options": [1]}, L); check(v["poll"]["options"][1]["votes"] == 1, "bỏ phiếu")
call("POST", f"/api/chat/polls/{pl['poll']['id']}/vote", {"options": [0, 1]}, L, expect=400)
call("POST", f"/api/chat/polls/{pl['poll']['id']}/vote", {"close": True}, M1)
call("POST", f"/api/chat/polls/{pl['poll']['id']}/vote", {"options": [0]}, L, expect=400)
dm = call("POST", "/api/chat/dm", {"username": "tv_hai"}, M1)
call("POST", f"/api/chat/channels/{dm['slug']}/messages", {"body": "Chào Hai, mình hỏi chút"}, M1)
call("POST", f"/api/chat/channels/{dm['slug']}/messages", {"body": "Lần 2"}, M1)
check(sum(1 for x in call("GET", "/api/notifications", t=M2)["notifications"] if x["type"] == "DM") == 1, "tin riêng: một thông báo")
call("GET", f"/api/chat/channels/{dm['slug']}/messages", t=M3, expect=404)
call("POST", "/api/chat/block", {"userId": id1, "blocked": True}, M2)
call("POST", f"/api/chat/channels/{dm['slug']}/messages", {"body": "Còn đó không"}, M1, expect=403)
call("POST", "/api/chat/dm", {"username": "tv_hai"}, M1, expect=403)
call("POST", "/api/chat/block", {"userId": id1, "blocked": False}, M2)
s = call("POST", f"/api/chat/channels/{gslug}/summary", {}, M1); check(s["engine"] == "rules", "tóm tắt kênh khi chưa có AI")

# ---- Điểm danh, báo cáo tuần
at = call("POST", f"/api/leader/groups/{g['id']}/attendance", {"title": "Sinh hoạt tuần 1", "minutes": 15}, L)
op = call("GET", "/api/me/attendance", t=M1)["open"]; check(len(op) == 1 and not op[0]["checked"], "thành viên thấy buổi đang mở")
call("POST", f"/api/attendance/{at['id']}/check", {"code": "abcd"}, M1, expect=400)
call("POST", f"/api/attendance/{at['id']}/check", {"code": at["code"]}, M1)
call("POST", f"/api/attendance/{at['id']}/check", {"code": at["code"]}, M2, expect=403)
a = call("GET", f"/api/leader/groups/{g['id']}/attendance", t=L); check(a["sessions"][0]["present"] == 1 and a["total"] == 1, "danh sách điểm danh")
call("POST", f"/api/leader/attendance/{at['id']}/close", {}, L)
call("POST", f"/api/attendance/{at['id']}/check", {"code": at["code"]}, L, expect=400)
w = call("GET", f"/api/leader/groups/{g['id']}/weekly-report?ai=1", t=L); check(w["stats"]["members"] == 2 and w.get("aiMessage"), "báo cáo tuần (chưa có AI)")
call("POST", f"/api/leader/groups/{g['id']}/weekly-report/send", {"comment": "Nhóm ổn"}, L)
check(any(x["type"] == "REPORT" for x in call("GET", "/api/notifications", t=A)["notifications"]), "Admin nhận báo cáo tuần")
call("GET", f"/api/leader/groups/{g['id']}/weekly-report", t=M1, expect=403)

# ---- Thư viện tài liệu
pdf = base64.b64encode(b"%PDF-1.4\n%test\n").decode()
call("POST", "/api/documents", {"title": "Đề thi SQL", "fileName": "de-thi.pdf", "dataBase64": pdf, "category": "DE_THI", "tags": "sql", "description": "Đề kèm đáp án"}, M1)
call("POST", "/api/documents", {"title": "Giả PDF", "fileName": "x.pdf", "dataBase64": base64.b64encode(b"MZ\x90\x00").decode()}, M1, expect=400)
call("POST", "/api/documents", {"title": "Chạy", "fileName": "x.exe", "dataBase64": base64.b64encode(b"MZ").decode()}, M1, expect=400)
call("POST", "/api/documents", {"title": "Link Drive", "url": "http://drive"}, M1, expect=400)
call("POST", "/api/documents", {"title": "Slide Figma", "url": "https://drive.google.com/abc"}, M2)
dl = call("GET", "/api/documents"); check(dl["total"] == 2, "danh sách tài liệu")
fid = [x for x in dl["documents"] if x["fileName"] == "de-thi.pdf"][0]["id"]
f = call("GET", f"/api/documents/{fid}/download"); check(f.get("_type") == "application/pdf" and "attachment" in (f.get("_disp") or ""), "tải tệp")
call("DELETE", f"/api/documents/{fid}", t=M2, expect=403)
call("POST", f"/api/documents/{fid}/hide", {}, L)
call("GET", f"/api/documents/{fid}/download", expect=404)
check(len(call("GET", "/api/leader/queue/docs", t=L)["documents"]) == 1, "hàng chờ tài liệu bị ẩn")

# ---- Quên mật khẩu / Google khi chưa cấu hình
call("POST", "/api/auth/forgot", {"email": "tv_mot@sv.edu.vn"}, expect=503)
call("POST", "/api/auth/reset", {"token": "abc", "password": "matkhau999"}, expect=400)
call("POST", "/api/auth/google", {"credential": "x"}, expect=503)
cfg = call("GET", "/api/public/config"); check(cfg["googleClientId"] is None and cfg["mailEnabled"] is False, "cấu hình công khai")

# ---- AI (máy chủ AI giả)
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2)
    fake = True
except Exception: fake = False
if fake:
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    hq = call("POST", "/api/community/posts", {"tag": "HOI_DAP", "title": "Nên học Power BI hay Tableau?", "body": "Mình học kinh tế, muốn làm phân tích dữ liệu."}, M2)
    time.sleep(2)
    d = call("GET", f"/api/community/posts/{hq['id']}", t=M2); check(any(c["isBot"] for c in d["commentList"]), "AI tự gợi ý lời giải bài Hỏi đáp")
    check(any(x["type"] == "AI_ANSWER" for x in call("GET", "/api/notifications", t=M2)["notifications"]), "thông báo AI đã trả lời")
    fr = call("POST", "/api/community/posts", {"tag": "CO_HOI", "title": "Cơ hội đầu tư", "body": "Chuyển khoản trước 500k để nhận suất học bổng, lừa đảo"}, M2)
    check(fr["status"] == "PENDING" and "AI" in fr["message"], "AI kiểm duyệt giữ bài nghi lừa đảo")
    im = call("POST", "/api/ai/assist", {"kind": "improve_post", "title": "hoc sql", "body": "minh muon hoi cach hoc sql"}, M1); check(im["engine"] == "ai" and im["tag"] == "HOI_DAP", "AI viết giúp")
    sm = call("POST", "/api/ai/assist", {"kind": "summarize_post", "postId": q["id"]}, M1); check(sm["engine"] == "ai", "AI tóm tắt bài")
    po = call("POST", "/api/ai/assist", {"kind": "poll_options", "question": "Họp hôm nào?"}, M1); check(len(po["options"]) == 3, "AI gợi ý lựa chọn bình chọn")
    tm = call("POST", "/api/community/posts", {"tag": "TIM_DONG_DOI", "title": "Tìm bạn làm dữ liệu", "body": "Cần 1 bạn biết SQL cho cuộc thi"}, M1)
    mt = call("POST", "/api/ai/assist", {"kind": "teammates", "postId": tm["id"]}, M1); check(mt["engine"] == "ai" and mt["matches"][0]["username"] == "tv_hai", "AI gợi ý đồng đội")
    call("POST", "/api/ai/assist", {"kind": "teammates"}, M2)
    an = call("POST", "/api/ai/assist", {"kind": "announce", "groupId": g["id"], "idea": "họp thứ 6 8h tối online"}, L); check(an["text"], "AI soạn thông báo")
    call("POST", "/api/ai/assist", {"kind": "announce", "groupId": g["id"], "idea": "x"}, M1, expect=403)
    rv = call("POST", f"/api/leader/posts/{fr['id']}/ai-review", {}, A); check(rv["engine"] == "ai", "AI đánh giá bài chờ duyệt")
    w = call("GET", f"/api/leader/groups/{g['id']}/weekly-report?ai=1", t=L); check(w.get("aiComment"), "AI nhận xét báo cáo tuần")
    dd = call("POST", "/api/documents", {"title": "Tài liệu ôn SQL", "url": "https://example.com/sql.pdf"}, M2); check(dd["aiFilled"], "AI điền chuyên mục tài liệu")
    s = call("POST", f"/api/chat/channels/{gslug}/summary", {}, M1); check(s["engine"] == "ai", "AI tóm tắt kênh")
else:
    print("(bỏ qua phần AI: không có máy chủ AI giả)")
call("POST", "/api/ai/assist", {"kind": "lung_tung"}, M1, expect=400)
print("\nTỔNG LỖI:", fails); sys.exit(1 if fails else 0)
