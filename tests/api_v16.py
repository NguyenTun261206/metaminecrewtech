"""Kiểm tra API v16 – AI Planner tự động hóa: mẫu kế hoạch (Admin, AI lập, từ kế hoạch đã xong, tự đề xuất), dùng mẫu,
học cặp (mời, nhận, thấy tiến độ nhau, nhắc), email thứ Hai có nút tick (liên kết ký, hết hạn, giả mạo), mentor xem kế hoạch,
kẹt lâu → gợi ý mentor, tự lái (tự đặt chỗ, lập kế hoạch tiếp theo), lệnh bằng câu nói (API, chatbot, quy tắc + AI), thống kê.
Chạy với /tmp/run_mail.sh (Resend giả ở 9097). Phần AI cần fakeai ở 9099."""
import json, sys, subprocess, urllib.request, urllib.error, datetime, re, html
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
def emails(): return json.loads(urllib.request.urlopen("http://127.0.0.1:9097/_emails").read())

A = login("admin", "Admin12345")
for u, n in [("tv16", "An Tự Lái"), ("tv16b", "Bình Học Cặp"), ("tv16m", "Cường Mentor"), ("tv16c", "Dung Dùng Mẫu")]:
    call("POST", "/api/admin/users", {"fullName": n, "username": u, "email": u + "@sv.edu.vn", "role": "MEMBER", "password": "Matkhau123", "school": "Đại học Bách Khoa Hà Nội"}, A, expect=201)
sql("UPDATE users SET email_verified_at = NOW(), must_change_pw = FALSE, last_seen_at = NOW()")
uid = {u: int(sql(f"SELECT id FROM users WHERE username = '{u}'")) for u in ["tv16", "tv16b", "tv16m", "tv16c"]}
T = login("tv16", "Matkhau123"); TB = login("tv16b", "Matkhau123"); TM = login("tv16m", "Matkhau123"); TC = login("tv16c", "Matkhau123")

pid = sql("INSERT INTO learning_paths(title, description, is_published) VALUES ('SQL cho phân tích', 'Dữ liệu SQL', TRUE) RETURNING id").splitlines()[0]
steps = [sql(f"INSERT INTO learning_path_steps(path_id, sort_order, kind, title) VALUES ({pid}, {i}, 'LINK', '{t}') RETURNING id").splitlines()[0] for i, t in enumerate(["SQL cơ bản SELECT", "SQL JOIN dữ liệu", "SQL GROUP BY báo cáo"])]
d5 = (datetime.date.today() + datetime.timedelta(days=5)).isoformat()
ev = sql(f"INSERT INTO events(title, description, event_date, start_time, is_open) VALUES ('Workshop SQL tự lái', 'SQL dữ liệu', '{d5}', '18:00', TRUE) RETURNING id").splitlines()[0]
pj = sql("INSERT INTO projects(title, category, description, is_published, recruiting, review_status) VALUES ('Dự án dữ liệu SQL', 'cong-nghe', 'Phân tích SQL dữ liệu', TRUE, TRUE, 'APPROVED') RETURNING id").splitlines()[0]
sql(f"INSERT INTO mentors(user_id, skills, bio) VALUES ({uid['tv16m']}, 'SQL, Data', 'Mentor SQL')")

def active(t):
    d = call("GET", "/api/planner", None, t)
    return d["active"], d

# ---------- lệnh bằng câu nói (quy tắc) ----------
p = call("POST", "/api/planner/generate", {"goal": "Thành thạo SQL phân tích dữ liệu", "slots": ["T3_TOI", "T5_TOI", "CN_SANG"]}, T, expect=201)
call("POST", "/api/planner/command", {"text": "xong SQL cơ bản"}, T, expect=404)    # chưa bắt đầu
call("POST", f"/api/planner/{p['id']}/start", {}, T)
r = call("POST", "/api/planner/command", {"text": "xong SQL cơ bản SELECT"}, T)
check(r["ok"] and sql(f"SELECT status FROM plan_items WHERE plan_id = {p['id']} AND ref_id = {steps[0]} AND kind = 'PATH_STEP'") == "DONE", "quy tắc: \"xong …\" tick đúng việc")
check(sql(f"SELECT COUNT(*) FROM learning_path_progress WHERE user_id = {uid['tv16']} AND step_id = {steps[0]}") == "1", "tick bằng câu nói đồng bộ lộ trình")
r = call("POST", "/api/planner/command", {"text": "tuần sau thêm 2 giờ ôn lại JOIN"}, T)
pa, _ = active(T)
check(r["ok"] and any(i["title"] == "ôn lại JOIN" and float(i["hours"]) == 2 and i["week"] == pa["stats"]["week"] + 1 for i in pa["items"]), "quy tắc: thêm việc đúng tuần, đúng giờ")
r = call("POST", "/api/planner/command", {"text": "dời SQL GROUP BY sang tuần 4"}, T)
gb = sql(f"SELECT week FROM plan_items WHERE plan_id = {p['id']} AND ref_id = {steps[2]} AND kind = 'PATH_STEP'")
check(r["ok"] and gb == "4", "quy tắc: dời việc sang tuần 4")
r = call("POST", "/api/planner/command", {"text": "tuần này bận"}, T)
check(r["ok"] and "bận" in r["message"], "quy tắc: tuần này bận")
r = call("POST", "/api/planner/command", {"text": "hôm nay trời đẹp"}, T)
check(not r["ok"], "câu không phải lệnh → không làm gì")
cb = call("POST", "/api/assistant/ask", {"question": "xong SQL JOIN dữ liệu"}, T)
check(cb.get("planCommand") and "Đã tick" in cb["answer"], "chatbot hiểu lệnh kế hoạch")
cb2 = call("POST", "/api/assistant/ask", {"question": "xong rồi thì làm gì tiếp?"}, TC)   # không có kế hoạch → trợ lý thường
check(not cb2.get("planCommand"), "người không có kế hoạch: chatbot trả lời bình thường")

