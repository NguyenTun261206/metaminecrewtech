"""
Tách trang quản trị theo sơ đồ chức năng (draw.io): MỖI CHỨC NĂNG MỘT TRANG.
- Khung trang (sidebar, thanh trên, phông chữ) lấy từ màn Stitch "Admin: Tổng quan".
- Các khối đã thiết kế trong Stitch (Quản lý thành viên, Duyệt bài báo, Cấu hình AI…) được tách nguyên khối sang trang riêng.
- Chức năng chưa có màn Stitch (Lượt truy cập, Báo cáo lãnh đạo, Kiểm tra trợ lý AI…) dựng theo cùng kiểu thẻ.
Được gọi từ build_frontend.py (chạy: python design/build_frontend.py).
"""
import html as _html
import re

# (nhóm, [(file, tiêu đề, icon, nhóm quyền cần (cách nhau bởi dấu cách), script)])
GROUPS = [
    ("Tổng quan", [
        ("index.html", "Tổng quan", "dashboard", "ANALYTICS", "tong-quan"),
        ("luot-truy-cap.html", "Lượt truy cập", "monitoring", "ANALYTICS", "luot-truy-cap"),
        ("bao-cao.html", "Báo cáo lãnh đạo", "summarize", "LEADER_REPORT", "bao-cao"),
        ("tin-nhan.html", "Tin nhắn & lịch hẹn", "forum", "MESSAGE_MANAGE APPOINTMENT_MANAGE", "tin-nhan"),
    ]),
    ("Người dùng", [
        ("thanh-vien.html", "Quản lý thành viên", "group", "STAFF_VIEW", "thanh-vien"),
        ("leader.html", "Quản lý Leader", "verified_user", "STAFF_VIEW", "leader"),
        ("duyet-leader.html", "Duyệt Leader", "how_to_reg", "STAFF_VIEW", "duyet-leader"),
        ("ung-tuyen.html", "Đơn ứng tuyển", "assignment_ind", "STAFF_MANAGEMENT", "ung-tuyen"),
        ("gui-email.html", "Gửi email thành viên", "forward_to_inbox", "STAFF_MANAGEMENT", "gui-email"),
    ]),
    ("Nội dung & dữ liệu", [
        ("ho-so-cong-khai.html", "Hồ sơ công khai", "badge", "CONTENT_MANAGE PROFILE_REVIEW", "ho-so-cong-khai"),
        ("du-an.html", "Quản lý dự án", "workspaces", "CONTENT_MANAGE PROJECT_REVIEW", "du-an"),
        ("duyet-bai-bao.html", "Duyệt bài báo", "article", "ARTICLE_REVIEW", "duyet-bai-bao"),
        ("su-kien.html", "Quản lý sự kiện", "event", "EVENT_MANAGE", "su-kien"),
        ("quet-ve.html", "Quét vé QR tại cửa", "qr_code_scanner", "EVENT_MANAGE", "quet-ve"),
        ("su-kien-truc-tiep.html", "Sự kiện trực tiếp", "sensors", "EVENT_MANAGE", "su-kien-truc-tiep"),
        ("thi-sinh.html", "Thí sinh tiềm năng", "school", "PROSPECT_MANAGE", "thi-sinh"),
        ("kiem-tra-du-lieu.html", "Kiểm tra dữ liệu", "rule", "DATA_CHECK", "kiem-tra-du-lieu"),
        ("truong-hoc.html", "Danh mục trường", "account_balance", "DATA_CHECK", "truong-hoc"),
        ("nhap-lieu.html", "Nhập dữ liệu nhanh bằng AI", "upload_file", "IMPORT_DATA", "nhap-lieu"),
    ]),
    ("Trí tuệ nhân tạo", [
        ("ai-ollama.html", "AI trên máy chủ (Ollama)", "memory", "AI_CHECK", "ai-ollama"),
        ("quan-ly-ai.html", "Quản lý AI", "smart_toy", "AI_CONFIG", "quan-ly-ai"),
        ("cau-hinh-ai.html", "Cấu hình AI", "tune", "AI_CONFIG", "cau-hinh-ai"),
        ("kiem-tra-ai.html", "Kiểm tra trợ lý AI", "fact_check", "AI_CHECK", "kiem-tra-ai"),
    ]),
    ("Cộng đồng", [
        ("khong-gian-leader.html", "Không gian Leader & nhóm", "shield_person", "COMMUNITY_MODERATE", "khong-gian-leader"),
        ("cong-dong.html", "Bảng tin cộng đồng", "dynamic_feed", "COMMUNITY_MODERATE", "cong-dong"),
        ("chat.html", "Chat tổng", "chat", "COMMUNITY_MODERATE", "chat"),
        ("thu-vien.html", "Thư viện tài liệu", "menu_book", "COMMUNITY_MODERATE", "thu-vien"),
        ("mentor.html", "Mentor 1-1", "co_present", "COMMUNITY_MODERATE", "mentor"),
        ("thu-thach.html", "Thử thách", "emoji_events", "COMMUNITY_MODERATE", "thu-thach"),
        ("khoa-hoc.html", "Khóa học mini", "school", "COMMUNITY_MODERATE", "khoa-hoc"),
        ("lo-trinh.html", "Lộ trình học", "route", "PATH_MANAGE", "lo-trinh"),
        ("ke-hoach-nhom.html", "AI Planner cho nhóm", "event_note", "PLANNER_LEAD", "ke-hoach-nhom"),
        ("nhom-hoc.html", "Nhóm học tập", "groups", "COMMUNITY_MODERATE", "nhom-hoc"),
        ("y-tuong.html", "Ý tưởng cộng đồng", "lightbulb", "COMMUNITY_MODERATE CONTENT_MANAGE", "y-tuong"),
        ("viec-lam.html", "Việc làm & thực tập", "work", "JOB_MANAGE", "viec-lam"),
    ]),
    ("Ban điều phối", [
        ("noi-bo.html", "Bảng tin nội bộ & họp", "shield_person", "STAFF_BOARD", "noi-bo"),
        ("vang-lau.html", "Thành viên vắng lâu", "person_off", "STAFF_VIEW", "vang-lau"),
        ("ngan-sach.html", "Ngân sách thu chi", "account_balance_wallet", "FINANCE", "ngan-sach"),
        ("tai-san.html", "Tài sản & mượn đồ", "inventory_2", "ASSET_MANAGE", "tai-san"),
        ("doi-qua.html", "Điểm thưởng & đổi quà", "redeem", "REWARD_MANAGE", "doi-qua"),
    ]),
    ("Cá nhân", [
        ("thong-bao.html", "Thông báo", "notifications", "", "thong-bao"),
        ("ke-hoach.html", "Kế hoạch của tôi", "event_note", "", "ke-hoach"),
        ("lich.html", "Lịch chung", "calendar_month", "", "lich"),
        ("thong-ke.html", "Thống kê của tôi", "monitoring", "", "thong-ke"),
        ("diem-thuong.html", "Điểm thưởng", "redeem", "", "diem-thuong"),
    ]),
    ("Hệ thống", [
        ("dieu-khien.html", "Điều khiển hệ thống", "toggle_on", "CONFIG SITE_BANNER", "dieu-khien"),
        ("co-gi-moi.html", "Có gì mới", "new_releases", "CHANGELOG_MANAGE", "co-gi-moi"),
        ("trang-thai.html", "Sức khỏe hệ thống", "monitor_heart", "CONFIG", "trang-thai"),
        ("kiem-tra-trang.html", "Kiểm tra trợ năng & SEO", "speed", "CONFIG", "kiem-tra-trang"),
        ("sao-luu.html", "Sao lưu & lịch sử", "backup", "BACKUP REVISION_RESTORE", "sao-luu"),
        ("nhat-ky.html", "Nhật ký hệ thống", "receipt_long", "AUDIT_VIEW", "nhat-ky"),
        ("nhat-ky-thao-tac.html", "Nhật ký thao tác", "history", "AUDIT_VIEW", "nhat-ky"),
    ]),
]
PAGES = [p for _, items in GROUPS for p in items]

