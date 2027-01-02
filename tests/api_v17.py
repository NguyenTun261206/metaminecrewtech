"""Kiểm tra API v17 – AI Ollama trên máy chủ: chia việc chat/heavy/light, trả lời dần (SSE), nhớ câu trả lời lặp lại,
kiến thức cộng đồng (vector nghĩa), trang Admin AI Ollama (trạng thái, tải/xóa model, thử nhanh, thống kê), tuyến cloud/ollama,
AI Planner tự đánh dấu xong theo hoạt động thật, kiểm tra nhanh cuối giai đoạn.
Cần: Ollama giả ở 11434 (mockollama), fakeai ở 9099."""
import json, sys, subprocess, urllib.request, urllib.error, time
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
fails = 0
IPN = [0]
def ip():
    IPN[0] += 1; return "10.17.%d.%d" % (IPN[0] // 250, IPN[0] % 250 + 1)
def call(m, p, b=None, t=None, expect=200, raw=False):
    global fails
    r = urllib.request.Request(BASE + p, data=json.dumps(b).encode() if b is not None else None, method=m, headers={"Content-Type": "application/json", "X-Forwarded-For": ip()})
    if t: r.add_header("Authorization", "Bearer " + t)
    try:
        with urllib.request.urlopen(r) as x: s, body, ct = x.status, x.read(), x.headers.get("Content-Type")
    except urllib.error.HTTPError as e: s, body, ct = e.code, e.read(), e.headers.get("Content-Type")
    ok = s == expect if not isinstance(expect, tuple) else s in expect
    if not ok: fails += 1
    print("OK  " if ok else "FAIL", m, p[:90], s, "" if ok else body[:400])
    if raw: return body
    return json.loads(body) if ct and "json" in ct and body else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def sql(q): return subprocess.run(["psql", "-h", "localhost", "-U", "mmc", "-d", "mmc", "-tAc", q], env={"PGPASSWORD": "mmc", "PATH": "/usr/bin:/bin"}, check=True, capture_output=True, text=True).stdout.strip()
def login(u, p): return call("POST", "/api/auth/login", {"username": u, "password": p})["token"]
def sse(body, t=None):
    r = urllib.request.Request(BASE + "/api/assistant/stream", data=json.dumps(body).encode(), method="POST", headers={"Content-Type": "application/json", "X-Forwarded-For": ip()})
    if t: r.add_header("Authorization", "Bearer " + t)
    with urllib.request.urlopen(r) as x:
        ct = x.headers.get("Content-Type"); txt = x.read().decode()
    evs = []
    for blk in txt.split("\n\n"):
        ev = data = None
        for ln in blk.split("\n"):
            if ln.startswith("event: "): ev = ln[7:]
            elif ln.startswith("data: "): data = json.loads(ln[6:])
        if ev: evs.append((ev, data))
    return ct, evs
def settings(b, t): return call("PUT", "/api/admin/settings", b, t)
def olog(): return json.loads(urllib.request.urlopen("http://127.0.0.1:11434/log").read())

h = call("GET", "/api/health")
check(h.get("version") == "v17", "phiên bản v17")
A = login("admin", "Admin12345")
call("POST", "/api/admin/users", {"fullName": "Hà Ollama", "username": "tv17", "email": "tv17@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": "Đại học Bách Khoa Hà Nội"}, A, expect=201)
call("POST", "/api/admin/users", {"fullName": "Khánh Khác", "username": "tv17b", "email": "tv17b@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE")
uid = int(sql("SELECT id FROM users WHERE username = 'tv17'")); uidb = int(sql("SELECT id FROM users WHERE username = 'tv17b'"))
T = login("tv17", "Matkhau123"); TB = login("tv17b", "Matkhau123")

# ---------- Trạng thái Ollama (Admin) ----------
s = call("GET", "/api/admin/ai/ollama", None, A)
check(s["healthy"] and s["version"] == "0.13.9-mock", "Ollama đang chạy, có phiên bản")
check(s["using"]["chat"] == "qwen2.5:3b" and s["using"]["light"] == "qwen2.5:1.5b" and s["using"]["embed"] in ("bge-m3", "bge-m3:latest"), "chia model theo nhóm việc")
check(s["aiAvailable"] and s["cloudKeys"] == 0, "có AI dù chưa có khóa trên mạng")
check(len(s["running"]) == 1 and len(s["recommended"]) >= 3, "model đang nạp + gợi ý model")
call("GET", "/api/admin/ai/ollama", None, T, expect=403)
call("GET", "/api/admin/ai/stats", None, T, expect=403)
call("POST", "/api/admin/ai/ollama/pull", {"model": "qwen2.5:3b"}, T, expect=403)

# ---------- Trả lời dần (SSE) ----------
ct, evs = sse({"question": "Sắp tới có sự kiện gì?"})
names = [e for e, _ in evs]
check(ct.startswith("text/event-stream"), "kiểu text/event-stream")
check(names[0] == "meta" and names[-1] == "done" and names.count("delta") >= 3, "thứ tự meta → nhiều delta → done")
text = "".join(d["t"] for e, d in evs if e == "delta")
done = evs[-1][1]
check("trả dần" in text and done["engine"] == "ai" and done["model"] == "qwen2.5:3b", "câu trả lời từ Ollama, model trò chuyện")
check(len(done["suggestions"]) == 3 and done["ms"] >= 0, "có 3 gợi ý + thời gian")
last_chat = [x for x in olog() if x["path"] == "chat"][-1]
check(last_chat["stream"] is True and last_chat["format"] is None and last_chat["keep_alive"] == "30m" and last_chat["num_ctx"] == 8192, "gọi Ollama: stream, văn bản thường, giữ model 30 phút, ngữ cảnh 8192")
ct, evs = sse({"question": "còn gì nữa?", "history": [{"role": "user", "text": "Sắp tới có sự kiện gì?"}, {"role": "assistant", "text": "Có workshop."}]}, T)
check("có lịch sử" in "".join(d["t"] for e, d in evs if e == "delta"), "trả lời dần nhớ lượt trước")
# lỗi trước khi mở luồng → JSON như thường
call("POST", "/api/assistant/stream", {"question": ""}, None, expect=400)

# ---------- Nhớ câu trả lời lặp lại ----------
a1 = call("POST", "/api/assistant/ask", {"question": "Đội ngũ chủ chốt gồm những ai?"})
n_chat = len([x for x in olog() if x["path"] == "chat"])
a2 = call("POST", "/api/assistant/ask", {"question": "Đội ngũ chủ chốt gồm những ai ?"})
check(a1["engine"] == "ai" and not a1.get("cached") and a2.get("cached") and a2["answer"] == a1["answer"], "câu lặp lại trả ngay từ bộ nhớ")
check(len([x for x in olog() if x["path"] == "chat"]) == n_chat, "câu lặp lại không gọi lại Ollama")
ct, evs = sse({"question": "Đội ngũ chủ chốt gồm những ai?"})
check(evs[-1][1].get("cached") and evs[0][1].get("cached"), "trả lời dần cũng dùng bộ nhớ")
b1 = call("POST", "/api/assistant/ask", {"question": "Sự kiện tôi đã đăng ký là gì?"}, T)
b2 = call("POST", "/api/assistant/ask", {"question": "Sự kiện tôi đã đăng ký là gì?"}, T)
check(not b2.get("cached"), "câu hỏi về bản thân không dùng bộ nhớ")
check(sql("SELECT COUNT(*) FROM ai_usage WHERE provider = 'CACHE'") == "2", "ghi lượt dùng bộ nhớ")
last_json = [x for x in olog() if x["path"] == "chat" and not x["stream"]][-1]
check(last_json["format"] == "json", "câu trả lời thường: Ollama trả JSON")

# ---------- Tuyến: chỉ khóa trên mạng / tắt Ollama ----------
settings({"ai_route_chat": "cloud"}, A)
r = call("POST", "/api/assistant/ask", {"question": "Dự án nào đang tìm người vậy?"})
check(r["engine"] == "rules" and "warning" in r, "tuyến cloud mà chưa có khóa → trả lời theo dữ liệu có sẵn")
ct, evs = sse({"question": "Dự án nào đang tìm người thế?"})
check(evs[-1][1]["engine"] == "rules" and any(e == "delta" and d.get("replace") for e, d in evs), "trả lời dần rơi về quy tắc khi AI lỗi")
settings({"ai_route_chat": "auto"}, A)
settings({"ollama_enabled": False}, A)
time.sleep(0.2)
s = call("GET", "/api/admin/ai/ollama", None, A)
check(not s["aiAvailable"], "tắt Ollama, không khóa → không có AI")
ct, evs = sse({"question": "Làm sao đăng ký sự kiện nhỉ?"})
check(evs[0][1]["engine"] == "rules" and evs[-1][1]["engine"] == "rules", "tắt Ollama: trợ lý vẫn trả lời bằng quy tắc")
settings({"ollama_enabled": True}, A)

# ---------- Thử nhanh theo nhóm việc ----------
r = call("POST", "/api/admin/ai/ollama/test", {"group": "light", "question": "Chào"}, A)
check(r["ok"] and r["provider"] == "OLLAMA" and r["model"] == "qwen2.5:1.5b" and r["tokensPerSec"] == 20.0, "việc nhẹ chạy model nhỏ, có tốc độ token/giây")
r = call("POST", "/api/admin/ai/ollama/test", {"group": "heavy"}, A)
check(r["ok"] and r["model"] == "qwen2.5:3b", "việc dài chạy model trò chuyện")
check(sql("SELECT COUNT(*) FROM ai_usage WHERE provider = 'OLLAMA' AND tokens_per_sec IS NOT NULL AND first_token_ms IS NOT NULL") != "0", "ghi tốc độ từng lượt Ollama")
check(sql("SELECT task_group FROM ai_usage WHERE assistant = 'QA' ORDER BY id DESC LIMIT 1") == "chat", "ghi nhóm việc")

# ---------- Kiến thức cộng đồng (vector nghĩa) ----------
settings({"ai_semantic_min": 30}, A)      # vector giả lập (đếm từ) cho độ giống thấp hơn model thật
pj = sql("INSERT INTO projects(title, category, description, is_published, review_status) VALUES ('Dự án AI hỗ trợ tuyển sinh', 'cong-nghe', 'Chatbot tư vấn nhập học cho thí sinh', TRUE, 'APPROVED') RETURNING id").splitlines()[0]
r = call("POST", "/api/admin/ai/knowledge/rebuild", {}, A)
check(r["ok"] and r["updated"] >= 1 and r["total"] > 36, "cập nhật kiến thức: thêm mục mới")
r2 = call("POST", "/api/admin/ai/knowledge/rebuild", {}, A)
check(r2["ok"] and r2["updated"] == 0, "lần sau chỉ tính phần đã đổi")
r3 = call("POST", "/api/admin/ai/knowledge/rebuild", {"force": True}, A)
check(r3["updated"] == r3["total"], "tính lại toàn bộ khi yêu cầu")
r = call("GET", "/api/admin/ai/knowledge/search?q=" + urllib.request.quote("chatbot tư vấn nhập học"), None, A)
check(r["enabled"] and any(x["title"] == "Dự án AI hỗ trợ tuyển sinh" and x["similarity"] >= 0.3 for x in r["results"][:5]), "tìm theo nghĩa ra đúng dự án")
check(all(r["results"][i]["similarity"] >= r["results"][i + 1]["similarity"] for i in range(len(r["results"]) - 1)), "xếp theo độ giống giảm dần")
ct, evs = sse({"question": "chatbot tư vấn nhập học cho thí sinh"})
check(any(x["title"] == "Dự án AI hỗ trợ tuyển sinh" for x in evs[0][1]["sources"]), "trợ lý dùng kết quả tìm theo nghĩa làm nguồn")
sql(f"UPDATE projects SET is_published = FALSE WHERE id = {pj}")
r = call("POST", "/api/admin/ai/knowledge/rebuild", {}, A)
check(r["removed"] >= 1, "mục bị ẩn khỏi web thì xóa khỏi kiến thức")
s = call("GET", "/api/admin/ai/ollama", None, A)
check(s["knowledge"]["total"] > 30 and s["knowledge"]["enabled"], "thống kê kiến thức trên trang Admin")

# ---------- Tải / xóa model ----------
call("POST", "/api/admin/ai/ollama/pull", {"model": "llama3.2:1b; rm -rf /"}, A, expect=400)
call("POST", "/api/admin/ai/ollama/pull", {"model": "llama3.2:1b"}, A)
for _ in range(20):
    st = call("GET", "/api/admin/ai/ollama", None, A)
    if st["pulls"].get("llama3.2:1b", {}).get("status") in ("DONE", "ERROR"): break
    time.sleep(0.3)
call("POST", "/api/admin/ai/ollama/refresh", {}, A)
st = call("GET", "/api/admin/ai/ollama", None, A)
check(st["pulls"]["llama3.2:1b"]["status"] == "DONE" and any(m["name"] == "llama3.2:1b" for m in st["models"]), "tải model xong, có trong danh sách")
call("DELETE", "/api/admin/ai/ollama/models?name=llama3.2:1b", None, A)
call("POST", "/api/admin/ai/ollama/refresh", {}, A)
st = call("GET", "/api/admin/ai/ollama", None, A)
check(not any(m["name"] == "llama3.2:1b" for m in st["models"]), "xóa model")
check(sql("SELECT COUNT(*) FROM audit_logs WHERE action IN ('AI_MODEL_PULL','AI_MODEL_DELETE','AI_KNOWLEDGE_REBUILD')") >= "3", "ghi nhật ký thao tác AI")

# ---------- Thống kê AI ----------
st = call("GET", "/api/admin/ai/stats?days=7", None, A)
prov = {x["provider"]: x["calls"] for x in st["byProvider"]}
check(st["summary"]["calls"] > 5 and prov.get("OLLAMA", 0) > 0 and prov.get("CACHE", 0) == 2 and prov.get("RULES", 0) > 0, "thống kê theo nơi chạy (Ollama, bộ nhớ, quy tắc)")
check(len(st["daily"]) >= 1 and any(f["feature"] == "QA" for f in st["byFeature"]), "thống kê theo ngày, theo tính năng")

# ---------- AI Planner tự đánh dấu theo hoạt động thật ----------
plan = sql(f"INSERT INTO plans(user_id, goal, status, started_at, weeks) VALUES ({uid}, 'Thành thạo dữ liệu', 'ACTIVE', NOW(), 6) RETURNING id").splitlines()[0]
plan_b = sql(f"INSERT INTO plans(user_id, goal, status, started_at, weeks) VALUES ({uidb}, 'Kế hoạch khác', 'ACTIVE', NOW(), 6) RETURNING id").splitlines()[0]
ch = sql("INSERT INTO challenges(title, body, deadline) VALUES ('Thử thách SQL', 'Viết truy vấn', NOW() + INTERVAL '7 days') RETURNING id").splitlines()[0]
ev = sql("INSERT INTO events(title, event_date, is_open) VALUES ('Workshop dữ liệu', CURRENT_DATE, TRUE) RETURNING id").splitlines()[0]
job = sql("INSERT INTO jobs(title, company, description, status) VALUES ('Thực tập Data', 'Công ty A', 'Phân tích', 'OPEN') RETURNING id").splitlines()[0]
co = sql("INSERT INTO courses(title, is_published) VALUES ('Khóa SQL', TRUE) RETURNING id").splitlines()[0]
les = [sql(f"INSERT INTO course_lessons(course_id, title, sort_order) VALUES ({co}, 'Bài {i}', {i}) RETURNING id").splitlines()[0] for i in range(2)]
def item(p, kind, ref, title, week=1): return sql(f"INSERT INTO plan_items(plan_id, week, kind, ref_id, title) VALUES ({p}, {week}, '{kind}', {ref}, '{title}') RETURNING id").splitlines()[0]
i_ch = item(plan, "CHALLENGE", ch, "Nộp thử thách SQL"); i_ev = item(plan, "EVENT", ev, "Dự workshop"); i_job = item(plan, "JOB", job, "Ứng tuyển thực tập")
i_co = item(plan, "COURSE", co, "Học khóa SQL"); i_pj = item(plan, "PROJECT", pj, "Xin vào dự án"); i_b = item(plan_b, "CHALLENGE", ch, "Việc của người khác")
i_m1 = item(plan, "MILESTONE", "NULL", "Mốc 1: tự kiểm tra", 2); i_m2 = item(plan, "MILESTONE", "NULL", "Mốc 2: kiểm tra", 3)
sql(f"INSERT INTO challenge_submissions(challenge_id, user_id, url) VALUES ({ch}, {uid}, 'https://github.com/x')")
sql(f"INSERT INTO event_registrations(event_id, user_id, full_name, checked_in_at) VALUES ({ev}, {uid}, 'Hà Ollama', NOW())")
sql(f"INSERT INTO job_applications(job_id, user_id, message) VALUES ({job}, {uid}, 'Em ứng tuyển')")
sql(f"INSERT INTO course_progress(user_id, lesson_id) VALUES ({uid}, {les[0]})")           # mới học 1/2 bài
r = call("POST", "/api/admin/planner/run-jobs", {}, A)
st = lambda i: sql(f"SELECT status || '/' || auto_done FROM plan_items WHERE id = {i}")
check(r["autoDone"] == 3, "tự xong 3 việc có bằng chứng")
check(st(i_ch) == "DONE/true" and st(i_ev) == "DONE/true" and st(i_job) == "DONE/true", "thử thách đã nộp, đã điểm danh, đã ứng tuyển → xong")
check(st(i_co) == "TODO/false" and st(i_pj) == "TODO/false", "khóa học chưa hết bài, chưa xin vào dự án → chưa xong")
check(st(i_b) == "TODO/false", "bài nộp của người này không tick việc của người khác")
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid} AND title LIKE 'AI Planner đã tự đánh dấu xong 3 việc'") == "1", "gom 1 thông báo cho người dùng")
sql(f"INSERT INTO course_progress(user_id, lesson_id) VALUES ({uid}, {les[1]})")
sql(f"INSERT INTO project_join_requests(project_id, user_id, full_name) VALUES ({pj}, {uid}, 'Hà Ollama')")
r = call("POST", "/api/admin/planner/run-jobs", {}, A)
check(r["autoDone"] == 2 and st(i_co) == "DONE/true" and st(i_pj) == "DONE/true", "học hết khóa, gửi đơn dự án → xong")
settings({"planner_auto_tick": False}, A)
i_ch2 = item(plan, "CHALLENGE", ch, "Nộp lại thử thách", 4)
r = call("POST", "/api/admin/planner/run-jobs", {}, A)
check(r["autoDone"] == 0 and st(i_ch2) == "TODO/false", "tắt công tắc thì không tự đánh dấu")
settings({"planner_auto_tick": True}, A)

# ---------- Kiểm tra nhanh cuối giai đoạn ----------
call("POST", f"/api/planner/items/{i_ch2}/quiz", {}, T, expect=400)          # không phải mốc
call("POST", f"/api/planner/items/{i_m1}/quiz", {}, TB, expect=404)          # không phải của mình
q = call("POST", f"/api/planner/items/{i_m1}/quiz", {}, T)
check(len(q["questions"]) == 5 and all("answer" not in x and len(x["options"]) == 4 for x in q["questions"]), "5 câu, không lộ đáp án")
q_again = call("POST", f"/api/planner/items/{i_m1}/quiz", {}, T)
check(q_again["quizId"] == q["quizId"], "mở lại thì dùng đề chưa nộp")
call("POST", f"/api/planner/quizzes/{q['quizId']}/submit", {"answers": [0, 0, 0, 0, 0]}, TB, expect=404)
r = call("POST", f"/api/planner/quizzes/{q['quizId']}/submit", {"answers": [0, 0, 0, 1, 0]}, T)
check(r["pass"] and r["score"] == 4 and st(i_m1).startswith("DONE"), "đạt 4/5 → mốc xong")
check(r["review"][3]["ok"] is False and r["review"][3]["correct"] == 0 and r["review"][3]["explain"], "có giải thích câu sai")
call("POST", f"/api/planner/quizzes/{q['quizId']}/submit", {"answers": [0] * 5}, T, expect=409)
q2 = call("POST", f"/api/planner/items/{i_m2}/quiz", {}, T)
r = call("POST", f"/api/planner/quizzes/{q2['quizId']}/submit", {"answers": [1, 1, 0, 1, 1]}, T)
check(not r["pass"] and r["reviewWeek"] == 4 and st(i_m2).startswith("TODO"), "dưới 60% → chưa xong mốc")
check(sql(f"SELECT COUNT(*) FROM plan_items WHERE plan_id = {plan} AND week = 4 AND kind = 'SELF' AND title = 'Ôn lại sau kiểm tra nhanh' AND detail LIKE '%Chủ đề 0%'") == "1", "thêm 2 giờ ôn lại vào tuần sau, ghi phần còn yếu")
settings({"planner_quiz": False}, A)
call("POST", f"/api/planner/items/{i_m2}/quiz", {}, T, expect=503)
settings({"planner_quiz": True}, A)

print("\nTỔNG LỖI:", fails)
sys.exit(1 if fails else 0)
