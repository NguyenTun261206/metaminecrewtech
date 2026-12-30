/* Bảng tin cộng đồng: đăng bài chia sẻ, lọc theo chủ đề, Hữu ích, bình luận, lưu, báo cáo vi phạm */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var TAGS = { KINH_NGHIEM: 'Kinh nghiệm', HOI_DAP: 'Hỏi đáp', TIM_DONG_DOI: 'Tìm đồng đội', CO_HOI: 'Cơ hội' };
  var state = { tag: 'ALL', view: 'all', q: '', page: 1, pages: 1, posts: [] };
  var draft = { tag: 'KINH_NGHIEM', imageUrl: '' };
  var openComments = {};
  var me = Auth.user();
  var logged = !!Auth.token();
  var staff = Auth.isStaff();

  var CHIP_ON = 'border-light-primary bg-light-primary text-light-on-primary';
  var CHIP_OFF = 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container';
  var BTN_SM = 'inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border font-label text-label-md transition-colors';
  var BTN_GHOST = BTN_SM + ' border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low';

  function chip(label, on, attr) {
    return '<button type="button" ' + attr + ' aria-pressed="' + on + '" class="px-gutter-md py-2 rounded border font-label text-label-md ' + (on ? CHIP_ON : CHIP_OFF) + '">' + esc(label) + '</button>';
  }
  function icon(name, filled) {
    return '<span class="material-symbols-outlined text-[18px]" aria-hidden="true"' + (filled ? ' style="font-variation-settings:\'FILL\' 1"' : '') + '>' + name + '</span>';
  }
  function needLogin(msg) {
    ui.toast(msg || 'Bạn cần đăng nhập để dùng chức năng này');
    setTimeout(function () { location.href = 'dang-nhap.html?next=' + encodeURIComponent('/cong-dong.html'); }, 900);
  }

  // ---------------- Khung soạn bài ----------------
  function renderComposer() {
    var box = document.getElementById('composer');
    if (!logged) {
      box.innerHTML = '<div class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-md">' +
        '<p class="font-body text-body-md text-light-on-surface">Đăng nhập để chia sẻ kinh nghiệm, đặt câu hỏi và bình luận cùng cộng đồng.</p>' +
        '<div class="flex gap-gutter-sm"><a href="dang-nhap.html?next=%2Fcong-dong.html" class="' + ui.BTN_SECONDARY + '">Đăng nhập</a><a href="dang-ky.html" class="' + ui.BTN_PRIMARY + '">Đăng ký</a></div></div>';
      return;
    }
    box.innerHTML = '<form id="post-form" class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<div class="flex items-center gap-gutter-sm">' + ui.avatar(me && me.avatarUrl, me ? me.fullName : '', 'w-10 h-10 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<label for="post-title" class="font-title text-title-md text-light-on-surface">Bạn muốn chia sẻ điều gì?</label></div>' +
      '<input id="post-title" maxlength="160" placeholder="Tiêu đề, ví dụ: 5 điều mình rút ra sau kỳ thực tập" class="' + ui.INPUT_CLS + '">' +
      '<label for="post-body" class="sr-only">Nội dung</label>' +
      '<textarea id="post-body" rows="4" maxlength="10000" placeholder="Viết kinh nghiệm, câu hỏi hoặc lời mời tham gia dự án…" class="' + ui.INPUT_CLS + '"></textarea>' +
      '<label for="post-hashtags" class="sr-only">Thẻ chủ đề</label><input id="post-hashtags" maxlength="140" placeholder="Thẻ, cách nhau dấu phẩy (tối đa 5): sql, python, hoc-bong" class="' + ui.INPUT_CLS + '">' +
      '<div id="post-image" class="flex items-center gap-gutter-sm"></div>' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm">' +
      '<div role="group" aria-label="Chủ đề bài viết" class="flex flex-wrap gap-gutter-xs" id="compose-tags"></div>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" id="ai-improve" class="' + BTN_GHOST + '">' + icon('auto_awesome') + 'AI viết giúp</button>' +
      '<label class="' + BTN_GHOST + ' cursor-pointer">' + icon('image') + 'Thêm ảnh<input id="post-file" type="file" accept="image/*" class="sr-only"></label>' +
      '<button type="submit" class="' + ui.BTN_PRIMARY + '">Đăng bài</button></div></div></form>';
    renderComposeTags();
    renderDraftImage();
    ui.attachMention(document.getElementById('post-body'));
  }
  function renderComposeTags() {
    var el = document.getElementById('compose-tags');
    if (el) el.innerHTML = Object.keys(TAGS).map(function (k) { return chip(TAGS[k], draft.tag === k, 'data-compose-tag="' + k + '"'); }).join('');
  }
  function renderDraftImage() {
    var el = document.getElementById('post-image');
    if (!el) return;
    el.innerHTML = draft.imageUrl ? '<img src="' + esc(ui.mediaUrl(draft.imageUrl)) + '" alt="Ảnh đính kèm" class="h-20 rounded border border-light-outline-variant object-cover">' +
      '<button type="button" data-remove-draft-image class="font-label text-label-sm text-light-primary hover:underline">Bỏ ảnh</button>' : '';
  }

  // ---------------- Bộ lọc ----------------
  function renderTabs() {
    document.getElementById('tag-tabs').innerHTML = chip('Tất cả', state.tag === 'ALL', 'data-tag="ALL"') +
      Object.keys(TAGS).map(function (k) { return chip(TAGS[k], state.tag === k, 'data-tag="' + k + '"'); }).join('') +
      chip('Chưa có lời giải', state.tag === 'UNSOLVED', 'data-tag="UNSOLVED"');
  }

  // ---------------- Bài viết ----------------
  function statusNote(p) {
    if (p.status === 'PUBLISHED') return '';
    var map = { PENDING: ['Chờ Leader duyệt', 'bg-light-surface-container text-light-on-surface'], REVISION: ['Cần sửa', 'bg-light-surface-variant text-light-primary'], HIDDEN: ['Đã bị ẩn', 'bg-light-surface-variant text-light-primary'] };
    var m = map[p.status] || [p.status, ''];
    return '<div class="flex flex-col gap-1 p-gutter-sm rounded border border-light-outline-variant ' + m[1] + '"><span class="font-label text-label-md">' + m[0] + '</span>' +
      (p.reviewNote ? '<span class="font-body text-body-sm">Ghi chú: ' + esc(p.reviewNote) + '</span>' : '') + '</div>';
  }

  function postCard(p) {
    var long = p.body.length > 420;
    var body = long ? p.body.slice(0, 420).replace(/\s+\S*$/, '') + '…' : p.body;
    var actions = '';
    if (p.status === 'PUBLISHED') {
      actions += '<button type="button" data-like="' + p.id + '" aria-pressed="' + !!p.liked + '" class="' + BTN_SM + ' ' + (p.liked ? 'border-light-primary bg-light-surface-variant text-light-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low') + '">' +
        icon('thumb_up', p.liked) + 'Hữu ích · <span data-like-count>' + p.likes + '</span></button>' +
        '<button type="button" data-comments="' + p.id + '" aria-expanded="' + !!openComments[p.id] + '" class="' + BTN_GHOST + '">' + icon('chat_bubble') + 'Bình luận · ' + p.comments + '</button>' +
        '<button type="button" data-save="' + p.id + '" aria-pressed="' + !!p.saved + '" class="' + BTN_GHOST + '">' + icon('bookmark', p.saved) + (p.saved ? 'Đã lưu' : 'Lưu') + '</button>';
    }
    var right = '';
    if (p.mine) right += (p.status !== 'HIDDEN' ? '<button type="button" data-edit="' + p.id + '" class="' + BTN_GHOST + '">' + icon('edit') + 'Sửa</button>' : '') +
      '<button type="button" data-delete="' + p.id + '" class="' + BTN_GHOST + '">' + icon('delete') + 'Xóa</button>';
    else if (logged) right += '<button type="button" data-report-post="' + p.id + '" class="' + BTN_SM + ' border-transparent text-light-on-surface-variant hover:text-light-primary">' + icon('flag') + 'Báo cáo</button>';
    if (staff && !p.mine && p.status === 'PUBLISHED') right += '<button type="button" data-mod-pin="' + p.id + '" class="' + BTN_GHOST + '">' + icon('push_pin') + (p.pinned ? 'Bỏ ghim' : 'Ghim') + '</button>' +
      '<button type="button" data-mod-hide="' + p.id + '" class="' + BTN_GHOST + '">' + icon('visibility_off') + 'Ẩn</button>';
    return '<article id="post-' + p.id + '" class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<header class="flex items-start justify-between gap-gutter-sm">' +
      '<div class="flex items-center gap-gutter-sm min-w-0">' + ui.avatar(p.authorAvatar, p.authorName, 'w-11 h-11 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface truncate"><a href="ho-so.html?u=' + esc(p.authorUsername) + '" class="hover:underline">' + esc(p.authorName) + '</a>' +
      (p.authorBadge ? ' <span class="font-label text-label-sm text-light-secondary">' + esc(p.authorBadge) + '</span>' : '') + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtRelative(p.createdAt)) + ' · ' + esc(ui.fmtDate(p.createdAt)) + '</span></div></div>' +
      '<div class="flex flex-wrap justify-end items-center gap-gutter-xs shrink-0">' + (p.solvedCommentId ? '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-secondary">' + icon('verified', true) + 'Đã giải quyết</span>' : '') + (p.pinned ? '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-primary">' + icon('push_pin', true) + 'Đã ghim</span>' : '') +
      '<span class="px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-low text-light-primary font-label text-label-sm">' + esc(p.tagLabel || TAGS[p.tag]) + '</span></div></header>' +
      statusNote(p) +
      '<h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">' + esc(p.title) + '</h2>' +
      '<p data-body class="font-body text-body-md text-light-on-surface whitespace-pre-line break-words">' + ui.richText(body) + '</p>' +
      (p.tags ? '<div class="flex flex-wrap gap-1">' + p.tags.split(',').map(function (t) { return '<button type="button" data-hashtag="' + esc(t) + '" class="px-2 py-0.5 rounded-full border border-light-outline-variant bg-light-surface-container-low font-label text-label-sm text-light-secondary hover:border-light-secondary" data-no-i18n>#' + esc(t) + '</button>'; }).join('') + '</div>' : '') +
      (long ? '<button type="button" data-expand="' + p.id + '" class="self-start font-label text-label-md text-light-primary hover:underline">Xem thêm</button>' : '') +
      (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="Ảnh trong bài: ' + esc(p.title) + '" loading="lazy" class="max-h-96 w-full object-contain rounded border border-light-outline-variant bg-light-surface-container-low">' : '') +
      '<div data-ai-box="' + p.id + '" hidden class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs"></div>' +
      '<div class="flex flex-wrap items-center gap-gutter-xs pt-gutter-sm border-t border-light-outline-variant">' + actions + aiActions(p) + '<span class="flex-1"></span>' + right + '</div>' +
      '<div data-comment-box="' + p.id + '"' + (openComments[p.id] ? '' : ' hidden') + ' class="flex flex-col gap-gutter-sm"></div>' +
      '</article>';
  }

  function aiActions(p) {
    if (p.status !== 'PUBLISHED') return '';
    var out = '';
    if (p.body.length > 500 || p.comments >= 4) out += '<button type="button" data-ai-sum="' + p.id + '" class="' + BTN_GHOST + '">' + icon('auto_awesome') + 'Tóm tắt AI</button>';
    if (p.tag === 'TIM_DONG_DOI' && p.mine) out += '<button type="button" data-ai-match="' + p.id + '" class="' + BTN_GHOST + '">' + icon('group_add') + 'AI gợi ý đồng đội</button>';
    return out;
  }

  function findPost(id) { return state.posts.filter(function (p) { return String(p.id) === String(id); })[0]; }

  function load(append) {
    var qs = '?page=' + state.page + '&limit=10' + (state.hashtag ? '&t=' + encodeURIComponent(state.hashtag) : '') + (state.tag === 'UNSOLVED' ? '&unsolved=1' : state.tag !== 'ALL' ? '&tag=' + state.tag : '') +
      (state.view !== 'all' ? '&view=' + state.view : '') + (state.q ? '&q=' + encodeURIComponent(state.q) : '');
    return api.get('/api/community/posts' + qs).then(function (d) {
      state.pages = d.pages;
      state.posts = append ? state.posts.concat(d.posts) : d.posts;
      var feed = document.getElementById('feed');
      if (!state.posts.length) {
        feed.innerHTML = ui.emptyBox(state.view === 'mine' ? 'Bạn chưa đăng bài nào. Hãy chia sẻ kinh nghiệm đầu tiên!' :
          state.view === 'saved' ? 'Bạn chưa lưu bài nào.' : state.view === 'following' ? 'Người bạn theo dõi chưa đăng bài nào. Bấm "Theo dõi" ở trang cá nhân của người khác để thấy bài của họ ở đây.' : state.q ? 'Không tìm thấy bài phù hợp.' : 'Chưa có bài viết nào. Hãy là người mở đầu!');
      } else if (append) {
        feed.insertAdjacentHTML('beforeend', d.posts.map(postCard).join(''));
      } else {
        feed.innerHTML = state.posts.map(postCard).join('');
      }
      document.getElementById('feed-more').innerHTML = state.page < state.pages ? '<button type="button" data-more class="' + ui.BTN_SECONDARY + '">Xem thêm bài</button>' : '';
      Object.keys(openComments).forEach(function (id) { if (openComments[id]) loadComments(id); });
    });
  }
  function reload() { state.page = 1; return ui.load('feed', function () { return load(false); }); }

  function replaceCard(p) {
    var el = document.getElementById('post-' + p.id);
    if (el) el.outerHTML = postCard(p);
    if (openComments[p.id]) loadComments(p.id);
  }

  // ---------------- Bình luận ----------------
  function loadComments(id) {
    var box = document.querySelector('[data-comment-box="' + id + '"]');
    if (!box) return;
    box.hidden = false;
    box.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">Đang tải bình luận…</p>';
    api.get('/api/community/posts/' + id).then(function (d) {
      var list = d.commentList.map(function (c) {
        var av = c.isBot ? '<span class="w-8 h-8 shrink-0 rounded-full bg-light-surface-container border border-light-outline-variant inline-flex items-center justify-center text-light-primary">' + icon('smart_toy') + '</span>'
          : ui.avatar(c.authorAvatar, c.authorName, 'w-8 h-8 rounded-full object-cover border border-light-outline-variant shrink-0');
        var name = c.isBot ? esc(c.authorName) : '<a href="ho-so.html?u=' + esc(c.authorUsername) + '" class="hover:underline">' + esc(c.authorName) + '</a>';
        var vote = d.canVote && !c.mine && !c.isBot ? '<span class="flex flex-col items-center shrink-0" role="group" aria-label="Bình chọn câu trả lời">' +
          '<button type="button" data-vote="' + c.id + '" data-v="' + (c.myVote === 1 ? 0 : 1) + '" data-post="' + id + '" aria-pressed="' + (c.myVote === 1) + '" aria-label="Hữu ích" class="w-7 h-7 rounded ' + (c.myVote === 1 ? 'text-light-primary' : 'text-light-on-surface-variant') + ' hover:bg-light-surface-container">' + icon('arrow_upward', c.myVote === 1) + '</button>' +
          '<span class="font-label text-label-md tabular-nums">' + (c.score || 0) + '</span>' +
          '<button type="button" data-vote="' + c.id + '" data-v="' + (c.myVote === -1 ? 0 : -1) + '" data-post="' + id + '" aria-pressed="' + (c.myVote === -1) + '" aria-label="Không hữu ích" class="w-7 h-7 rounded ' + (c.myVote === -1 ? 'text-light-primary' : 'text-light-on-surface-variant') + ' hover:bg-light-surface-container">' + icon('arrow_downward', c.myVote === -1) + '</button></span>'
          : (c.score ? '<span class="w-7 shrink-0 text-center font-label text-label-md tabular-nums" title="Điểm bình chọn">' + c.score + '</span>' : '');
        return '<li class="flex gap-gutter-sm">' + vote + av +
          '<div class="flex-1 min-w-0 p-gutter-sm rounded ' + (c.solved ? 'border border-light-secondary bg-light-surface-container-lowest' : 'bg-light-surface-container-low') + '">' +
          (c.solved ? '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-secondary">' + icon('verified', true) + 'Lời giải hay nhất</span>' : '') +
          '<div class="flex flex-wrap items-baseline justify-between gap-gutter-xs">' +
          '<span class="font-label text-label-md text-light-on-surface">' + name + (c.authorBadge ? ' <span class="text-light-secondary">' + esc(c.authorBadge) + '</span>' : '') +
          ' <span class="font-label text-label-sm text-light-on-surface-variant">· ' + esc(ui.fmtRelative(c.createdAt)) + '</span></span>' +
          '<span class="flex gap-gutter-sm">' + (d.canSolve ? '<button type="button" data-solve="' + (c.solved ? '' : c.id) + '" data-post="' + id + '" class="font-label text-label-sm text-light-secondary hover:underline">' + (c.solved ? 'Bỏ chọn' : 'Chọn làm lời giải') + '</button>' : '') +
          (c.mine || d.canModerate || (c.isBot && (d.mine || d.canModerate)) ? '<button type="button" data-del-comment="' + c.id + '" data-post="' + id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">' + (c.mine ? 'Xóa' : 'Ẩn') + '</button>' : '') +
          (!c.mine && logged ? '<button type="button" data-report-comment="' + c.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Báo cáo</button>' : '') + '</span></div>' +
          '<p class="font-body text-body-sm text-light-on-surface whitespace-pre-line break-words">' + ui.richText(c.body) + '</p></div></li>';
      }).join('');
      box.innerHTML = '<ul class="flex flex-col gap-gutter-sm">' + (list || '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bình luận.</li>') + '</ul>' +
        (logged ? '<form data-comment-form="' + id + '" class="flex items-end gap-gutter-xs"><label for="cmt-' + id + '" class="sr-only">Viết bình luận</label>' +
          '<textarea id="cmt-' + id + '" rows="1" maxlength="2000" placeholder="Viết bình luận…" class="flex-1 resize-y ' + ui.INPUT_CLS + '"></textarea>' +
          '<button type="submit" class="' + ui.BTN_PRIMARY + '">Gửi</button></form>'
          : '<a href="dang-nhap.html?next=%2Fcong-dong.html" class="font-label text-label-md text-light-primary hover:underline">Đăng nhập để bình luận</a>');
      ui.attachMention(box.querySelector('textarea'));
      var p = findPost(id);
      if (p && p.comments !== d.comments) { p.comments = d.comments; var btn = document.querySelector('[data-comments="' + id + '"]'); if (btn) btn.lastChild.textContent = 'Bình luận · ' + d.comments; }
    }, function (e) { box.innerHTML = ui.errorBox(e.message); });
  }

  // ---------------- Thanh bên ----------------
  var period = 'week';
  function loadSidebar() {
    api.get('/api/community/sidebar?period=' + period).then(function (d) {
      var head = document.getElementById('side-top').previousElementSibling.previousElementSibling;
      head.innerHTML = 'Thành viên tích cực <span class="inline-flex ml-1 align-middle rounded border border-light-outline-variant overflow-hidden">' +
        ['week', 'month'].map(function (x) { return '<button type="button" data-period="' + x + '" aria-pressed="' + (period === x) + '" class="px-2 py-0.5 font-label text-label-sm ' + (period === x ? 'bg-light-primary text-light-on-primary' : 'text-light-on-surface') + '">' + (x === 'week' ? 'Tuần' : 'Tháng') + '</button>'; }).join('') + '</span>';
      head.nextElementSibling.textContent = 'Điểm = lượt "Hữu ích" người khác bấm (1 điểm) + câu trả lời được chọn là lời giải hay nhất (5 điểm).';
      if (d.unsolved && !document.getElementById('side-unsolved')) {
        document.getElementById('side-topics').insertAdjacentHTML('afterend', '<button type="button" id="side-unsolved" data-tag="UNSOLVED" class="text-left font-label text-label-md text-light-primary hover:underline">' + d.unsolved + ' câu hỏi chưa có lời giải, giúp một tay?</button>');
      }
      document.getElementById('rep-threshold').textContent = d.threshold;
      document.getElementById('side-topics').innerHTML = d.topics.map(function (t) {
        return '<li><button type="button" data-tag="' + t.tag + '" class="w-full flex justify-between gap-gutter-sm py-2 border-t border-light-outline-variant font-body text-body-sm hover:text-light-primary">' +
          '<span class="text-light-secondary">#' + esc(t.label) + '</span><span class="text-light-on-surface-variant tabular-nums">' + t.count + ' bài</span></button></li>';
      }).join('');
      document.getElementById('side-top').innerHTML = d.top.length ? d.top.map(function (u, i) {
        return '<li class="flex items-center gap-gutter-sm py-2 border-t border-light-outline-variant"><span class="w-5 font-label text-label-md text-light-on-surface-variant tabular-nums">' + (i + 1) + '.</span>' +
          ui.avatar(u.avatar, u.name, 'w-8 h-8 rounded-full object-cover border border-light-outline-variant') +
          '<a href="ho-so.html?u=' + esc(u.username) + '" class="flex-1 font-body text-body-sm text-light-on-surface truncate hover:underline">' + esc(u.name) + '</a><span class="font-label text-label-md text-light-primary tabular-nums">' + u.points + ' điểm</span></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">' + (period === 'week' ? 'Tuần' : 'Tháng') + ' này chưa có ai. Bài hữu ích của bạn có thể đứng đầu!</li>';
    }, function () {});
  }

  // ---------------- Sự kiện giao diện ----------------
  function editModal(p) {
    ui.modal({
      title: 'Sửa bài viết', submitLabel: 'Lưu bài',
      description: p.status === 'REVISION' ? 'Sau khi lưu, bài sẽ gửi lại cho Leader duyệt.' : '',
      fields: [
        { name: 'tag', label: 'Chủ đề', type: 'select', value: p.tag, options: Object.keys(TAGS).map(function (k) { return { value: k, label: TAGS[k] }; }) },
        { name: 'title', label: 'Tiêu đề', value: p.title, required: true },
        { name: 'body', label: 'Nội dung', type: 'textarea', rows: 8, value: p.body, required: true }
      ],
      onSubmit: function (v) {
        v.imageUrl = p.imageUrl || '';
        return api.put('/api/community/posts/' + p.id, v).then(function () { ui.toast('Đã lưu bài viết'); reload(); });
      }
    });
  }

  function report(type, id) {
    ui.modal({
      title: 'Báo cáo vi phạm', submitLabel: 'Gửi báo cáo',
      description: 'Leader sẽ xem xét. Nội dung bị nhiều người báo cáo sẽ tạm ẩn.',
      fields: [{ name: 'reason', label: 'Lý do', type: 'select', options: ['Quảng cáo, spam', 'Xúc phạm, gây hấn', 'Thông tin sai sự thật', 'Lộ thông tin cá nhân', 'Vi phạm bản quyền', 'Khác'] }],
      onSubmit: function (v) {
        return api.post('/api/community/report', { type: type, id: Number(id), reason: v.reason }).then(function (r) { ui.toast(r.message); if (type === 'POST') reload(); });
      }
    });
  }

  // ---------------- AI ----------------
  function aiImprove(btn) {
    var title = document.getElementById('post-title'), body = document.getElementById('post-body');
    if ((title.value + body.value).trim().length < 10) { ui.toast('Viết vài ý trước, AI sẽ giúp hoàn thiện', 'error'); return; }
    btn.disabled = true; var old = btn.innerHTML; btn.innerHTML = icon('hourglass_top') + 'AI đang viết…';
    api.post('/api/ai/assist', { kind: 'improve_post', title: title.value, body: body.value }).then(function (r) {
      if (r.engine === 'ai') { title.value = r.title; body.value = r.body; ui.toast('AI đã chỉnh bài, bạn đọc lại trước khi đăng nhé'); }
      else ui.toast(r.message);
      if (r.tag) { draft.tag = r.tag; renderComposeTags(); }
    }, function (er) { ui.toast(er.message, 'error'); }).then(function () { btn.disabled = false; btn.innerHTML = old; });
  }
  function aiBox(id, html) { var b = document.querySelector('[data-ai-box="' + id + '"]'); if (b) { b.hidden = false; b.innerHTML = html; } }
  function aiSummary(btn) {
    var id = btn.getAttribute('data-ai-sum'); btn.disabled = true;
    aiBox(id, '<span class="font-body text-body-sm text-light-on-surface-variant">AI đang tóm tắt…</span>');
    api.post('/api/ai/assist', { kind: 'summarize_post', postId: Number(id) }).then(function (r) {
      aiBox(id, '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-primary">' + icon('auto_awesome') + (r.engine === 'ai' ? 'Tóm tắt bởi AI' : 'Trích đoạn đầu (chưa có khóa AI)') + '</span>' +
        '<p class="font-body text-body-sm text-light-on-surface whitespace-pre-line">' + esc(r.summary) + '</p>');
    }, function (er) { aiBox(id, '<span class="font-body text-body-sm text-light-primary">' + esc(er.message) + '</span>'); btn.disabled = false; });
  }
  function personList(list) {
    return list.length ? '<ul class="flex flex-col gap-gutter-xs">' + list.map(function (m) {
      return '<li class="flex flex-wrap items-center justify-between gap-gutter-sm py-1 border-t border-light-outline-variant first:border-t-0"><span class="flex flex-col"><a href="ho-so.html?u=' + esc(m.username) + '" class="font-label text-label-md text-light-on-surface hover:underline">' + esc(m.fullName) + ' (@' + esc(m.username) + ')</a>' +
        '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(m.reason) + '</span></span><button type="button" data-dm="' + esc(m.username) + '" class="' + BTN_GHOST + '">' + icon('mail') + 'Nhắn riêng</button></li>';
    }).join('') + '</ul>' : '<span class="font-body text-body-sm text-light-on-surface-variant">Chưa tìm được ai phù hợp. Bạn thử bổ sung kỹ năng cần tìm vào bài.</span>';
  }
  function aiMatch(btn) {
    var id = btn.getAttribute('data-ai-match'); btn.disabled = true;
    aiBox(id, '<span class="font-body text-body-sm text-light-on-surface-variant">AI đang tìm người phù hợp…</span>');
    api.post('/api/ai/assist', { kind: 'teammates', postId: Number(id) }).then(function (r) {
      aiBox(id, '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-primary">' + icon('group_add') + (r.engine === 'ai' ? 'AI gợi ý' : 'Gợi ý theo từ khóa') + '</span>' + personList(r.matches));
      btn.disabled = false;
    }, function (er) { aiBox(id, '<span class="font-body text-body-sm text-light-primary">' + esc(er.message) + '</span>'); btn.disabled = false; });
  }
  function aiForMe(btn) {
    btn.disabled = true;
    var box = document.getElementById('ai-for-me-list');
    box.innerHTML = '<li class="font-body text-body-sm text-light-on-surface-variant">Đang tìm…</li>';
    api.post('/api/ai/assist', { kind: 'teammates' }).then(function (r) {
      box.innerHTML = r.posts.length ? r.posts.map(function (x) {
        return '<li class="py-1 border-t border-light-outline-variant first:border-t-0"><a href="cong-dong.html?post=' + x.id + '" class="font-label text-label-md text-light-on-surface hover:underline">' + esc(x.title) + '</a>' +
          '<span class="block font-body text-body-sm text-light-on-surface-variant">' + esc(x.reason) + '</span></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài tìm đồng đội hợp với hồ sơ của bạn. Cập nhật hồ sơ ở Tài khoản của tôi để gợi ý chính xác hơn.</li>';
      btn.disabled = false;
    }, function (er) { box.innerHTML = '<li class="font-body text-body-sm text-light-primary">' + esc(er.message) + '</li>'; btn.disabled = false; });
  }
  if (logged) {
    var asideEl = document.getElementById('side-topics').closest('aside');
    asideEl.insertAdjacentHTML('afterbegin', '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Tìm đồng đội cùng AI</h2>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">AI đọc hồ sơ của bạn và các bài "Tìm đồng đội" để gợi ý nhóm hợp với bạn.</p>' +
      '<button type="button" id="ai-for-me" class="' + BTN_GHOST + ' self-start">' + icon('auto_awesome') + 'Gợi ý cho tôi</button><ul id="ai-for-me-list" class="flex flex-col"></ul></section>');
  }
  document.addEventListener('click', function (e) {
    var t = e.target.closest('[data-dm]');
    if (!t) return;
    api.post('/api/chat/dm', { username: t.getAttribute('data-dm') }).then(function (r) { location.href = 'chat.html#' + r.slug; }, function (er) { ui.toast(er.message, 'error'); });
  });

  // Thẻ chủ đề (#sql…) và bình chọn câu trả lời
  document.addEventListener('click', function (e) {
    var h = e.target.closest('[data-hashtag]');
    if (h) { state.hashtag = state.hashtag === h.getAttribute('data-hashtag') ? '' : h.getAttribute('data-hashtag'); renderHashtagBar(); reload(); return; }
    var v = e.target.closest('[data-vote]');
    if (v) {
      if (!logged) { ui.toast('Đăng nhập để bình chọn'); return; }
      api.post('/api/community/comments/' + v.getAttribute('data-vote') + '/vote', { value: Number(v.getAttribute('data-v')) })
        .then(function () { loadComments(v.getAttribute('data-post')); }, function (er) { ui.toast(er.message, 'error'); });
    }
  });
  function renderHashtagBar() {
    var bar = document.getElementById('hashtag-bar');
    if (!bar) { var feed = document.getElementById('feed'); if (!feed) return; bar = document.createElement('div'); bar.id = 'hashtag-bar'; bar.className = 'flex flex-wrap items-center gap-1'; feed.parentNode.insertBefore(bar, feed); }
    api.get('/api/community/tags', { redirectOn401: false }).then(function (d) {
      bar.innerHTML = d.tags.length ? '<span class="font-label text-label-sm text-light-on-surface-variant mr-1">Thẻ phổ biến:</span>' + d.tags.map(function (t) {
        var on = state.hashtag === t.tag;
        return '<button type="button" data-hashtag="' + esc(t.tag) + '" aria-pressed="' + on + '" data-no-i18n class="px-2 py-0.5 rounded-full border font-label text-label-sm ' + (on ? 'bg-light-secondary text-light-on-secondary border-light-secondary' : 'border-light-outline-variant text-light-secondary') + '">#' + esc(t.tag) + ' <span class="opacity-70">' + t.n + '</span></button>';
      }).join('') + (state.hashtag ? '<button type="button" data-hashtag="' + esc(state.hashtag) + '" class="ml-1 font-label text-label-sm text-light-primary hover:underline">Bỏ lọc #' + esc(state.hashtag) + '</button>' : '') : '';
    }, function () {});
  }
  setTimeout(renderHashtagBar, 0);

  document.addEventListener('submit', function (e) {
    if (e.target.id === 'post-form') {
      e.preventDefault();
      var btn = e.target.querySelector('button[type=submit]');
      var body = { tag: draft.tag, title: document.getElementById('post-title').value.trim(), body: document.getElementById('post-body').value.trim(), imageUrl: draft.imageUrl, tags: (document.getElementById('post-hashtags') || {}).value || '' };
      btn.disabled = true;
      api.post('/api/community/posts', body).then(function (r) {
        ui.toast(r.message);
        draft.imageUrl = '';
        e.target.reset(); renderDraftImage();
        if (r.status === 'PENDING') { state.view = 'mine'; document.getElementById('view-select').value = 'mine'; }
        reload(); loadSidebar();
      }, function (er) { ui.toast(er.message, 'error'); }).then(function () { btn.disabled = false; });
      return;
    }
    if (e.target.id === 'search-form') {
      e.preventDefault();
      state.q = document.getElementById('search-q').value.trim();
      reload();
      return;
    }
    var cf = e.target.closest('[data-comment-form]');
    if (cf) {
      e.preventDefault();
      var id = cf.getAttribute('data-comment-form');
      var ta = cf.querySelector('textarea');
      if (!ta.value.trim()) return;
      var b = cf.querySelector('button'); b.disabled = true;
      api.post('/api/community/posts/' + id + '/comments', { body: ta.value.trim() }).then(function () { loadComments(id); }, function (er) { ui.toast(er.message, 'error'); b.disabled = false; });
    }
  });

  document.addEventListener('change', function (e) {
    if (e.target.id === 'view-select') {
      if (e.target.value !== 'all' && !logged) { e.target.value = 'all'; needLogin(); return; }
      state.view = e.target.value; reload();
    }
    if (e.target.id === 'post-file' && e.target.files[0]) {
      ui.toast('Đang tải ảnh…');
      ui.uploadImage(e.target.files[0], 'COMMUNITY', 1600).then(function (r) { draft.imageUrl = r.url; renderDraftImage(); }, function (er) { ui.toast(er.message, 'error'); });
      e.target.value = '';
    }
  });

  document.addEventListener('click', function (e) {
    var t;
    if ((t = e.target.closest('[data-period]'))) { period = t.getAttribute('data-period'); loadSidebar(); return; }
    if (e.target.closest('#ai-improve')) { aiImprove(e.target.closest('#ai-improve')); return; }
    if ((t = e.target.closest('[data-ai-sum]'))) { aiSummary(t); return; }
    if ((t = e.target.closest('[data-ai-match]'))) { aiMatch(t); return; }
    if (e.target.closest('#ai-for-me')) { aiForMe(e.target.closest('#ai-for-me')); return; }
    if ((t = e.target.closest('[data-solve]'))) {
      var spost = t.getAttribute('data-post'), sc = t.getAttribute('data-solve');
      api.post('/api/community/posts/' + spost + '/solve', { commentId: sc ? Number(sc) : null }).then(function () {
        ui.toast(sc ? 'Đã chọn lời giải hay nhất' : 'Đã bỏ chọn');
        var pp = findPost(spost); if (pp) { pp.solvedCommentId = sc ? Number(sc) : null; replaceCard(pp); }
      }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-compose-tag]'))) { draft.tag = t.getAttribute('data-compose-tag'); renderComposeTags(); return; }
    if (e.target.closest('[data-remove-draft-image]')) { draft.imageUrl = ''; renderDraftImage(); return; }
    if ((t = e.target.closest('[data-tag]'))) { state.tag = t.getAttribute('data-tag'); renderTabs(); reload(); window.scrollTo({ top: document.getElementById('tag-tabs').offsetTop - 120 }); return; }
    if (e.target.closest('[data-more]')) { state.page++; load(true); return; }
    if ((t = e.target.closest('[data-expand]'))) {
      var p0 = findPost(t.getAttribute('data-expand'));
      t.previousElementSibling.innerHTML = ui.richText(p0.body); t.remove(); return;
    }
    if ((t = e.target.closest('[data-like]'))) {
      if (!logged) return needLogin('Đăng nhập để bấm Hữu ích');
      var pid = t.getAttribute('data-like');
      api.post('/api/community/posts/' + pid + '/like').then(function (r) { var p = findPost(pid); p.liked = r.liked; p.likes = r.likes; replaceCard(p); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-save]'))) {
      if (!logged) return needLogin('Đăng nhập để lưu bài');
      var sid = t.getAttribute('data-save');
      api.post('/api/community/posts/' + sid + '/save').then(function (r) { var p = findPost(sid); p.saved = r.saved; replaceCard(p); ui.toast(r.saved ? 'Đã lưu bài' : 'Đã bỏ lưu'); });
      return;
    }
    if ((t = e.target.closest('[data-comments]'))) {
      var cid = t.getAttribute('data-comments');
      openComments[cid] = !openComments[cid];
      t.setAttribute('aria-expanded', openComments[cid]);
      if (openComments[cid]) loadComments(cid); else document.querySelector('[data-comment-box="' + cid + '"]').hidden = true;
      return;
    }
    if ((t = e.target.closest('[data-edit]'))) { editModal(findPost(t.getAttribute('data-edit'))); return; }
    if ((t = e.target.closest('[data-delete]'))) {
      var did = t.getAttribute('data-delete');
      ui.confirm('Xóa bài viết này?', 'Bài và mọi bình luận sẽ bị xóa, không khôi phục được.', 'Xóa bài').then(function (ok) {
        if (ok) api.del('/api/community/posts/' + did).then(function () { ui.toast('Đã xóa bài'); reload(); loadSidebar(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if ((t = e.target.closest('[data-report-post]'))) { report('POST', t.getAttribute('data-report-post')); return; }
    if ((t = e.target.closest('[data-report-comment]'))) { report('COMMENT', t.getAttribute('data-report-comment')); return; }
    if ((t = e.target.closest('[data-del-comment]'))) {
      var post = t.getAttribute('data-post');
      api.del('/api/community/comments/' + t.getAttribute('data-del-comment')).then(function () { loadComments(post); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-mod-pin]'))) {
      api.post('/api/leader/posts/' + t.getAttribute('data-mod-pin') + '/pin').then(function (r) { ui.toast(r.pinned ? 'Đã ghim bài' : 'Đã bỏ ghim'); reload(); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-mod-hide]'))) {
      var hid = t.getAttribute('data-mod-hide');
      ui.modal({
        title: 'Ẩn bài viết', submitLabel: 'Ẩn bài', description: 'Tác giả sẽ thấy lý do bạn ghi.',
        fields: [{ name: 'note', label: 'Lý do', type: 'textarea', rows: 2, value: 'Bài vi phạm quy tắc cộng đồng' }],
        onSubmit: function (v) { return api.post('/api/leader/posts/' + hid + '/hide', v).then(function () { ui.toast('Đã ẩn bài'); reload(); }); }
      });
    }
  });

  // Ctrl/Cmd+Enter gửi bình luận
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey) && e.target.closest('[data-comment-form]')) { e.preventDefault(); e.target.closest('form').requestSubmit(); }
  });

  renderComposer();
  renderTabs();
  loadSidebar();
  if (/[?&]view=mine/.test(location.search) && logged) { state.view = 'mine'; document.getElementById('view-select').value = 'mine'; }
  var deep = (location.search.match(/[?&]post=(\d+)/) || [])[1];
  if (deep) openComments[deep] = true;
  ui.load('feed', function () { return load(false); }).then(function () {
    if (deep) { var el = document.getElementById('post-' + deep); if (el) el.scrollIntoView({ block: 'start' }); }
  });
})();