# v3: liên kết sang khu Cộng đồng công khai (không dựng trang quản trị riêng)
# Mở ở THẺ MỚI để không rời khỏi trang quản trị
COMMUNITY_LINKS = []   # mọi chức năng cộng đồng đã nằm trong trang quản trị

CARD = "p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md"
BTN_PRIMARY = ("inline-flex items-center justify-center gap-gutter-xs px-gutter-md h-10 rounded bg-light-primary text-light-on-primary "
               "font-label text-label-md transition-colors duration-state-change hover:bg-light-primary-container whitespace-nowrap shrink-0")
BTN_SECONDARY = ("inline-flex items-center justify-center gap-gutter-xs px-gutter-md h-10 rounded border border-light-outline-variant "
                 "bg-light-surface-container-lowest text-light-on-surface font-label text-label-md hover:bg-light-surface-container-low whitespace-nowrap shrink-0")


def esc(s):
    return _html.escape(s, quote=True)


def card(title, desc, inner, right="", label=None, extra=""):
    return ('<section aria-label="%s" class="%s%s">\n' % (esc(label or title), CARD, extra) +
            '  <div class="flex flex-wrap items-center justify-between gap-gutter-md pb-gutter-md border-b border-light-outline-variant">\n'
            '    <div class="flex flex-col gap-gutter-xs">\n'
            '      <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">%s</h2>\n'
            '      <p data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">%s</p>\n'
            '    </div>%s\n  </div>\n%s\n</section>' % (esc(title), esc(desc), right, inner))


def button(id_, icon, text, primary=True, attrs=""):
    return ('<button type="button" id="%s"%s class="%s"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">%s</span>'
            '<span data-design-text-token="label-md">%s</span></button>' % (id_, attrs, BTN_PRIMARY if primary else BTN_SECONDARY, icon, esc(text)))


def loading(id_, tag="div", cls="flex flex-col gap-gutter-sm"):
    return '<%s id="%s" class="%s"><p class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></%s>' % (tag, id_, cls, tag)


def table(tbody_id, headers):
    th = "".join('<th class="py-3 %s font-label text-label-sm%s">%s</th>' % (
        "pr-gutter-md" if i == 0 else "pl-gutter-md" if i == len(headers) - 1 else "px-gutter-md",
        " text-right" if (i == len(headers) - 1 and h.startswith(">")) else "", esc(h.lstrip(">"))) for i, h in enumerate(headers))
    return ('<div class="overflow-x-auto"><table class="w-full text-left border-collapse"><thead><tr class="border-b border-light-outline-variant text-light-on-surface-variant">'
            + th + '</tr></thead><tbody id="%s" class="divide-y divide-light-outline-variant"></tbody></table></div>' % tbody_id)


