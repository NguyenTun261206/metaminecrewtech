"""
Chuyển 11 màn HTML xuất từ Google Stitch (design/stitch/*.html) thành frontend chạy thật (frontend/).
- Dùng chung tailwind-config.js, header, footer, sidebar quản trị.
- Sửa toàn bộ liên kết sang trang thật.
- Gắn id cho vùng dữ liệu động để JavaScript đổ dữ liệu từ backend.
Chạy lại: python design/build_frontend.py  (ghi đè các file .html trong frontend/, kể cả 19 trang quản trị)
"""
import os
import re

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "design", "stitch")
OUT = os.path.join(ROOT, "frontend")
HERE = os.path.dirname(os.path.abspath(__file__))

PUBLIC = {
    "TrangChu.html": ("index.html", "trang-chu"),
    "GioiThieu.html": ("gioi-thieu.html", "gioi-thieu"),
    "DuAn.html": ("du-an.html", "du-an"),
    "BaiBao.html": ("bai-bao.html", "bai-bao"),
    "LienHe.html": ("lien-he.html", "lien-he"),
    "DangKy.html": ("dang-ky.html", "dang-ky"),
    "DangNhap.html": ("dang-nhap.html", "dang-nhap"),
}
ADMIN = {
    "AdminTongQuan.html": ("admin/index.html", "tong-quan"),
    "AdminThanhVien.html": ("admin/thanh-vien.html", "thanh-vien"),
    "AdminNoiDung.html": ("admin/noi-dung.html", "noi-dung"),
    "AdminHeThong.html": ("admin/he-thong.html", "he-thong"),
}

LINKS = {
    "#trang-chu": "index.html", "#gioi-thieu": "gioi-thieu.html", "#du-an": "du-an.html",
    "#bai-bao": "bai-bao.html", "#lien-he": "lien-he.html",
    "#huong-dan-dang-nhap": "dang-nhap.html", "#huong-dan-dang-ky": "dang-ky.html",
    "#thanh-vien": "gioi-thieu.html",
}


def read(name):
    with open(os.path.join(SRC, name), encoding="utf-8") as f:
        return f.read()


def find_block(html, start_pat, tag, from_idx=0):
    """Trả về (start, end) của phần tử bắt đầu bằng start_pat, tính cả thẻ con lồng nhau cùng tên."""
    s = html.find(start_pat, from_idx)
    if s < 0:
        raise ValueError("Không tìm thấy: " + start_pat[:80])
    depth = 0
    for m in re.finditer(r"<(/?)%s\b[^>]*>" % tag, html[s:]):
        depth += -1 if m.group(1) else 1
        if depth == 0:
            return s, s + m.end()
    raise ValueError("Thẻ không đóng: " + start_pat[:80])


def replace_block(html, start_pat, tag, new, from_pat=None):
    base = html.find(from_pat) if from_pat else 0
    s, e = find_block(html, start_pat, tag, base)
    return html[:s] + new + html[e:]


def set_inner(html, start_pat, tag, new_open, inner, from_pat=None):
    """Thay thẻ mở bằng new_open và toàn bộ nội dung bên trong bằng inner."""
    base = html.find(from_pat) if from_pat else 0
    s, e = find_block(html, start_pat, tag, base)
    return html[:s] + new_open + inner + "</%s>" % tag + html[e:]


def head(html, prefix, title=None):
    s = html.find('<script src="https://app-companion')
    if s < 0:
        s = html.find('<script src="https://cdn.tailwindcss.com')
    t = html.find('<script id="tailwind-config"')
    if s < 0 or t < 0 or t < s:
        raise ValueError("Không nhận diện được phần <head> của Stitch")
    e = html.find("</script>", t) + len("</script>")
    new = '<link rel="stylesheet" href="%sassets/css/tailwind.css">' % prefix
    html = html[:s] + new + html[e:]
    html = re.sub(r'<link href="https://app-companion[^"]*material-symbols-outlined\.css"[^>]*>',
                  '<link href="https://fonts.googleapis.com/css2?family=Material+Symbols+Outlined:wght,FILL@100..700,0..1&amp;display=block" rel="stylesheet">', html)
    html = html.replace("</head>", '  <link rel="stylesheet" href="%sassets/css/app.css">\n'
                                   '  <link rel="icon" href="%sassets/img/favicon-48.png" type="image/png">\n'
                                   '  <link rel="apple-touch-icon" href="%sassets/img/apple-touch-icon.png">\n</head>' % (prefix, prefix, prefix), 1)
    html = re.sub(r'\sdata-stitch-original-src="[^"]*"', "", html)
    html = re.sub(r'\sdata-stitch-cdn-(src|href)="[^"]*"', "", html)
    return html


def scripts(html, prefix, page_js):
    s = html.rfind("<script>")
    e = html.find("</script>", s) + len("</script>")
    tags = "\n".join('  <script src="%sassets/js/%s"></script>' % (prefix, j)
                     for j in ["config.js", "api.js", "common.js"] + page_js)
    return html[:s] + tags.strip() + html[e:]


# ---------------------------------------------------------------- header / footer công khai
HOME = read("TrangChu.html")
H_START = '<header class="sticky top-0 z-30'
F_START = '<footer id="lien-he"'
_hs, _he = find_block(HOME, H_START, "header")
HEADER_TPL = HOME[_hs:_he]
_fs, _fe = find_block(HOME, F_START, "footer")
FOOTER_TPL = HOME[_fs:_fe].replace(' id="lien-he"', ' id="site-footer"', 1)
# v9: thêm đường dẫn Ứng tuyển, Mentor, Khóa học vào chân trang
FOOTER_TPL = FOOTER_TPL.replace('<span data-design-text-token="body-sm">Đăng ký vào cộng đồng</span></a></li>',
    '<span data-design-text-token="body-sm">Đăng ký vào cộng đồng</span></a></li>\n              <li><a href="ung-tuyen.html" class="font-body text-body-sm text-light-on-surface-variant hover:text-light-on-surface"><span data-design-text-token="body-sm">Ứng tuyển, xin xếp nhóm</span></a></li>', 1)

