"""
v3: trang Cộng đồng (bảng tin chia sẻ kinh nghiệm), Chat tổng, Không gian Leader.
Dựng trên cùng khung trang của build_member.py (header, footer, phông chữ, màu Stitch).
"""

SUB_ITEMS = [("cong-dong", "cong-dong.html", "forum", "Bảng tin chia sẻ", False),
             ("chat", "chat.html", "chat", "Chat tổng", False),
             ("thu-vien", "thu-vien.html", "menu_book", "Thư viện tài liệu", False),
             ("khong-gian-leader", "admin/khong-gian-leader.html", "shield_person", "Không gian Leader", True)]


def subnav(active):
    items = []
    for key, href, icon, label, staff in SUB_ITEMS:
        on = key == active
        cls = ("border-light-outline-variant bg-light-surface-container-lowest text-light-primary" if on
               else "border-transparent text-light-on-surface-variant hover:bg-light-surface-container")
        items.append('<a href="%s"%s%s class="inline-flex items-center gap-gutter-xs px-gutter-md py-2 rounded border font-label text-label-md %s">'
                     '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">%s</span>%s'
                     '<span data-badge="%s" hidden class="ml-1 inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm"></span></a>'
                     % (href, ' aria-current="page"' if on else '', ' data-staff-only hidden' if staff else '', cls, icon, label, key))
    return ('      <nav aria-label="Khu cộng đồng" class="border-b border-light-outline-variant bg-light-surface-container-low">\n'
            '        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap gap-gutter-xs py-gutter-sm">'
            + "".join(items) + '</div>\n      </nav>')


INPUT = ("px-gutter-md py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md "
         "focus:border-light-primary focus:ring-1 focus:ring-light-primary focus:outline-none")
CARD = "p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"

COMMUNITY_MAIN = subnav("cong-dong") + """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-sm">
          <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Bảng tin cộng đồng</h1>
          <p data-design-text-token="body-lg" class="font-body text-body-lg text-light-on-surface-variant max-w-prose">Chia sẻ kinh nghiệm học tập, thực tập, dự án; hỏi đáp và tìm đồng đội. Nội dung vi phạm có thể bị báo cáo để Leader xử lý.</p>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">
          <div class="lg:col-span-8 flex flex-col gap-gutter-md min-w-0">
            <div id="composer"></div>
            <div class="flex flex-col gap-gutter-sm">
              <div id="tag-tabs" role="group" aria-label="Lọc theo chủ đề" class="flex flex-wrap gap-gutter-xs"></div>
              <div class="flex flex-wrap items-center gap-gutter-sm">
                <form id="search-form" role="search" class="flex-1 min-w-[200px]">
                  <label for="search-q" class="sr-only">Tìm bài viết</label>
                  <input id="search-q" type="search" placeholder="Tìm theo tiêu đề, nội dung…" class="w-full %(input)s">
                </form>
                <label for="view-select" class="sr-only">Hiển thị</label>
                <select id="view-select" class="%(input)s">
                  <option value="all">Mới nhất</option><option value="mine">Bài của tôi</option><option value="saved">Bài đã lưu</option>
                </select>
              </div>
            </div>
            <div id="feed" class="flex flex-col gap-gutter-md"><p data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
            <div id="feed-more" class="flex justify-center"></div>
          </div>
          <aside aria-label="Thông tin bên lề" class="lg:col-span-4 flex flex-col gap-gutter-md">
            <section class="%(card)s">
              <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Chủ đề</h2>
              <ul id="side-topics" class="flex flex-col"></ul>
            </section>
            <section class="%(card)s">
              <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Thành viên tích cực tuần</h2>
              <p class="font-body text-body-sm text-light-on-surface-variant">Tính theo lượt "Hữu ích" người khác bấm cho bài viết trong 7 ngày.</p>
              <ol id="side-top" class="flex flex-col"></ol>
            </section>
            <section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container flex flex-col gap-gutter-sm">
              <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Quy tắc cộng đồng</h2>
              <ul class="list-disc pl-5 font-body text-body-sm text-light-on-surface-variant flex flex-col gap-1">
                <li>Tôn trọng mọi người, góp ý trên tinh thần xây dựng.</li>
                <li>Không quảng cáo, không chia sẻ tài liệu vi phạm bản quyền.</li>
                <li>Không đăng thông tin cá nhân của người khác.</li>
                <li>Nội dung bị <span id="rep-threshold">3</span> người báo cáo sẽ tạm ẩn chờ Leader xem.</li>
                <li>Tài khoản mới (dưới 7 ngày) cần Leader duyệt bài trước khi hiện.</li>
              </ul>
            </section>
          </aside>
        </div>
      </section>""" % {"input": INPUT, "card": CARD}