# ------------------------------------------------------------------ điều hướng
def nav_desktop(current):
    out = ['<nav aria-label="Điều hướng quản trị" class="flex flex-col gap-gutter-md">']
    for group, items in GROUPS:
        out.append('<div class="flex flex-col gap-0.5" data-nav-group>')
        out.append('<span class="px-gutter-sm pb-1 font-label text-label-sm uppercase tracking-wide text-light-outline">%s</span>' % esc(group))
        for f, title, icon, perm, _ in items:
            on = f == current
            cls = ("flex items-center gap-gutter-sm px-gutter-sm py-2 rounded border font-label text-label-md transition-colors duration-state-change " +
                   ("border-light-outline-variant bg-light-surface-container-lowest text-light-primary" if on
                    else "border-transparent text-light-on-surface-variant hover:bg-light-surface-container hover:text-light-on-surface"))
            out.append('<a href="%s"%s data-perm="%s" class="%s"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">%s</span>'
                       '<span data-design-text-token="label-md">%s</span></a>' % (f, ' aria-current="page"' if on else "", perm, cls, icon, esc(title)))
        out.append('</div>')
    out.append('<div class="flex flex-col gap-0.5" data-nav-group><span class="px-gutter-sm pb-1 font-label text-label-sm uppercase tracking-wide text-light-outline">Khác</span>')
    for f, title, icon, perm in COMMUNITY_LINKS:
        out.append('<a href="%s" target="_blank" rel="noopener" data-perm="%s" class="flex items-center gap-gutter-sm px-gutter-sm py-2 rounded border border-transparent font-label text-label-md text-light-on-surface-variant hover:bg-light-surface-container hover:text-light-on-surface">'
                   '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">%s</span><span data-design-text-token="label-md" class="flex-1">%s</span>'
                   '<span class="material-symbols-outlined text-[16px] text-light-outline" aria-hidden="true">open_in_new</span><span class="sr-only">(mở thẻ mới)</span></a>' % (f, perm, icon, esc(title)))
    out.append('<a href="../index.html" target="_blank" rel="noopener" class="flex items-center gap-gutter-sm px-gutter-sm py-2 rounded border border-transparent font-label text-label-md text-light-on-surface-variant hover:bg-light-surface-container hover:text-light-on-surface">'
               '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">public</span><span data-design-text-token="label-md" class="flex-1">Trang công khai</span>'
               '<span class="material-symbols-outlined text-[16px] text-light-outline" aria-hidden="true">open_in_new</span><span class="sr-only">(mở thẻ mới)</span></a>')
    out.append('</div>')
    out.append('</nav>')
    return "\n".join(out)


def nav_mobile(current):
    out = ['<div id="mobile-nav-drawer" hidden class="lg:hidden border-t border-light-outline-variant px-gutter-md py-gutter-md bg-light-surface-container-low flex flex-col gap-gutter-sm max-h-[75vh] overflow-y-auto">']
    for group, items in GROUPS:
        out.append('<div class="flex flex-col gap-0.5" data-nav-group><span class="px-gutter-sm font-label text-label-sm uppercase tracking-wide text-light-outline">%s</span>' % esc(group))
        for f, title, icon, perm, _ in items:
            on = f == current
            out.append('<a href="%s"%s data-perm="%s" class="px-gutter-sm py-2 rounded font-label text-label-md %s"><span data-design-text-token="label-md">%s</span></a>' % (
                f, ' aria-current="page"' if on else "", perm,
                "bg-light-surface-container-lowest border border-light-outline-variant text-light-primary" if on else "text-light-on-surface-variant", esc(title)))
        out.append('</div>')
    out.append('<div class="flex flex-col gap-0.5" data-nav-group><span class="px-gutter-sm font-label text-label-sm uppercase tracking-wide text-light-outline">Khác</span>')
    for f, title, icon, perm in COMMUNITY_LINKS:
        out.append('<a href="%s" target="_blank" rel="noopener" data-perm="%s" class="px-gutter-sm py-2 rounded font-label text-label-md text-light-on-surface-variant"><span data-design-text-token="label-md">%s ↗</span></a>' % (f, perm, esc(title)))
    out.append('<a href="../index.html" target="_blank" rel="noopener" class="px-gutter-sm py-2 rounded font-label text-label-md text-light-on-surface-variant"><span data-design-text-token="label-md">Trang công khai ↗</span></a>')
    out.append('</div>')
    out.append('</div>')
    return "\n".join(out)


# ------------------------------------------------------------------ tiện ích cắt khối
def block(html, start, end_tag):
    s = html.find(start)
    if s < 0:
        raise ValueError("Không tìm thấy " + start[:60])
    depth = 0
    for m in re.finditer(r"<(/?)%s\b[^>]*>" % end_tag, html[s:]):
        depth += -1 if m.group(1) else 1
        if depth == 0:
            return s, s + m.end()
    raise ValueError("Thẻ không đóng " + start[:60])


def section_by_heading(html, heading):
    """Khối <section> chứa tiêu đề h2 = heading (lấy nguyên thiết kế Stitch)."""
    h = html.find('>%s</h2>' % heading)
    if h < 0:
        raise ValueError("Không có khối: " + heading)
    s = html.rfind("<section", 0, h)
    _, e = _block_at(html, s, "section")
    return html[s:e]


def _block_at(html, s, tag):
    depth = 0
    for m in re.finditer(r"<(/?)%s\b[^>]*>" % tag, html[s:]):
        depth += -1 if m.group(1) else 1
        if depth == 0:
            return s, s + m.end()
    raise ValueError("Thẻ không đóng")


