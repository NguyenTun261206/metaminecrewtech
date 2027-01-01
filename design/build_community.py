"""
v3: trang Cộng đồng (bảng tin chia sẻ kinh nghiệm), Chat tổng, Không gian Leader.
Dựng trên cùng khung trang của build_member.py (header, footer, phông chữ, màu Stitch).
"""

SUB_ITEMS = [("ke-hoach", "ke-hoach.html", "event_note", "AI Planner", False),
             ("cong-dong", "cong-dong.html", "forum", "Bảng tin chia sẻ", False),
             ("chat", "chat.html", "chat", "Chat tổng", False),
             ("thu-vien", "thu-vien.html", "menu_book", "Thư viện tài liệu", False),
             ("mentor", "mentor.html", "co_present", "Mentor 1-1", False),
             ("thu-thach", "thu-thach.html", "emoji_events", "Thử thách", False),
             ("khoa-hoc", "khoa-hoc.html", "school", "Khóa học mini", False),
             ("lo-trinh", "lo-trinh.html", "route", "Lộ trình học", False),
             ("nhom-hoc", "nhom-hoc.html", "groups", "Nhóm học tập", False),
             ("y-tuong", "y-tuong.html", "lightbulb", "Ý tưởng", False),
             ("viec-lam", "viec-lam.html", "work", "Việc làm", False),
             ("muon-do", "muon-do.html", "inventory_2", "Mượn đồ", False),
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
                  <option value="all">Mới nhất</option><option value="following">Người tôi theo dõi</option><option value="mine">Bài của tôi</option><option value="saved">Bài đã lưu</option>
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


def admin_main(key):
    """Bản đặt trong khung quản trị: bỏ thanh khu cộng đồng, tiêu đề lớn đổi thành h2 (trang quản trị đã có h1)."""
    main = {"cong-dong": COMMUNITY_MAIN, "chat": CHAT_MAIN, "thu-vien": LIBRARY_MAIN, "ho-so": PROFILE_MAIN, "thong-bao": NOTI_MAIN, "lich": CALENDAR_MAIN,
            "mentor": MENTOR_MAIN, "thu-thach": CHALLENGE_MAIN, "khoa-hoc": COURSE_MAIN, "y-tuong": IDEA_MAIN, "nhom-hoc": STUDY_MAIN, "viec-lam": JOB_MAIN, "thong-ke": STATS_MAIN, "diem-thuong": POINTS_MAIN, "ke-hoach": KEHOACH_MAIN}[key]
    if "</nav>" in main.split("<section", 1)[0]:
        main = main[main.find("</nav>") + len("</nav>"):]
    main = main.replace("<h1 ", "<h2 ").replace("</h1>", "</h2>")
    # Khung quản trị đã có lề và độ rộng: bỏ lề, nền của các section
    main = main.replace("max-w-7xl mx-auto px-gutter-md md:px-gutter-xl", "w-full").replace("max-w-5xl mx-auto px-gutter-md md:px-gutter-xl", "w-full max-w-5xl")
    main = main.replace("py-8 md:py-10 bg-light-surface-container-low", "").replace("py-6 md:py-8 bg-light-surface-container-low", "").replace("py-8 md:py-10 border-b border-light-outline-variant", "pb-gutter-md")
    return main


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

VERIFY_MAIN = """
      <section class="py-12 md:py-section bg-light-surface-container-low">
        <div class="max-w-md mx-auto px-gutter-md flex flex-col gap-gutter-lg">
          <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Xác thực email</h1>
          <div id="verify-app" role="status" class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md">Đang xác thực…</div>
          <a href="tai-khoan.html" class="font-label text-label-md text-light-secondary hover:underline">← Về Tài khoản của tôi</a>
        </div>
      </section>"""

NOTI_MAIN = """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-end justify-between gap-gutter-md">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Thông báo</h1>
            <p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Mọi thông báo của bạn ở một chỗ. Bấm vào thông báo để mở đúng nơi cần xử lý.</p>
          </div>
          <div role="tablist" aria-label="Thông báo" class="inline-flex rounded border border-light-outline-variant overflow-hidden">
            <button type="button" role="tab" id="noti-tab-list" data-noti-view="list" aria-selected="true" class="px-gutter-md h-11 font-label text-label-md">Thông báo</button>
            <button type="button" role="tab" id="noti-tab-settings" data-noti-view="settings" aria-selected="false" class="px-gutter-md h-11 font-label text-label-md border-l border-light-outline-variant">Cài đặt thông báo</button>
          </div>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl">
          <div id="noti-view-list" role="tabpanel" aria-labelledby="noti-tab-list" class="flex flex-wrap gap-gutter-lg items-start">
            <div class="flex-[999_1_560px] min-w-0 rounded-md border border-light-outline-variant bg-light-surface-container-lowest">
              <div class="flex flex-wrap items-center justify-between gap-gutter-sm px-gutter-md py-gutter-sm border-b border-light-outline-variant">
                <div id="noti-filters" role="group" aria-label="Lọc theo trạng thái" class="flex flex-wrap gap-gutter-xs"></div>
                <div class="flex flex-wrap items-center gap-gutter-xs">
                  <form id="noti-search" role="search"><label for="noti-q" class="sr-only">Tìm trong thông báo</label>
                    <input id="noti-q" type="search" placeholder="Tìm trong thông báo…" class="w-56 %(input)s"></form>
                  <button type="button" id="noti-readall" class="inline-flex items-center gap-1 px-gutter-sm h-10 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">done_all</span>Đọc hết</button>
                  <button type="button" id="noti-clear" class="inline-flex items-center gap-1 px-gutter-sm h-10 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">delete_sweep</span>Xóa đã đọc</button>
                </div>
              </div>
              <div id="noti-list"><p data-loading class="px-gutter-md py-gutter-md font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
              <div id="noti-more" class="flex justify-center p-gutter-sm"></div>
            </div>
            <aside class="flex-[1_1_280px] max-w-full lg:max-w-[360px] flex flex-col gap-gutter-md">
              <section class="%(card)s">
                <h2 class="font-title text-title-lg text-light-on-surface">Lọc theo loại</h2>
                <div id="noti-cats" class="flex flex-col gap-1"></div>
              </section>
              <section class="%(card)s bg-light-surface-container-low">
                <h2 class="font-title text-title-lg text-light-on-surface flex items-center gap-2"><span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">smart_toy</span>Tóm tắt hôm nay</h2>
                <ul id="noti-summary" class="flex flex-col gap-1 font-body text-body-sm text-light-on-surface"><li class="text-light-on-surface-variant">Đang tải…</li></ul>
              </section>
            </aside>
          </div>
          <div id="noti-view-settings" role="tabpanel" aria-labelledby="noti-tab-settings" hidden class="flex flex-wrap gap-gutter-lg items-start">
            <div class="flex-[999_1_560px] min-w-0 rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-x-auto">
              <div id="pref-table"><p data-loading class="px-gutter-md py-gutter-md font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>
            </div>
            <aside class="flex-[1_1_300px] max-w-full lg:max-w-[380px] flex flex-col gap-gutter-md">
              <section class="%(card)s">
                <h2 class="font-title text-title-lg text-light-on-surface">Giờ yên lặng</h2>
                <p class="font-body text-body-sm text-light-on-surface-variant">Không gửi email, không phát âm thanh trong khung giờ này. Thông báo vẫn nằm trong chuông.</p>
                <div class="flex flex-wrap gap-gutter-sm">
                  <label class="flex flex-col gap-1 font-label text-label-sm text-light-on-surface-variant">Từ<input id="quiet-from" type="time" class="%(input)s"></label>
                  <label class="flex flex-col gap-1 font-label text-label-sm text-light-on-surface-variant">Đến<input id="quiet-to" type="time" class="%(input)s"></label>
                </div>
                <button type="button" id="quiet-clear" class="self-start font-label text-label-sm text-light-secondary hover:underline">Tắt giờ yên lặng</button>
              </section>
              <section class="%(card)s">
                <h2 class="font-title text-title-lg text-light-on-surface">Gom email</h2>
                <div id="digest-opts" role="radiogroup" aria-label="Cách gửi email" class="flex flex-col gap-gutter-xs"></div>
                <p id="mail-note" class="font-body text-body-sm text-light-on-surface-variant"></p>
              </section>
              <section class="%(card)s bg-light-surface-container-low">
                <h2 class="font-title text-title-lg text-light-on-surface flex items-center gap-2"><span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">shield_lock</span>Luôn bật, không tắt được</h2>
                <p class="font-body text-body-sm text-light-on-surface">Đăng nhập từ thiết bị lạ, đổi mật khẩu, tài khoản được mở khóa hoặc đổi quyền.</p>
              </section>
              <div class="flex flex-wrap gap-gutter-sm">
                <button type="button" id="pref-save" class="flex-1 inline-flex items-center justify-center gap-2 h-12 px-gutter-lg rounded bg-light-primary text-light-on-primary font-label text-label-lg hover:bg-light-primary-container">Lưu cài đặt</button>
                <button type="button" id="pref-test" class="inline-flex items-center justify-center gap-2 h-12 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">volume_up</span>Nghe thử</button>
              </div>
            </aside>
          </div>
        </div>
      </section>""" % {"input": INPUT, "card": CARD}

CALENDAR_MAIN = """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-end justify-between gap-gutter-md">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Lịch chung</h1>
            <p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Sự kiện, hạn việc được giao, buổi điểm danh và lịch hẹn ở một chỗ. Thêm vào Google Calendar để nhận nhắc trên điện thoại.</p>
          </div>
          <div class="flex flex-wrap gap-gutter-xs">
            <button type="button" id="cal-subscribe" class="inline-flex items-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md hover:bg-light-primary-container"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">event_available</span>Thêm vào Google Calendar</button>
            <button type="button" id="cal-download" class="inline-flex items-center gap-2 h-11 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">download</span>Tải tệp .ics</button>
          </div>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-md">
          <div class="flex flex-wrap items-center justify-between gap-gutter-sm">
            <div class="flex items-center gap-gutter-xs">
              <button type="button" id="cal-prev" aria-label="Tháng trước" class="w-11 h-11 inline-flex items-center justify-center rounded border border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low"><span class="material-symbols-outlined" aria-hidden="true">chevron_left</span></button>
              <h2 id="cal-title" class="min-w-[11rem] text-center font-title text-title-lg text-light-on-surface" aria-live="polite"></h2>
              <button type="button" id="cal-next" aria-label="Tháng sau" class="w-11 h-11 inline-flex items-center justify-center rounded border border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low"><span class="material-symbols-outlined" aria-hidden="true">chevron_right</span></button>
              <button type="button" id="cal-today" class="h-11 px-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md hover:bg-light-surface-container-low">Hôm nay</button>
            </div>
            <div id="cal-filters" role="group" aria-label="Loại lịch" class="flex flex-wrap gap-gutter-xs"></div>
          </div>
          <div class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-hidden">
            <div class="hidden md:grid grid-cols-7 border-b border-light-outline-variant" aria-hidden="true">
              <span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T2</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T3</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T4</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T5</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T6</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">T7</span><span class="py-2 text-center font-label text-label-sm text-light-on-surface-variant">CN</span>
            </div>
            <div id="cal-grid" class="hidden md:grid grid-cols-7"></div>
            <ul id="cal-list" class="md:hidden divide-y divide-light-outline-variant"></ul>
          </div>
          <p id="cal-empty" hidden class="font-body text-body-sm text-light-on-surface-variant"></p>
        </div>
      </section>"""

CERT_MAIN = """
      <section class="py-8 md:py-12 bg-light-surface-container-low min-h-[60vh]">
        <div class="max-w-4xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-md">
          <div class="flex flex-wrap items-center justify-between gap-gutter-sm" data-no-print>
            <h1 class="font-headline text-headline-md text-light-on-surface">Giấy chứng nhận</h1>
            <div class="flex flex-wrap gap-gutter-xs">
              <form id="cert-form" class="flex gap-gutter-xs"><label for="cert-code" class="sr-only">Mã chứng nhận</label>
                <input id="cert-code" placeholder="Nhập mã, ví dụ MMC-ABCD-1234" class="h-11 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md w-64">
                <button class="h-11 px-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md hover:bg-light-surface-container">Kiểm tra</button></form>
              <button type="button" id="cert-print" hidden class="inline-flex items-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">picture_as_pdf</span>In / Lưu PDF</button>
            </div>
          </div>
          <div id="cert-app"><p class="font-body text-body-md text-light-on-surface-variant">Nhập mã in trên giấy chứng nhận để kiểm tra.</p></div>
        </div>
      </section>"""


def simple_page(key, title, desc, actions=""):
    """Khung trang đơn giản: tiêu đề + mô tả + nút, thân trang do JS dựng (#<key>-app)."""
    return subnav(key) + """
      <section class="py-8 md:py-10 border-b border-light-outline-variant">
        <div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-wrap items-end justify-between gap-gutter-md">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">%s</h1>
            <p class="font-body text-body-md text-light-on-surface-variant max-w-prose">%s</p>
          </div>
          <div class="flex flex-wrap gap-gutter-xs">%s</div>
        </div>
      </section>
      <section class="py-8 md:py-10 bg-light-surface-container-low">
        <div id="%s-app" class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <p data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p>
        </div>
      </section>""" % (title, desc, actions, key)

BTN_P = 'class="inline-flex items-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md hover:bg-light-primary-container"'
MENTOR_MAIN = simple_page("mentor", "Mentor 1-1", "Đặt lịch hỏi riêng anh chị đi trước về học tập, dự án, thực tập. Bạn cũng có thể đăng ký làm mentor.",
                          '<button type="button" id="mentor-become" ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">volunteer_activism</span>Đăng ký làm mentor</button>')
CHALLENGE_MAIN = simple_page("thu-thach", "Thử thách", "Leader ra đề, bạn nộp bài trước hạn, được chấm điểm và lên bảng xếp hạng.",
                             '<button type="button" id="challenge-new" hidden data-staff-only ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">add</span>Ra thử thách mới</button>')
IDEA_MAIN = simple_page("y-tuong", "Ý tưởng cộng đồng", "Đề xuất dự án, sự kiện hay cải tiến web. Mọi người bình chọn, Admin chọn ý tưởng tốt để làm thật.",
                        '<button type="button" id="idea-new" ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">lightbulb</span>Gửi ý tưởng</button>')
STUDY_MAIN = simple_page("nhom-hoc", "Nhóm học tập", "Tự lập nhóm ôn thi, luyện IELTS, học lập trình… Mỗi nhóm có kênh chat riêng và hẹn buổi học trực tuyến.",
                         '<button type="button" id="study-new" ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">group_add</span>Tạo nhóm học</button>')
JOB_MAIN = simple_page("viec-lam", "Việc làm & thực tập", "Cơ hội do anh chị cựu thành viên, doanh nghiệp đối tác chia sẻ. Ứng tuyển kèm CV tạo sẵn từ hồ sơ của bạn.",
                       '<button type="button" id="job-new" ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">post_add</span>Đăng tin tuyển dụng</button>')
LOAN_MAIN = simple_page("muon-do", "Mượn đồ của cộng đồng", "Máy chiếu, máy ảnh, loa, banner… cho sự kiện và dự án. Gửi yêu cầu, ban điều phối duyệt và nhắc bạn trước hạn trả.")
CV_MAIN = simple_page("cv", "CV của tôi", "Tự tổng hợp từ dự án, chứng nhận, sự kiện, thử thách và kỹ năng của bạn trên Meta-mind-crew. Chọn mẫu, sửa phần giới thiệu, in hoặc lưu PDF.").replace(subnav("cv"), "", 1)
SURVEY_MAIN = simple_page("khao-sat", "Đánh giá sự kiện", "Mất khoảng 1 phút. Góp ý của bạn giúp ban tổ chức làm lần sau tốt hơn.").replace(subnav("khao-sat"), "", 1)
STATS_MAIN = simple_page("thong-ke", "Thống kê của tôi", "Bạn đã hoạt động thế nào trong 12 tháng qua, chuỗi ngày liên tục, mục tiêu tháng này và điểm thưởng.").replace(subnav("thong-ke"), "", 1)
POINTS_MAIN = simple_page("diem-thuong", "Điểm thưởng & đổi quà", "Tích điểm từ hoạt động thật trên Meta-mind-crew, đổi áo, sticker, vé ưu tiên sự kiện và nhiều quà khác.").replace(subnav("diem-thuong"), "", 1)
COURSE_MAIN = simple_page("khoa-hoc", "Khóa học mini", "Chuỗi bài học ngắn có câu hỏi kiểm tra. Học xong toàn bộ được cấp giấy chứng nhận.",
                          '<button type="button" id="course-new" hidden data-staff-only ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">add</span>Tạo khóa học</button>')

SOLIEU_MAIN = simple_page("so-lieu", "Cộng đồng trong số liệu", "Thành viên đến từ những trường nào, cộng đồng lớn lên ra sao và đang làm những dự án gì. Số liệu tự cập nhật từ dữ liệu thật.",
                          '<a href="dang-ky.html" ' + BTN_P + '><span class="material-symbols-outlined text-[20px]" aria-hidden="true">person_add</span>Tham gia cộng đồng</a>').replace(subnav("so-lieu"), "", 1)

LOTRINH_MAIN = simple_page("lo-trinh", "Lộ trình học", "Đi từng bước từ cơ bản tới dự án thật: khóa học, thử thách, tài liệu được xếp theo thứ tự. Đánh dấu bước đã xong để theo dõi mình đang ở đâu.")
PORTFOLIO_MAIN = """
      <div id="portfolio-app" class="max-w-5xl mx-auto w-full px-gutter-md md:px-gutter-xl py-8 md:py-10 flex flex-col gap-gutter-lg">
        <p data-loading class="font-body text-body-sm text-light-on-surface-variant">Đang tải portfolio…</p>
      </div>"""
TINHTRANG_MAIN = simple_page("tinh-trang", "Tình trạng hệ thống", "Máy chủ, cơ sở dữ liệu, email và trợ lý AI có đang chạy bình thường không, cùng lịch sử sự cố 30 ngày qua.").replace(subnav("tinh-trang"), "", 1)
KEHOACH_MAIN = simple_page("ke-hoach", "Kế hoạch của tôi", "AI Planner: nói mục tiêu và giờ rảnh, AI xếp kế hoạch theo tuần từ lộ trình, khóa học, sự kiện, mentor, dự án có thật trên web. Đặt chỗ ngay trong kế hoạch, trễ thì AI tự dời lịch.")
COGIMOI_MAIN = simple_page("co-gi-moi", "Có gì mới", "Những thay đổi và tính năng mới trên Meta-mind-crew.").replace(subnav("co-gi-moi"), "", 1)

DETAIL_MAIN = """
      <div id="%s-app" class="min-h-[60vh]"><p data-loading class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl py-gutter-xl font-body text-body-sm text-light-on-surface-variant">Đang tải dữ liệu…</p></div>"""

APPLY_MAIN = """
      <section class="py-8 md:py-12 bg-light-surface-container-low min-h-[70vh]">
        <div class="max-w-3xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">
          <div class="flex flex-col gap-gutter-xs">
            <h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">Ứng tuyển vào Meta-mind-crew</h1>
            <p class="font-body text-body-md text-light-on-surface-variant">3 bước, khoảng 5 phút. Ban điều phối xem đơn và trả lời qua email. Được duyệt, bạn nhận tài khoản và được xếp vào nhóm phù hợp.</p>
          </div>
          <ol id="apply-steps" class="grid grid-cols-3 gap-gutter-xs" aria-label="Các bước"></ol>
          <form id="apply-form" novalidate class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md"></form>
        </div>
      </section>"""

PAGES = {
    "ho-so.html": ("Hồ sơ thành viên — Meta-mind-crew", "cong-dong", PROFILE_MAIN, "ho-so"),
    "thu-vien.html": ("Thư viện tài liệu — Meta-mind-crew", "cong-dong", LIBRARY_MAIN, "thu-vien"),
    "quen-mat-khau.html": ("Quên mật khẩu — Meta-mind-crew", None, RESET_MAIN, "quen-mat-khau"),
    "xac-thuc-email.html": ("Xác thực email — Meta-mind-crew", None, VERIFY_MAIN, "xac-thuc-email"),
    "cong-dong.html": ("Cộng đồng — Meta-mind-crew", "cong-dong", COMMUNITY_MAIN, "cong-dong"),
    "chat.html": ("Chat tổng — Meta-mind-crew", "cong-dong", CHAT_MAIN, "chat"),
    "thong-bao.html": ("Thông báo — Meta-mind-crew", None, NOTI_MAIN, "thong-bao"),
    "lich.html": ("Lịch chung — Meta-mind-crew", None, CALENDAR_MAIN, "lich"),
    "chung-nhan.html": ("Giấy chứng nhận — Meta-mind-crew", None, CERT_MAIN, "chung-nhan"),
    "mentor.html": ("Mentor 1-1 — Meta-mind-crew", "cong-dong", MENTOR_MAIN, "mentor"),
    "thu-thach.html": ("Thử thách — Meta-mind-crew", "cong-dong", CHALLENGE_MAIN, "thu-thach"),
    "khoa-hoc.html": ("Khóa học mini — Meta-mind-crew", "cong-dong", COURSE_MAIN, "khoa-hoc"),
    "du-an-chi-tiet.html": ("Dự án — Meta-mind-crew", "du-an", DETAIL_MAIN % "project", "du-an-chi-tiet"),
    "thanh-vien-chi-tiet.html": ("Thành viên — Meta-mind-crew", "gioi-thieu", DETAIL_MAIN % "member", "thanh-vien-chi-tiet"),
    "ung-tuyen.html": ("Ứng tuyển — Meta-mind-crew", None, APPLY_MAIN, "ung-tuyen"),
    "y-tuong.html": ("Ý tưởng cộng đồng — Meta-mind-crew", "cong-dong", IDEA_MAIN, "y-tuong"),
    "nhom-hoc.html": ("Nhóm học tập — Meta-mind-crew", "cong-dong", STUDY_MAIN, "nhom-hoc"),
    "viec-lam.html": ("Việc làm & thực tập — Meta-mind-crew", "cong-dong", JOB_MAIN, "viec-lam"),
    "muon-do.html": ("Mượn đồ — Meta-mind-crew", "cong-dong", LOAN_MAIN, "muon-do"),
    "cv.html": ("CV — Meta-mind-crew", None, CV_MAIN, "cv"),
    "khao-sat.html": ("Đánh giá sự kiện — Meta-mind-crew", None, SURVEY_MAIN, "khao-sat"),
    "thong-ke.html": ("Thống kê của tôi — Meta-mind-crew", None, STATS_MAIN, "thong-ke"),
    "lo-trinh.html": ("Lộ trình học — Meta-mind-crew", "cong-dong", LOTRINH_MAIN, "lo-trinh"),
    "portfolio.html": ("Portfolio — Meta-mind-crew", "gioi-thieu", PORTFOLIO_MAIN, "portfolio"),
    "tinh-trang.html": ("Tình trạng hệ thống — Meta-mind-crew", None, TINHTRANG_MAIN, "tinh-trang"),
    "co-gi-moi.html": ("Có gì mới — Meta-mind-crew", None, COGIMOI_MAIN, "co-gi-moi"),
    "so-lieu.html": ("Cộng đồng trong số liệu — Meta-mind-crew", "gioi-thieu", SOLIEU_MAIN, "so-lieu"),
    "diem-thuong.html": ("Điểm thưởng & đổi quà — Meta-mind-crew", None, POINTS_MAIN, "diem-thuong"),
    "ke-hoach.html": ("Kế hoạch của tôi (AI Planner) — Meta-mind-crew", "cong-dong", KEHOACH_MAIN, "ke-hoach"),
}
