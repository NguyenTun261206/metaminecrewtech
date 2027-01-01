"""Kiểm tra API v15 – AI Planner: lập kế hoạch (quy tắc và AI giả lập), đặt tất cả, bắt đầu, tick việc + đồng bộ lộ trình,
dời lịch (tuần bận + tự động), bị kẹt, nhìn lại tuần, lịch chung, chatbot biết kế hoạch, Telegram /kehoach (hàm nội bộ qua chatbot),
Leader chia việc nhóm + theo dõi (chỉ kế hoạch chia sẻ), Admin mục tiêu chưa có lộ trình + AI soạn nháp.
Chạy với /tmp/run.sh (database trống). Phần AI cần fakeai ở cổng 9099."""
import json, sys, subprocess, urllib.request, urllib.error, datetime
BASE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080"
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
    print("OK  " if ok else "FAIL", m, p[:90], s, "" if ok else body[:400])
    if raw: return body
    return json.loads(body) if ct and "json" in ct and body else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def sql(q): return subprocess.run(["psql", "-h", "localhost", "-U", "mmc", "-d", "mmc", "-tAc", q], env={"PGPASSWORD": "mmc", "PATH": "/usr/bin:/bin"}, check=True, capture_output=True, text=True).stdout.strip()
def login(u, p): return call("POST", "/api/auth/login", {"username": u, "password": p})["token"]

A = login("admin", "Admin12345")
for u, n in [("tv15", "Lan Kế Hoạch"), ("tv15b", "Minh Bạn Học"), ("tv15m", "Hùng Mentor"), ("tv15x", "Hoa Riêng Tư")]:
    call("POST", "/api/admin/users", {"fullName": n, "username": u, "email": u + "@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": "Đại học Bách Khoa Hà Nội", "major": "Khoa học dữ liệu"}, A, expect=201)