def full_width(sec):
    """Bỏ lg:col-span-* (khối được đặt một mình trên trang riêng)."""
    return re.sub(r"\blg:col-span-\d+\s*", "", sec, count=1)


def header_button(html, id_):
    i = html.find('id="%s"' % id_)
    s = html.rfind("<button", 0, i)
    _, e = _block_at(html, s, "button")
    return html[s:e]


# ------------------------------------------------------------------ dựng trang
def frame(template, current, title, actions, main_inner, script):
    """Đổ nội dung vào khung trang Tổng quan (sidebar, thanh trên, script)."""
    h = template
    h = re.sub(r"<title>.*?</title>", "<title>Admin: %s — Meta-mind-crew</title>" % esc(title), h, count=1, flags=re.S)
    h = re.sub(r'data-page="admin-[\w-]+"', 'data-page="admin-%s"' % script, h, count=1)
    s, e = block(h, '<nav aria-label="Điều hướng quản trị"', "nav")
    h = h[:s] + nav_desktop(current) + h[e:]
    s, e = block(h, '<div id="mobile-nav-drawer"', "div")
    h = h[:s] + nav_mobile(current) + h[e:]
    h = re.sub(r'(<h1 [^>]*>).*?(</h1>)', lambda m: m.group(1) + esc(title) + m.group(2), h, count=1, flags=re.S)
    if current != "index.html":
        s, e = block(h, '<div class="flex items-center gap-gutter-sm shrink-0">', "div")
        h = h[:s] + '<div class="flex flex-wrap items-center justify-end gap-gutter-sm shrink-0">' + actions + '</div>' + h[e:]
        s, e = block(h, "<main ", "main")
        open_tag = h[s:h.find(">", s) + 1]
        h = h[:s] + open_tag + "\n" + main_inner + "\n</main>" + h[e:]
        h = h.replace('<script src="../assets/js/admin/tong-quan.js"></script>', '<script src="../assets/js/admin/%s.js"></script>' % script)
    # Ô tài khoản (ảnh, tên, quyền, menu thả xuống) ở góc phải thanh trên; bỏ khối tài khoản cuối sidebar
    i = h.find('<header class="sticky top-0')
    rs, re_ = block(h, h[h.find('<div', i):h.find('>', h.find('<div', i)) + 1], "div")   # hàng trên cùng của thanh trên
    k = re_ - len('</div>')
    h = h[:k] + '  <div data-account-menu="admin" class="shrink-0"></div>\n        ' + h[k:]
    hs = h.find('<header class="sticky top-0'); he = h.find('</header>', hs)
    seg = h[hs:he]
    seg = seg.replace('<div class="flex items-center gap-gutter-sm shrink-0">', '<div class="ml-auto flex items-center gap-gutter-sm shrink-0">', 1)
    seg = seg.replace('<div class="flex flex-wrap items-center justify-end gap-gutter-sm shrink-0">', '<div class="ml-auto flex flex-wrap items-center justify-end gap-gutter-sm shrink-0">', 1)
    h = h[:hs] + seg + h[he:]
    h = h.replace('<div class="px-gutter-md md:px-gutter-xl py-gutter-md flex items-center justify-between gap-gutter-md">',
                  '<div class="px-gutter-md md:px-gutter-xl py-gutter-md flex flex-wrap items-center justify-between gap-gutter-md">', 1)
    s2 = h.find('<!-- Sidebar Footer')
    if s2 >= 0:
        s3, e3 = block(h, '<div class="p-gutter-lg border-t border-light-outline-variant flex flex-col gap-gutter-md">', "div")
        h = h[:s2] + h[e3:]
    # Sidebar cuộn được khi nhiều mục
    h = h.replace('<aside class="hidden lg:flex w-64 shrink-0 flex-col justify-between',
                  '<aside class="hidden lg:flex w-64 xl:w-72 shrink-0 flex-col justify-between lg:sticky lg:top-0 lg:h-screen lg:overflow-y-auto', 1)
    return h


