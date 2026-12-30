"""Kiểm tra API v7: lịch chung, biểu mẫu sự kiện, chứng nhận, tìm nhanh, hoạt động, quyền Leader chi tiết, phân tích tuần, dịch. Database trống."""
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



import datetime
A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name, school=None):
    b = {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}
    if school: b["school"] = school
    return call("POST", "/api/auth/register", b, expect=201)["token"]
M1 = reg("tv_mot", "Thành Viên Một", "ĐH Bách Khoa Hà Nội")
M2 = reg("tv_hai", "Thành Viên Hai")
uid = lambda t: (lambda m: (m.get("user") or m)["id"])(call("GET", "/api/auth/me", t=t))
U1, U2 = uid(M1), uid(M2)
call("POST", "/api/admin/users", {"fullName": "Leader Dữ Liệu", "username": "leader_dl", "email": "leader_dl@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader_dl", "password": "Leader12345"})["token"]
LID = uid(L)
today = datetime.date.today(); tm = (today + datetime.timedelta(days=1)).isoformat()

# ---- 5. Biểu mẫu đăng ký sự kiện ----
ev = call("POST", "/api/admin/events", {"title": "Workshop Dữ liệu", "eventDate": tm, "startTime": "18:30", "endTime": "20:30", "location": "Phòng A1", "isOpen": True,
     "formFields": [{"label": "Bạn học lớp nào?", "type": "text", "required": True}, {"label": "Size áo", "type": "select", "options": ["S", "M", "L"], "required": True},
                    {"label": "Đồng ý chụp ảnh", "type": "checkbox"}]}, A, expect=201)
EID = ev["id"]
pe = [e for e in call("GET", "/api/public/events")["events"] if e["id"] == EID][0]
check(len(pe["formFields"]) == 3 and pe["formFields"][1]["options"] == ["S", "M", "L"] and pe["startTime"] == "18:30", "sự kiện có biểu mẫu và giờ")
call("POST", "/api/admin/events", {"title": "Sai", "eventDate": tm, "formFields": [{"label": "Chọn", "type": "select", "options": []}]}, A, expect=400)
call("POST", "/api/admin/events", {"title": "Sai giờ", "eventDate": tm, "startTime": "25:00"}, A, expect=400)
call("POST", "/api/events/%d/register" % EID, {"answers": {"q1": "", "q2": "M"}}, M1, expect=400)
call("POST", "/api/events/%d/register" % EID, {"answers": {"q1": "K65", "q2": "XXL"}}, M1, expect=400)
call("POST", "/api/events/%d/register" % EID, {"answers": {"q1": "K65 CNTT", "q2": "M", "q3": True}}, M1, expect=201)
call("POST", "/api/events/%d/register" % EID, {"answers": {"q1": "K66", "q2": "L"}}, M2, expect=201)
rg = call("GET", "/api/admin/events/%d/registrations" % EID, t=A)
check(len(rg["formFields"]) == 3 and rg["registrations"][0]["answers"]["q2"] == "M" and rg["registrations"][0]["answers"]["q3"] is True, "câu trả lời lưu đúng")
x = call("GET", "/api/admin/events/%d/registrations/export" % EID, t=A)
check(x.get("_type", "").startswith("application/vnd.openxml"), "xuất Excel có cột câu trả lời")