# v13: trang Cộng đồng trong số liệu
FOOTER_TPL = FOOTER_TPL.replace('<span data-design-text-token="body-sm">Bài báo liên quan đến thành viên</span></a></li>',
    '<span data-design-text-token="body-sm">Bài báo liên quan đến thành viên</span></a></li>\n              <li><a href="so-lieu.html" class="font-body text-body-sm text-light-on-surface-variant hover:text-light-on-surface"><span data-design-text-token="body-sm">Cộng đồng trong số liệu</span></a></li>'
    '\n              <li><a href="lo-trinh.html" class="font-body text-body-sm text-light-on-surface-variant hover:text-light-on-surface"><span data-design-text-token="body-sm">Lộ trình học</span></a></li>'
    '\n              <li><a href="co-gi-moi.html" class="font-body text-body-sm text-light-on-surface-variant hover:text-light-on-surface"><span data-design-text-token="body-sm">Có gì mới</span></a></li>'
    '\n              <li><a href="tinh-trang.html" class="font-body text-body-sm text-light-on-surface-variant hover:text-light-on-surface"><span data-design-text-token="body-sm">Tình trạng hệ thống</span></a></li>', 1)

DESK_ACTIVE = 'aria-current="page" class="font-label text-label-md text-light-primary border-b-2 border-light-primary py-1 whitespace-nowrap"'
DESK_IDLE = 'class="font-label text-label-md text-light-on-surface-variant hover:text-light-on-surface transition-colors duration-state-change py-1 whitespace-nowrap"'
MOB_ACTIVE = 'aria-current="page" class="px-gutter-sm py-2 rounded bg-light-surface-container-low font-label text-label-lg text-light-primary"'
MOB_IDLE = 'class="px-gutter-sm py-2 rounded font-label text-label-lg text-light-on-surface-variant hover:bg-light-surface-container-low"'


def fix_links(html):
    for k, v in LINKS.items():
        html = html.replace('href="%s"' % k, 'href="%s"' % v)
    return html


def public_header(active):
    h = fix_links(HEADER_TPL)
    h = h.replace(DESK_ACTIVE, DESK_IDLE).replace(MOB_ACTIVE, MOB_IDLE)
    # Thêm mục "Sự kiện" (trang công khai v2) sau "Bài Báo"
    bb_d = '<a href="bai-bao.html" %s>\n              <span data-design-text-token="label-md">Bài Báo</span>\n            </a>' % DESK_IDLE
    bb_m = '<a href="bai-bao.html" %s>\n              <span data-design-text-token="label-lg">Bài Báo</span>\n            </a>' % MOB_IDLE
    h = h.replace(bb_d, bb_d + '\n            <a href="su-kien.html" %s>\n              <span data-design-text-token="label-md">Sự kiện</span>\n            </a>' % DESK_IDLE, 1)
    h = h.replace(bb_m, bb_m + '\n            <a href="su-kien.html" %s>\n              <span data-design-text-token="label-lg">Sự kiện</span>\n            </a>' % MOB_IDLE, 1)
    sk_d = '<a href="su-kien.html" %s>\n              <span data-design-text-token="label-md">Sự kiện</span>\n            </a>' % DESK_IDLE
    sk_m = '<a href="su-kien.html" %s>\n              <span data-design-text-token="label-lg">Sự kiện</span>\n            </a>' % MOB_IDLE
    h = h.replace(sk_d, sk_d + '\n            <a href="cong-dong.html" %s>\n              <span data-design-text-token="label-md">Cộng đồng</span>\n            </a>' % DESK_IDLE, 1)
    h = h.replace(sk_m, sk_m + '\n            <a href="cong-dong.html" %s>\n              <span data-design-text-token="label-lg">Cộng đồng</span>\n            </a>' % MOB_IDLE, 1)
    if active == "cong-dong":
        h = h.replace('href="cong-dong.html" %s' % DESK_IDLE, 'href="cong-dong.html" %s' % DESK_ACTIVE, 1)
        h = h.replace('href="cong-dong.html" %s' % MOB_IDLE, 'href="cong-dong.html" %s' % MOB_ACTIVE, 1)
    if active == "su-kien":
        h = h.replace('href="su-kien.html" %s' % DESK_IDLE, 'href="su-kien.html" %s' % DESK_ACTIVE, 1)
        h = h.replace('href="su-kien.html" %s' % MOB_IDLE, 'href="su-kien.html" %s' % MOB_ACTIVE, 1)
    if active in ("trang-chu", "gioi-thieu", "du-an", "bai-bao", "lien-he"):
        target = LINKS["#" + active]
        h = h.replace('href="%s" %s' % (target, DESK_IDLE), 'href="%s" %s' % (target, DESK_ACTIVE), 1)
        h = h.replace('href="%s" %s' % (target, MOB_IDLE), 'href="%s" %s' % (target, MOB_ACTIVE), 1)
    # Nhóm nút tài khoản: JS đổi thành "Tài khoản / Đăng xuất" khi đã đăng nhập
    h = h.replace('<div class="hidden lg:flex items-center gap-gutter-sm shrink-0">',
                  '<div data-auth-slot="desktop" class="hidden lg:flex items-center gap-gutter-sm shrink-0">', 1)
    h = h.replace('<div class="pt-gutter-sm border-t border-light-outline-variant flex flex-col sm:flex-row gap-gutter-sm">',
                  '<div data-auth-slot="mobile" class="pt-gutter-sm border-t border-light-outline-variant flex flex-col sm:flex-row gap-gutter-sm">', 1)
    h = h.replace('title="Vị trí logo cộng đồng (đang hoàn thiện)"', 'title="Meta-mind-crew"')
    # Menu dồn sang phải, sát nhóm nút tài khoản; bên trái chỉ còn logo + tên
    h = h.replace('<nav aria-label="Điều hướng chính" class="hidden lg:flex items-center gap-gutter-md">',
                  '<nav aria-label="Điều hướng chính" class="hidden lg:flex items-center gap-gutter-sm xl:gap-gutter-md ml-auto mr-gutter-sm xl:mr-gutter-md">', 1)
    return h


def public_footer():
    f = fix_links(FOOTER_TPL)
    f = f.replace('<span data-design-text-token="body-sm">Email: lienhe@metamindcrew.vn</span>',
                  '<span data-design-text-token="body-sm">Email: <a data-contact="email-link" href="mailto:lienhe@metamindcrew.vn" class="hover:text-light-on-surface">lienhe@metamindcrew.vn</a></span>')
    f = f.replace("© 2026 Meta-mind-crew.", '© <span data-year>2026</span> Meta-mind-crew.')
    return f