def build(stitch):
    """stitch: {'tong-quan': html, 'thanh-vien': html, 'noi-dung': html, 'he-thong': html} (đã qua build_frontend)."""
    tq, tv, nd, ht = stitch["tong-quan"], stitch["thanh-vien"], stitch["noi-dung"], stitch["he-thong"]
    pages = {}

    # ---- Tổng quan: giữ nguyên màn Stitch, chỉ thay điều hướng
    pages["index.html"] = frame(tq, "index.html", "Tổng quan", "", "", "tong-quan")

    pages["luot-truy-cap.html"] = (
        "Lượt truy cập", '<div id="visit-days" role="group" aria-label="Khoảng thời gian" class="flex flex-wrap gap-gutter-xs"></div>',
        '<div id="visit-kpi" class="grid grid-cols-2 xl:grid-cols-4 gap-gutter-md"><p class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>\n' +
        card("Lượt xem theo ngày", "Cột đậm là ngày cao hơn mức trung bình", '<div id="visit-chart" class="flex items-end gap-1 h-48 pt-gutter-md overflow-x-auto"></div>',
             '<span id="visit-avg" class="font-mono text-mono-sm text-light-primary tabular-nums"></span>') + "\n" +
        '<div class="grid grid-cols-1 lg:grid-cols-3 gap-gutter-lg items-stretch">' +
        card("Trang được xem", "Lượt xem từng trang công khai", loading("visit-pages")) +
        card("Nguồn truy cập", "Người truy cập đến từ đâu", loading("visit-sources")) +
        card("Thiết bị", "Điện thoại, máy tính bảng hay máy tính", loading("visit-devices")) + "</div>\n" +
        card("Giờ truy cập", "Phân bố lượt xem theo giờ trong ngày (giờ Việt Nam)", '<div id="visit-hours" class="flex items-end gap-0.5 h-32 overflow-x-auto"></div>'),
        "luot-truy-cap")

    pages["bao-cao.html"] = (
        "Báo cáo lãnh đạo",
        button("print-report-btn", "print", "In / Lưu PDF", False) + button("export-report-btn", "summarize", "Xuất báo cáo lãnh đạo", True, ' data-perm="REPORT_MANAGE"'),
        '<div id="report-toast" hidden role="status" class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm text-light-on-surface"></div>\n' +
        card("Phân tích tuần", "AI nhận xét 7 ngày qua: điểm nổi bật, nhóm đáng lo, việc nên làm tuần tới. Sáng thứ Hai tự gửi vào chuông của Admin.",
             loading("weekly-insight"), '<button type="button" id="insight-refresh" class="inline-flex items-center gap-1 px-gutter-sm h-10 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">refresh</span>Phân tích lại</button>') + "\n" +
        card("Báo cáo theo kỳ", "Chỉ số chính so với kỳ liền trước, phễu thí sinh, hoạt động Leader",
             loading("leader-report"), '<div id="report-days" role="group" aria-label="Độ dài kỳ" class="flex flex-wrap gap-gutter-xs"></div>') + "\n" +
        card("Gói báo cáo đã xuất", "Lịch sử các gói Báo cáo lãnh đạo, bấm trạng thái để chuyển Đang soạn → Sẵn sàng → Đã duyệt", loading("reports-list", "ul")),
        "bao-cao")

    msg = section_by_heading(tq, "Tin nhắn gửi Admin")
    pages["tin-nhan.html"] = (
        "Tin nhắn & lịch hẹn", "",
        msg.replace('id="messages-list"', 'id="messages-list" data-full'),
        "tin-nhan")

    # ---- Người dùng (khối Stitch "Thành viên & Leader" tách làm 3 trang)
    pages["thanh-vien.html"] = ("Quản lý thành viên", header_button(tv, "add-member-btn"), section_by_heading(tv, "Quản lý thành viên"), "thanh-vien")
    pages["leader.html"] = ("Quản lý Leader", "", section_by_heading(tv, "Quản lý Leader"), "leader")
    pages["duyet-leader.html"] = ("Duyệt Leader", "", section_by_heading(tv, "Duyệt đề xuất bổ nhiệm Leader"), "duyet-leader")

    # ---- Nội dung & dữ liệu (khối Stitch "Nội dung & Sự kiện" tách làm 5 trang)
    pages["ho-so-cong-khai.html"] = (
        "Hồ sơ công khai", button("add-profile-btn", "person_add", "Thêm hồ sơ", True, ' data-perm="CONTENT_MANAGE"'),
        card("Hồ sơ thành viên gửi chờ duyệt", "Thành viên tự sửa hồ sơ ở trang Tài khoản của tôi; duyệt xong mới hiện trên trang Giới thiệu",
             loading("profile-requests", "ul"), '<div id="request-tabs" role="group" aria-label="Trạng thái" class="flex flex-wrap gap-gutter-xs"></div>') + "\n" +
        card("Hồ sơ đang có", "Thành viên chủ chốt hiện ở Trang chủ và trang Giới thiệu. Kéo số thứ tự nhỏ lên trước.", loading("profiles-list", "ul")),
        "ho-so-cong-khai")
    pages["du-an.html"] = (
        "Quản lý dự án", button("add-project-btn", "add", "Thêm dự án"),
        '<div id="cho-duyet" class="flex flex-col gap-gutter-sm"></div>\n' + card("Dự án", "Dự án hiện ở trang Dự án công khai: ảnh, lĩnh vực, năm, Leader phụ trách và người tham gia", loading("projects-list", "ul"),
             '<div id="project-tabs" role="group" aria-label="Lọc" class="flex flex-wrap gap-gutter-xs"></div>'),
        "du-an")

    art = full_width(section_by_heading(nd, "Duyệt bài báo"))
    pages["duyet-bai-bao.html"] = ("Duyệt bài báo", "", art, "duyet-bai-bao")
    ev = full_width(section_by_heading(nd, "Quản lý sự kiện"))
    pages["su-kien.html"] = ("Quản lý sự kiện", header_button(nd, "add-event-btn"), ev, "su-kien")
    pages["thi-sinh.html"] = ("Thí sinh tiềm năng", "", section_by_heading(nd, "Thí sinh tiềm năng"), "thi-sinh")
    pages["kiem-tra-du-lieu.html"] = ("Kiểm tra dữ liệu", "", full_width(section_by_heading(nd, "Kiểm tra dữ liệu")), "kiem-tra-du-lieu")
    pages["nhap-lieu.html"] = ("Nhập dữ liệu nhanh bằng AI", "", full_width(section_by_heading(nd, "Nhập dữ liệu nhanh bằng AI")), "nhap-lieu")

    # ---- Trí tuệ nhân tạo
    ai = full_width(section_by_heading(ht, "Quản lý &amp; Kiểm tra trợ lý AI"))
    ai = ai.replace(">Quản lý &amp; Kiểm tra trợ lý AI</h2>", ">Trạng thái trợ lý AI</h2>")
    ai = re.sub(r'\s*<button id="ai-test-btn".*?</button>', "", ai, count=1, flags=re.S)
    ai = ai.replace("justify-between gap-gutter-md", "gap-gutter-md", 1)
    pages["quan-ly-ai.html"] = (
        "Quản lý AI", button("ai-test-btn", "network_check", "Thử tất cả khóa", False) + button("add-key-btn", "key", "Thêm khóa API"),
        ai + "\n" + card("Khóa API & mô hình", "Khóa được mã hóa trong cơ sở dữ liệu, chỉ hiện 4 ký tự đầu/cuối. Hệ thống dùng theo thứ tự ưu tiên và tự chuyển khóa khi lỗi.",
                         loading("ai-keys", "ul")) + "\n" +
        card("Lượt dùng AI 14 ngày", "Số lượt gọi, lỗi và độ trễ theo ngày, theo mô hình", loading("ai-usage")),
        "quan-ly-ai")
    cfg = full_width(section_by_heading(ht, "Cấu hình AI")).replace("justify-between gap-gutter-md", "gap-gutter-md", 1)
    pages["cau-hinh-ai.html"] = ("Cấu hình AI", "", cfg + "\n" +
        '<div class="grid grid-cols-1 xl:grid-cols-2 gap-gutter-lg">' +
        card("Câu hỏi thường gặp của trợ lý", "Câu trả lời chuẩn do ban điều phối soạn. Trợ lý ưu tiên dùng khi câu hỏi khớp, kể cả lúc AI đang lỗi.", loading("faq-list", "ul"),
             button("faq-new", "add", "Thêm câu hỏi")) +
        card("Phản hồi của người dùng", "Câu trả lời bị bấm 👎 trong 30 ngày. Thêm câu trả lời đúng thành câu hỏi thường gặp để trợ lý trả lời tốt hơn.", loading("fb-list", "ul")) +
        '</div>', "cau-hinh-ai")
    pages["kiem-tra-ai.html"] = (
        "Kiểm tra trợ lý AI", button("ai-check-run", "play_arrow", "Kiểm tra phản hồi trợ lý AI ngay"),
        '<div id="ai-check-status" role="status" class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm text-light-on-surface">Đang tải…</div>\n' +
        card("Kết quả kiểm tra gần nhất", "Câu sai xếp trên cùng kèm câu trả lời thật để biết cần sửa dữ liệu hay hướng dẫn gì", loading("ai-check-results")) + "\n" +
        card("Bộ câu hỏi chuẩn", "Trợ lý được hỏi lại các câu này khi bấm kiểm tra và tự động mỗi đêm. “a|b” nghĩa là có a hoặc b.",
             loading("ai-questions", "ul"), button("add-question-btn", "add", "Thêm câu hỏi", False, ' data-perm="AI_CONFIG"')) + "\n" +
        card("Lịch sử kiểm tra", "10 lượt kiểm tra gần nhất", loading("ai-check-history", "ul")),
        "kiem-tra-ai")

    # ---- Hệ thống
    ctl = full_width(section_by_heading(ht, "Điều khiển hệ thống"))
    pages["dieu-khien.html"] = ("Điều khiển hệ thống", "", ctl, "dieu-khien")
    bk = full_width(section_by_heading(ht, "Sao lưu và lịch sử"))
    toast = ('<div id="backup-toast" hidden role="status" class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm text-light-on-surface">'
             '<span data-design-text-token="body-sm" id="backup-toast-text"></span></div>')
    pages["sao-luu.html"] = ("Sao lưu & lịch sử", header_button(ht, "backup-now-btn"), toast + "\n" + bk, "sao-luu")
    logs = section_by_heading(ht, "Nhật ký hệ thống &amp; Nhật ký thao tác")
    pages["nhat-ky.html"] = (
        "Nhật ký hệ thống", "",
        logs.replace(">Nhật ký hệ thống &amp; Nhật ký thao tác</h2>", ">Nhật ký hệ thống</h2>")
            .replace("Ghi nhận mọi thay đổi quyền hạn, duyệt nội dung và sự kiện hệ thống", "Việc máy tự chạy và sự kiện bảo mật: đăng nhập, đăng nhập sai, tạm khóa, sao lưu tự động, kiểm tra AI ban đêm")
            .replace('<section ', '<section data-log-type="SYSTEM" ', 1),
        "nhat-ky")
    pages["nhat-ky-thao-tac.html"] = (
        "Nhật ký thao tác", "",
        logs.replace(">Nhật ký hệ thống &amp; Nhật ký thao tác</h2>", ">Nhật ký thao tác</h2>")
            .replace("Ghi nhận mọi thay đổi quyền hạn, duyệt nội dung và sự kiện hệ thống", "Ai đã làm gì: tạo, sửa, khóa tài khoản, duyệt nội dung, đổi cấu hình… kèm giá trị cũ → mới")
            .replace('<section ', '<section data-log-type="ACTION" ', 1),
        "nhat-ky")

    from build_community import leader_admin_main
    from build_community import admin_main
    pages["cong-dong.html"] = ("Bảng tin cộng đồng", "", admin_main("cong-dong"), "cong-dong")
    pages["chat.html"] = ("Chat tổng", "", admin_main("chat"), "chat")
    pages["thu-vien.html"] = ("Thư viện tài liệu", "", admin_main("thu-vien"), "thu-vien")
    pages["thong-bao.html"] = ("Thông báo", "", admin_main("thong-bao"), "thong-bao")
    pages["lich.html"] = ("Lịch chung", "", admin_main("lich"), "lich")
    for k, t in (("mentor", "Mentor 1-1"), ("thu-thach", "Thử thách"), ("khoa-hoc", "Khóa học mini"), ("nhom-hoc", "Nhóm học tập"), ("y-tuong", "Ý tưởng cộng đồng"), ("viec-lam", "Việc làm & thực tập"), ("thong-ke", "Thống kê của tôi"), ("diem-thuong", "Điểm thưởng & đổi quà"), ("ke-hoach", "Kế hoạch của tôi")):
        pages[k + ".html"] = (t, "", admin_main(k), k)
    pages["doi-qua.html"] = ("Điểm thưởng & đổi quà", button("points-adjust", "tune", "Cộng / trừ điểm", False) + button("reward-new", "add", "Thêm quà"),
        '<div id="dq-tabs" role="group" aria-label="Xem" class="flex flex-wrap gap-gutter-xs"></div>\n' + loading("doi-qua-app", "div", "flex flex-col gap-gutter-sm"), "doi-qua")
    pages["truong-hoc.html"] = ("Danh mục trường", button("school-normalize", "auto_fix_high", "Chuẩn hóa dữ liệu cũ", False) + button("school-new", "add", "Thêm trường"),
        loading("school-dups", "div", "flex flex-col gap-gutter-sm") + "\n" +
        card("Danh mục trường đại học, học viện, cao đẳng", "Tên gõ khác dấu, viết tắt (ĐH, CĐ, TP.HCM), mã trường (BKA) hay tên viết tắt (HUST, NEU) đều tự đưa về một tên. Tên lạ vào mục Chờ duyệt để bạn duyệt hoặc gộp.",
             '<div class="flex flex-wrap gap-gutter-sm items-end"><label class="flex flex-col gap-1 grow min-w-[200px]"><span class="font-label text-label-sm">Tìm</span>'
             '<input id="school-q" type="search" placeholder="Tên, mã, viết tắt…" class="h-10 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md"></label>'
             '<label class="flex flex-col gap-1"><span class="font-label text-label-sm">Tỉnh/thành</span><select id="school-province" class="h-10 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md"><option value="">Tất cả</option></select></label></div>'
             '<div id="school-tabs" role="group" aria-label="Trạng thái" class="flex flex-wrap gap-gutter-xs"></div>' + loading("school-list", "ul", "flex flex-col divide-y divide-light-outline-variant") +
             '<div id="school-pager" class="flex justify-between items-center gap-gutter-sm"></div>'), "truong-hoc")
    pages["gui-email.html"] = ("Gửi email thành viên", "",
        '<div class="grid grid-cols-1 lg:grid-cols-3 gap-gutter-lg">' +
        card("Soạn email", "Chỉ gửi tới email đã xác thực và người chưa tắt \"Email chung từ ban điều phối\". Mỗi người cũng nhận thông báo trên web.", loading("email-compose"), extra=" lg:col-span-2") +
        '<div class="flex flex-col gap-gutter-lg">' +
        card("Bản tin tuần", "Email tự tóm tắt dự án, sự kiện, bài nổi bật trong 7 ngày qua, gửi sáng thứ Hai.", loading("newsletter-box", "div", "flex flex-col gap-gutter-sm")) +
        card("Lịch sử gửi", "30 đợt gần nhất", loading("email-history", "ul", "flex flex-col gap-gutter-sm")) + '</div></div>', "gui-email")
    pages["kiem-tra-trang.html"] = ("Kiểm tra trợ năng & SEO", "", loading("kiem-tra-app", "div", "flex flex-col gap-gutter-md"), "kiem-tra-trang")
    pages["ung-tuyen.html"] = ("Đơn ứng tuyển", "",
        '<div id="app-tabs" role="group" aria-label="Trạng thái đơn" class="flex flex-wrap gap-gutter-xs"></div>\n' + loading("app-list", "ul"), "ung-tuyen")
    pages["trang-thai.html"] = ("Sức khỏe hệ thống",
        button("health-refresh", "refresh", "Kiểm tra lại", False),
        loading("health-warn") + "\n" + '<div id="health-kpis" class="grid grid-cols-2 md:grid-cols-4 gap-gutter-md"></div>\n' +
        '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg">' + card("Dung lượng database", "Neon gói miễn phí khoảng 500MB", loading("health-db")) +
        card("Dịch vụ kết nối", "AI, email, lưu ảnh ngoài, sao lưu", loading("health-svc")) + '</div>', "trang-thai")
    pages["ngan-sach.html"] = ("Ngân sách thu chi", button("budget-export", "download", "Xuất Excel", False) + button("budget-new", "add", "Ghi khoản thu chi"),
        loading("ngan-sach-app", "div", "flex flex-col gap-gutter-lg"), "ngan-sach")
    pages["tai-san.html"] = ("Tài sản & mượn đồ", button("asset-new", "add", "Thêm đồ dùng"),
        '<div id="ts-tabs" role="group" aria-label="Xem" class="flex flex-wrap gap-gutter-xs"></div>\n' + loading("tai-san-app", "div", "flex flex-col gap-gutter-sm"), "tai-san")
    pages["noi-bo.html"] = ("Bảng tin nội bộ & họp", button("meeting-new", "note_add", "Tạo biên bản họp"),
        loading("noi-bo-app", "div", "flex flex-col gap-gutter-md"), "noi-bo")
    pages["quet-ve.html"] = ("Quét vé QR tại cửa", "",
        '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Mở trang này trên điện thoại, bật camera và quét vé QR của người tham gia (vé ở Tài khoản › Sự kiện). Mỗi lượt quét tự điểm danh và cấp chứng nhận nếu sự kiện bật chứng nhận.</p>\n' +
        loading("quet-ve-app", "div", "flex flex-col gap-gutter-md"), "quet-ve")
    pages["su-kien-truc-tiep.html"] = ("Sự kiện trực tiếp", '<label class="flex items-center gap-gutter-xs font-label text-label-md text-light-on-surface-variant">Sự kiện <select id="live-event" class="h-10 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface max-w-[260px]"></select></label>',
        loading("live-app", "div", "flex flex-col gap-gutter-lg"), "su-kien-truc-tiep")
    pages["lo-trinh.html"] = ("Lộ trình học", button("path-new", "add", "Tạo lộ trình"), loading("path-admin", "div", "flex flex-col gap-gutter-md"), "lo-trinh")
    pages["ai-ollama.html"] = ("AI trên máy chủ (Ollama)", "",
        '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">AI chạy ngay trên máy chủ bằng Ollama: miễn phí, trả lời dần từng chữ, dữ liệu không gửi ra ngoài. Chọn model cho từng nhóm việc, tải model, cập nhật kiến thức cộng đồng cho trợ lý và xem thống kê.</p>\n' +
        loading("ai-ollama", "div", "flex flex-col gap-gutter-lg"), "ai-ollama")
    pages["ke-hoach-nhom.html"] = ("AI Planner cho nhóm", "",
        '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Nhập mục tiêu chung, AI chia việc theo kỹ năng từng người rồi giao vào bảng việc nhóm. Theo dõi tiến độ kế hoạch của thành viên (chỉ người bật chia sẻ). Admin xem những mục tiêu thành viên hay đặt mà web chưa có lộ trình.</p>\n' +
        loading("plan-lead", "div", "flex flex-col gap-gutter-lg"), "ke-hoach-nhom")
    pages["vang-lau.html"] = ("Thành viên vắng lâu", '<div id="days-chips" role="group" aria-label="Vắng bao lâu" class="flex flex-wrap gap-gutter-xs"></div>',
        '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Thành viên lâu không vào web. Gửi lời hỏi thăm: tin nhắn riêng trong Chat kèm thông báo, có sẵn nội dung gợi ý để sửa. Leader chỉ thấy thành viên nhóm mình và người chưa vào nhóm.</p>\n' +
        loading("vang-lau-app", "ul", "flex flex-col gap-gutter-sm"), "vang-lau")
    pages["co-gi-moi.html"] = ("Có gì mới", button("cl-new", "add", "Đăng tin mới"),
        '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Tin đăng ở đây hiện thành hộp "Có gì mới" cho mọi người khi mở web lần tới, và ở trang Có gì mới công khai. Tin "Chỉ ban điều phối" chỉ Admin, Leader thấy.</p>\n' +
        loading("cl-admin", "ul", "flex flex-col gap-gutter-sm"), "co-gi-moi")
    pages["khong-gian-leader.html"] = ("Không gian Leader & nhóm", '<div id="scope-chips" class="flex flex-wrap gap-gutter-xs"></div>', leader_admin_main(), "khong-gian-leader")

    out = {}
    for f, title, icon, perm, script in PAGES:
        v = pages[f]
        out[f] = v if isinstance(v, str) else frame(tq, f, v[0], v[1], v[2], v[3])
        if script in ("khong-gian-leader", "cong-dong", "chat", "thu-vien", "thong-bao", "lich", "mentor", "thu-thach", "khoa-hoc", "nhom-hoc", "y-tuong", "viec-lam", "thong-ke", "diem-thuong", "ke-hoach"):   # dùng chung mã với trang công khai
            out[f] = out[f].replace('<script src="../assets/js/admin/%s.js"></script>' % script, '<script src="../assets/js/pages/%s.js"></script>' % script)
        if script == "tong-quan":   # biểu đồ trực quan dưới trang Tổng quan
            out[f] = out[f].replace('<script src="../assets/js/admin/tong-quan.js"></script>', '<script src="../assets/js/admin/tong-quan.js"></script>\n  <script src="../assets/js/admin/bieu-do.js"></script>')
        if script in ("thanh-vien", "leader"):  # hộp thoại tài khoản dùng chung
            out[f] = out[f].replace('<script src="../assets/js/admin/%s.js"></script>' % script,
                                    '<script src="../assets/js/admin/tai-khoan.js"></script>\n  <script src="../assets/js/admin/%s.js"></script>' % script)
    # Hồ sơ cộng đồng (không có trên menu, mở khi bấm vào tên người)
    out["ho-so.html"] = frame(tq, "ho-so.html", "Hồ sơ thành viên", "", admin_main("ho-so"), "ho-so").replace(
        '<script src="../assets/js/admin/ho-so.js"></script>', '<script src="../assets/js/pages/ho-so.js"></script>')
    # Trang nhóm cũ -> chuyển hướng (giữ liên kết cũ)
    for old, new in (("noi-dung.html", "duyet-bai-bao.html"), ("he-thong.html", "dieu-khien.html")):
        out[old] = ('<!DOCTYPE html><html lang="vi"><head><meta charset="UTF-8"><meta http-equiv="refresh" content="0; url=%s">'
                    '<title>Chuyển trang…</title></head><body><a href="%s">Chuyển tới trang quản trị</a></body></html>' % (new, new))
    return out