# ---------- email thứ Hai + nút tick ----------
call("POST", "/api/planner/command", {"text": "thêm 1 giờ đọc tài liệu SQL"}, T)
n0 = len(emails())
call("POST", "/api/admin/planner/run-jobs", {}, T, expect=403)
call("POST", "/api/admin/planner/run-jobs", {}, A)
mails = [e for e in emails()[n0:] if "tv16@sv.edu.vn" in json.dumps(e.get("to"))]
check(any("Tuần" in e["subject"] for e in mails), "email việc tuần gửi cho người có kế hoạch")
m = next(e for e in mails if "Tuần" in e["subject"])
toks = [html.unescape(x) for x in re.findall(r'ke-hoach\.html\?tick=([^"&]+)', m["html"])]
check(len(toks) >= 1 and "Đã xong" in m["html"], "mỗi việc có nút Đã xong")
t0 = toks[0]
call("POST", "/api/public/planner/tick", {"t": t0})
iid = t0.split(".")[0]
check(sql(f"SELECT status FROM plan_items WHERE id = {iid}") == "DONE", "bấm từ email → việc xong (không cần đăng nhập)")
r = call("POST", "/api/public/planner/tick", {"t": t0})
check(r["already"], "bấm lại: báo đã xong từ trước")
parts = t0.split("."); bad = ".".join([str(int(parts[0]) + 1)] + parts[1:])
call("POST", "/api/public/planner/tick", {"t": bad}, None, expect=400)
call("POST", "/api/public/planner/tick", {"t": "abc"}, None, expect=400)
call("POST", "/api/planner/command", {"text": "thêm 1 giờ làm bài tập SQL"}, T)
n1 = len(emails()); call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sum(1 for e in emails()[n1:] if "tv16@sv.edu.vn" in json.dumps(e.get("to")) and "Tuần" in e["subject"]) == 1, "run-jobs gửi lại được (reset tuần)")

# ---------- học cặp ----------
call("POST", f"/api/planner/{p['id']}/invite", {"username": "tv16"}, T, expect=400)
call("POST", f"/api/planner/{p['id']}/invite", {"username": "khong-co"}, T, expect=404)
call("POST", f"/api/planner/{p['id']}/invite", {"username": "tv16b"}, T)
call("POST", f"/api/planner/{p['id']}/invite", {"username": "tv16c"}, T, expect=409)   # đang chờ lời mời khác
mb = call("GET", "/api/planner", None, TB)
check(len(mb["invites"]) == 1 and mb["invites"][0]["fromName"] == "An Tự Lái", "người được mời thấy lời mời")
check(call("GET", "/api/planner", None, T)["active"]["pendingInvite"]["toName"] == "Bình Học Cặp", "người mời thấy đang chờ")
call("POST", "/api/planner/invites/%d/accept" % mb["invites"][0]["id"], {}, TC, expect=404)
ac = call("POST", "/api/planner/invites/%d/accept" % mb["invites"][0]["id"], {}, TB)
check(ac["status"] == "ACTIVE" and ac["partner"]["name"] == "An Tự Lái" and len(ac["items"]) >= 3, "nhận lời: có kế hoạch giống, thấy bạn học cặp")
pa, _ = active(T)
check(pa["partner"]["name"] == "Bình Học Cặp", "người mời thấy bạn học cặp")
call("POST", "/api/planner/invites/%d/accept" % mb["invites"][0]["id"], {}, TB, expect=409)
# nhắc học cặp: A tick nhiều, B chưa tick → B được nhắc
for it in pa["items"][:4]:
    if it["status"] == "TODO": call("POST", "/api/planner/items/%d/done" % it["id"], {"done": True}, T)
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv16b']} AND title LIKE 'An Tự Lái đang%'") == "1", "bạn học cặp chậm hơn được nhắc")
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv16b']} AND title LIKE 'An Tự Lái đang%'") == "1", "không nhắc lại trong 3 ngày")