def build_public(src, dst, key):
    html = read(src)
    html = head(html, "")
    s, e = find_block(html, H_START, "header")
    html = html[:s] + public_header(key) + html[e:]
    if F_START in html:
        s, e = find_block(html, F_START, "footer")
    else:
        s, e = find_block(html, '<footer class="bg-light-surface-container border-t border-light-outline-variant">', "footer")
    html = html[:s] + public_footer() + html[e:]
    html = html.replace('href="../trang-chu/TrangChu.html#huong-dan-dang-nhap"', 'href="dang-nhap.html"')
    html = html.replace('href="../trang-chu/TrangChu.html#huong-dan-dang-ky"', 'href="dang-ky.html"')
    for a, b in [("../trang-chu/TrangChu.html", "index.html"), ("../gioi-thieu/GioiThieu.html", "gioi-thieu.html"),
                 ("../du-an/DuAn.html", "du-an.html"), ("../bai-bao/BaiBao.html", "bai-bao.html"),
                 ("../lien-he/LienHe.html", "lien-he.html"), ("../dang-ky/DangKy.html", "dang-ky.html"),
                 ("../dang-nhap/DangNhap.html", "dang-nhap.html")]:
        html = html.replace('href="%s' % a, 'href="%s' % b)
    html = PAGE_FIX[key](html)
    html = scripts(html, "", ["pages/%s.js" % key, "chatbot.js"])
    html = html.replace("<body ", '<body data-page="%s" ' % key, 1)
    return html


LOADING = ('<p data-loading class="col-span-full font-body text-body-sm text-light-on-surface-variant">'
           'Đang tải dữ liệu…</p>')


HERO_IMG = re.compile(r'src="https://lh3\.googleusercontent\.com/[^"]*"(\s+alt="(?:Nhóm sinh viên|Đội ngũ Meta-mind-crew))')


HOME_COMMUNITY = """
      <!-- v3: hoạt động cộng đồng -->
      <section id="tu-cong-dong" aria-labelledby="tu-cong-dong-title" class="py-12 md:py-section border-t border-light-outline-variant bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <div class="flex flex-wrap items-end justify-between gap-gutter-md">
            <div class="flex flex-col gap-gutter-xs">
              <h2 id="tu-cong-dong-title" data-design-text-token="headline-lg" class="font-headline text-headline-lg-mobile md:text-headline-lg text-light-on-surface">Từ cộng đồng</h2>
              <p data-design-text-token="body-md" class="font-body text-body-md text-light-on-surface-variant max-w-prose">Kinh nghiệm, câu hỏi và cơ hội các thành viên vừa chia sẻ.</p>
            </div>
            <a href="cong-dong.html" class="inline-flex items-center gap-gutter-xs font-label text-label-lg text-light-primary hover:underline">Vào bảng tin<span class="material-symbols-outlined text-[18px]" aria-hidden="true">arrow_forward</span></a>
          </div>
          <div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg">
            <div class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">
              <h3 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Mới trên bảng tin</h3>
              <ul id="home-posts" class="flex flex-col"><li class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</li></ul>
            </div>
            <div class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">
              <div class="flex flex-wrap items-baseline justify-between gap-gutter-sm">
                <h3 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Đang sôi nổi ở Chat tổng</h3>
                <span id="home-online" class="font-label text-label-sm text-light-secondary"></span>
              </div>
              <ul id="home-channels" class="flex flex-col"><li class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</li></ul>
            </div>
          </div>
        </div>
      </section>
"""


def fix_home(h):
    h = fix_links(h)
    i = h.find('<main id="trang-chu"')
    j = h.find('</main>', i)
    h = h[:j] + HOME_COMMUNITY + '    ' + h[j:]
    h = HERO_IMG.sub(r'src="assets/img/hero-team.jpg"\1', h)
    h = h.replace('tabular-nums">14 trường</dd>', 'tabular-nums" id="stat-schools"><span data-num>–</span> trường</dd>')
    h = h.replace('tabular-nums">28 dự án</dd>', 'tabular-nums" id="stat-projects"><span data-num>–</span> dự án</dd>')
    h = h.replace('tabular-nums">160+ bạn</dd>', 'tabular-nums" id="stat-members"><span data-num>–</span> bạn</dd>')
    h = set_inner(h, '<div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-gutter-lg items-stretch">', "div",
                  '<div id="home-members" class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-gutter-lg items-stretch">',
                  LOADING, from_pat='<section id="thanh-vien"')
    # Nút trong thẻ hướng dẫn → chuyển trang
    i = h.find('id="huong-dan-dang-ky"')
    j = h.find('<button type="button"', i)
    h = h[:j] + '<button type="button" data-href="dang-ky.html"' + h[j + len('<button type="button"'):]
    i = h.find('id="huong-dan-dang-nhap"')
    j = h.find('<button type="button"', i)
    h = h[:j] + '<button type="button" data-href="dang-nhap.html"' + h[j + len('<button type="button"'):]
    return h


def fix_about(h):
    h = set_inner(h, '<div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-xl">', "div",
                  '<div id="profiles-list" class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-xl">',
                  LOADING, from_pat='<section id="thanh-vien-chu-chot"')
    h = h.replace('href="#du-an"', 'href="du-an.html"').replace('href="#bai-bao"', 'href="bai-bao.html"')
    h = h.replace('href="#thanh-vien-chu-chot" class', 'href="gioi-thieu.html" class')
    return h


def fix_projects(h):
    h = set_inner(h, '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-xl items-stretch">', "div",
                  '<div id="projects-list" class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-xl items-stretch">',
                  LOADING, from_pat='<section id="danh-sach-du-an"')
    h = h.replace(">4 dự án tiêu biểu đang vận hành<", ' id="projects-count">4 dự án tiêu biểu đang vận hành<')
    h = h.replace('href="#du-an"', 'href="du-an.html"').replace('href="#bai-bao"', 'href="bai-bao.html"')
    return h


