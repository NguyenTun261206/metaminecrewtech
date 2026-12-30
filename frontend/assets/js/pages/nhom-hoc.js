/* Nhóm học tập tự lập: tạo nhóm, vào nhóm, kênh chat riêng, hẹn buổi học có phòng họp Jitsi */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname + location.search)); return; }
  var app = document.getElementById('nhom-hoc-app'), q = '';
  var BTN = 'inline-flex items-center gap-1 h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low';
  function gid() { return new URLSearchParams(location.search).get('id'); }
  function fmt(iso) { var d = new Date(iso); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2) + ' ' + d.getDate() + '/' + (d.getMonth() + 1) + '/' + d.getFullYear(); }
  function icon(n) { return '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + n + '</span>'; }

  function groupForm(g, onSubmit) {
    g = g || {};
    ui.modal({ title: g.id ? 'Sửa nhóm học' : 'Tạo nhóm học', submitLabel: g.id ? 'Lưu' : 'Tạo nhóm',
      description: 'Ví dụ: Ôn thi Giải tích 2, Luyện IELTS 6.5, Học SQL cùng nhau. Nhóm có kênh chat riêng.',
      fields: [{ name: 'name', label: 'Tên nhóm', required: true, value: g.name || '' },
        { name: 'topic', label: 'Chủ đề', value: g.topic || '', placeholder: 'IELTS, Toán, Lập trình…' },
        { name: 'description', label: 'Mô tả, lịch học dự kiến', type: 'textarea', value: g.description || '' },
        { name: 'maxMembers', label: 'Số người tối đa', type: 'number', value: g.maxMembers || 20, min: 2, max: 100 },
        { name: 'isOpen', label: 'Đang nhận thêm thành viên', type: 'checkbox', value: g.id ? g.isOpen : true }],
      onSubmit: onSubmit });
  }

  function list() {
    return api.get('/api/study-groups' + (q ? '?q=' + encodeURIComponent(q) : '')).then(function (d) {
      app.innerHTML = '<form id="sg-search" role="search" class="flex gap-gutter-xs"><label for="sg-q" class="sr-only">Tìm nhóm học</label><input id="sg-q" value="' + esc(q) + '" placeholder="Tìm theo tên, chủ đề…" class="flex-1 ' + ui.INPUT_CLS + '"><button class="' + ui.BTN_SECONDARY + '">Tìm</button></form>' +
        (d.groups.length ? '<ul class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-gutter-md">' + d.groups.map(function (g) {
          return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
            '<div class="flex items-start justify-between gap-gutter-xs"><a href="?id=' + g.id + '" class="font-title text-title-md hover:underline">' + esc(g.name) + '</a>' +
            (g.joined ? '<span class="shrink-0 px-2 py-0.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">Đã vào</span>' : !g.isOpen ? '<span class="shrink-0 px-2 py-0.5 rounded-full border border-light-outline-variant font-label text-label-sm">Đóng</span>' : '') + '</div>' +
            (g.topic ? '<span class="self-start px-2 py-0.5 rounded-full bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm">' + esc(g.topic) + '</span>' : '') +
            (g.description ? '<p class="font-body text-body-sm text-light-on-surface line-clamp-3">' + esc(g.description) + '</p>' : '') +
            '<p class="font-body text-body-sm text-light-on-surface-variant">' + icon('group') + ' ' + g.members + '/' + g.maxMembers + ' người · trưởng nhóm <span data-no-i18n>' + esc(g.ownerName || '') + '</span></p>' +
            (g.nextSession ? '<p class="font-body text-body-sm text-light-secondary">' + icon('event') + ' Buổi tới: ' + esc(fmt(g.nextSession)) + '</p>' : '') +
            '<a href="?id=' + g.id + '" class="' + BTN + ' self-start mt-1">' + (g.joined ? 'Mở nhóm' : 'Xem nhóm') + '</a></li>';
        }).join('') + '</ul>' : ui.emptyBox(q ? 'Không có nhóm nào khớp "' + q + '".' : 'Chưa có nhóm học nào. Bấm "Tạo nhóm học" để mở nhóm đầu tiên!'));
    });
  }

  function detail(id) {
    return api.get('/api/study-groups/' + id).then(function (g) {
      var chat = g.channelSlug ? (IN_ADMIN ? 'chat.html#' : ROOT + 'chat.html#') + encodeURIComponent(g.channelSlug) : '';
      var acts = (g.joined ? '<button type="button" data-act="leave" class="' + BTN + '">' + icon('logout') + 'Rời nhóm</button>' : '<button type="button" data-act="join" class="' + ui.BTN_PRIMARY + '"' + (g.isOpen ? '' : ' disabled') + '>' + icon('group_add') + (g.isOpen ? 'Vào nhóm' : 'Nhóm đang đóng') + '</button>') +
        (chat ? '<a href="' + chat + '" class="' + BTN + '">' + icon('chat') + 'Kênh chat của nhóm</a>' : '') +
        (g.canManage ? '<button type="button" data-act="edit" class="' + BTN + '">' + icon('edit') + 'Sửa</button><button type="button" data-act="delete" class="' + BTN + '">' + icon('delete') + 'Xóa nhóm</button>' : '');
      app.innerHTML = '<a href="' + location.pathname + '" class="self-start inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline">' + icon('arrow_back') + 'Tất cả nhóm học</a>' +
        '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-md">' +
        '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
        '<h2 class="font-headline text-headline-md text-light-on-surface">' + esc(g.name) + '</h2>' +
        (g.topic ? '<span class="self-start px-2 py-0.5 rounded-full bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm">' + esc(g.topic) + '</span>' : '') +
        (g.description ? '<p class="font-body text-body-md whitespace-pre-line">' + esc(g.description) + '</p>' : '') +
        '<div class="flex flex-wrap gap-gutter-xs pt-1">' + acts + '</div></section>' +
        '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
        '<div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h3 class="font-title text-title-lg">Buổi học</h3>' +
        (g.joined || g.canManage ? '<button type="button" data-act="session" class="' + ui.BTN_PRIMARY + '">' + icon('add') + 'Hẹn buổi học</button>' : '') + '</div>' +
        (g.sessions.length ? '<ul class="flex flex-col gap-gutter-sm">' + g.sessions.map(function (s) {
          var past = new Date(s.startAt).getTime() + s.minutes * 60000 < Date.now();
          return '<li class="p-gutter-md rounded border border-light-outline-variant flex flex-wrap items-center justify-between gap-gutter-sm' + (past ? ' opacity-60' : '') + '">' +
            '<span class="flex flex-col"><span class="font-title text-title-md">' + esc(s.title) + '</span><span class="font-body text-body-sm text-light-on-surface-variant">' + esc(fmt(s.startAt)) + ' · ' + s.minutes + ' phút' + (s.note ? ' · ' + esc(s.note) : '') + '</span></span>' +
            '<span class="flex flex-wrap gap-gutter-xs">' + (s.meetLink && !past ? '<a href="' + esc(s.meetLink) + '" target="_blank" rel="noopener" class="' + ui.BTN_PRIMARY + '">' + icon('videocam') + 'Vào phòng họp</a>' : '') +
            (g.canManage ? '<button type="button" data-del-session="' + s.id + '" class="' + BTN + '">Xóa</button>' : '') + '</span></li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có buổi học nào.' + (g.joined ? ' Bấm "Hẹn buổi học" để tạo, phòng họp Jitsi được tạo sẵn.' : '') + '</p>') + '</section></div>' +
        '<aside class="lg:col-span-4 p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h3 class="font-title text-title-lg">Thành viên (' + g.members + '/' + g.maxMembers + ')</h3>' +
        '<ul class="flex flex-col gap-gutter-xs">' + g.memberList.map(function (m) {
          return '<li class="flex items-center gap-gutter-sm">' + ui.avatar(m.avatar, m.fullName, 'w-9 h-9 rounded-full object-cover border border-light-outline-variant') +
            '<a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(m.username) + '" class="font-label text-label-md hover:underline">' + esc(m.fullName) + '</a>' +
            (m.role === 'OWNER' ? '<span class="font-label text-label-sm text-light-primary">Trưởng nhóm</span>' : '') + '</li>';
        }).join('') + '</ul></aside></div>';
      app._g = g;
    });
  }

  function render() { var id = gid(); return id ? detail(id) : list(); }

  app.addEventListener('submit', function (e) { if (e.target.id === 'sg-search') { e.preventDefault(); q = document.getElementById('sg-q').value.trim(); list(); } });
  app.addEventListener('click', function (e) {
    var g = app._g, a = e.target.closest('[data-act]');
    if (a && g) {
      var act = a.getAttribute('data-act');
      if (act === 'join') api.post('/api/study-groups/' + g.id + '/join', {}).then(function (r) { ui.toast(r.message || 'Đã vào nhóm'); render(); }, function (er) { ui.toast(er.message, 'error'); });
      if (act === 'leave') ui.confirm('Rời nhóm học?', 'Bạn sẽ không vào được kênh chat của nhóm nữa.', 'Rời nhóm').then(function (ok) {
        if (ok) api.post('/api/study-groups/' + g.id + '/leave', {}).then(function () { ui.toast('Đã rời nhóm'); render(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      if (act === 'edit') groupForm(g, function (v) { return api.put('/api/study-groups/' + g.id, v).then(function () { ui.toast('Đã lưu'); render(); }); });
      if (act === 'delete') ui.confirm('Xóa nhóm học?', 'Xóa cả kênh chat và các buổi học của nhóm. Không khôi phục được.', 'Xóa nhóm').then(function (ok) {
        if (ok) api.del('/api/study-groups/' + g.id).then(function () { ui.toast('Đã xóa nhóm'); history.replaceState(null, '', location.pathname); render(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      if (act === 'session') {
        var d = new Date(Date.now() + 86400000); d.setHours(20, 0, 0, 0);
        var local = d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2) + 'T20:00';
        ui.modal({ title: 'Hẹn buổi học', submitLabel: 'Tạo buổi học', description: 'Phòng họp trực tuyến Jitsi Meet (miễn phí) được tạo sẵn. Mọi người trong nhóm nhận thông báo và nhắc trước 1 giờ.',
          fields: [{ name: 'title', label: 'Nội dung', required: true, placeholder: 'Chữa đề số 3' },
            { name: 'startAt', label: 'Thời gian', type: 'datetime-local', required: true, value: local },
            { name: 'minutes', label: 'Thời lượng', type: 'select', value: '60', options: [{ value: '30', label: '30 phút' }, { value: '60', label: '1 giờ' }, { value: '90', label: '1 giờ 30' }, { value: '120', label: '2 giờ' }] },
            { name: 'meetLink', label: 'Link phòng họp riêng (để trống = tạo phòng Jitsi)', placeholder: 'https://meet.google.com/…' },
            { name: 'note', label: 'Ghi chú', placeholder: 'Mang theo đề, máy tính…' }],
          onSubmit: function (v) { v.minutes = +v.minutes; return api.post('/api/study-groups/' + g.id + '/sessions', v).then(function () { ui.toast('Đã tạo buổi học'); render(); }); } });
      }
      return;
    }
    var ds = e.target.closest('[data-del-session]');
    if (ds) api.del('/api/study-sessions/' + ds.getAttribute('data-del-session')).then(function () { ui.toast('Đã xóa buổi học'); render(); }, function (er) { ui.toast(er.message, 'error'); });
  });
  var nb = document.getElementById('study-new');
  if (nb) nb.addEventListener('click', function () {
    groupForm(null, function (v) { return api.post('/api/study-groups', v).then(function (r) { ui.toast(r.message); history.pushState(null, '', '?id=' + r.id); render(); }); });
  });
  window.addEventListener('popstate', render);
  ui.load('nhom-hoc-app', render);
})();