# ---------- mentor xem kế hoạch, kẹt lâu ----------
pb, _ = active(TB)
stuck = next(i for i in pb["items"] if i["status"] == "TODO")
call("POST", "/api/planner/items/%d/stuck" % stuck["id"], {"note": "Khó"}, TB)
start = (datetime.datetime.now() + datetime.timedelta(days=2)).strftime("%Y-%m-%dT%H:%M")
call("POST", "/api/mentors/%d/book" % uid["tv16m"], {"topic": "Hỏi về SQL", "startAt": start}, TB, expect=201)
bk = call("GET", "/api/mentor-bookings", None, TM)
check(bk["asMentor"][0].get("plan") is None, "mentor không thấy kế hoạch khi chưa được chia sẻ")
call("PUT", f"/api/planner/{pb['id']}", {"shareWithMentor": True}, TB)
bk = call("GET", "/api/mentor-bookings", None, TM)
pl = bk["asMentor"][0]["plan"]
check(pl and pl["goal"] and stuck["title"] in pl["stuck"], "mentor thấy mục tiêu, tiến độ và chỗ kẹt")
check("menteeId" not in bk["asMentor"][0], "không lộ mã người hỏi")
sql(f"UPDATE plan_items SET stuck_at = NOW() - INTERVAL '4 days' WHERE id = {stuck['id']}")
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv16b']} AND title LIKE 'Vẫn kẹt%' AND link LIKE 'mentor.html?mentor={uid['tv16m']}&topic=%'") == "1", "kẹt 3 ngày → gợi ý đúng mentor")

# ---------- tự lái ----------
call("DELETE", f"/api/planner/{p['id']}/leave-pair", None, T, expect=(404, 405))
call("POST", f"/api/planner/{p['id']}/leave-pair", {}, T)
check(sql(f"SELECT COUNT(*) FROM plans WHERE partner_plan_id IS NOT NULL AND user_id IN ({uid['tv16']},{uid['tv16b']})") == "0", "rời học cặp cả hai phía")
sql(f"INSERT INTO plan_items(plan_id, week, kind, ref_id, title, due_date) VALUES ({p['id']}, 1, 'EVENT', {ev}, 'Workshop SQL tự lái', '{d5}'), ({p['id']}, 1, 'PROJECT', {pj}, 'Xin tham gia dự án SQL', CURRENT_DATE + 3)")
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql(f"SELECT COUNT(*) FROM event_registrations WHERE event_id = {ev} AND user_id = {uid['tv16']}") == "0", "chưa bật tự lái → không tự đặt")
call("PUT", f"/api/planner/{p['id']}", {"autopilot": True}, T)
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql(f"SELECT COUNT(*) FROM event_registrations WHERE event_id = {ev} AND user_id = {uid['tv16']}") == "1", "tự lái: tự đăng ký sự kiện")
check(sql(f"SELECT COUNT(*) FROM project_join_requests WHERE project_id = {pj} AND user_id = {uid['tv16']}") == "1", "tự lái: tự gửi đơn dự án")
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv16']} AND title LIKE 'Tự lái: AI đã đặt%'") == "1", "tự lái: báo lại những gì đã đặt")
# hoàn thành → lập sẵn kế hoạch tiếp theo
sql(f"UPDATE plan_items SET status = 'DONE', done_at = NOW() WHERE plan_id = {p['id']} AND status = 'TODO' AND id <> (SELECT MAX(id) FROM plan_items WHERE plan_id = {p['id']} AND status = 'TODO')")
last = sql(f"SELECT id FROM plan_items WHERE plan_id = {p['id']} AND status = 'TODO'")
r = call("POST", f"/api/planner/items/{last}/done", {"done": True}, T)
check(r["finished"], "hoàn thành kế hoạch")
call("POST", "/api/admin/planner/run-jobs", {}, A)
d = call("GET", "/api/planner", None, T)
check(d["draft"] is not None and d["draft"]["autopilot"], "tự lái: lập sẵn kế hoạch tiếp theo (nháp)")
check(sql(f"SELECT COUNT(*) FROM notifications WHERE user_id = {uid['tv16']} AND title = 'AI đã lập sẵn kế hoạch tiếp theo'") == "1", "báo kế hoạch tiếp theo")