def fix_articles(h):
    # nhóm nút lọc theo thành viên được sinh từ dữ liệu
    i = h.find('data-member-filter="all"')
    gs = h.rfind("<div", 0, i)
    s, e = find_block(h, h[gs:h.find(">", gs) + 1], "div", gs)
    open_tag = h[gs:h.find(">", gs) + 1]
    first_btn_s = h.find("<button", gs)
    first_btn_e = h.find("</button>", first_btn_s) + len("</button>")
    all_btn = h[first_btn_s:first_btn_e]
    h = h[:s] + open_tag.replace("<div", '<div id="member-filters"', 1) + all_btn + "</div>" + h[e:]
    h = set_inner(h, '<div id="articles-list"', "div", '<div id="articles-list" class="flex flex-col gap-gutter-lg">', LOADING)
    h = re.sub(r'>\s*5 bài viết ghi nhận hoạt động thành viên\s*<', ' id="articles-count">5 bài viết ghi nhận hoạt động thành viên<', h, count=1)
    h = h.replace('href="#du-an"', 'href="du-an.html"').replace('href="#bai-bao"', 'href="bai-bao.html"')
    return h


def fix_contact(h):
    h = h.replace('href="#du-an"', 'href="du-an.html"').replace('href="#bai-bao"', 'href="bai-bao.html"')
    h = h.replace('<a href="mailto:lienhe@metamindcrew.vn"', '<a data-contact="email-link" href="mailto:lienhe@metamindcrew.vn"')
    h = h.replace('<span data-design-text-token="body-md">lienhe@metamindcrew.vn</span>', '<span data-design-text-token="body-md" data-contact="email">lienhe@metamindcrew.vn</span>')
    h = h.replace('<a href="tel:0904821956"', '<a data-contact="tel-link" href="tel:0904821956"')
    h = h.replace('<span data-design-text-token="headline-md">0904 821 956</span>', '<span data-design-text-token="headline-md" data-contact="phone">0904 821 956</span>')
    h = h.replace("Phụ trách tiếp nhận: Nguyễn Minh Anh", 'Phụ trách tiếp nhận: <span data-contact="phoneOwner">Nguyễn Minh Anh</span>')
    h = re.sub(r'(<dd[^>]*>)(Thứ 2 – Thứ 7 • 08:30 – 20:00)</dd>', r'\1<span data-contact="hours">\2</span></dd>', h, count=1)
    h = h.replace('data-copy-text="0904821956"', 'data-copy-text="0904821956" data-contact="copy"')
    for sid, url, key in [("facebook-lien-he", "https://facebook.com", "facebook"), ("zalo-lien-he", "https://zalo.me", "zalo"),
                          ("telegram-lien-he", "https://t.me", "telegram"), ("tiktok-lien-he", "https://tiktok.com", "tiktok")]:
        i = h.find('id="%s"' % sid)
        j = h.find('<a href="%s"' % url, i)
        h = h[:j] + '<a data-contact="%s" href="%s"' % (key, url) + h[j + len('<a href="%s"' % url):]
    return h


def fix_register(h):
    h = h.replace('href="#auth-panel"', 'href="dang-ky.html"')
    h = h.replace('<a href="lien-he.html" class="text-light-secondary hover:underline">Điều khoản tham gia</a>',
                  '<a href="#dieu-khoan" data-terms class="text-light-secondary hover:underline">Điều khoản tham gia</a>')
    # v12: chọn trường từ danh mục (tránh gõ khác nhau thành 2 trường) + ngành học
    inp = ('w-full px-gutter-md py-2.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface '
           'placeholder:text-light-outline font-body text-body-md focus:border-light-primary focus:ring-1 focus:ring-light-primary focus:outline-none')
    lab = 'font-label text-label-md text-light-on-surface'
    i = h.find('id="reg-email"')
    j = h.find('</div>', i) + len('</div>')
    h = h[:j] + (
        '\n\n                  <!-- Trường & ngành (v12) -->'
        '\n                  <div class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-md">'
        '\n                    <div class="flex flex-col gap-1.5">'
        '\n                      <label for="reg-school" data-design-text-token="label-md" class="' + lab + '">Trường đang học</label>'
        '\n                      <input id="reg-school" name="school" type="text" autocomplete="off" data-school-picker placeholder="Gõ tên, mã hoặc viết tắt: NEU, Bách khoa…" class="' + inp + '">'
        '\n                    </div>'
        '\n                    <div class="flex flex-col gap-1.5">'
        '\n                      <label for="reg-major" data-design-text-token="label-md" class="' + lab + '">Ngành học</label>'
        '\n                      <input id="reg-major" name="major" type="text" placeholder="Ví dụ: Khoa học máy tính" class="' + inp + '">'
        '\n                    </div>'
        '\n                  </div>') + h[j:]
    # Nút Google thật (GIS) thay cho 2 nút tạm Google/GitHub
    i = h.find('<div class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">', h.find('<!-- Đăng ký hình thức khác -->'))
    if i > 0:
        depth, k = 0, i
        while True:
            a = h.find('<div', k); b = h.find('</div>', k)
            if a != -1 and a < b: depth += 1; k = a + 4
            else:
                depth -= 1; k = b + 6
                if depth == 0: break
        h = h[:i] + ('<div id="google-register" class="flex flex-col items-center gap-gutter-sm">'
                     '<div id="google-btn" class="flex justify-center min-h-[44px]"></div>'
                     '<p id="google-off" hidden class="font-body text-body-sm text-light-on-surface-variant text-center">Đăng ký bằng Google chưa được bật.</p></div>') + h[k:]
    return h


def fix_login(h):
    h = h.replace('href="#login-panel"', 'href="dang-nhap.html"')
    # v4: quên mật khẩu qua email + chỗ đặt nút Google (JS hiện khi Admin đã cấu hình)
    h = h.replace('<a href="lien-he.html" class="font-label text-label-sm text-light-secondary hover:underline">\n'
                  '                      <span data-design-text-token="label-sm">Quên mật khẩu?</span>',
                  '<a href="quen-mat-khau.html" class="font-label text-label-sm text-light-secondary hover:underline">\n'
                  '                      <span data-design-text-token="label-sm">Quên mật khẩu?</span>', 1)
    i = h.find('<!-- Button Đăng nhập -->')
    j = h.find('</button>', i) + len('</button>')
    h = h[:j] + (
        '\n                <div id="google-login" hidden class="flex flex-col gap-gutter-sm">'
        '\n                  <div class="flex items-center gap-gutter-sm"><span class="flex-1 border-t border-light-outline-variant"></span>'
        '<span class="font-label text-label-sm text-light-on-surface-variant">hoặc</span><span class="flex-1 border-t border-light-outline-variant"></span></div>'
        '\n                  <div id="google-btn" class="flex justify-center min-h-[44px]"></div>'
        '\n                </div>') + h[j:]
    return h


