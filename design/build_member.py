"""
Trang công khai v2 dựng trên khung trang "Giới thiệu" (header, footer, phông chữ, màu của thiết kế Stitch):
- su-kien.html   : Sự kiện sắp diễn ra / đã qua, đăng ký tham gia.
- tai-khoan.html : Khu vực thành viên "Tài khoản của tôi".
Được gọi từ build_frontend.py.
"""
import re

INTRO = '''      <section class="py-12 md:py-section border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-md">
          <div class="flex flex-wrap items-center gap-gutter-sm">
            <span data-component-id="badge-status" data-component-type="badge" data-component-variant="status" class="inline-flex items-center justify-center px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-low text-light-on-surface font-label text-label-sm">
              <span data-design-text-token="label-sm">%(badge)s</span>
            </span>
            <span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">%(sub)s</span>
          </div>
          <h1 data-design-text-token="display-lg" class="font-display text-display-lg-mobile md:text-display-lg text-light-on-surface max-w-3xl text-balance">%(h1)s</h1>
          <p data-design-text-token="body-lg" class="font-body text-body-lg text-light-on-surface-variant max-w-prose text-pretty">%(intro)s</p>
        </div>
      </section>'''

EVENTS_MAIN = INTRO % {
    "badge": "Lịch sinh hoạt cộng đồng", "sub": "Workshop • Talkshow • Ngày hội",
    "h1": "Sự kiện Meta-mind-crew",
    "intro": "Các buổi sinh hoạt, workshop và hoạt động kết nối liên trường. Thành viên đăng nhập để đăng ký tham gia chỉ với một lần bấm."} + '''
      <section class="py-12 md:py-section bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <div class="flex flex-wrap items-center justify-between gap-gutter-md">
            <div id="event-tabs" role="group" aria-label="Lọc sự kiện" class="flex flex-wrap gap-gutter-xs"></div>
            <span id="event-count" class="font-label text-label-sm text-light-on-surface-variant"></span>
          </div>
          <div id="events-list" class="grid grid-cols-1 md:grid-cols-2 gap-gutter-lg"><p data-loading class="col-span-full font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
        </div>
      </section>'''

ACCOUNT_MAIN = '''      <section class="py-10 md:py-12 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-center justify-between gap-gutter-md">
          <div class="flex items-center gap-gutter-md min-w-0">
            <img id="acc-avatar" src="assets/img/avatar.svg" alt="" class="w-16 h-16 rounded-full object-cover border border-light-outline-variant bg-light-surface-container shrink-0">
            <div class="flex flex-col min-w-0">
              <span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Tài khoản của tôi</span>
              <h1 id="acc-name" data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface truncate">Đang tải…</h1>
              <span id="acc-role" class="font-label text-label-md text-light-primary"></span>
            </div>
          </div>
          <div id="acc-actions" class="flex flex-wrap gap-gutter-sm"></div>
        </div>
      </section>
      <section class="py-10 md:py-12 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">
          <nav id="acc-tabs" aria-label="Mục tài khoản" class="lg:col-span-3 flex lg:flex-col gap-gutter-xs overflow-x-auto lg:overflow-visible lg:sticky lg:top-24 pb-1"></nav>
          <div id="acc-panel" class="lg:col-span-9 flex flex-col gap-gutter-lg min-w-0"><p data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
        </div>
      </section>'''

PAGES = {
    "su-kien.html": ("Sự kiện — Meta-mind-crew", "su-kien", EVENTS_MAIN, "su-kien"),
    "tai-khoan.html": ("Tài khoản của tôi — Meta-mind-crew", None, ACCOUNT_MAIN, "tai-khoan"),
}
from build_community import PAGES as _COMMUNITY_PAGES  # noqa: E402  (v3)
PAGES.update(_COMMUNITY_PAGES)


def _block(html, start, tag):
    s = html.find(start)
    depth = 0
    for m in re.finditer(r"<(/?)%s\b[^>]*>" % tag, html[s:]):
        depth += -1 if m.group(1) else 1
        if depth == 0:
            return s, s + m.end()
    raise ValueError(start)


def build(base, public_header):
    out = {}
    for name, (title, active, main, key) in PAGES.items():
        h = base
        h = re.sub(r"<title>.*?</title>", "<title>%s</title>" % title, h, count=1, flags=re.S)
        s, e = _block(h, '<header class="sticky top-0 z-30', "header")
        h = h[:s] + public_header(active or "") + h[e:]
        s, e = _block(h, '<main class="flex-1">', "main")
        h = h[:s] + '<main class="flex-1">\n' + main + '\n    </main>' + h[e:]
        h = h.replace('data-page="gioi-thieu"', 'data-page="%s"' % key, 1)
        h = h.replace('assets/js/pages/gioi-thieu.js', 'assets/js/pages/%s.js' % key)
        if key in ("tai-khoan", "chat", "khong-gian-leader", "quen-mat-khau", "xac-thuc-email"):
            h = h.replace("<head>", '<head>\n  <meta name="robots" content="noindex">', 1)
        out[name] = h
    return out
