/* Tài khoản của tôi: tổng quan, thông tin, hồ sơ công khai (chờ duyệt), bài báo, sự kiện, tin nhắn, bảo mật */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  if (!MMC.Auth.token()) { location.replace('dang-nhap.html?next=' + encodeURIComponent('/tai-khoan.html')); return; }

  var CARD = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md';
  var BTN_SM = 'px-2.5 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface hover:bg-light-surface-container-low disabled:opacity-50';
  var TABS = [['tong-quan', 'Tổng quan', 'home'], ['thong-tin', 'Thông tin tài khoản', 'person'], ['ho-so', 'Hồ sơ công khai', 'badge'],
    ['bai-bao', 'Bài báo của tôi', 'article'], ['du-an', 'Dự án của tôi', 'workspaces'], ['su-kien', 'Sự kiện của tôi', 'event'], ['viec', 'Việc & điểm danh', 'task_alt'], ['hoat-dong', 'Hoạt động của tôi', 'timeline'], ['chung-nhan', 'Chứng nhận', 'workspace_premium'], ['ban-hoc', 'Bạn học & portfolio', 'diversity_3'], ['tin-nhan', 'Tin nhắn với Admin', 'forum'], ['bao-mat', 'Bảo mật', 'lock']];
  var ART = { PENDING: ['Chờ duyệt', 'text-light-on-surface-variant'], APPROVED: ['Đã đăng', 'text-light-secondary'], REVISION: ['Cần sửa', 'text-light-primary'], REJECTED: ['Không duyệt', 'text-light-outline'] };
  var ALIAS = { portfolio: 'ban-hoc' };
  var me = null, ov = null, tab = (location.hash || '#tong-quan').slice(1);
  tab = ALIAS[tab] || tab;

  function card(title, desc, inner, right) {
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-start justify-between gap-gutter-md pb-gutter-md border-b border-light-outline-variant">' +
      '<div class="flex flex-col gap-gutter-xs"><h2 class="font-title text-title-lg text-light-on-surface">' + esc(title) + '</h2>' +
      (desc ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(desc) + '</p>' : '') + '</div>' + (right || '') + '</div>' + inner + '</section>';
  }
  function badge(text, cls) {
    return '<span class="inline-flex px-2 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-low font-label text-label-sm whitespace-nowrap ' + (cls || '') + '">' + esc(text) + '</span>';
  }
  function panel(html) { ui.renderInto('acc-panel', html); }

  function renderTabs() {
    document.getElementById('acc-tabs').innerHTML = TABS.map(function (t) {
      var on = t[0] === tab;
      var n = t[0] === 'tin-nhan' && ov && ov.counts.newReplies ? ' <span class="ml-auto px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">' + ov.counts.newReplies + '</span>'
        : t[0] === 'bai-bao' && ov && ov.counts.articlesNeedFix ? ' <span class="ml-auto px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">' + ov.counts.articlesNeedFix + '</span>' : '';
      return '<a href="#' + t[0] + '"' + (on ? ' aria-current="page"' : '') + ' class="flex items-center gap-gutter-sm px-gutter-sm py-2.5 rounded border whitespace-nowrap font-label text-label-md ' +
        (on ? 'border-light-outline-variant bg-light-surface-container-lowest text-light-primary' : 'border-transparent text-light-on-surface-variant hover:bg-light-surface-container hover:text-light-on-surface') + '">' +
        '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + t[2] + '</span><span>' + t[1] + '</span>' + n + '</a>';
    }).join('');
  }

  function header() {
    document.getElementById('acc-name').textContent = me.fullName;
    document.getElementById('acc-role').textContent = (me.roleLabel || '') + (me.title ? ' • ' + me.title : '');
    var av = document.getElementById('acc-avatar');
    av.onerror = function () { av.onerror = null; av.src = 'assets/img/avatar.svg'; };
    if (me.avatarUrl) av.src = ui.mediaUrl(me.avatarUrl);
    av.alt = me.fullName;
    document.getElementById('acc-actions').innerHTML = (me.role === 'ADMIN' || me.role === 'LEADER'
      ? '<a href="admin/index.html" class="' + ui.BTN_SECONDARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">dashboard</span>Bảng quản trị</a>' : '') +
      '<button type="button" data-logout class="' + ui.BTN_PRIMARY + '">Đăng xuất</button>';
  }

  // ---------------- Tổng quan ----------------
  function showOverview() {
    var c = ov.counts, p = ov.profile, r = ov.request;
    var tile = function (n, label, href, hot) {
      return '<a href="#' + href + '" class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1 hover:border-light-outline">' +
        '<span class="font-headline text-headline-md tabular-nums ' + (hot ? 'text-light-primary' : 'text-light-on-surface') + '">' + n + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span></a>';
    };
    var todo = [];
    if (me.deleteRequestedAt) todo.push('<b class="text-light-error">Tài khoản sẽ bị xóa vào ' + esc(ui.fmtDate(new Date(new Date(me.deleteRequestedAt).getTime() + 7 * 864e5).toISOString())) + '.</b> <a href="#bao-mat" class="text-light-primary hover:underline">Hủy yêu cầu xóa</a> nếu muốn giữ lại.');
    if (me.mustChangePw) todo.push('<a href="#bao-mat" class="text-light-primary hover:underline">Đổi mật khẩu tạm</a> do Admin cấp.');
    if (!p && !(r && r.status === 'PENDING')) todo.push('Bạn chưa có hồ sơ công khai. <a href="#ho-so" class="text-light-primary hover:underline">Tạo hồ sơ</a> để xuất hiện ở trang Giới thiệu.');
    if (r && r.status === 'PENDING') todo.push('Hồ sơ công khai của bạn đang chờ Admin/Leader duyệt.');
    if (r && r.status === 'REJECTED') todo.push('Hồ sơ bị trả lại: <i>' + esc(r.reviewNote || '') + '</i>. <a href="#ho-so" class="text-light-primary hover:underline">Sửa và gửi lại</a>.');
    if (c.articlesNeedFix) todo.push('Có ' + c.articlesNeedFix + ' bài báo cần sửa theo góp ý. <a href="#bai-bao" class="text-light-primary hover:underline">Xem</a>.');
    if (c.newReplies) todo.push('Admin đã trả lời ' + c.newReplies + ' tin nhắn. <a href="#tin-nhan" class="text-light-primary hover:underline">Đọc</a>.');
    panel(card('Xin chào, ' + me.fullName, 'Mọi thứ của bạn trong cộng đồng Meta-mind-crew ở một chỗ.',
      '<div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-sm">' + tile(c.articles, 'Bài báo đã gửi', 'bai-bao', c.articlesNeedFix) + tile(c.events, 'Sự kiện sắp tham gia', 'su-kien') +
      tile(c.newReplies, 'Trả lời mới từ Admin', 'tin-nhan', c.newReplies) + tile(p ? 'Có' : (r && r.status === 'PENDING' ? 'Chờ duyệt' : 'Chưa'), 'Hồ sơ công khai', 'ho-so') + '</div>' +
      (todo.length ? '<div class="flex flex-col gap-gutter-xs"><h3 class="font-title text-title-md text-light-on-surface">Việc cần làm</h3><ul class="list-disc pl-5 flex flex-col gap-1 font-body text-body-sm text-light-on-surface">' +
        todo.map(function (t) { return '<li>' + t + '</li>'; }).join('') + '</ul></div>' : '<p class="font-body text-body-sm text-light-secondary">Bạn không có việc nào cần làm. Xem <a href="su-kien.html" class="underline">sự kiện sắp tới</a> nhé!</p>') +
      '<div class="flex flex-col gap-gutter-xs"><h3 class="font-title text-title-md text-light-on-surface">Lối tắt</h3><div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-sm">' +
      [['ho-so.html?me=1', 'brush', 'Trang cá nhân'], ['cv.html', 'description', 'CV của tôi'], ['viec-lam.html', 'work', 'Việc làm, thực tập'], ['nhom-hoc.html', 'groups', 'Nhóm học tập'],
        ['y-tuong.html', 'lightbulb', 'Gửi ý tưởng'], ['muon-do.html', 'inventory_2', 'Mượn đồ'], ['lich.html', 'calendar_month', 'Lịch chung'], ['thong-bao.html#cai-dat', 'notifications', 'Cài đặt thông báo']].map(function (l) {
        return '<a href="' + l[0] + '" class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest flex items-center gap-gutter-xs font-label text-label-md hover:bg-light-surface-container-low">' +
          '<span class="material-symbols-outlined text-[20px] text-light-secondary" aria-hidden="true">' + l[1] + '</span>' + l[2] + '</a>';
      }).join('') + '</div></div>'));
  }

  // ---------------- Thông tin tài khoản ----------------
  function showInfo() {
    panel(card('Thông tin tài khoản', 'Tên đăng nhập @' + me.username + ' không đổi được. Liên hệ Admin nếu cần đổi.',
      '<form id="info-form" class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-md" novalidate>' +
      '<div class="sm:col-span-2">' + ui.imageField('avatarUrl', 'Ảnh đại diện', me.avatarUrl, 'AVATAR') + '</div>' +
      field('fullName', 'Họ và tên', me.fullName) + field('email', 'Email', me.email, 'email') + field('school', 'Trường', me.school) + field('major', 'Ngành học', me.major) +
      '<div class="sm:col-span-2 flex justify-end"><button type="submit" class="' + ui.BTN_PRIMARY + '">Lưu thông tin</button></div></form>'));
    var f = document.getElementById('info-form');
    ui.bindImageFields(f);
    f.addEventListener('submit', function (e) {
      e.preventDefault();
      var v = {};
      ['fullName', 'email', 'school', 'major', 'avatarUrl'].forEach(function (k) { var x = f.elements[k].value.trim(); if (x) v[k] = x; });
      var b = f.querySelector('button[type=submit]');
      b.disabled = true;
      api.put('/api/auth/me', v).then(function (d) { me = d.user; MMC.Auth.updateUser(me); header(); ui.toast('Đã lưu thông tin'); }, function (er) { ui.toast(er.message, 'error'); })
        .then(function () { b.disabled = false; });
    });
  }
  function field(name, label, value, type, attrs) {
    return '<label class="flex flex-col gap-gutter-xs font-label text-label-md text-light-on-surface">' + esc(label) +
      '<input name="' + name + '" type="' + (type || 'text') + '" value="' + esc(value || '') + '" ' + (attrs || '') + ' class="' + ui.INPUT_CLS + '"></label>';
  }
  function area(name, label, value, hint) {
    return '<label class="flex flex-col gap-gutter-xs font-label text-label-md text-light-on-surface sm:col-span-2">' + esc(label) +
      '<textarea name="' + name + '" rows="3" class="' + ui.INPUT_CLS + '">' + esc(value || '') + '</textarea>' +
      (hint ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(hint) + '</span>' : '') + '</label>';
  }

  // ---------------- Hồ sơ công khai ----------------
  function showProfile() {
    var r = ov.request, p = ov.profile, staff = me.role === 'ADMIN' || me.role === 'LEADER';
    var src = r && r.status === 'PENDING' ? r.data : p ? p : { fullName: me.fullName, school: me.school, major: me.major, email: me.email, avatarUrl: me.avatarUrl };
    var list = function (x) { return Array.isArray(x) ? x.join('\n') : (x || ''); };
    var state = r && r.status === 'PENDING' ? badge('Đang chờ duyệt', 'text-light-on-surface-variant')
      : r && r.status === 'REJECTED' ? badge('Bị trả lại', 'text-light-primary') : p ? badge(p.isKeyMember ? 'Đang hiện trên trang Giới thiệu' : 'Đã duyệt', 'text-light-secondary') : badge('Chưa có hồ sơ');
    panel(card('Hồ sơ công khai', staff ? 'Thông tin hiện trên trang Giới thiệu. Bạn là ' + (me.role === 'ADMIN' ? 'Admin' : 'Leader') + ' nên bấm lưu là hồ sơ hiện ngay, không cần chờ duyệt.' : 'Thông tin hiện trên trang Giới thiệu. Bản sửa được Admin/Leader duyệt rồi mới hiện.',
      (r && r.status === 'REJECTED' && r.reviewNote ? '<p class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm">Góp ý của người duyệt: ' + esc(r.reviewNote) + '</p>' : '') +
      '<form id="profile-form" class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-md" novalidate>' +
      '<div class="sm:col-span-2">' + ui.imageField('avatarUrl', 'Ảnh hồ sơ (nên dùng ảnh chân dung)', src.avatarUrl, 'PROFILE') + '</div>' +
      field('fullName', 'Họ tên hiển thị *', src.fullName, 'text', 'maxlength="120" required') + field('position', 'Vai trò trong cộng đồng', src.position, 'text', 'placeholder="vd: Thành viên nhóm Dữ liệu" maxlength="120"') +
      field('major', 'Chuyên ngành', src.major) + field('school', 'Trường', src.school) + field('yearLabel', 'Năm học', src.yearLabel, 'text', 'placeholder="vd: Năm 3"') +
      field('field', 'Lĩnh vực', src.field, 'text', 'placeholder="vd: Công nghệ & Hệ thống"') + field('email', 'Email liên hệ công khai', src.email, 'email') +
      field('contactExtra', 'Liên hệ khác', src.contactExtra, 'text', 'placeholder="vd: fb.com/ten-ban hoặc t.me/ten-ban"') +
      area('shortBio', 'Giới thiệu ngắn', src.shortBio) +
      area('experiences', 'Kinh nghiệm', list(src.experiences), 'Mỗi dòng một ý, tối đa 10 dòng') +
      area('achievements', 'Thành tích', list(src.achievements), 'Mỗi dòng một ý') + area('certificates', 'Chứng chỉ', list(src.certificates), 'Mỗi dòng một ý') +
      '<div class="sm:col-span-2 flex flex-wrap justify-end gap-gutter-sm">' + (r && r.status === 'PENDING' ? '<button type="button" id="cancel-request" class="' + ui.BTN_SECONDARY + '">Rút lại bản đang chờ</button>' : '') +
      (staff && p && p.slug ? '<a href="thanh-vien/' + encodeURIComponent(p.slug) + '" class="' + ui.BTN_SECONDARY + '">Xem hồ sơ của tôi</a>' : '') +
      '<button type="submit" class="' + ui.BTN_PRIMARY + '">' + (staff ? 'Lưu & hiện trên trang Giới thiệu' : r && r.status === 'PENDING' ? 'Cập nhật bản chờ duyệt' : 'Gửi để duyệt') + '</button></div></form>', state));
    var f = document.getElementById('profile-form');
    ui.bindImageFields(f);
    f.addEventListener('submit', function (e) {
      e.preventDefault();
      var v = {};
      ['avatarUrl', 'fullName', 'position', 'major', 'school', 'yearLabel', 'field', 'email', 'contactExtra', 'shortBio', 'experiences', 'achievements', 'certificates']
        .forEach(function (k) { v[k] = f.elements[k].value.trim(); });
      if (!v.fullName) { ui.toast('Vui lòng nhập họ tên hiển thị', 'error'); return; }
      var b = f.querySelector('button[type=submit]');
      b.disabled = true;
      api.post('/api/me/profile-request', v).then(function (res) { ui.toast(res.message); return reload(); }, function (er) { ui.toast(er.message, 'error'); b.disabled = false; });
    });
    var c = document.getElementById('cancel-request');
    if (c) c.addEventListener('click', function () { api.del('/api/me/profile-request').then(reload); });
  }

  // ---------------- Bài báo ----------------
  var myArticles = [];
  function showArticles() {
    return api.get('/api/me/articles').then(function (d) {
      myArticles = d.articles;
      panel(card('Bài báo của tôi', 'Gửi bài báo, phỏng vấn có nhắc tới thành viên hoặc dự án. Bài được duyệt sẽ hiện ở trang Bài báo.',
        (myArticles.length ? '<ul class="flex flex-col gap-gutter-sm">' + myArticles.map(function (a) {
          var st = ART[a.status] || [a.status, ''];
          return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1">' +
            '<div class="flex flex-wrap items-start justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(a.title) + '</span>' + badge(st[0], st[1]) + '</div>' +
            '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(a.source) + (a.publishedDate ? ' • ' + ui.fmtDate(a.publishedDate) : '') + ' • gửi ' + esc(ui.fmtRelative(a.createdAt)) + '</span>' +
            (a.reviewNote ? '<span class="font-body text-body-sm text-light-on-surface">Góp ý: ' + esc(a.reviewNote) + '</span>' : '') +
            (a.status === 'PENDING' || a.status === 'REVISION' ? '<div><button type="button" data-edit-article="' + a.id + '" class="' + BTN_SM + '">' + (a.status === 'REVISION' ? 'Sửa và gửi lại' : 'Sửa') + '</button></div>' : '') + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn chưa gửi bài báo nào.</p>'),
        '<button type="button" id="new-article" class="' + ui.BTN_PRIMARY + '">Gửi bài báo mới</button>'));
    });
  }
  function articleModal(a) {
    var isNew = !a;
    a = a || {};
    ui.modal({
      title: isNew ? 'Gửi bài báo mới' : 'Sửa bài báo', submitLabel: isNew ? 'Gửi để duyệt' : 'Gửi lại',
      fields: [
        { name: 'title', label: 'Tiêu đề bài', required: true, value: a.title },
        { name: 'source', label: 'Nguồn báo', required: true, value: a.source, placeholder: 'vd: Báo Thanh Niên' },
        { name: 'publishedDate', label: 'Ngày đăng', type: 'date', value: a.publishedDate },
        { name: 'url', label: 'Liên kết bài viết', type: 'url', value: a.url, placeholder: 'https://…' },
        { name: 'summary', label: 'Tóm tắt ngắn', type: 'textarea', value: a.summary }
      ],
      onSubmit: function (v) {
        Object.keys(v).forEach(function (k) { if (v[k] === '') v[k] = null; });
        var p = isNew ? api.post('/api/articles/submit', v) : api.put('/api/me/articles/' + a.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã gửi bài, chờ duyệt' : 'Đã gửi lại bài'); reload(); });
      }
    });
  }

  // ---------------- Sự kiện ----------------
  var tickets = [];
  function showEvents() {
    return Promise.all([api.get('/api/me/events'), api.get('/api/me/tickets')]).then(function (r) {
      var d = r[0], tk = {};
      tickets = r[1].tickets;
      tickets.forEach(function (t) { tk[t.eventId] = t; });
      panel(card('Sự kiện của tôi', 'Đưa vé QR cho ban tổ chức quét ở cửa để điểm danh. Sau sự kiện, bạn nhận phiếu đánh giá trong chuông.',
        d.events.length ? '<ul class="flex flex-col gap-gutter-sm">' + d.events.map(function (e) {
          var t = tk[e.id] || {};
          var acts = '';
          if (!e.past && t.ticketCode) acts += '<button type="button" data-ticket="' + e.id + '" class="' + BTN_SM + ' inline-flex items-center gap-1"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">qr_code_2</span>Vé QR</button>';
          if (!e.past && t.meetLink) acts += '<a href="' + esc(t.meetLink) + '" target="_blank" rel="noopener" class="' + BTN_SM + ' inline-flex items-center gap-1"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">videocam</span>Vào phòng online</a>';
          if (e.past) acts += '<a href="khao-sat.html?e=' + e.id + '" class="' + BTN_SM + '">Đánh giá sự kiện</a>';
          else acts += '<button type="button" data-cancel-event="' + e.id + '" class="' + BTN_SM + '">Hủy đăng ký</button>';
          return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-wrap items-center justify-between gap-gutter-sm">' +
            '<div class="flex flex-col"><span class="font-title text-title-md text-light-on-surface">' + esc(e.title) + '</span>' +
            '<span class="font-label text-label-sm text-light-on-surface-variant">' + ui.fmtDate(e.eventDate) + (e.location ? ' • ' + esc(e.location) : '') + (t.checkedInAt ? ' • <span class="text-light-secondary">đã điểm danh</span>' : '') + '</span></div>' +
            '<div class="flex flex-wrap items-center gap-gutter-xs">' + (e.past ? badge('Đã diễn ra', 'text-light-outline') : '') + acts + '</div></li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn chưa đăng ký sự kiện nào. <a href="su-kien.html" class="text-light-primary hover:underline">Xem sự kiện sắp tới</a>.</p>',
        '<a href="su-kien.html" class="' + ui.BTN_SECONDARY + '">Tất cả sự kiện</a>'));
    });
  }
  function showTicket(eventId) {
    var t = tickets.filter(function (x) { return String(x.eventId) === String(eventId); })[0];
    if (!t) return;
    var m = ui.modal({ title: 'Vé: ' + t.title, cancelLabel: 'Đóng', description: ui.fmtDate(t.eventDate) + (t.startTime ? ' • ' + t.startTime : '') + (t.location ? ' • ' + t.location : ''),
      html: '<div class="flex flex-col items-center gap-gutter-sm"><div id="tk-qr" class="p-3 bg-white rounded border border-light-outline-variant" role="img" aria-label="Mã QR vé ' + esc(t.ticketCode) + '"></div>' +
        '<code class="font-mono text-mono-sm tracking-widest select-all">' + esc(t.ticketCode) + '</code>' +
        (t.checkedInAt ? '<span class="font-label text-label-md text-light-secondary">Đã điểm danh lúc ' + esc(ui.fmtTime(t.checkedInAt)) + '</span>' : '<span class="font-body text-body-sm text-light-on-surface-variant text-center">Tăng độ sáng màn hình khi đưa vé cho ban tổ chức quét.</span>') + '</div>' });
    ui.loadQrLib().then(function () { var b = m.el.querySelector('#tk-qr'); if (b) new QRCode(b, { text: 'MMC:' + t.ticketCode, width: 220, height: 220, correctLevel: QRCode.CorrectLevel.M }); },
      function () { var b = m.el.querySelector('#tk-qr'); if (b) b.textContent = 'Không tải được mã QR, hãy đọc mã vé cho ban tổ chức.'; });
  }

  // ---------------- Việc được giao (Leader giao trong nhóm) ----------------
  var TASK = { TODO: 'Cần làm', DOING: 'Đang làm', DONE: 'Xong' };
  function attendanceHtml(a) {
    var open = a.open.filter(function (s) { return !s.checked; });
    var done = a.open.filter(function (s) { return s.checked; });
    if (!a.open.length) return '';
    return '<div class="flex flex-col gap-gutter-sm p-gutter-md rounded border border-light-primary bg-light-surface-container-lowest">' +
      '<span class="font-title text-title-md text-light-on-surface">Điểm danh đang mở</span>' +
      open.map(function (s) {
        return '<form data-att-form="' + s.id + '" class="flex flex-wrap items-end gap-gutter-sm"><div class="flex flex-col gap-1"><span class="font-label text-label-md text-light-on-surface">' + esc(s.title) + ' · ' + esc(s.groupName) + '</span>' +
          '<label for="att-' + s.id + '" class="font-label text-label-sm text-light-on-surface-variant">Mã 4 số Leader đọc tại buổi (đóng lúc ' + ui.fmtTime(s.closesAt) + ')</label>' +
          '<input id="att-' + s.id + '" inputmode="numeric" maxlength="4" pattern="[0-9]{4}" required class="w-32 font-mono tracking-[0.3em] ' + ui.INPUT_CLS + '"></div>' +
          '<button type="submit" class="' + ui.BTN_PRIMARY + '">Điểm danh</button></form>';
      }).join('') +
      done.map(function (s) { return '<span class="font-label text-label-md text-light-secondary">Đã điểm danh: ' + esc(s.title) + '</span>'; }).join('') + '</div>';
  }
  document.addEventListener('submit', function (e) {
    var f = e.target.closest('[data-att-form]');
    if (!f) return;
    e.preventDefault();
    var id = f.getAttribute('data-att-form'), b = f.querySelector('button'); b.disabled = true;
    api.post('/api/attendance/' + id + '/check', { code: f.querySelector('input').value.trim() }).then(function (r) { ui.toast(r.message); showTasks(); }, function (er) { ui.toast(er.message, 'error'); b.disabled = false; });
  });
  function showTasks() {
    return Promise.all([api.get('/api/me/tasks'), api.get('/api/me/attendance')]).then(function (res) {
      var d = res[0];
      panel(attendanceHtml(res[1]) + card('Việc được giao', 'Việc Leader giao cho bạn trong nhóm. Bấm để chuyển trạng thái khi bắt đầu hoặc làm xong.',
        d.tasks.length ? '<ul class="flex flex-col gap-gutter-sm">' + d.tasks.map(function (t) {
          var next = t.status === 'TODO' ? 'DOING' : t.status === 'DOING' ? 'DONE' : null;
          return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-wrap items-center justify-between gap-gutter-sm">' +
            '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface break-words">' + esc(t.title) + '</span>' +
            '<span class="font-label text-label-sm ' + (t.overdue ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(t.groupName) + ' • ' + TASK[t.status] +
            (t.dueDate ? ' • hạn ' + ui.fmtDate(t.dueDate) + (t.overdue ? ' (quá hạn)' : '') : '') + '</span></div>' +
            (next ? '<button type="button" data-task-next="' + t.id + '" data-to="' + next + '" class="' + BTN_SM + '">' + (next === 'DOING' ? 'Bắt đầu làm' : 'Đánh dấu xong') + '</button>' : badge('Đã xong', 'text-light-secondary')) + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn chưa được giao việc nào.</p>'));
    });
  }
  document.addEventListener('click', function (e) {
    var t = e.target.closest('[data-task-next]');
    if (!t) return;
    t.disabled = true;
    api.put('/api/leader/tasks/' + t.getAttribute('data-task-next'), { status: t.getAttribute('data-to') }).then(function () { ui.toast('Đã cập nhật'); showTasks(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
  });

  // ---------------- Tin nhắn ----------------
  function showMessages() {
    return api.get('/api/me/messages').then(function (d) {
      ov.counts.newReplies = 0;
      renderTabs();
      panel(card('Tin nhắn với Admin', 'Hỏi đáp, góp ý hoặc nhờ hỗ trợ. Admin trả lời ngay tại đây.',
        '<form id="msg-form" class="flex flex-col gap-gutter-sm"><label for="msg-text" class="sr-only">Nội dung tin nhắn</label>' +
        '<textarea id="msg-text" rows="3" maxlength="2000" placeholder="Nhập nội dung cần gửi Admin…" class="' + ui.INPUT_CLS + '"></textarea>' +
        '<div class="flex justify-end"><button type="submit" class="' + ui.BTN_PRIMARY + '">Gửi tin nhắn</button></div></form>' +
        (d.messages.length ? '<ul class="flex flex-col gap-gutter-md">' + d.messages.map(function (m) {
          return '<li class="flex flex-col gap-gutter-xs"><div class="self-end max-w-[85%] px-3 py-2 rounded-md bg-light-primary text-light-on-primary font-body text-body-sm whitespace-pre-line">' + esc(m.content) + '</div>' +
            '<span class="self-end font-label text-label-sm text-light-outline">' + esc(ui.fmtRelative(m.createdAt)) + (m.isRead ? ' • Admin đã xem' : '') + '</span>' +
            (m.reply ? '<div class="self-start max-w-[85%] px-3 py-2 rounded-md bg-light-surface-container-low border border-light-outline-variant font-body text-body-sm text-light-on-surface whitespace-pre-line">' + esc(m.reply) + '</div>' +
              '<span class="self-start font-label text-label-sm text-light-outline">' + esc(m.repliedByName || 'Admin') + ' • ' + esc(ui.fmtRelative(m.repliedAt)) + '</span>' : '') + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có tin nhắn nào.</p>')));
      document.getElementById('msg-form').addEventListener('submit', function (e) {
        e.preventDefault();
        var t = document.getElementById('msg-text').value.trim();
        if (!t) return;
        api.post('/api/messages', { content: t }).then(function () { ui.toast('Đã gửi tin nhắn'); showMessages(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    });
  }

  // ---------------- Bảo mật ----------------
  function showSecurity() {
    return Promise.all([api.get('/api/me/sessions'), api.get('/api/auth/2fa'), api.get('/api/me/logins').catch(function () { return { events: [], failed7d: 0 }; }),
      api.get('/api/me/passkeys').catch(function () { return { passkeys: [] }; })]).then(function (res) {
      var d = res[0], tf = res[1], lg = res[2], pks = res[3].passkeys;
      var REASON = { OK: 'Đăng nhập thành công', WRONG_PASSWORD: 'Sai mật khẩu', LOCKED: 'Tạm khóa do sai nhiều lần', WRONG_2FA: 'Sai mã xác thực 2 lớp' };
      var history = lg.events.length ? '<ul class="flex flex-col divide-y divide-light-outline-variant">' + lg.events.map(function (e) {
        return '<li class="py-2 flex items-start gap-gutter-sm"><span class="material-symbols-outlined text-[20px] ' + (e.success ? 'text-light-secondary' : 'text-light-error') + '" aria-hidden="true">' + (e.success ? 'check_circle' : 'error') + '</span>' +
          '<span class="flex flex-col min-w-0"><span class="font-body text-body-sm text-light-on-surface">' + esc(REASON[e.reason] || e.reason || '') + ' · ' + esc(e.device || 'Thiết bị khác') + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant break-all">' + esc(new Date(e.createdAt).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' })) + (e.ip ? ' • IP ' + esc(e.ip) : '') + '</span></span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có lượt đăng nhập nào được ghi lại.</p>';
      var pkCard = card('Passkey (vân tay, Face ID)', 'Đăng nhập không cần mật khẩu: máy hỏi vân tay, khuôn mặt hoặc mã PIN. An toàn hơn mật khẩu vì không thể bị lừa nhập vào trang giả.',
        (ui.passkey.supported() ? '' : '<p class="font-body text-body-sm text-light-error">Trình duyệt này chưa hỗ trợ passkey.</p>') +
        (pks.length ? '<ul class="flex flex-col gap-gutter-sm">' + pks.map(function (k) {
          return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-sm"><span class="flex flex-col min-w-0">' +
            '<span class="font-body text-body-sm text-light-on-surface">' + esc(k.name || 'Passkey') + '</span><span class="font-label text-label-sm text-light-on-surface-variant">Thêm ' + esc(ui.fmtDate(k.createdAt)) +
            (k.lastUsedAt ? ' · dùng ' + esc(ui.fmtRelative(k.lastUsedAt)) : ' · chưa dùng') + '</span></span>' +
            '<button type="button" data-pk-del="' + k.id + '" class="shrink-0 h-9 px-3 rounded border border-light-outline-variant font-label text-label-sm text-light-error hover:bg-light-error-container">Xóa</button></li>';
        }).join('') + '</ul>' : '') +
        '<button type="button" data-pk-add class="self-start ' + (pks.length ? ui.BTN_SECONDARY : ui.BTN_PRIMARY) + '"' + (ui.passkey.supported() ? '' : ' disabled') + '><span class="material-symbols-outlined text-[18px]" aria-hidden="true">fingerprint</span>Thêm passkey cho thiết bị này</button>');
      var delAt = me.deleteRequestedAt ? new Date(new Date(me.deleteRequestedAt).getTime() + 7 * 864e5) : null;
      var dataCard = card('Dữ liệu của bạn', 'Tải về một tệp .zip gồm hồ sơ, bài viết, bình luận, tin nhắn chat, dự án, đăng ký sự kiện, chứng nhận, nhật ký đăng nhập. Không có mật khẩu hay mã bảo mật.',
        '<a href="#" data-export class="self-start ' + ui.BTN_SECONDARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">download</span>Tải dữ liệu của tôi</a>');
      var delCard = card('Xóa tài khoản', delAt ? 'Tài khoản sẽ bị xóa vào ' + ui.fmtDate(delAt.toISOString()) + '. Tới lúc đó bạn vẫn dùng bình thường và có thể hủy.'
          : 'Sau 7 ngày, tên, email, ảnh, hồ sơ, passkey và phiên đăng nhập bị xóa; bài viết và dự án còn lại hiện tên "Thành viên đã rời". Trong 7 ngày bạn có thể hủy.',
        delAt ? '<div role="alert" class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm">Đã yêu cầu xóa tài khoản.</div>' +
          '<button type="button" data-del-cancel class="self-start ' + ui.BTN_PRIMARY + '">Hủy yêu cầu xóa, giữ tài khoản</button>'
          : '<button type="button" data-del-req class="self-start h-10 px-gutter-md rounded border border-light-error text-light-error font-label text-label-md hover:bg-light-error-container">Yêu cầu xóa tài khoản</button>');
      panel(pkCard + card('Xác thực 2 lớp', tf.enabled ? 'Đang bật: đăng nhập cần thêm mã 6 số từ điện thoại. Còn ' + tf.backupLeft + ' mã dự phòng.' : 'Chưa bật. Bật để tài khoản an toàn kể cả khi lộ mật khẩu.',
        '<button type="button" data-2fa class="self-start ' + (tf.enabled ? ui.BTN_SECONDARY : ui.BTN_PRIMARY) + '">' + (tf.enabled ? 'Quản lý / tắt xác thực 2 lớp' : 'Bật xác thực 2 lớp') + '</button>') +
        card('Đổi mật khẩu', me.mustChangePw ? 'Bạn đang dùng mật khẩu tạm do Admin cấp, hãy đổi ngay.' : 'Ít nhất 8 ký tự, có cả chữ và số. Các thiết bị khác sẽ bị đăng xuất.',
        '<form id="pw-form" class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-md" novalidate>' +
        field('currentPassword', 'Mật khẩu hiện tại', '', 'password', 'autocomplete="current-password"') + field('newPassword', 'Mật khẩu mới', '', 'password', 'autocomplete="new-password"') +
        field('confirm', 'Nhập lại mật khẩu mới', '', 'password', 'autocomplete="new-password"') +
        '<div class="sm:col-span-3 flex justify-end"><button type="submit" class="' + ui.BTN_PRIMARY + '">Đổi mật khẩu</button></div></form>') +
        card('Thiết bị đang đăng nhập', 'Thấy thiết bị lạ? Bấm "Đăng xuất các thiết bị khác" rồi đổi mật khẩu.',
          '<ul class="flex flex-col gap-gutter-sm">' + d.sessions.map(function (s) {
            return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-sm">' +
              '<span class="flex flex-col min-w-0"><span class="font-body text-body-sm text-light-on-surface">' + esc(device(s.userAgent)) + (s.current ? ' ' + badge('Thiết bị này', 'text-light-secondary') : '') + '</span>' +
              '<span class="font-label text-label-sm text-light-on-surface-variant break-all">Hoạt động ' + esc(ui.fmtRelative(s.lastSeenAt)) + (s.ip ? ' • IP ' + esc(s.ip) : '') + '</span></span>' +
              (s.current ? '' : '<button type="button" data-revoke="' + s.id + '" class="shrink-0 inline-flex items-center gap-1 h-9 px-3 rounded border border-light-outline-variant font-label text-label-sm text-light-error hover:bg-light-error-container" aria-label="Đăng xuất ' + esc(device(s.userAgent)) + '">' +
                '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">logout</span>Đăng xuất</button>') + '</li>';
          }).join('') + '</ul>',
          d.sessions.length > 1 ? '<button type="button" id="logout-others" class="' + ui.BTN_SECONDARY + '">Đăng xuất các thiết bị khác</button>' : '') +
        card('Lịch sử đăng nhập', '30 lượt gần nhất trong 90 ngày. Bị tạm khóa hay đăng nhập từ thiết bị mới, bạn nhận thông báo và email.',
          (lg.failed7d ? '<p role="alert" class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm"><b>' + lg.failed7d +
            ' lần đăng nhập sai trong 7 ngày qua.</b> Nếu không phải bạn, hãy đổi mật khẩu và bật xác thực 2 lớp.</p>' : '') + history) + dataCard + delCard);
      document.getElementById('acc-panel').querySelectorAll('[data-revoke]').forEach(function (b) {
        b.addEventListener('click', function () {
          b.disabled = true;
          api.del('/api/me/sessions/' + b.getAttribute('data-revoke')).then(function () { ui.toast('Đã đăng xuất thiết bị'); showSecurity(); }, function (er) { b.disabled = false; ui.toast(er.message, 'error'); });
        });
      });
      var f = document.getElementById('pw-form');
      f.addEventListener('submit', function (e) {
        e.preventDefault();
        if (f.elements.newPassword.value !== f.elements.confirm.value) { ui.toast('Mật khẩu nhập lại không khớp', 'error'); return; }
        api.post('/api/auth/change-password', { currentPassword: f.elements.currentPassword.value, newPassword: f.elements.newPassword.value }).then(function (r) {
          ui.toast(r.message || 'Đã đổi mật khẩu'); me.mustChangePw = false; MMC.Auth.updateUser(me); showSecurity();
        }, function (er) { ui.toast(er.message, 'error'); });
      });
      var lo = document.getElementById('logout-others');
      if (lo) lo.addEventListener('click', function () { api.post('/api/me/sessions/logout-others').then(function (r) { ui.toast('Đã đăng xuất ' + r.sessions + ' thiết bị'); showSecurity(); }); });
    });
  }
  function device(ua) {
    ua = ua || '';
    var os = /Android/i.test(ua) ? 'Android' : /iPhone|iPad/i.test(ua) ? 'iPhone/iPad' : /Windows/i.test(ua) ? 'Windows' : /Mac OS/i.test(ua) ? 'macOS' : /Linux/i.test(ua) ? 'Linux' : 'Thiết bị khác';
    var br = /Edg\//.test(ua) ? 'Edge' : /OPR\//.test(ua) ? 'Opera' : /Chrome\//.test(ua) ? 'Chrome' : /Firefox\//.test(ua) ? 'Firefox' : /Safari\//.test(ua) ? 'Safari' : 'Trình duyệt';
    return br + ' trên ' + os;
  }

  // ---------------- Bạn học & portfolio ----------------
  function showBuddies() {
    return api.get('/api/me/buddies').then(function (b) {
      var link = location.origin + '/@' + me.username;
      var buddyHtml = b.buddies.length ? '<ul class="grid grid-cols-1 md:grid-cols-3 gap-gutter-md">' + b.buddies.map(function (x) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm">' +
          '<div class="flex items-center gap-gutter-sm min-w-0">' + ui.avatar(x.avatar, x.fullName, 'w-11 h-11') + '<div class="flex flex-col min-w-0"><a href="ho-so.html?u=' + encodeURIComponent(x.username) + '" class="font-title text-title-md hover:text-light-primary truncate" data-no-i18n>' + esc(x.fullName) + '</a>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant truncate">' + esc(x.school || '') + '</span></div></div>' +
          '<ul class="flex flex-col gap-1 font-body text-body-sm text-light-on-surface">' + (x.reasons || []).slice(0, 4).map(function (r) { return '<li class="flex gap-1.5"><span class="material-symbols-outlined text-[16px] text-light-secondary mt-0.5" aria-hidden="true">check</span><span>' + esc(r) + '</span></li>'; }).join('') + '</ul>' +
          '<div class="flex flex-wrap gap-gutter-xs mt-auto"><button type="button" data-buddy-msg="' + x.id + '" data-name="' + esc(x.fullName) + '" class="' + ui.BTN_PRIMARY + '">Làm quen</button>' +
          '<button type="button" data-buddy-hide="' + x.id + '" class="' + ui.BTN_SECONDARY + '">Bỏ qua</button></div></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Tuần này chưa tìm được ai phù hợp.' + (b.missing.length ? ' Thêm ' + esc(b.missing.join(' và ')) + ' để gợi ý chính xác hơn.' : '') + '</p>';
      panel(card('Bạn học tuần này', 'Mỗi thứ Hai, web gợi ý 3 người có điểm chung với bạn: kỹ năng, trường, ngành, nhóm, giờ rảnh.', buddyHtml +
          (b.missing.length ? '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn còn thiếu: ' + esc(b.missing.join(', ')) + '. Kỹ năng sửa ở <a class="underline text-light-secondary" href="ho-so.html?me=1">Trang cá nhân</a>, giờ rảnh ở ngay dưới.</p>' : '')) +
        card('Portfolio công khai', 'Trang hồ sơ năng lực có link ngắn để gửi nhà tuyển dụng: dự án, kỹ năng, chứng nhận, thử thách, lộ trình đã xong. Không hiện số điện thoại.',
          '<label class="flex items-center gap-gutter-sm font-body text-body-md"><input id="pf-public" type="checkbox"' + (me.portfolioPublic ? ' checked' : '') + ' class="w-5 h-5 rounded-sm border-light-outline text-light-primary"> Công khai portfolio</label>' +
          '<div class="flex flex-wrap items-center gap-gutter-xs"><code class="px-2 py-1 rounded bg-light-surface-container-high font-label text-label-md break-all">' + esc(link) + '</code>' +
          '<a href="/@' + encodeURIComponent(me.username) + '" target="_blank" rel="noopener" class="' + ui.BTN_SECONDARY + '">Xem portfolio</a></div>' +
          '<form id="ft-form" class="flex flex-col gap-gutter-xs" novalidate><label for="ft" class="font-label text-label-md">Giờ rảnh để học cùng (dùng cho gợi ý bạn học)</label>' +
          '<div class="flex flex-wrap gap-gutter-xs"><input id="ft" maxlength="200" value="' + esc(b.freeTime || '') + '" placeholder="Ví dụ: tối thứ 3, thứ 5, sáng chủ nhật" class="' + ui.INPUT_CLS + ' flex-1 min-w-[220px]">' +
          '<button type="submit" class="' + ui.BTN_PRIMARY + '">Lưu</button></div></form>'));
      document.getElementById('pf-public').addEventListener('change', function (e) {
        api.put('/api/me/portfolio', { isPublic: e.target.checked }).then(function (r) { me.portfolioPublic = r.isPublic; MMC.Auth.updateUser(me); ui.toast(r.isPublic ? 'Portfolio đã công khai' : 'Portfolio đã ẩn'); });
      });
      document.getElementById('ft-form').addEventListener('submit', function (e) {
        e.preventDefault();
        api.put('/api/me/portfolio', { freeTime: document.getElementById('ft').value }).then(function () { ui.toast('Đã lưu giờ rảnh'); return api.get('/api/me/buddies?refresh=1'); }).then(showBuddies, function (er) { ui.toast(er.message, 'error'); });
      });
    });
  }
  function buddyMessage(id, name) {
    api.post('/api/me/buddies/' + id + '/greeting', {}).then(function (g) {
      ui.modal({ title: 'Làm quen với ' + name, description: 'Gửi thành tin nhắn riêng trong Chat. Sửa lại cho giống giọng của bạn.', submitLabel: 'Gửi',
        fields: [{ name: 'text', label: 'Tin nhắn', type: 'textarea', rows: 5, value: g.text, required: true }],
        onSubmit: function (v) {
          return api.post('/api/chat/dm', { username: g.username }).then(function (r) {
            return api.post('/api/chat/channels/' + r.slug + '/messages', { body: v.text }).then(function () { ui.toast('Đã gửi'); location.href = 'chat.html#' + r.slug; });
          });
        } });
    }, function (er) { ui.toast(er.message, 'error'); });
  }

  // ---------------- Hoạt động của tôi (dòng thời gian, dùng làm hồ sơ hoạt động) ----------------
  var ACT_ICON = { POST: 'dynamic_feed', ANSWER: 'verified', TASK: 'task_alt', ATTEND: 'how_to_reg', EVENT: 'event', CERT: 'workspace_premium', DOC: 'description', GROUP: 'groups' };
  function showActivity() {
    return api.get('/api/member/activity').then(function (d) {
      var s = d.stats, kpi = function (n, l) { return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col"><span class="font-headline text-headline-md text-light-on-surface">' + n + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + l + '</span></div>'; };
      var months = {};
      d.items.forEach(function (i) { var k = String(i.at).slice(0, 7); (months[k] = months[k] || []).push(i); });
      var timeline = Object.keys(months).sort().reverse().map(function (k) {
        return '<li class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-md text-light-primary">Tháng ' + Number(k.slice(5)) + '/' + k.slice(0, 4) + '</h3><ul class="flex flex-col border-l-2 border-light-outline-variant ml-2">' +
          months[k].map(function (i) {
            return '<li class="relative pl-gutter-md py-1.5"><span class="absolute -left-[9px] top-2.5 w-4 h-4 rounded-full bg-light-surface-container-lowest border-2 border-light-primary" aria-hidden="true"></span>' +
              '<a href="' + esc(i.link) + '" class="flex items-start gap-gutter-sm hover:underline"><span class="material-symbols-outlined text-[18px] text-light-on-surface-variant" aria-hidden="true">' + (ACT_ICON[i.kind] || 'circle') + '</span>' +
              '<span class="flex flex-col"><span class="font-body text-body-md text-light-on-surface">' + esc(i.text) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtDate(i.at)) + '</span></span></a></li>';
          }).join('') + '</ul></li>';
      }).join('');
      panel(card('Hoạt động của tôi', 'Dòng thời gian những việc bạn đã làm trong cộng đồng. In ra để nộp kèm hồ sơ học bổng, CV.',
        '<div class="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-gutter-sm">' + kpi(s.posts, 'Bài đã đăng') + kpi(s.comments, 'Bình luận') + kpi(s.tasks, 'Việc hoàn thành') +
        kpi(s.attendances, 'Buổi có mặt') + kpi(s.events, 'Sự kiện đăng ký') + kpi(s.certificates, 'Chứng nhận') + '</div>' +
        (timeline ? '<ol class="flex flex-col gap-gutter-md">' + timeline + '</ol>' : ui.emptyBox('Chưa có hoạt động nào. Đăng bài, nhận việc hoặc tham gia sự kiện để bắt đầu.')),
        '<button type="button" onclick="window.print()" class="' + BTN_SM + ' inline-flex items-center gap-1" data-no-print><span class="material-symbols-outlined text-[16px]" aria-hidden="true">print</span>In / Lưu PDF</button>'));
    });
  }

  // ---------------- Chứng nhận ----------------
  function showCertificates() {
    return api.get('/api/member/certificates').then(function (d) {
      panel(card('Giấy chứng nhận', 'Tự cấp khi bạn điểm danh buổi gắn với sự kiện, hoặc do Admin/Leader cấp. Mỗi giấy có mã kiểm tra công khai.',
        d.certificates.length ? '<ul class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md">' + d.certificates.map(function (c) {
          return '<li class="p-gutter-md rounded border border-light-outline-variant flex flex-col gap-gutter-xs"><span class="material-symbols-outlined text-[28px] text-light-primary" aria-hidden="true">workspace_premium</span>' +
            '<span class="font-title text-title-md text-light-on-surface">' + esc(c.title) + '</span><span class="font-body text-body-sm text-light-on-surface-variant">' + esc(c.detail || '') + '</span>' +
            '<span class="font-label text-label-sm text-light-on-surface-variant">Mã ' + esc(c.code) + ' · cấp ' + esc(ui.fmtDate(c.issuedAt)) + '</span>' +
            '<a href="chung-nhan.html?code=' + encodeURIComponent(c.code) + '" class="self-start mt-1 ' + BTN_SM + ' inline-flex items-center gap-1"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">picture_as_pdf</span>Xem, in / lưu PDF</a></li>';
        }).join('') + '</ul>' : ui.emptyBox('Bạn chưa có giấy chứng nhận nào.')));
    });
  }


  // ---------------- Dự án của tôi: tự đăng dự án (chờ duyệt), sửa, bảng việc, duyệt người xin tham gia ----------------
  var myProj = null;
  var PST = { PLANNING: 'Đang lên kế hoạch', DOING: 'Đang thực hiện', DONE: 'Đã hoàn thành' };
  function projState(p) {
    if (p.reviewStatus === 'REJECTED') return badge('Cần sửa', 'text-light-primary');
    if (p.reviewStatus === 'PENDING' && p.isPublished) return badge('Đã đăng · bản sửa chờ duyệt', 'text-light-on-surface-variant');
    if (p.reviewStatus === 'PENDING') return badge('Chờ duyệt', 'text-light-on-surface-variant');
    return p.isPublished ? badge('Đã đăng', 'text-light-secondary') : badge('Đang ẩn', 'text-light-outline');
  }
  function showProjects() {
    return api.get('/api/me/projects').then(function (d) {
      myProj = d;
      var own = d.own.length ? '<ul class="flex flex-col gap-gutter-md">' + d.own.map(function (p) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex gap-gutter-md flex-col sm:flex-row">' +
          (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl, 320)) + '" alt="" loading="lazy" class="w-full sm:w-40 h-28 rounded object-cover shrink-0">' : '') +
          '<div class="flex flex-col gap-gutter-xs min-w-0 flex-1"><div class="flex flex-wrap items-center gap-gutter-xs"><span class="font-title text-title-md text-light-on-surface">' + esc(p.title) + '</span>' + projState(p) + '</div>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc((d.categories[p.category] || p.category) + (p.year ? ' · ' + p.year : '') + ' · ' + (PST[p.status] || '') + (p.progress != null ? ' · tiến độ ' + p.progress + '%' : '') + ' · ' + (p.members || []).length + ' người') + '</span>' +
          (p.reviewNote && p.reviewStatus !== 'APPROVED' ? '<p class="font-body text-body-sm text-light-primary">Góp ý: ' + esc(p.reviewNote) + '</p>' : '') +
          '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-2">' + esc(p.description || '') + '</p>' +
          '<div class="flex flex-wrap gap-gutter-xs pt-1"><button type="button" data-prj-edit="' + p.id + '" class="' + BTN_SM + '">Sửa</button>' +
          '<button type="button" data-prj-tasks="' + p.id + '" class="' + BTN_SM + '">Bảng việc</button>' +
          '<button type="button" data-prj-join="' + p.id + '" class="' + BTN_SM + '">Người xin tham gia' + (p.joinPending ? ' (' + p.joinPending + ')' : '') + '</button>' +
          (p.isPublished && p.slug ? '<a href="du-an/' + encodeURIComponent(p.slug) + '" class="' + BTN_SM + '">Xem trang dự án</a>' : '') +
          (!p.isPublished ? '<button type="button" data-prj-del="' + p.id + '" class="' + BTN_SM + '">Rút dự án</button>' : p.hasDraft ? '<button type="button" data-prj-del="' + p.id + '" class="' + BTN_SM + '">Hủy bản sửa</button>' : '') +
          '</div></div></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn chưa đăng dự án nào. Bấm "Đăng dự án mới" để giới thiệu dự án của bạn và tìm đồng đội.</p>';
      var joined = d.joined.length ? '<ul class="flex flex-col gap-gutter-xs">' + d.joined.map(function (p) {
        return '<li class="flex flex-wrap justify-between gap-gutter-sm font-body text-body-sm"><a class="text-light-secondary hover:underline" href="du-an/' + encodeURIComponent(p.slug || '') + '">' + esc(p.title) + '</a><span class="text-light-on-surface-variant">' + esc(p.responsibility || 'Thành viên') + '</span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa tham gia dự án nào. Xem <a class="text-light-secondary hover:underline" href="du-an.html">trang Dự án</a> và bấm "Muốn tham gia".</p>';
      var RQ = { PENDING: 'Chờ trưởng dự án duyệt', ACCEPTED: 'Đã nhận', DECLINED: 'Không nhận' };
      var reqs = d.requests.length ? '<ul class="flex flex-col gap-gutter-xs">' + d.requests.map(function (r) {
        return '<li class="flex flex-wrap justify-between gap-gutter-sm font-body text-body-sm"><span>' + esc(r.title) + '</span><span class="text-light-on-surface-variant">' + esc(RQ[r.status] || r.status) + ' · ' + esc(ui.fmtRelative(r.createdAt)) + '</span></li>';
      }).join('') + '</ul>' : '';
      panel(card('Dự án tôi đăng', 'Dự án mới hiện ở trang Dự án sau khi Admin/Leader duyệt. Bạn là trưởng dự án: tự quản lý bảng việc và nhận người tham gia.', own,
        '<button type="button" id="prj-new" class="' + ui.BTN_PRIMARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">add</span>Đăng dự án mới</button>') +
        '<div class="h-gutter-lg"></div>' + card('Dự án tôi tham gia', '', joined + (reqs ? '<h3 class="font-title text-title-md pt-gutter-sm">Yêu cầu tham gia đã gửi</h3>' + reqs : '')));
    });
  }
  function projectForm(p) {
    var cats = (myProj && myProj.categories) || {};
    var draft = p && p.draft ? p.draft : null, src = draft || p || {};
    var mem = (draft ? draft.members : p && p.members) || [];
    var links = src.links || [];
    ui.modal({
      title: p ? 'Sửa dự án' : 'Đăng dự án mới', submitLabel: p ? 'Gửi bản sửa' : 'Gửi duyệt', wide: true,
      description: p && p.isPublished ? 'Dự án đang hiện công khai: bản sửa được duyệt xong mới thay bản cũ.' : 'Dự án hiện ở trang Dự án sau khi Admin/Leader duyệt. Bạn tự động là trưởng dự án.',
      fields: [
        { name: 'title', label: 'Tên dự án', required: true, value: src.title || '' },
        { name: 'category', label: 'Lĩnh vực', type: 'select', required: true, value: src.category || Object.keys(cats)[0], options: Object.keys(cats).map(function (k) { return { value: k, label: cats[k] }; }) },
        { name: 'year', label: 'Năm', type: 'number', min: 2000, max: 2100, value: src.year || new Date().getFullYear() },
        { name: 'status', label: 'Tình trạng', type: 'select', value: src.status || 'DOING', options: Object.keys(PST).map(function (k) { return { value: k, label: PST[k] }; }) },
        { name: 'imageUrl', label: 'Ảnh đại diện dự án', type: 'image', value: src.imageUrl || '', purpose: 'PROJECT' },
        { name: 'description', label: 'Mô tả ngắn (hiện ở danh sách, 20–600 ký tự)', type: 'textarea', rows: 3, required: true, value: src.description || '' },
        { name: 'content', label: 'Mô tả chi tiết (mục tiêu, cách làm, kết quả)', type: 'textarea', rows: 6, value: src.content || '' },
        { name: 'links', label: 'Liên kết sản phẩm, mỗi dòng "Tên | https://…"', type: 'textarea', rows: 2, value: links.map(function (l) { return (l.label || '') + ' | ' + l.url; }).join('\n'), placeholder: 'GitHub | https://github.com/…' },
        { name: 'members', label: 'Người tham gia, mỗi dòng "Họ tên | vai trò" (bạn được thêm tự động)', type: 'textarea', rows: 4,
          value: mem.map(function (m) { return m.memberName + (m.responsibility ? ' | ' + m.responsibility : ''); }).join('\n'), placeholder: 'Nguyễn Văn A | Lập trình backend' },
        { name: 'recruiting', label: 'Đang tìm thêm người tham gia', type: 'checkbox', value: src.recruiting !== false }
      ],
      onSubmit: function (v) {
        var body = { title: v.title, category: v.category, year: v.year, status: v.status, imageUrl: v.imageUrl || '', description: v.description, content: v.content, recruiting: v.recruiting,
          links: v.links.split('\n').map(function (l) { var i = l.lastIndexOf('|'); var url = (i >= 0 ? l.slice(i + 1) : l).trim(); return url ? { label: i >= 0 ? l.slice(0, i).trim() : '', url: url } : null; }).filter(Boolean),
          members: v.members.split('\n').map(function (l) { var i = l.indexOf('|'); var n = (i >= 0 ? l.slice(0, i) : l).trim(); return n ? { memberName: n, responsibility: i >= 0 ? l.slice(i + 1).trim() : '' } : null; }).filter(Boolean) };
        return (p ? api.put('/api/me/projects/' + p.id, body) : api.post('/api/me/projects', body)).then(function (r) { ui.toast(r.message); showProjects(); });
      }
    });
  }
  var TST = { TODO: 'Cần làm', DOING: 'Đang làm', DONE: 'Xong' };
  function tasksModal(pid) {
    var p = myProj.own.filter(function (x) { return String(x.id) === String(pid); })[0];
    function load() {
      return api.get('/api/admin/projects/' + pid + '/tasks').then(function (d) {
        var box = document.getElementById('prj-task-list');
        if (!box) return;
        box.innerHTML = d.tasks.length ? d.tasks.map(function (t) {
          return '<li class="flex flex-wrap items-center justify-between gap-gutter-sm py-1.5 border-b border-light-outline-variant"><span class="font-body text-body-sm">' + (t.isMilestone ? '★ ' : '') + esc(t.title) +
            (t.assigneeName ? ' <span class="text-light-on-surface-variant">· ' + esc(t.assigneeName) + '</span>' : '') + (t.dueDate ? ' <span class="text-light-on-surface-variant">· hạn ' + esc(ui.fmtDate(t.dueDate)) + '</span>' : '') + '</span>' +
            '<span class="flex gap-1"><select data-task-st="' + t.id + '" class="h-8 px-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm">' +
            Object.keys(TST).map(function (k) { return '<option value="' + k + '"' + (k === t.status ? ' selected' : '') + '>' + TST[k] + '</option>'; }).join('') + '</select>' +
            '<button type="button" data-task-del="' + t.id + '" class="' + BTN_SM + '" aria-label="Xóa việc">Xóa</button></span></li>';
        }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có việc nào.</li>';
      });
    }
    ui.modal({ title: 'Bảng việc: ' + p.title, cancelLabel: 'Đóng', description: 'Tiến độ dự án (% việc xong) và các mốc ★ hiện ở trang dự án công khai.',
      html: '<ul id="prj-task-list" class="flex flex-col max-h-80 overflow-auto"></ul>' +
        '<div class="flex flex-col sm:flex-row gap-gutter-xs"><input id="prj-task-title" placeholder="Việc mới…" class="' + ui.INPUT_CLS + '"><input id="prj-task-who" placeholder="Người làm" class="' + ui.INPUT_CLS + ' sm:max-w-[10rem]">' +
        '<input id="prj-task-due" type="date" class="' + ui.INPUT_CLS + ' sm:max-w-[10rem]" aria-label="Hạn"></div><label class="flex items-center gap-gutter-xs font-body text-body-sm"><input id="prj-task-ms" type="checkbox"> Là mốc quan trọng</label>' +
        '<button type="button" id="prj-task-add" class="' + ui.BTN_SECONDARY + ' self-start">Thêm việc</button>' });
    load();
    var ov = document.querySelector('.mmc-overlay');
    ov.addEventListener('click', function (e) {
      if (e.target.id === 'prj-task-add') {
        var title = document.getElementById('prj-task-title').value.trim();
        if (!title) return ui.toast('Nhập tên việc', 'error');
        api.post('/api/admin/projects/' + pid + '/tasks', { title: title, assigneeName: document.getElementById('prj-task-who').value.trim(), dueDate: document.getElementById('prj-task-due').value || null, isMilestone: document.getElementById('prj-task-ms').checked })
          .then(function () { document.getElementById('prj-task-title').value = ''; load(); }, function (er) { ui.toast(er.message, 'error'); });
      }
      var del = e.target.closest('[data-task-del]');
      if (del) api.del('/api/admin/project-tasks/' + del.getAttribute('data-task-del')).then(load);
    });
    ov.addEventListener('change', function (e) {
      var st = e.target.closest('[data-task-st]');
      if (st) api.put('/api/admin/project-tasks/' + st.getAttribute('data-task-st'), { status: st.value }).then(load, function (er) { ui.toast(er.message, 'error'); load(); });
    });
  }
  function joinModal(pid) {
    var p = myProj.own.filter(function (x) { return String(x.id) === String(pid); })[0];
    api.get('/api/admin/projects/' + pid + '/join-requests').then(function (d) {
      var RQ = { PENDING: 'Chờ duyệt', ACCEPTED: 'Đã nhận', DECLINED: 'Không nhận' };
      ui.modal({ title: 'Người xin tham gia: ' + p.title, cancelLabel: 'Đóng',
        html: d.requests.length ? '<ul class="flex flex-col gap-gutter-sm">' + d.requests.map(function (r) {
          return '<li class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-1"><span class="font-label text-label-md">' + esc(r.fullName) + ' <span class="text-light-on-surface-variant">· ' + esc(RQ[r.status] || r.status) + '</span></span>' +
            (r.message ? '<span class="font-body text-body-sm">' + esc(r.message) + '</span>' : '') +
            (r.status === 'PENDING' ? '<span class="flex gap-gutter-xs"><button type="button" data-jr="' + r.id + '" data-ok="1" class="' + BTN_SM + '">Nhận vào dự án</button><button type="button" data-jr="' + r.id + '" data-ok="0" class="' + BTN_SM + '">Không nhận</button></span>' : '') + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai xin tham gia.</p>' });
      document.querySelector('.mmc-overlay').addEventListener('click', function (e) {
        var b = e.target.closest('[data-jr]');
        if (!b) return;
        var ok = b.getAttribute('data-ok') === '1';
        var go = function (resp) { api.post('/api/admin/join-requests/' + b.getAttribute('data-jr'), { accept: ok, responsibility: resp || '' }).then(function () { ui.toast(ok ? 'Đã nhận vào dự án' : 'Đã từ chối'); var c = document.querySelector('.mmc-overlay [data-close]'); if (c) c.click(); showProjects(); }, function (er) { ui.toast(er.message, 'error'); }); };
        if (ok) { var resp = prompt('Vai trò của bạn ấy trong dự án (có thể để trống):', ''); if (resp !== null) go(resp); } else go('');
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#prj-new')) return projectForm(null);
    var f = function (attr) { var b = e.target.closest('[' + attr + ']'); return b && b.getAttribute(attr); };
    var id;
    if ((id = f('data-prj-edit'))) return projectForm(myProj.own.filter(function (x) { return String(x.id) === id; })[0]);
    if ((id = f('data-prj-tasks'))) return tasksModal(id);
    if ((id = f('data-prj-join'))) return joinModal(id);
    if ((id = f('data-prj-del'))) {
      var p = myProj.own.filter(function (x) { return String(x.id) === id; })[0];
      ui.confirm(p.isPublished ? 'Hủy bản sửa đang chờ duyệt?' : 'Rút dự án "' + p.title + '"?', p.isPublished ? 'Trang dự án giữ nguyên bản đang hiện.' : 'Dự án chưa đăng sẽ bị xóa.', p.isPublished ? 'Hủy bản sửa' : 'Rút dự án').then(function (ok) {
        if (ok) api.del('/api/me/projects/' + id).then(function (r) { ui.toast(r.message); showProjects(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });

  var SHOW = { 'tong-quan': showOverview, 'thong-tin': showInfo, 'ho-so': showProfile, 'bai-bao': showArticles, 'du-an': showProjects, 'su-kien': showEvents, 'viec': showTasks, 'hoat-dong': showActivity, 'chung-nhan': showCertificates, 'tin-nhan': showMessages, 'bao-mat': showSecurity, 'ban-hoc': showBuddies };

  function show() {
    if (!SHOW[tab]) tab = 'tong-quan';
    renderTabs();
    var r = SHOW[tab]();
    if (r && r.catch) r.catch(function (e) { panel(ui.errorBox(e.message, false)); });
  }
  function reload() {
    return Promise.all([api.get('/api/auth/me'), api.get('/api/me/overview')]).then(function (res) {
      me = res[0].user; ov = res[1];
      MMC.Auth.updateUser(me);
      header(); show();
    });
  }

  window.addEventListener('hashchange', function () { tab = (location.hash || '#tong-quan').slice(1); tab = ALIAS[tab] || tab; show(); });
  document.addEventListener('click', function (e) {
    if (e.target.id === 'new-article') { articleModal(null); return; }
    if (e.target.closest('[data-pk-add]')) {
      ui.modal({ title: 'Thêm passkey', description: 'Đặt tên để nhận ra thiết bị, rồi xác nhận bằng vân tay, khuôn mặt hoặc mã PIN khi máy hỏi.', submitLabel: 'Tiếp tục',
        fields: [{ name: 'name', label: 'Tên thiết bị', value: device(navigator.userAgent), required: true }],
        onSubmit: function (v) { return ui.passkey.register(v.name).then(function () { ui.toast('Đã thêm passkey. Lần sau bấm "Đăng nhập bằng passkey".'); showSecurity(); }); } });
      return;
    }
    var pkd = e.target.closest('[data-pk-del]');
    if (pkd) { ui.confirm('Xóa passkey này?', 'Thiết bị đó sẽ không đăng nhập bằng passkey được nữa (mật khẩu vẫn dùng được).', 'Xóa').then(function (ok) { if (ok) api.del('/api/me/passkeys/' + pkd.getAttribute('data-pk-del')).then(function () { ui.toast('Đã xóa passkey'); showSecurity(); }); }); return; }
    var ex = e.target.closest('[data-export]');
    if (ex) {
      e.preventDefault();
      ex.setAttribute('aria-busy', 'true');
      Promise.resolve(api.download('/api/me/export', undefined, 'du-lieu-cua-toi-' + new Date().toISOString().slice(0, 10) + '.zip')).catch(function (er) { ui.toast(er.message, 'error'); }).then(function () { ex.removeAttribute('aria-busy'); });
      return;
    }
    if (e.target.closest('[data-del-req]')) {
      ui.modal({ title: 'Yêu cầu xóa tài khoản', description: 'Sau 7 ngày thông tin cá nhân bị xóa vĩnh viễn, không khôi phục được. Nên tải dữ liệu của bạn về trước.', submitLabel: 'Yêu cầu xóa',
        fields: me.passwordRandom ? [] : [{ name: 'password', label: 'Nhập mật khẩu để xác nhận', type: 'password', required: true }],
        onSubmit: function (v) { return api.post('/api/me/delete-request', v).then(function () { ui.toast('Đã ghi nhận. Bạn có 7 ngày để đổi ý.'); reload().then(function () { location.hash = '#bao-mat'; }); }); } });
      return;
    }
    if (e.target.closest('[data-del-cancel]')) { api.del('/api/me/delete-request').then(function () { ui.toast('Đã hủy yêu cầu xóa. Tài khoản được giữ lại.'); reload(); }); return; }
    var bdm = e.target.closest('[data-buddy-msg]');
    if (bdm) { buddyMessage(bdm.getAttribute('data-buddy-msg'), bdm.getAttribute('data-name')); return; }
    var bdx = e.target.closest('[data-buddy-hide]');
    if (bdx) { api.post('/api/me/buddies/' + bdx.getAttribute('data-buddy-hide') + '/dismiss', {}).then(showBuddies); return; }
    if (e.target.closest('[data-2fa]')) { Promise.resolve(ui.twoFactorModal()).then(function () { var o = document.querySelector('.mmc-overlay'); if (o) new MutationObserver(function (_, ob) { if (!document.body.contains(o)) { ob.disconnect(); show(); } }).observe(document.body, { childList: true }); }); return; }
    var ea = e.target.closest('[data-edit-article]');
    if (ea) { articleModal(myArticles.filter(function (a) { return String(a.id) === ea.getAttribute('data-edit-article'); })[0]); return; }
    var tkb = e.target.closest('[data-ticket]');
    if (tkb) { showTicket(tkb.getAttribute('data-ticket')); return; }
    var ce = e.target.closest('[data-cancel-event]');
    if (ce) ui.confirm('Hủy đăng ký sự kiện này?', '', 'Hủy đăng ký').then(function (ok) {
      if (ok) api.del('/api/events/' + ce.getAttribute('data-cancel-event') + '/register').then(function () { ui.toast('Đã hủy đăng ký'); reload(); });
    });
  });

  // Đăng ký bằng Google lần đầu: mời bổ sung trường, ngành
  if (/[?&]hoan-thien=1/.test(location.search)) {
    try { history.replaceState(null, '', location.pathname + location.hash); } catch (e) { /* bỏ qua */ }
    setTimeout(function () { ui.profileModal(); }, 400);
  }
  ui.load('acc-panel', function () {
    return reload().catch(function (e) {
      if (e.status === 401) { location.replace('dang-nhap.html?next=' + encodeURIComponent('/tai-khoan.html')); }
      throw e;
    });
  });
})();