PAGE_FIX = {"trang-chu": fix_home, "gioi-thieu": fix_about, "du-an": fix_projects, "bai-bao": fix_articles,
            "lien-he": fix_contact, "dang-ky": fix_register, "dang-nhap": fix_login}


# ---------------------------------------------------------------- trang quản trị
ADMIN_LINKS = [("../trang-chu/TrangChu.html", "../index.html"), ("AdminTongQuan.html", "index.html"),
               ("../admin-tong-quan/AdminTongQuan.html", "index.html"),
               ("../admin-thanh-vien/AdminThanhVien.html", "thanh-vien.html"), ("AdminThanhVien.html", "thanh-vien.html"),
               ("../admin-noi-dung/AdminNoiDung.html", "noi-dung.html"), ("AdminNoiDung.html", "noi-dung.html"),
               ("../admin-he-thong/AdminHeThong.html", "he-thong.html"), ("AdminHeThong.html", "he-thong.html")]


def build_admin(src, dst, key):
    html = read(src)
    html = head(html, "../")
    for a, b in ADMIN_LINKS:
        html = html.replace('href="%s"' % a, 'href="%s"' % b)
    # Hồ sơ người đang đăng nhập ở chân sidebar
    i = html.find('aria-label="Điều hướng quản trị"')
    j = html.find('<img src="', i)
    k = html.find(">", j) + 1
    img = html[j:k]
    img2 = re.sub(r'src="[^"]*"', 'src="../assets/img/avatar.svg" data-me="avatar"', img)
    img2 = re.sub(r'alt="[^"]*"', 'alt=""', img2)
    html = html[:j] + img2 + html[k:]
    html = re.sub(r'(<span data-design-text-token="label-md" class="font-label text-label-md text-light-on-surface truncate")>Nguyễn Minh Anh<',
                  r'\1 data-me="name">Đang tải…<', html, count=1)
    html = re.sub(r'(<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant truncate")>Quản trị viên hệ thống<',
                  r'\1 data-me="role">&nbsp;<', html, count=1)
    # Thêm nút đăng xuất dưới "Xem trang công khai"
    pub = html.find('<span data-design-text-token="label-sm">Xem trang công khai</span>', i)
    end_a = html.find("</a>", pub) + 4
    html = html[:end_a] + ('\n          <button type="button" data-logout class="inline-flex items-center gap-gutter-xs font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">'
                           '<span class="material-symbols-outlined text-[16px]" aria-hidden="true">logout</span>'
                           '<span data-design-text-token="label-sm">Đăng xuất</span></button>') + html[end_a:]
    html = ADMIN_FIX[key](html)
    html = scripts(html, "../", ["admin-common.js", "admin/%s.js" % key])
    html = html.replace("<body ", '<body data-page="admin-%s" ' % key, 1)
    html = html.replace('<div class="min-h-screen flex', '<div id="admin-shell" class="min-h-screen flex', 1)
    return html


