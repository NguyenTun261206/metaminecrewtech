"""Kiểm tra v12.1: thành viên tự đăng dự án, Admin/Leader duyệt, bản sửa chờ duyệt, trưởng dự án quản lý bảng việc. Database trống, không bật email."""
import json, sys, urllib.request, urllib.error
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
    print("OK  " if ok else "FAIL", m, p[:80], s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct and raw else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
def reg(u, name):
    return call("POST", "/api/auth/register", {"fullName": name, "username": u, "email": u + "@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
M1 = reg("tv_duan", "Trần Dự Án"); M2 = reg("tv_khac", "Lê Khác")
call("POST", "/api/admin/users", {"fullName": "Leader Ba", "username": "leader3", "email": "leader3@sv.edu.vn", "role": "LEADER", "password": "Leader12345"}, A, expect=201)
L = call("POST", "/api/auth/login", {"username": "leader3", "password": "Leader12345"})["token"]

body = {"title": "Ứng dụng tìm phòng học", "category": "cong-nghe", "year": 2026, "status": "DOING", "recruiting": True,
        "description": "Ứng dụng giúp sinh viên tìm phòng học trống trong trường theo thời gian thực.",
        "content": "Mục tiêu: giảm thời gian tìm phòng.", "links": [{"label": "GitHub", "url": "https://github.com/vidu/phong"}],
        "members": [{"memberName": "Lê Khác", "responsibility": "Thiết kế"}, {"memberName": "Trần Dự Án", "responsibility": "Trưởng nhóm, backend"}]}
call("POST", "/api/me/projects", dict(body, description="ngắn"), M1, expect=400)
call("POST", "/api/me/projects", dict(body, category="sai"), M1, expect=400)
r = call("POST", "/api/me/projects", body, M1, expect=201)
pid = r["id"]
check(r["status"] == "PENDING", "dự án thành viên đăng ở trạng thái chờ duyệt")
pub = call("GET", "/api/public/projects")["projects"]
check(all(p["id"] != pid for p in pub), "chưa duyệt thì chưa hiện công khai")
mine = call("GET", "/api/me/projects", t=M1)
own = mine["own"][0]
check(own["reviewStatus"] == "PENDING" and own["members"][0]["memberName"] == "Trần Dự Án" and own["members"][0]["responsibility"] == "Trưởng nhóm, backend", "người đăng đứng đầu danh sách, giữ vai trò đã ghi")
# Người khác không sửa được
call("PUT", "/api/me/projects/%d" % pid, {"title": "Chiếm quyền"}, M2, expect=404)
# Thành viên thường không duyệt được, Leader duyệt được
call("GET", "/api/admin/projects/review", t=M1, expect=403)
items = call("GET", "/api/admin/projects/review", t=L)["items"]
check(any(x["id"] == pid for x in items), "Leader thấy dự án chờ duyệt")
call("POST", "/api/admin/projects/%d/review" % pid, {"action": "reject"}, L, expect=400)   # thiếu góp ý
call("POST", "/api/admin/projects/%d/review" % pid, {"action": "reject", "note": "Thêm ảnh minh họa nhé"}, L)
check(call("GET", "/api/me/projects", t=M1)["own"][0]["reviewStatus"] == "REJECTED", "bị trả lại kèm góp ý")
call("PUT", "/api/me/projects/%d" % pid, dict(body, description=body["description"] + " Có ảnh mới."), M1)
check(call("GET", "/api/me/projects", t=M1)["own"][0]["reviewStatus"] == "PENDING", "sửa xong gửi duyệt lại")
call("POST", "/api/admin/projects/%d/review" % pid, {"action": "approve"}, L)
pub = call("GET", "/api/public/projects")["projects"]
p = [x for x in pub if x["id"] == pid]
check(p and p[0]["title"] == "Ứng dụng tìm phòng học", "duyệt xong hiện ở trang Dự án")
slug = call("GET", "/api/me/projects", t=M1)["own"][0]["slug"]
check(call("GET", "/api/public/projects/" + slug)["project"]["title"] == "Ứng dụng tìm phòng học", "trang chi tiết dự án mở được")
# Sửa dự án đã đăng → bản nháp, trang công khai giữ bản cũ
call("PUT", "/api/me/projects/%d" % pid, dict(body, title="Ứng dụng tìm phòng học 2.0"), M1)
check(call("GET", "/api/public/projects/" + slug)["project"]["title"] == "Ứng dụng tìm phòng học", "bản sửa chưa duyệt không đổi trang công khai")
check(call("GET", "/api/me/projects", t=M1)["own"][0]["hasDraft"] is True, "bản sửa lưu thành bản nháp chờ duyệt")
call("POST", "/api/admin/projects/%d/review" % pid, {"action": "approve"}, A)
check(call("GET", "/api/public/projects/" + slug)["project"]["title"] == "Ứng dụng tìm phòng học 2.0", "duyệt bản sửa → trang công khai cập nhật")
call("DELETE", "/api/me/projects/%d" % pid, t=M1, expect=400)   # đã đăng thì không tự xóa
# Trưởng dự án quản lý bảng việc + người xin tham gia
call("POST", "/api/admin/projects/%d/tasks" % pid, {"title": "Vẽ sơ đồ phòng", "isMilestone": True}, M1, expect=201)
call("POST", "/api/admin/projects/%d/tasks" % pid, {"title": "Không phải của tôi"}, M2, expect=403)
call("POST", "/api/projects/%d/join" % pid, {"message": "Mình muốn làm frontend"}, M2, expect=(200, 201))
jr = call("GET", "/api/admin/projects/%d/join-requests" % pid, t=M1)["requests"]
call("POST", "/api/admin/join-requests/%d" % jr[0]["id"], {"accept": True, "responsibility": "Frontend"}, M1)
# Rút dự án chưa duyệt
r2 = call("POST", "/api/me/projects", dict(body, title="Dự án nháp thử"), M1, expect=201)
call("DELETE", "/api/me/projects/%d" % r2["id"], t=M1)
check(all(x["id"] != r2["id"] for x in call("GET", "/api/me/projects", t=M1)["own"]), "rút được dự án chưa duyệt")
# Giới hạn 3 dự án chờ duyệt
for i in range(3): call("POST", "/api/me/projects", dict(body, title="Dự án chờ %d" % i), M2, expect=201)
call("POST", "/api/me/projects", dict(body, title="Dự án thứ tư"), M2, expect=400)
# Admin đăng thẳng không cần duyệt
ra = call("POST", "/api/me/projects", dict(body, title="Dự án của Admin"), A, expect=201)
check(ra["status"] == "APPROVED", "Admin đăng không cần chờ duyệt")
# Bộ lọc nội dung
rf = call("POST", "/api/me/projects", dict(body, title="Kiếm tiền nhanh", description="Nhận chuyển khoản đầu tư lãi 30% mỗi ngày, cá độ bóng đá uy tín, liên hệ ngay."), A, expect=201)
check(rf["status"] == "PENDING", "nội dung có dấu hiệu lừa đảo bị giữ lại kể cả Admin")

# ---- v12.2: Leader tự lên trang Giới thiệu ----
def pubnames():
    d = call("GET", "/api/public/members")
    return [m["fullName"] for m in d.get("members", d.get("items", []))]
check("Leader Ba" in pubnames(), "Leader mới phân quyền tự có hồ sơ trên trang Giới thiệu")
call("POST", "/api/me/profile-request", {"fullName": "Leader Ba", "position": "Leader nhóm Dữ liệu", "school": "neu", "experiences": "Làm dự án A\nLàm dự án B"}, L)
d = call("GET", "/api/public/members")
lb = [m for m in d.get("members", d.get("items", [])) if m["fullName"] == "Leader Ba"][0]
check(lb["position"] == "Leader nhóm Dữ liệu" and lb["school"] == "Đại học Kinh Tế Quốc Dân" and len(lb["experiences"]) == 2, "Leader sửa hồ sơ là hiện ngay, trường được chuẩn hóa")
r = call("POST", "/api/me/profile-request", {"fullName": "Lê Khác"}, M2)
check(not r.get("published") and "Lê Khác" not in pubnames(), "thành viên thường vẫn phải chờ duyệt")
lid = [x for x in call("GET", "/api/admin/leaders", t=A)["leaders"] if x["username"] == "leader3"][0]["id"]
call("POST", "/api/admin/users/%d/demote" % lid, {}, A)
check("Leader Ba" not in pubnames(), "hạ quyền Leader → ẩn khỏi trang Giới thiệu")
print("TỔNG LỖI:", fails)