CHAT_MAIN = subnav("chat") + """
      <section class="py-6 md:py-8 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-md">
          <div id="chat-guest" hidden></div>
          <div id="chat-app" class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">
            <aside aria-label="Kênh chat" class="lg:col-span-3 flex flex-col gap-gutter-md min-w-0">
              <section class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">
                <h2 class="px-gutter-xs font-label text-label-sm uppercase tracking-wide text-light-on-surface-variant">Kênh</h2>
                <ul id="chat-channels" class="flex lg:flex-col gap-gutter-xs overflow-x-auto lg:overflow-visible pb-1"></ul>
              </section>
              <section class="hidden lg:flex p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex-col gap-gutter-xs">
                <h2 class="px-gutter-xs font-label text-label-sm uppercase tracking-wide text-light-on-surface-variant">Đang online <span id="chat-online-count"></span></h2>
                <ul id="chat-online" class="flex flex-col gap-1 max-h-64 overflow-y-auto"></ul>
              </section>
            </aside>
            <div class="lg:col-span-9 min-w-0 rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col overflow-hidden">
              <div class="px-gutter-lg py-gutter-md border-b border-light-outline-variant flex flex-wrap items-baseline justify-between gap-gutter-sm">
                <div class="flex flex-col min-w-0">
                  <h1 id="chat-title" data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface">Chat tổng</h1>
                  <p id="chat-desc" class="font-body text-body-sm text-light-on-surface-variant"></p>
                </div>
                <span id="chat-hint" class="font-label text-label-sm text-light-on-surface-variant">Gõ <code class="font-mono">@tro-ly</code> + câu hỏi để hỏi trợ lý AI</span>
              </div>
              <div id="chat-log" aria-live="polite" aria-label="Tin nhắn" class="h-[58vh] min-h-[380px] overflow-y-auto px-gutter-md md:px-gutter-lg py-gutter-md flex flex-col gap-gutter-md"></div>
              <form id="chat-form" class="px-gutter-md md:px-gutter-lg py-gutter-md border-t border-light-outline-variant flex items-end gap-gutter-sm">
                <label for="chat-input" class="sr-only">Nhập tin nhắn</label>
                <textarea id="chat-input" rows="1" maxlength="2000" placeholder="Nhập tin nhắn… (Enter để gửi, Shift+Enter xuống dòng)" class="flex-1 min-w-0 resize-none max-h-40 %(input)s"></textarea>
                <button type="submit" class="inline-flex items-center justify-center gap-gutter-xs px-gutter-lg py-2.5 rounded bg-light-primary text-light-on-primary font-label text-label-lg hover:bg-light-primary-container disabled:opacity-50"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">send</span>Gửi</button>
              </form>
            </div>
          </div>
        </div>
      </section>""" % {"input": INPUT}

LEADER_MAIN = subnav("khong-gian-leader") + """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-end justify-between gap-gutter-md">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Không gian Leader</h1>
            <p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Bạn xử lý nội dung của thành viên trong nhóm mình phụ trách và thành viên chưa vào nhóm nào. Mọi thao tác được ghi vào Nhật ký thao tác.</p>
          </div>
          <div id="scope-chips" class="flex flex-wrap gap-gutter-xs"></div>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div id="leader-app" class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <div id="kpis" class="grid grid-cols-2 lg:grid-cols-5 gap-gutter-md"><p data-loading class="col-span-full font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
          <section class="%(card)s">
            <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Hàng chờ xử lý</h2>
            <div id="queue-tabs" role="group" aria-label="Loại việc" class="flex flex-wrap gap-gutter-xs"></div>
            <ul id="queue-list" class="flex flex-col gap-gutter-sm"></ul>
          </section>
          <section class="%(card)s">
            <div class="flex flex-wrap items-center justify-between gap-gutter-sm">
              <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Nhóm phụ trách</h2>
              <div class="flex flex-wrap items-center gap-gutter-xs">
                <label for="group-select" class="sr-only">Chọn nhóm</label>
                <select id="group-select" class="%(input)s"></select>
                <span id="group-actions" class="flex flex-wrap gap-gutter-xs"></span>
              </div>
            </div>
            <div id="group-body" class="flex flex-col gap-gutter-lg"></div>
          </section>
        </div>
      </section>""" % {"input": INPUT, "card": CARD}