def fix_overview(h):
    h = h.replace('<button id="export-report-btn"', '<button id="export-report-btn" data-admin-only')
    h = h.replace("Đã tổng hợp gói Báo cáo lãnh đạo kỳ tháng 12/2026 và lưu vào lịch sử hệ thống.", '<span id="report-toast-text">Đang tổng hợp…</span>')
    h = h.replace('tabular-nums">Cập nhật: 29/12/2026</span>', 'tabular-nums" id="updated-at">Cập nhật: …</span>')
    h = set_inner(h, '<div class="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-gutter-md items-stretch">', "div",
                  '<div id="kpi-cards" class="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-gutter-md items-stretch">', LOADING)
    h = h.replace('tabular-nums">Trung bình: 688/ngày</span>', 'tabular-nums" id="visits-avg">Trung bình: …</span>')
    h = set_inner(h, '<div class="grid grid-cols-7 gap-gutter-sm items-end h-44 pt-gutter-md">', "div",
                  '<div id="visits-chart" class="grid grid-cols-7 gap-gutter-sm items-end h-44 pt-gutter-md">', "")
    h = set_inner(h, '<div class="pt-gutter-md border-t border-light-outline-variant grid grid-cols-3 gap-gutter-md">', "div",
                  '<div id="top-pages" class="pt-gutter-md border-t border-light-outline-variant grid grid-cols-3 gap-gutter-md">', "")
    h = set_inner(h, '<ul class="flex flex-col gap-gutter-md flex-1">', "ul", '<ul id="reports-list" class="flex flex-col gap-gutter-md flex-1">', "")
    h = h.replace('text-light-primary">3 chưa đọc</span>', 'text-light-primary" id="unread-count">… chưa đọc</span>')
    h = set_inner(h, '<div class="flex flex-col gap-gutter-sm">', "div", '<div id="messages-list" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Tin nhắn gửi Admin</h2>")
    h = set_inner(h, '<ol class="flex flex-col gap-gutter-md">', "ol", '<ol id="appointments-list" class="flex flex-col gap-gutter-md">', "")
    h = h.replace('<span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">calendar_month</span>',
                  '<button type="button" id="add-appointment" data-admin-only title="Thêm lịch hẹn" aria-label="Thêm lịch hẹn" class="inline-flex items-center justify-center w-8 h-8 rounded border border-light-outline-variant hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">calendar_month</span></button>')
    return h


def fix_members_admin(h):
    h = h.replace('<button type="button" data-component-id="button-primary"', '<button type="button" id="add-member-btn" data-admin-only data-component-id="button-primary"', 1)
    h = h.replace('text-label-sm">2 hồ sơ chờ duyệt</span>', 'text-label-sm" id="nominations-count">… hồ sơ chờ duyệt</span>')
    h = set_inner(h, '<div class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md">', "div",
                  '<div id="nominations-list" class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md">', "")
    h = h.replace('<select aria-label="Lọc trạng thái tài khoản"', '<select id="member-status" aria-label="Lọc trạng thái tài khoản"')
    h = set_inner(h, '<tbody class="divide-y divide-light-outline-variant">', "tbody", '<tbody id="members-tbody" class="divide-y divide-light-outline-variant">', "")
    i = h.find("Quản lý Leader</h2>")
    j = h.find('<button type="button"', i)
    h = h[:j] + '<button type="button" id="add-leader-btn" data-admin-only' + h[j + len('<button type="button"'):]
    h = set_inner(h, '<tbody class="divide-y divide-light-outline-variant">', "tbody", '<tbody id="leaders-tbody" class="divide-y divide-light-outline-variant">', "",
                  from_pat="Quản lý Leader</h2>")
    # phân trang thành viên
    h = h.replace('<tbody id="members-tbody"', '<tbody id="members-tbody"', 1)
    return h


def fix_content_admin(h):
    h = h.replace('<button type="button" data-component-id="button-primary"', '<button type="button" id="add-event-btn" data-component-id="button-primary"', 1)
    h = h.replace('text-label-sm">2 chờ duyệt</span>', 'text-label-sm" id="pending-count">… chờ duyệt</span>')
    h = set_inner(h, '<div class="flex flex-col gap-gutter-sm">', "div", '<div id="pending-articles" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Duyệt bài báo</h2>")
    h = h.replace('text-light-secondary">3 sắp diễn ra</span>', 'text-light-secondary" id="events-count">… sắp diễn ra</span>')
    h = set_inner(h, '<div class="flex flex-col gap-gutter-sm">', "div", '<div id="events-list" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Quản lý sự kiện</h2>")
    h = h.replace('tabular-nums">3 ứng viên nổi bật</span>', 'tabular-nums" id="candidates-count">… ứng viên nổi bật</span>')
    h = set_inner(h, '<tbody class="divide-y divide-light-outline-variant">', "tbody", '<tbody id="candidates-tbody" class="divide-y divide-light-outline-variant">', "")
    h = set_inner(h, '<ul class="flex flex-col gap-gutter-sm">', "ul", '<ul id="data-checks" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Kiểm tra dữ liệu</h2>")
    i = h.find('<span data-design-text-token="label-md">Chạy kiểm tra toàn bộ dữ liệu</span>')
    j = h.rfind("<button", 0, i)
    h = h[:j] + h[j:].replace("<button", '<button id="run-data-check"', 1)
    h = h.replace('<span data-design-text-token="body-sm">AI đã phân tích dữ liệu và chuẩn bị bản xem trước 3 bản ghi hợp lệ.</span>',
                  '<span data-design-text-token="body-sm" id="ai-import-message"></span>')
    # vùng xem trước kết quả AI
    h = h.replace('<div id="ai-import-feedback"', '<div id="ai-import-preview" hidden class="flex flex-col gap-gutter-sm"></div>\n<div id="ai-import-feedback"', 1)
    return h


def fix_system_admin(h):
    h = h.replace('<span data-design-text-token="body-sm">Đã tạo bản sao lưu thủ công lúc 15:20 — 29/12/2026 thành công.</span>',
                  '<span data-design-text-token="body-sm" id="backup-toast-text"></span>')
    h = set_inner(h, '<div class="flex flex-col gap-gutter-sm">', "div", '<div id="ai-assistants" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Quản lý &amp; Kiểm tra trợ lý AI</h2>")
    i = h.find('<span data-design-text-token="label-md">Kiểm tra phản hồi trợ lý AI ngay</span>')
    j = h.rfind("<button", 0, i)
    h = h[:j] + h[j:].replace("<button", '<button id="ai-test-btn"', 1)
    h = h.replace('<div id="ai-assistants"', '<div id="ai-test-result" hidden role="status" class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm text-light-on-surface"></div>\n<div id="ai-assistants"', 1)
    h = h.replace("<option>Thân thiện, chuẩn mực sinh viên Việt Nam</option>", '<option value="Thân thiện, chuẩn mực sinh viên Việt Nam">Thân thiện, chuẩn mực sinh viên Việt Nam</option>')
    h = h.replace("<option>Ngắn gọn, tập trung kỹ thuật</option>", '<option value="Ngắn gọn, tập trung kỹ thuật">Ngắn gọn, tập trung kỹ thuật</option>')
    i = h.find('<span data-design-text-token="label-md">Lưu cấu hình AI</span>')
    j = h.rfind("<button", 0, i)
    h = h[:j] + h[j:].replace("<button", '<button id="save-ai-config"', 1)
    h = h.replace('<form class="flex flex-col gap-gutter-md">', '<form id="ai-config-form" class="flex flex-col gap-gutter-md">', 1)
    for key, text in [("registration_open", "Cho phép đăng ký thành viên mới"), ("app_sync", "Đồng bộ API phiên bản App"),
                      ("maintenance_mode", "Chế độ bảo trì hệ thống")]:
        i = h.find(">%s</span>" % text)
        j = h.find('<input type="checkbox"', i)
        h = h[:j] + '<input type="checkbox" data-setting="%s"' % key + h[j + len('<input type="checkbox"'):]
    h = set_inner(h, '<ul class="flex flex-col gap-gutter-sm">', "ul", '<ul id="backups-list" class="flex flex-col gap-gutter-sm">', "",
                  from_pat="Sao lưu và lịch sử</h2>")
    h = h.replace('font-mono text-mono-sm text-light-on-surface-variant">Hôm nay • 29/12/2026</span>',
                  'font-mono text-mono-sm text-light-on-surface-variant" id="logs-date">…</span>')
    h = set_inner(h, '<tbody class="divide-y divide-light-outline-variant">', "tbody", '<tbody id="logs-tbody" class="divide-y divide-light-outline-variant">', "")
    return h


ADMIN_FIX = {"tong-quan": fix_overview, "thanh-vien": fix_members_admin, "noi-dung": fix_content_admin, "he-thong": fix_system_admin}


def main():
    for src, (dst, key) in PUBLIC.items():
        write(dst, build_public(src, dst, key))
    # Trang công khai v2 dựng trên khung trang Giới thiệu: Sự kiện, Tài khoản của tôi
    import build_member
    base = build_public("GioiThieu.html", "gioi-thieu.html", "gioi-thieu")
    for name, html in build_member.build(base, public_header).items():
        write(name, html)
    # Trang quản trị: mỗi chức năng trong sơ đồ draw.io là một trang (xem build_admin.py)
    import build_admin as split
    stitch = {key: build_admin(src, dst, key) for src, (dst, key) in ADMIN.items()}
    for name, html in split.build(stitch).items():
        write("admin/" + name, html)
    # SEO: robots.txt + sitemap các trang tĩnh (trang dự án/thành viên có sitemap động ở backend /api/public/sitemap.xml)
    site = "https://metamindcrew.tech"
    static_pages = ["", "gioi-thieu.html", "du-an.html", "bai-bao.html", "su-kien.html", "lien-he.html", "ung-tuyen.html", "dang-ky.html", "so-lieu.html", "lo-trinh.html", "co-gi-moi.html", "tinh-trang.html"]
    write_raw("sitemap.xml", '<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n' +
              "".join("<url><loc>%s/%s</loc></url>\n" % (site, p) for p in static_pages) + "</urlset>\n")
    write_raw("robots.txt", "User-agent: *\nDisallow: /admin/\nDisallow: /tai-khoan.html\nSitemap: %s/sitemap.xml\n"
              "Sitemap: https://metamindcrew-api.onrender.com/api/public/sitemap.xml\n" % site)
    # Không gian Leader đã chuyển vào trang quản trị; giữ đường dẫn cũ bằng trang chuyển hướng
    write("khong-gian-leader.html", '<!DOCTYPE html><html lang="vi"><head><meta charset="UTF-8"><meta name="robots" content="noindex">'
          '<meta http-equiv="refresh" content="0; url=admin/khong-gian-leader.html"><title>Chuyển trang…</title></head>'
          '<body><a href="admin/khong-gian-leader.html">Mở Không gian Leader</a></body></html>')
    optimize()


# ---------------------------------------------------------------------------
# Tối ưu tốc độ tải (chạy sau khi đã dựng mọi trang)
#  1. Font biểu tượng Material Symbols: chỉ tải đúng những biểu tượng dự án dùng (icon_names),
#     1 mức đậm, thay vì cả bộ ~4.300 biểu tượng nhiều trục (nặng hàng MB).
#  2. Gộp 3 font chữ vào 1 yêu cầu, preconnect tới Google Fonts và máy chủ API.
#  3. Gắn ?v=<mã băm> vào CSS/JS để trình duyệt lưu lâu mà vẫn lấy bản mới khi có thay đổi.
# ---------------------------------------------------------------------------
API_ORIGIN = "https://metamindcrew-api.onrender.com"


def icon_set():
    import glob
    names = set(open(os.path.join(HERE, "material-symbols-names.txt"), encoding="utf-8").read().split())
    files = glob.glob(os.path.join(OUT, "**", "*.html"), recursive=True) + \
        [f for f in glob.glob(os.path.join(OUT, "assets", "js", "**", "*.js"), recursive=True) if os.sep + "vendor" + os.sep not in f]
    found = set()
    for f in files:
        t = open(f, encoding="utf-8").read()
        found.update(re.findall(r'material-symbols-outlined[^>]*>\s*([a-z0-9_]+)\s*<', t))
        found.update(m for m in re.findall(r"""['"]([a-z][a-z0-9_]{1,40})['"]""", t) if m in names)
    return sorted(found & names)


def optimize():
    import glob, hashlib
    icons = icon_set()
    fonts = ('  <link rel="preconnect" href="https://fonts.googleapis.com">\n'
             '  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>\n'
             '  <link rel="preconnect" href="%s" crossorigin>\n'
             '  <link href="https://fonts.googleapis.com/css2?family=Instrument+Sans:wght@600;700&amp;family=Plus+Jakarta+Sans:wght@400;500;600&amp;family=Source+Code+Pro:wght@600&amp;display=swap" rel="stylesheet">\n'
             '  <link href="https://fonts.googleapis.com/css2?family=Material+Symbols+Outlined:opsz,wght,FILL,GRAD@24,400,0..1,0&amp;icon_names=%s&amp;display=block" rel="stylesheet">') % (API_ORIGIN, ",".join(icons))
    ver = {}

    def v(path):
        if path not in ver:
            full = os.path.join(OUT, path)
            ver[path] = hashlib.sha1(open(full, "rb").read()).hexdigest()[:8] if os.path.exists(full) else None
        return ver[path]

    n = 0
    for f in glob.glob(os.path.join(OUT, "**", "*.html"), recursive=True):
        t = open(f, encoding="utf-8").read()
        if "fonts.googleapis.com/css2" not in t:
            continue
        t = re.sub(r'[ \t]*<link href="https://fonts\.googleapis\.com/css2\?[^"]*" rel="stylesheet">\n?', "", t)
        if 'rel="manifest"' not in t:
            t = t.replace('  <link rel="apple-touch-icon"', '  <link rel="manifest" href="/manifest.webmanifest">\n  <meta name="theme-color" content="#760009">\n'
                          '  <meta name="apple-mobile-web-app-capable" content="yes">\n  <meta name="apple-mobile-web-app-title" content="MMC">\n  <link rel="apple-touch-icon"', 1)
        t = t.replace('  <style>\n    .material-symbols-outlined', fonts + '\n  <style>\n    .material-symbols-outlined', 1) if '<style>\n    .material-symbols-outlined' in t \
            else t.replace("</head>", fonts + "\n</head>", 1)

        def bump(m):
            attr, pre, path = m.group(1), m.group(2), m.group(3)
            h = v(path)
            return '%s="%s%s%s"' % (attr, pre, path, ("?v=" + h) if h else "")
        t = re.sub(r'(src|href)="((?:\.\./)?)(assets/(?:css|js)/[^"?]+\.(?:css|js))"', bump, t)
        # Ảnh nhẹ hơn: logo 96px cho đầu trang, ảnh lớn trang chủ dạng WebP theo cỡ màn hình
        t = t.replace('assets/img/logo-mmc.webp" alt="" width="44" height="44"', 'assets/img/logo-mmc-96.webp" alt="" width="44" height="44"')
        t = t.replace('<img src="assets/img/hero-team.jpg"', '<img src="assets/img/hero-team-1024.webp" srcset="assets/img/hero-team-640.webp 640w, assets/img/hero-team-1024.webp 1024w, assets/img/hero-team-1280.webp 1280w" '
                      'sizes="(min-width: 1024px) 42vw, 100vw" width="1280" height="720" fetchpriority="high"')
        # Màn 1024–1279px: ẩn chữ "Meta-mind-crew" cạnh logo (logo vẫn còn) để menu không tràn ngang
        t = t.replace('<span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface whitespace-nowrap">Meta-mind-crew</span>\n          </a>',
                      '<span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface whitespace-nowrap lg:sr-only xl:not-sr-only">Meta-mind-crew</span>\n          </a>', 1)
        # Đầu trang 1024–1440px: nút đăng nhập/đăng ký chữ ngắn để không tràn ngang (thêm nút tìm, ngôn ngữ, chế độ tối)
        t = t.replace('<span data-design-text-token="label-md">Đăng nhập hệ thống</span>', '<span data-design-text-token="label-md"><span class="2xl:hidden">Đăng nhập</span><span class="hidden 2xl:inline">Đăng nhập hệ thống</span></span>')
        t = t.replace('<span data-design-text-token="label-md">Đăng ký vào cộng đồng</span>\n            </a>\n          </div>', '<span data-design-text-token="label-md"><span class="2xl:hidden">Đăng ký</span><span class="hidden 2xl:inline">Đăng ký vào cộng đồng</span></span>\n            </a>\n          </div>')
        # Khung chờ (skeleton) thay chữ "Đang tải dữ liệu…"; vẫn giữ chữ cho trình đọc màn hình
        t = re.sub(r'<p( data-loading)? class="([^"]*?)font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p>',
                   lambda m: '<div%s role="status" class="%smmc-skel"><span class="sr-only">Đang tải dữ liệu…</span><i></i><i></i><i></i><i></i></div>' % (m.group(1) or "", m.group(2)), t)
        open(f, "w", encoding="utf-8", newline="\n").write(t)
        n += 1
    # PWA: service worker (đổi phiên bản theo mã băm tài nguyên), trang ngoại tuyến
    import shutil
    swv = hashlib.sha1("".join(sorted("%s=%s" % kv for kv in ver.items() if kv[1])).encode()).hexdigest()[:10]
    sw = open(os.path.join(HERE, "pwa", "sw.js"), encoding="utf-8").read().replace("__VERSION__", swv)
    open(os.path.join(OUT, "sw.js"), "w", encoding="utf-8", newline="\n").write(sw)
    shutil.copyfile(os.path.join(HERE, "pwa", "offline.html"), os.path.join(OUT, "offline.html"))
    shutil.copyfile(os.path.join(HERE, "pwa", "404.html"), os.path.join(OUT, "404.html"))
    print("Tối ưu tải trang: %d trang, %d biểu tượng, service worker %s" % (n, len(icons), swv))


# Chạy trước khi vẽ trang: áp chế độ tối và ngôn ngữ đã chọn (tránh nháy màu)
BOOT = ("<script>try{var t=localStorage.getItem('mmc_theme');if(t==='dark'||(t==='auto'&&matchMedia('(prefers-color-scheme: dark)').matches))"
        "document.documentElement.classList.add('dark');var l=localStorage.getItem('mmc_lang');if(l&&l!=='vi'){document.documentElement.lang=l;"
        "document.documentElement.classList.add('mmc-translating')}}catch(e){}</script>")


SEO_DESC = ("Meta-mind-crew: cộng đồng sinh viên đa lĩnh vực kết nối liên trường, cùng làm dự án thực tế, "
            "chia sẻ kiến thức, mentor 1-1, thử thách và khóa học mini.")
DETAIL_PAGES = ("du-an-chi-tiet.html", "thanh-vien-chi-tiet.html", "portfolio.html")


LOGO_RE = re.compile(r'<span class="inline-flex items-center justify-center (w-\d+ h-\d+) rounded border border-dashed[^"]*"( title="Meta-mind-crew")?>M</span>')
LOGO_SIZE = {"w-8 h-8": "w-10 h-10", "w-9 h-9": "w-11 h-11"}


def put_logo(rel, html):
    """Thay ô chữ "M" tạm bằng logo thật của Meta-mind-crew."""
    prefix = "../" if rel.startswith("admin/") else ""
    def sub(m):
        size = LOGO_SIZE.get(m.group(1), m.group(1))
        return ('<img src="%sassets/img/logo-mmc.webp" alt="" width="44" height="44" decoding="async" '
                'class="%s rounded-full object-cover shrink-0 ring-1 ring-light-outline-variant bg-black">' % (prefix, size))
    return LOGO_RE.sub(sub, html)


def inject(rel, html):
    html = put_logo(rel, html)
    if "<head>" not in html or "mmc_theme" in html:
        return html
    if rel in DETAIL_PAGES:   # đường dẫn đẹp /du-an/<tên>: mọi đường dẫn tương đối tính từ gốc trang
        html = html.replace("<head>", '<head>\n  <base href="/">', 1)
    if not rel.startswith("admin/") and 'name="description"' not in html:
        t = re.search(r"<title>(.*?)</title>", html, re.S)
        title = t.group(1).strip() if t else "Meta-mind-crew"
        meta = ('<meta name="description" content="%s">\n  <meta property="og:type" content="website">\n  <meta property="og:site_name" content="Meta-mind-crew">\n'
                '  <meta property="og:title" content="%s">\n  <meta property="og:description" content="%s">\n  <meta property="og:image" content="assets/img/logo-mmc-512.jpg">\n  ') % (SEO_DESC, title, SEO_DESC)
        html = html.replace("<title>", meta + "<title>", 1)
    if rel.startswith("admin/"):
        html = html.replace("<head>", '<head>\n  <meta name="robots" content="noindex, nofollow">', 1)
    i = html.find('<link rel="stylesheet"')
    if i < 0:
        i = html.find("</head>")
    html = html[:i] + BOOT + "\n  " + html[i:]
    prefix = "../" if rel.startswith("admin/") else ""
    tag = '<script src="%sassets/js/common.js"></script>' % prefix
    if tag in html and "i18n.js" not in html:
        html = html.replace(tag, tag + '\n  <script src="%sassets/js/i18n.js"></script>' % prefix, 1)
    return html


def write_raw(rel, text):
    with open(os.path.join(OUT, rel), "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print("Đã tạo", rel)


def write(rel, html):
    html = inject(rel, html)
    path = os.path.join(OUT, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(html)
    print("Đã tạo", rel, len(html), "ký tự")


if __name__ == "__main__":
    main()