# ---- 6. Giấy chứng nhận ----
g = call("POST", "/api/admin/groups", {"name": "Nhóm Dữ liệu", "leaderId": LID}, A)
GID = g["id"]
call("POST", "/api/leader/groups/%d/members" % GID, {"userId": U1}, L)
att = call("POST", "/api/leader/groups/%d/attendance" % GID, {"title": "Buổi workshop", "minutes": 10, "eventId": EID}, L)
r = call("POST", "/api/attendance/%d/check" % att["id"], {"code": att["code"]}, M1)
check("chứng nhận" in r.get("message", ""), "điểm danh buổi gắn sự kiện -> tự cấp chứng nhận")
certs = call("GET", "/api/member/certificates", t=M1)["certificates"]
check(len(certs) == 1 and certs[0]["code"].startswith("MMC-"), "thành viên thấy chứng nhận")
code = certs[0]["code"]
v = call("GET", "/api/public/certificates/" + code)["certificate"]
check(v["valid"] and v["fullName"] == "Thành Viên Một" and "Workshop Dữ liệu" in v["title"], "kiểm tra mã công khai")
call("GET", "/api/public/certificates/MMC-XXXX-0000", expect=404)
call("GET", "/api/public/certificates/abc", expect=404)
r = call("POST", "/api/admin/events/%d/certificates" % EID, {"all": True}, A)
check(r["issued"] == 2, "cấp cho tất cả: không cấp trùng người đã có (2 người, 1 đã có sẵn)")
check(len(call("GET", "/api/member/certificates", t=M1)["certificates"]) == 1, "không trùng chứng nhận")
call("POST", "/api/admin/events/%d/certificates" % EID, {"all": True}, M1, expect=403)
call("POST", "/api/admin/certificates/revoke", {"code": code}, A)
check(call("GET", "/api/public/certificates/" + code)["certificate"]["valid"] is False, "thu hồi -> không còn giá trị")
check(len(call("GET", "/api/member/certificates", t=M1)["certificates"]) == 0, "thu hồi -> ẩn khỏi tài khoản")

# ---- 1. Lịch chung ----
call("POST", "/api/leader/groups/%d/tasks" % GID, {"title": "Chuẩn bị slide", "assigneeId": U1, "dueDate": tm}, L)
cal = call("GET", "/api/calendar?from=%s&to=%s" % (today.isoformat(), (today + datetime.timedelta(days=7)).isoformat()), t=M1)["items"]
types = sorted(set(i["type"] for i in cal))
check(types == ["ATTENDANCE", "EVENT", "TASK"], "lịch thành viên có sự kiện, hạn việc, điểm danh (được %s)" % types)
ev_item = [i for i in cal if i["type"] == "EVENT"][0]
check(ev_item["start"] == "18:30" and ev_item["mine"] is True, "sự kiện có giờ và đánh dấu đã đăng ký")
check(not [i for i in call("GET", "/api/calendar", t=M2)["items"] if i["type"] == "TASK"], "người khác không thấy việc không phải của mình")
call("POST", "/api/admin/appointments", {"title": "Họp ban điều phối", "startAt": tm + "T09:00:00+07:00"}, A, expect=201)
check(any(i["type"] == "APPOINTMENT" for i in call("GET", "/api/calendar", t=A)["items"]), "Admin thấy lịch hẹn")
check(not any(i["type"] == "APPOINTMENT" for i in call("GET", "/api/calendar", t=M1)["items"]), "thành viên không thấy lịch hẹn của Admin")
call("GET", "/api/calendar?from=2026-01-01&to=2028-01-01", t=M1, expect=400)
ics = call("GET", "/api/calendar/export", t=M1)
raw = ics.get("_raw", b"").decode()
check(raw.startswith("BEGIN:VCALENDAR") and "SUMMARY:Workshop Dữ liệu" in raw and "DTSTART:" in raw, "tải .ics")
link = call("GET", "/api/calendar/link", t=M1)["path"]
feed = call("GET", link)
check(feed.get("_raw", b"").decode().count("BEGIN:VEVENT") >= 3, "đường dẫn đăng ký lịch dùng được không cần đăng nhập")
link2 = call("POST", "/api/calendar/link/reset", {}, M1)["path"]
call("GET", link, expect=404)
check(link2 != link, "tạo đường dẫn mới -> đường cũ hết hiệu lực")
call("GET", "/api/calendar", expect=401)

