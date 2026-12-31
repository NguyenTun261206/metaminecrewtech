"""Kiểm tra v12.3: trợ lý AI nâng cấp (tìm đúng dữ liệu, có nguồn, gợi ý câu hỏi, nhớ lượt trước, câu hỏi thường gặp, phản hồi).
Cần máy chủ AI giả fakeai/server.py ở cổng 9099 cho phần AI. Database trống."""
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
    print("OK  " if ok else "FAIL", m, p[:70], s, "" if ok else raw[:300])
    return json.loads(raw) if ct and "json" in ct and raw else {}
def check(c, label):
    global fails
    if not c: fails += 1
    print("OK  " if c else "FAIL", "kiểm tra:", label)
def ask(q, hist=None, t=None):
    return call("POST", "/api/assistant/ask", {"question": q, "history": hist or []}, t)

A = call("POST", "/api/auth/login", {"username": "admin", "password": "Admin12345"})["token"]
M = call("POST", "/api/auth/register", {"fullName": "Bạn Hỏi", "username": "ban_hoi", "email": "ban_hoi@sv.edu.vn", "password": "matkhau123", "confirmPassword": "matkhau123", "agree": True}, expect=201)["token"]
call("POST", "/api/me/projects", {"title": "Ứng dụng tìm phòng học", "category": "cong-nghe", "year": 2026, "description": "Ứng dụng giúp sinh viên tìm phòng học trống trong trường theo thời gian thực.",
                                  "members": [{"memberName": "Lê Thiết Kế", "responsibility": "Thiết kế giao diện"}]}, A, expect=201)

# ---- Không có AI: vẫn trả lời có ích ----
r = ask("có dự án nào về tìm phòng học không")
check(r["engine"] == "rules" and "Ứng dụng tìm phòng học" in r["answer"] and "du-an/" in r["answer"], "không AI: tìm đúng dự án, có liên kết")
check(any(s["title"] == "Ứng dụng tìm phòng học" for s in r["sources"]), "trả về nguồn")
check(len(r.get("suggestions", [])) >= 2, "có gợi ý câu hỏi tiếp")
check(all(s["kind"] != "Hướng dẫn" or "Sự kiện" not in s["title"] for s in r["sources"]), "không lẫn hướng dẫn không liên quan (chữ 'về' không bị hiểu là 'vé')")
r = ask("tôi quên mật khẩu thì làm sao")
check("Quên mật khẩu" in r["answer"] and "quen-mat-khau.html" in r["answer"], "sổ tay: quên mật khẩu")
r = ask("thời tiết hôm nay thế nào")
check("chưa tìm thấy" in r["answer"] and not r["sources"], "câu ngoài phạm vi: nói thật là chưa có, không bịa")
# Câu hỏi thường gặp do Admin soạn
call("POST", "/api/admin/assistant/faq", {"question": "Phí tham gia cộng đồng bao nhiêu?", "answer": "Tham gia Meta-mind-crew hoàn toàn miễn phí.", "keywords": "phí, học phí, mất tiền, miễn phí"}, M, expect=403)
call("POST", "/api/admin/assistant/faq", {"question": "Phí tham gia cộng đồng bao nhiêu?", "answer": "Tham gia Meta-mind-crew hoàn toàn miễn phí.", "keywords": "phí, học phí, mất tiền, miễn phí"}, A, expect=201)
r = ask("tham gia có mất tiền không?")
check("miễn phí" in r["answer"], "dùng câu hỏi thường gặp của Admin")
check(call("GET", "/api/admin/assistant/faq", t=A)["items"][0]["hits"] >= 1, "đếm số lần câu hỏi thường gặp được dùng")
# Phản hồi
call("POST", "/api/assistant/feedback", {"question": "thời tiết hôm nay thế nào", "answer": "…", "helpful": False, "engine": "rules"})
fb = call("GET", "/api/admin/assistant/feedback", t=A)
check(fb["items"] and fb["items"][0]["helpful"] is False and fb["stats"]["down"] >= 1, "Admin thấy phản hồi chưa tốt")
call("POST", "/api/admin/assistant/faq", {"question": "Thời tiết", "answer": "Trợ lý chỉ trả lời về cộng đồng.", "fromFeedback": fb["items"][0]["id"]}, A, expect=201)
check(not call("GET", "/api/admin/assistant/feedback", t=A)["items"], "thêm thành câu hỏi thường gặp → phản hồi được đánh dấu đã xử lý")
call("GET", "/api/admin/assistant/feedback", t=M, expect=403)

# ---- Có AI ----
try:
    urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:9099/chat/completions", data=b'{"messages":[{"content":"a"},{"content":"b"}]}', method="POST"), timeout=2)
    have_ai = True
except Exception:
    have_ai = False; print("Bỏ qua phần AI (chưa chạy máy chủ AI giả)")
if have_ai:
    call("POST", "/api/admin/ai/keys", {"provider": "CUSTOM", "apiKey": "sk-test-0123456789abcdef", "baseUrl": "http://127.0.0.1:9099", "model": "fake-model", "label": "AI giả"}, A, expect=201)
    r = ask("dự án tìm phòng học là gì")
    check(r["engine"] == "ai" and "thấy dự án" in r["answer"], "AI nhận đúng phần dữ liệu liên quan")
    check(len(r["suggestions"]) == 3, "AI trả gợi ý câu hỏi (cắt còn 3)")
    r = ask("còn ai làm thiết kế?", [{"role": "user", "text": "dự án tìm phòng học"}, {"role": "assistant", "text": "Có dự án Ứng dụng tìm phòng học."}])
    check("có lịch sử" in r["answer"] and "thấy dự án" in r["answer"], "câu hỏi nối tiếp: gửi kèm lượt trước và tìm theo câu trước")
    r = ask("tôi đã đăng ký sự kiện nào", t=M)
    check("thấy người hỏi" in r["answer"], "biết người đang hỏi khi đã đăng nhập")
    r = ask("tôi đã đăng ký sự kiện nào")
    check("thấy người hỏi" not in r["answer"], "khách không có thông tin cá nhân")
print("TỔNG LỖI:", fails)