# ---------- mẫu kế hoạch ----------
call("GET", "/api/admin/planner/templates", None, T, expect=403)
tl = call("GET", "/api/admin/planner/templates", None, A)
check(any(x["id"] == int(p["id"]) for x in tl["donePlans"]), "Admin thấy kế hoạch đã xong để làm mẫu")
fp = call("POST", f"/api/admin/planner/templates/from-plan/{p['id']}", {}, A, expect=201)
t1 = fp["id"]
check(sql(f"SELECT is_published FROM plan_templates WHERE id = {t1}") == "f", "mẫu mới chưa đăng")
check(sql(f"SELECT COUNT(*) FROM plan_templates WHERE id = {t1} AND items::text LIKE '%\"BUDDY\"%'") == "0", "mẫu bỏ việc rủ bạn học")
check(call("GET", "/api/planner/templates", None, TC)["templates"] == [], "thành viên chưa thấy mẫu chưa đăng")
call("PUT", f"/api/admin/planner/templates/{t1}", {"title": "SQL trong 8 tuần", "isPublished": True}, A)
tt = call("GET", "/api/planner/templates", None, TC)["templates"]
check(len(tt) == 1 and tt[0]["title"] == "SQL trong 8 tuần", "mẫu đã đăng hiện cho thành viên")
sql(f"UPDATE projects SET recruiting = FALSE WHERE id = {pj}")
u1 = call("POST", f"/api/planner/templates/{t1}/use", {"slots": ["T7_SANG", "CN_CHIEU"]}, TC, expect=201)
check(u1["status"] == "DRAFT" and u1["engine"] == "template" and u1["templateId"] == t1, "dùng mẫu → kế hoạch nháp")
check(not any(i["kind"] == "PROJECT" for i in u1["items"]), "tài nguyên không còn (dự án hết tuyển) thành tự học")
check(all(i["slot"] and ("thứ 7" in i["slot"] or "Chủ nhật" in i["slot"]) for i in u1["items"]), "việc theo buổi rảnh của người dùng mẫu")
check(sql(f"SELECT uses FROM plan_templates WHERE id = {t1}") == "1", "đếm lượt dùng mẫu")
gt = call("POST", "/api/admin/planner/templates/generate", {"goal": "Học SQL để làm báo cáo", "weeks": 6, "hoursPerWeek": 5}, A, expect=201)
check(sql(f"SELECT weeks FROM plan_templates WHERE id = {gt['id']}") in ("6", "7") and sql(f"SELECT COUNT(*) FROM plans WHERE user_id = (SELECT id FROM users WHERE username='admin')") == "0", "AI/quy tắc lập mẫu từ mục tiêu, không để lại nháp")
# tự đề xuất mẫu (goal chưa có mẫu)
sql(f"INSERT INTO plans(user_id, goal, status, weeks, finished_at) VALUES ({uid['tv16c']}, 'Học thiết kế Figma giao diện', 'DONE', 4, NOW())")
fpid = sql("SELECT id FROM plans WHERE goal = 'Học thiết kế Figma giao diện'")
for i in range(5): sql(f"INSERT INTO plan_items(plan_id, week, kind, title, status) VALUES ({fpid}, {i % 4 + 1}, 'SELF', 'Figma bài {i}', 'DONE')")
call("POST", "/api/admin/planner/run-jobs", {}, A)
check(sql("SELECT COUNT(*) FROM plan_templates WHERE source = 'AI' AND goal LIKE '%Figma%' AND NOT is_published") == "1", "AI tự đề xuất mẫu từ kế hoạch đã xong")
check(int(sql("SELECT COUNT(*) FROM notifications WHERE title LIKE 'AI đề xuất % mẫu kế hoạch mới'")) >= 1, "báo Admin duyệt mẫu")

# ---------- thống kê ----------
st = call("GET", "/api/admin/planner/stats", None, A)
check(st["counts"]["done"] >= 1 and st["topGoals"] and st["weekly"], "thống kê AI Planner")
call("GET", "/api/admin/planner/stats", None, T, expect=403)

# ---------- AI ----------
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2); ai = True
except Exception: ai = False
if ai:
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    call("POST", f"/api/planner/{u1['id']}/start", {}, TC)
    first = sql(f"SELECT id FROM plan_items WHERE plan_id = {u1['id']} ORDER BY week, sort_order, id LIMIT 1")
    r = call("POST", "/api/planner/command", {"text": "xong việc đầu tiên rồi"}, TC)
    check(r["engine"] == "ai" and r["ok"] and sql(f"SELECT status FROM plan_items WHERE id = {first}") == "DONE", "AI hiểu câu lệnh, bỏ mã việc lạ")
    fp2 = call("POST", f"/api/admin/planner/templates/from-plan/{p['id']}", {}, A, expect=201)
    check(sql(f"SELECT title FROM plan_templates WHERE id = {fp2['id']}") == "Mẫu AI đặt tên", "AI đặt tên mẫu")
else:
    print("(bỏ qua phần AI)")
print("TỔNG LỖI:", fails)