def leader_admin_main():
    """Nội dung Không gian Leader đặt trong khung trang quản trị."""
    return ("""<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Bạn xử lý nội dung của thành viên trong nhóm mình phụ trách và thành viên chưa vào nhóm nào. Mọi thao tác được ghi vào Nhật ký thao tác.</p>
        <div id="leader-app" class="flex flex-col gap-gutter-lg">
          <div id="kpis" class="grid grid-cols-2 xl:grid-cols-5 gap-gutter-md"><p data-loading class="col-span-full font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
          <section class="%(card)s">
            <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Hàng chờ xử lý</h2>
            <div id="queue-tabs" role="group" aria-label="Loại việc" class="flex flex-wrap gap-gutter-xs"></div>
            <ul id="queue-list" class="flex flex-col gap-gutter-sm"></ul>
          </section>
          <section class="%(card)s">
            <div class="flex flex-wrap items-center justify-between gap-gutter-sm">
              <h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Nhóm phụ trách</h2>
              <div class="flex flex-wrap items-center gap-gutter-xs">
                <label for="group-select" class="sr-only">Chọn nhóm</label>
                <select id="group-select" class="%(input)s"></select>
                <span id="group-actions" class="flex flex-wrap gap-gutter-xs"></span>
              </div>
            </div>
            <div id="group-body" class="flex flex-col gap-gutter-lg"></div>
          </section>
        </div>""" % {"input": INPUT, "card": CARD})


PROFILE_MAIN = subnav("") + """
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div id="profile-app" class="max-w-5xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <p data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p>
        </div>
      </section>"""

LIBRARY_MAIN = subnav("thu-vien") + """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-end justify-between gap-gutter-md">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Thư viện tài liệu</h1>
            <p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Giáo trình, slide, đề thi, mẫu CV… do thành viên chia sẻ. AI tự điền chuyên mục, thẻ và mô tả nếu bạn để trống.</p>
          </div>
          <button type="button" id="doc-upload" class="inline-flex items-center justify-center gap-gutter-sm px-gutter-lg py-2.5 rounded bg-light-primary text-light-on-primary font-label text-label-lg hover:bg-light-primary-container"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">upload_file</span>Chia sẻ tài liệu</button>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-md">
          <div id="doc-cats" role="group" aria-label="Chuyên mục" class="flex flex-wrap gap-gutter-xs"></div>
          <div class="flex flex-wrap items-center gap-gutter-sm">
            <form id="doc-search" role="search" class="flex-1 min-w-[200px]"><label for="doc-q" class="sr-only">Tìm tài liệu</label>
              <input id="doc-q" type="search" placeholder="Tìm theo tên, mô tả, thẻ…" class="w-full %(input)s"></form>
            <span id="doc-usage" class="font-label text-label-sm text-light-on-surface-variant"></span>
          </div>
          <ul id="doc-list" class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md"><li data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</li></ul>
          <div id="doc-more" class="flex justify-center"></div>
        </div>
      </section>""" % {"input": INPUT}

RESET_MAIN = """
      <section class="py-12 md:py-section bg-light-surface-container-low">
        <div class="max-w-md mx-auto px-gutter-md flex flex-col gap-gutter-lg">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Quên mật khẩu</h1>
            <p id="reset-intro" class="font-body text-body-md text-light-on-surface-variant">Nhập email đã đăng ký, hệ thống gửi đường dẫn đặt lại mật khẩu (hiệu lực 30 phút).</p>
          </div>
          <div id="reset-app" class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest"></div>
          <a href="dang-nhap.html" class="font-label text-label-md text-light-secondary hover:underline">← Quay lại đăng nhập</a>
        </div>
      </section>"""

PAGES = {
    "ho-so.html": ("Hồ sơ thành viên — Meta-mind-crew", "cong-dong", PROFILE_MAIN, "ho-so"),
    "thu-vien.html": ("Thư viện tài liệu — Meta-mind-crew", "cong-dong", LIBRARY_MAIN, "thu-vien"),
    "quen-mat-khau.html": ("Quên mật khẩu — Meta-mind-crew", None, RESET_MAIN, "quen-mat-khau"),
    "cong-dong.html": ("Cộng đồng — Meta-mind-crew", "cong-dong", COMMUNITY_MAIN, "cong-dong"),
    "chat.html": ("Chat tổng — Meta-mind-crew", "cong-dong", CHAT_MAIN, "chat"),
}