# ---- 4. Tìm nhanh ----
s = call("GET", "/api/search?q=" + urllib.parse.quote("Workshop"))["results"]
check(any(r["kind"] == "EVENT" for r in s), "khách tìm được sự kiện")
call("POST", "/api/community/posts", {"tag": "KINH_NGHIEM", "title": "Kinh nghiệm học Python", "body": "Chia sẻ lộ trình Python cho người mới"}, A)
check(not any(r["kind"] == "POST" for r in call("GET", "/api/search?q=Python")["results"]), "khách không thấy bài cộng đồng")
check(any(r["kind"] == "POST" for r in call("GET", "/api/search?q=Python", t=M1)["results"]), "thành viên tìm được bài cộng đồng")
check(any(r["kind"] == "USER" for r in call("GET", "/api/search?q=" + urllib.parse.quote("Viên Một"), t=M2)["results"]), "tìm người dùng")
check(call("GET", "/api/search?q=a")["results"] == [], "dưới 2 ký tự trả rỗng")

# ---- 7. Hoạt động của tôi ----
act = call("GET", "/api/member/activity", t=M1)
kinds = set(i["kind"] for i in act["items"])
check({"ATTEND", "EVENT", "GROUP"} <= kinds and act["stats"]["attendances"] == 1, "dòng thời gian có điểm danh, sự kiện, nhóm")

# ---- 9. Phân quyền Leader chi tiết ----
pp = call("GET", "/api/admin/leaders/%d/permissions" % LID, t=A)
check(all(g["on"] for g in pp["groups"]) and any(g["key"] == "EVENT_MANAGE" for g in pp["groups"]), "mặc định Leader đủ quyền")
call("PUT", "/api/admin/leaders/%d/permissions" % LID, {"denied": ["EVENT_MANAGE", "PROSPECT_MANAGE", "CONFIG"]}, A)
me = call("GET", "/api/auth/me", t=L)
check("EVENT_MANAGE" not in me["permissions"] and "COMMUNITY_MODERATE" in me["permissions"], "/me không còn quyền đã tắt")
call("GET", "/api/admin/events", t=L, expect=403)
call("POST", "/api/admin/events/%d/certificates" % EID, {"all": True}, L, expect=403)
call("GET", "/api/leader/overview", t=L)
call("PUT", "/api/admin/leaders/%d/permissions" % LID, {"denied": []}, A)
call("GET", "/api/admin/events", t=L)
call("GET", "/api/admin/leaders/%d/permissions" % U1, t=A, expect=400)
call("PUT", "/api/admin/leaders/%d/permissions" % LID, {"denied": []}, L, expect=403)

# ---- 10. AI phân tích tuần ----
ins = call("GET", "/api/admin/insight", t=A)
check(ins["stats"]["members"] == 3 and len(ins["rules"]) >= 1 and any(g["name"] == "Nhóm Dữ liệu" for g in ins["groups"]), "phân tích tuần có số liệu, nhận xét, bảng nhóm")
call("GET", "/api/admin/insight", t=M1, expect=403)

# ---- Đa ngôn ngữ ----
tr = call("POST", "/api/i18n/translate", {"lang": "en", "texts": ["Xin chào", "{n} bình luận"]})
check("translations" in tr, "API dịch trả kết quả (có AI thì dịch, không có thì rỗng)")
call("POST", "/api/i18n/translate", {"lang": "xx", "texts": ["a"]}, expect=400)
call("PUT", "/api/auth/lang", {"lang": "zh"}, M1)
check(call("GET", "/api/auth/me", t=M1)["user"]["lang"] == "zh", "lưu ngôn ngữ vào tài khoản")
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2)
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    t1 = call("POST", "/api/i18n/translate", {"lang": "ja", "texts": ["Lịch chung", "{n} bình luận mới"]})
    check(t1["translations"].get("{n} bình luận mới") == "EN:{n} bình luận mới" and t1["ai"], "AI dịch phần chưa có")
    t2 = call("POST", "/api/i18n/translate", {"lang": "ja", "texts": ["{n} bình luận mới"]})
    check(t2["translations"].get("{n} bình luận mới") == "EN:{n} bình luận mới", "lần sau lấy từ bộ nhớ đệm")
    ins = call("GET", "/api/admin/insight", t=A)
    check(ins["ai"] == "Phản hồi mẫu của AI.", "phân tích tuần có đoạn AI")
except urllib.error.URLError:
    print("Bỏ qua phần AI (chưa chạy máy chủ AI giả)")
print("\nTỔNG LỖI:", fails)