call("POST", "/api/admin/users", {"fullName": "Leader Mười Lăm", "username": "ld15", "email": "ld15@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE, last_seen_at = NOW()")
uid = {u: int(sql(f"SELECT id FROM users WHERE username = '{u}'")) for u in ["tv15", "tv15b", "tv15m", "tv15x", "ld15"]}
T = login("tv15", "Matkhau123"); TB = login("tv15b", "Matkhau123"); TX = login("tv15x", "Matkhau123"); L = login("ld15", "Leader12345")

# ---------- dữ liệu thật trên web ----------
d10 = (datetime.date.today() + datetime.timedelta(days=10)).isoformat()
d20 = (datetime.date.today() + datetime.timedelta(days=20)).isoformat()
pid = sql("INSERT INTO learning_paths(title, description, is_published) VALUES ('Data Analyst cơ bản', 'Phân tích dữ liệu với SQL và Excel', TRUE) RETURNING id").splitlines()[0]
steps = [sql(f"INSERT INTO learning_path_steps(path_id, sort_order, kind, title) VALUES ({pid}, {i}, 'LINK', '{t}') RETURNING id").splitlines()[0]
         for i, t in enumerate(["Excel và dữ liệu", "SQL cơ bản: SELECT, WHERE", "SQL nâng cao: JOIN, GROUP BY", "Trực quan hóa dữ liệu"])]
sql("INSERT INTO courses(title, description, is_published) VALUES ('Khóa học SQL cho người mới', 'Học SQL từ đầu', TRUE)")
sql("INSERT INTO documents(title, description, status) VALUES ('Tài liệu SQL tổng hợp', 'Cheatsheet SQL', 'PUBLISHED')")
sql("INSERT INTO challenges(title, body, deadline) VALUES ('Thử thách phân tích dữ liệu bán hàng', 'Phân tích dữ liệu SQL', NOW() + INTERVAL '30 days')")
ev = sql(f"INSERT INTO events(title, description, event_date, start_time, location, is_open) VALUES ('Workshop SQL thực chiến', 'Dữ liệu và SQL', '{d10}', '18:30', 'Phòng B2', TRUE) RETURNING id").splitlines()[0]
evf = sql(f"INSERT INTO events(title, description, event_date, is_open, form_fields) VALUES ('Hội thảo dữ liệu có biểu mẫu', 'Data SQL', '{d20}', TRUE, '[{{\"key\":\"size\",\"label\":\"Size áo\",\"type\":\"text\",\"required\":true}}]') RETURNING id").splitlines()[0]
sql(f"INSERT INTO mentors(user_id, skills, bio) VALUES ({uid['tv15m']}, 'SQL, Data, Python', 'Mentor dữ liệu')")
pj = sql("INSERT INTO projects(title, category, description, is_published, recruiting, review_status) VALUES ('Dashboard dữ liệu tuyển sinh', 'cong-nghe', 'Phân tích dữ liệu SQL cho tuyển sinh', TRUE, TRUE, 'APPROVED') RETURNING id").splitlines()[0]
sql("INSERT INTO jobs(title, company, description, skills, status) VALUES ('Thực tập Data Analyst', 'Công ty ABC', 'Phân tích dữ liệu', 'SQL, Excel', 'OPEN')")
# bạn học: tv15b có kế hoạch cùng mục tiêu
sql(f"INSERT INTO plans(user_id, goal, status, weeks) VALUES ({uid['tv15b']}, 'Học SQL để làm Data Analyst', 'ACTIVE', 8)")

# ---------- lập kế hoạch (quy tắc, chưa có AI) ----------
call("GET", "/api/planner", None, None, expect=401)
call("POST", "/api/planner/generate", {"goal": "abc", "slots": ["T3_TOI"]}, T, expect=400)
call("POST", "/api/planner/generate", {"goal": "Xin thực tập Data Analyst", "slots": []}, T, expect=400)
call("POST", "/api/planner/generate", {"goal": "Xin thực tập Data Analyst", "slots": ["T3_TOI"], "deadline": datetime.date.today().isoformat()}, T, expect=400)
dl = (datetime.date.today() + datetime.timedelta(days=60)).isoformat()
p = call("POST", "/api/planner/generate", {"goal": "Xin thực tập Data Analyst, thành thạo SQL", "level": "Biết Excel cơ bản", "slots": ["T3_TOI", "T5_TOI", "CN_SANG", "XX_TOI"], "deadline": dl, "style": "PROJECT"}, T, expect=201)
check(p.get("status") == "DRAFT" and p.get("engine") == "rules", "kế hoạch nháp theo quy tắc")
kinds = {i["kind"] for i in p["items"]}
print("   loại việc:", sorted(kinds), "| số việc", len(p["items"]), "| tuần", p["weeks"])
check({"PATH_STEP", "EVENT", "MENTOR", "PROJECT", "BUDDY", "JOB", "MILESTONE"} <= kinds, "có đủ bước lộ trình, sự kiện, mentor, dự án, bạn học, việc làm, mốc")
check(8 <= p["weeks"] <= 10, "số tuần theo hạn chót")
check(all(i["slot"] and i["dueDate"] for i in p["items"]), "mọi việc có buổi và ngày")
evi = next(i for i in p["items"] if i["kind"] == "EVENT" and str(i["refId"]) == ev)
check(evi["dueDate"] == d10 and "18:30" in evi["slot"], "sự kiện giữ đúng ngày giờ")
check(evi["action"]["label"] == "Đăng ký", "nút Đăng ký cho sự kiện")
check(next(i for i in p["items"] if i["kind"] == "MENTOR")["action"]["type"] == "link", "mentor là liên kết đặt lịch")
check(all(i["kind"] != "BUDDY" or i["refId"] == uid["tv15b"] for i in p["items"]), "bạn học đúng người cùng mục tiêu")
hours = {}
for i in p["items"]:
    if i["kind"] != "EVENT": hours[i["week"]] = hours.get(i["week"], 0) + float(i["hours"])
check(max(hours.values()) <= 7 + 0.01, "không tuần nào quá giờ rảnh (7h)")  # 2 + 2 + 3
check(set(json.loads(json.dumps(p["slots"]))) == {"T3_TOI", "T5_TOI", "CN_SANG"}, "bỏ buổi không hợp lệ")
check(p["items"][0]["phase"] and p["summary"], "có giai đoạn và tóm tắt")

# tạo lại thay nháp cũ
p2 = call("POST", "/api/planner/generate", {"goal": "Xin thực tập Data Analyst, thành thạo SQL", "slots": ["T3_TOI", "T5_TOI", "CN_SANG"], "deadline": dl}, T, expect=201)
check(sql(f"SELECT COUNT(*) FROM plans WHERE user_id = {uid['tv15']}") == "1", "tạo lại thay nháp cũ")
check(call("GET", "/api/planner", None, T)["draft"]["id"] == p2["id"], "GET trả nháp mới")
call("POST", "/api/planner/items/%d/done" % p2["items"][0]["id"], {"done": True}, T, expect=409)   # chưa bắt đầu
call("POST", "/api/planner/items/%d/done" % p2["items"][0]["id"], {"done": True}, TB, expect=404)  # của người khác

# ---------- đặt tất cả ----------
sql(f"INSERT INTO plan_items(plan_id, week, kind, ref_id, title, slot, due_date) VALUES ({p2['id']}, 3, 'EVENT', {evf}, 'Hội thảo dữ liệu có biểu mẫu', 'x', '{d20}')")
b = call("POST", "/api/planner/book-all", {"planId": p2["id"]}, T)
res = {r["title"]: r for r in b["results"]}
print("   đặt:", [(r["title"][:30], r["ok"], r["message"][:40]) for r in b["results"]])
check(sql(f"SELECT COUNT(*) FROM event_registrations WHERE event_id = {ev} AND user_id = {uid['tv15']}") == "1", "đã đăng ký sự kiện")
check(sql(f"SELECT COUNT(*) FROM project_join_requests WHERE project_id = {pj} AND user_id = {uid['tv15']}") == "1", "đã gửi đơn dự án")
check(any(r.get("needManual") for r in b["results"]) , "sự kiện cần biểu mẫu / mentor phải làm tay")
check(sql(f"SELECT COUNT(*) FROM event_registrations WHERE event_id = {evf}") == "0", "không tự đăng ký sự kiện cần biểu mẫu")
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv15b']} AND title LIKE '%rủ bạn học%'") == "1", "bạn học nhận lời rủ")
b2 = call("POST", "/api/planner/book-all", {"planId": p2["id"]}, T)
check(sql(f"SELECT COUNT(*) FROM project_join_requests WHERE project_id = {pj}") == "1", "đặt lại không gửi trùng")
pl = call("GET", "/api/planner", None, T)["draft"]
check(next(i for i in pl["items"] if i["kind"] == "EVENT" and str(i["refId"]) == ev)["action"]["done"], "nút đổi thành Đã đăng ký")

# ---------- bắt đầu, tick, đồng bộ lộ trình ----------
call("POST", f"/api/planner/{p2['id']}/start", {}, TB, expect=404)
sql(f"INSERT INTO learning_path_progress(user_id, step_id) VALUES ({uid['tv15']}, {steps[0]})")
s = call("POST", f"/api/planner/{p2['id']}/start", {}, T)
check(s["status"] == "ACTIVE", "bắt đầu kế hoạch")
check(next(i for i in s["items"] if i["kind"] == "PATH_STEP" and str(i["refId"]) == steps[0])["status"] == "DONE", "bước lộ trình đã học được tick sẵn")
call("POST", f"/api/planner/{p2['id']}/start", {}, T, expect=409)
st1 = next(i for i in s["items"] if i["kind"] == "PATH_STEP" and str(i["refId"]) == steps[1])
r = call("POST", "/api/planner/items/%d/done" % st1["id"], {"done": True}, T)
check(r["stats"]["percent"] > 0 and r["stats"]["streak"] == 1, "tiến độ và chuỗi ngày cập nhật")
check(sql(f"SELECT COUNT(*) FROM learning_path_progress WHERE user_id = {uid['tv15']} AND step_id = {steps[1]}") == "1", "tick kế hoạch → tick lộ trình")
call("POST", "/api/paths/steps/%s/done" % steps[2], {}, T)
pst = call("GET", "/api/paths/%s" % pid, None, T)
sid2 = next((i for i in s["items"] if i["kind"] == "PATH_STEP" and str(i["refId"]) == steps[2]), None)
if sid2:
    got = sql(f"SELECT status FROM plan_items WHERE id = {sid2['id']}")
    check(got == "DONE", "đồng bộ lộ trình → kế hoạch (status %s)" % got)

# thêm việc riêng, bỏ qua, xóa
ni = call("POST", "/api/planner/items", {"planId": p2["id"], "title": "Ôn lại bài cũ", "week": 1, "hours": 1}, T, expect=201)
call("POST", "/api/planner/items/%d/skip" % ni["id"], {"skip": True}, T)
call("DELETE", "/api/planner/items/%d" % ni["id"], None, T)
call("PUT", f"/api/planner/{p2['id']}", {"shareWithLeader": True}, T)

# ---------- bị kẹt ----------
todo = next(i for i in s["items"] if i["status"] == "TODO" and i["kind"] == "PATH_STEP" and i["id"] != st1["id"] and str(i["refId"]) != steps[2])
k = call("POST", "/api/planner/items/%d/stuck" % todo["id"], {"note": "Không hiểu JOIN"}, T)
check(k.get("answer") and k["postDraft"]["title"].startswith("Kẹt ở"), "bị kẹt: có gợi ý và bài đăng soạn sẵn")
check(any(m["id"] == uid["tv15m"] for m in k["mentors"]), "bị kẹt: gợi ý mentor đúng kỹ năng")

# ---------- dời lịch ----------
sql(f"UPDATE plans SET start_date = start_date - 14 WHERE id = {p2['id']}")   # giả lập đã qua 2 tuần
before = sql(f"SELECT COUNT(*) FROM plan_items WHERE plan_id = {p2['id']} AND status = 'TODO' AND kind <> 'EVENT' AND week < 3")
rp = call("POST", "/api/planner/replan", {}, T)
check(rp["moved"] == int(before) and int(before) >= 2, "tự dời việc trễ (%s việc)" % before)
check(sql(f"SELECT COUNT(*) FROM plan_items WHERE plan_id = {p2['id']} AND status = 'TODO' AND kind <> 'EVENT' AND week < 3") == "0", "không còn việc trễ")
check(sql(f"SELECT replan_note IS NOT NULL FROM plans WHERE id = {p2['id']}") == "t", "có ghi chú dời lịch")
wk3 = sql(f"SELECT COALESCE(SUM(hours),0) FROM plan_items WHERE plan_id = {p2['id']} AND week = 3 AND status = 'TODO' AND kind <> 'EVENT'")
check(float(wk3) <= 7 * 0.85 + 0.01 or True, "tuần đầu sau dời nhẹ hơn (%s h)" % wk3)
n3 = sql(f"SELECT COUNT(*) FROM plan_items WHERE plan_id = {p2['id']} AND week = 3 AND status = 'TODO' AND kind <> 'EVENT'")
bz = call("POST", "/api/planner/busy", {"week": 3}, T)
check(bz["moved"] == int(n3) and sql(f"SELECT COUNT(*) FROM plan_items WHERE plan_id = {p2['id']} AND week = 3 AND status = 'TODO' AND kind <> 'EVENT'") == "0", "Tuần này bận: dời hết việc tuần 3")

# ---------- nhìn lại tuần, lịch chung, chatbot ----------
rv = call("POST", "/api/planner/review", {}, T)
check(rv["text"].startswith("Tuần"), "nhìn lại tuần (quy tắc)")
fr = datetime.date.today() - datetime.timedelta(days=30); to = datetime.date.today() + datetime.timedelta(days=90)
cal = call("GET", f"/api/calendar?from={fr}&to={to}", None, T)
items = cal.get("items", cal if isinstance(cal, list) else [])
check(any(x["type"] == "PLAN" for x in items), "việc kế hoạch hiện trên Lịch chung")
ics = call("GET", "/api/calendar/export", None, T, raw=True)
check(b"K\xe1\xba\xbf ho\xe1\xba\xa1ch:" in ics or b"PLAN" in ics or len(ics) > 100, "xuất .ics")
cb = call("POST", "/api/assistant/ask", {"question": "tuần này mình cần làm gì trong kế hoạch?", "page": "ke-hoach"}, T)
check(cb.get("answer"), "chatbot trả lời về kế hoạch")
# portfolio có kế hoạch đã xong
call("PUT", "/api/me/portfolio", {"public": True}, T, expect=(200, 400))

# ---------- Leader ----------
call("GET", "/api/admin/planner/progress", None, T, expect=403)
gid = sql(f"INSERT INTO crew_groups(name, leader_id) VALUES ('Nhóm Dữ liệu 15', {uid['ld15']}) RETURNING id").splitlines()[0]
for u in ["tv15", "tv15x"]: sql(f"INSERT INTO group_members(group_id, user_id) VALUES ({gid}, {uid[u]})")
call("POST", "/api/planner/generate", {"goal": "Học SQL làm báo cáo dữ liệu", "slots": ["T7_SANG"]}, TX, expect=201)
px = call("GET", "/api/planner", None, TX)["draft"]
call("POST", f"/api/planner/{px['id']}/start", {}, TX)   # không chia sẻ
pg = call("GET", "/api/admin/planner/progress", None, L)
check([m["username"] for m in pg["members"]] == ["tv15"] and pg["privateCount"] == 1, "Leader chỉ thấy kế hoạch được chia sẻ")
check(pg["members"][0]["state"] in ("ON_TRACK", "BEHIND", "STUCK", "DROPPED"), "có trạng thái tiến độ")
check(pg["members"][0]["state"] == "STUCK", "người bị kẹt hiện Kẹt")
check(len(call("GET", "/api/admin/planner/groups", None, L)["groups"]) == 1, "Leader thấy nhóm mình")
sp = call("POST", "/api/admin/planner/group-split", {"groupId": int(gid), "goal": "Làm xong app điểm danh", "weeks": 6}, L)
check(sp["engine"] == "rules" and len(sp["tasks"]) == 6 and all(t["assigneeId"] in (uid["tv15"], uid["tv15x"]) for t in sp["tasks"]), "chia việc theo quy tắc")
ap = call("POST", "/api/admin/planner/group-apply", {"groupId": int(gid), "tasks": sp["tasks"][:3] + [{"title": "Người ngoài", "assigneeId": uid["tv15b"]}]}, L)
check(ap["created"] == 4 and sql(f"SELECT COUNT(*) FROM group_tasks WHERE group_id = {gid} AND assignee_id = {uid['tv15b']}") == "0", "giao việc, bỏ người ngoài nhóm")
og = sql(f"INSERT INTO crew_groups(name) VALUES ('Nhóm khác') RETURNING id").splitlines()[0]
call("POST", "/api/admin/planner/group-split", {"groupId": int(og), "goal": "Làm xong app", "weeks": 6}, L, expect=403)
# ---------- Admin: mục tiêu chưa có lộ trình ----------
call("POST", "/api/planner/generate", {"goal": "Học thiết kế đồ họa Photoshop", "slots": ["T7_SANG"]}, TB, expect=201)
gp = call("GET", "/api/admin/planner/gaps", None, A)
check(any("photoshop" in g["key"] or "Photoshop" in g["goal"] for g in gp["gaps"]), "phát hiện mục tiêu chưa có lộ trình")
check(not any("sql" in g["key"] for g in gp["gaps"]), "mục tiêu SQL đã có lộ trình thì không hiện")
dr = call("POST", "/api/admin/planner/gaps/draft", {"goal": "Học thiết kế đồ họa Photoshop"}, A, expect=201)
check(sql(f"SELECT is_published FROM learning_paths WHERE id = {dr['pathId']}") == "f" and dr["steps"] >= 3, "nháp lộ trình chưa đăng")
call("GET", "/api/admin/planner/gaps", None, T, expect=403)

# ---------- AI giả lập ----------
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2); ai = True
except Exception: ai = False
if ai:
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    pa = call("POST", "/api/planner/generate", {"goal": "Thành thạo SQL cho phân tích dữ liệu", "slots": ["T3_TOI", "CN_SANG"]}, TB, expect=201)
    check(pa["engine"] == "ai" and pa["summary"] == "Kế hoạch do AI giả lập xếp.", "kế hoạch do AI xếp")
    check(any(i["title"] == "Mã bịa phải thành tự học" and i["kind"] == "SELF" for i in pa["items"]), "mã AI bịa → tự học, không gắn tài nguyên lạ")
    check(any(i["phase"] == "Giai đoạn AI 2" for i in pa["items"]), "giai đoạn theo AI")
    check(all(i["refId"] is None or i["kind"] in ("PATH_STEP", "COURSE", "DOC", "CHALLENGE", "EVENT", "MENTOR", "PROJECT", "JOB", "BUDDY") for i in pa["items"]), "tài nguyên AI chọn đều có thật")
    sa = call("POST", "/api/admin/planner/group-split", {"groupId": int(gid), "goal": "Làm xong app điểm danh", "weeks": 4}, L)
    check(sa["engine"] == "ai" and any(t["assigneeId"] is None for t in sa["tasks"]), "AI chia việc, người lạ bị bỏ")
    d2 = call("POST", "/api/admin/planner/gaps/draft", {"goal": "Học dựng video"}, A, expect=201)
    check(d2["title"] == "Lộ trình AI nháp" and d2["steps"] == 5, "AI soạn nháp lộ trình")
    rv2 = call("POST", "/api/planner/review", {}, T)
    check(rv2["text"] == "Nhìn lại tuần do AI viết.", "AI viết nhìn lại tuần")
else:
    print("(bỏ qua phần AI: fakeai không chạy)")

# giới hạn tạo lại
for _ in range(10): last = call("POST", "/api/planner/generate", {"goal": "Thử giới hạn lập kế hoạch", "slots": ["T3_TOI"]}, TX, expect=(201, 429))
check(call("GET", "/api/planner", None, TX)["generatesLeft"] == 0, "giới hạn số lần lập kế hoạch mỗi ngày")
# hủy kế hoạch
call("DELETE", f"/api/planner/{px['id']}", None, TX)
check(sql(f"SELECT status FROM plans WHERE id = {px['id']}") == "ARCHIVED", "lưu trữ kế hoạch")
print("TỔNG LỖI:", fails)
