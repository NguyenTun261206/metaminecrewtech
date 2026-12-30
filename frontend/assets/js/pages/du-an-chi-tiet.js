/* Trang chi tiết dự án: /du-an/<ten-du-an> (hoặc du-an-chi-tiet.html?id=…) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var m = location.pathname.match(/\/du-an\/([^/]+)\/?$/);
  var key = m ? decodeURIComponent(m[1]) : new URLSearchParams(location.search).get('id');
  var STATUS = { PLANNING: ['Đang lên kế hoạch', 'bg-light-surface-container-high text-light-on-surface'], DOING: ['Đang thực hiện', 'bg-light-secondary text-light-on-secondary'], DONE: ['Đã hoàn thành', 'bg-light-primary text-light-on-primary'] };
  var app = document.getElementById('project-app');

  var shareHtml = MMC.shareHtml;

  function memberItem(pm) {
    var pic = pm.avatarUrl ? ui.avatar(pm.avatarUrl, pm.memberName, 'w-12 h-12 rounded-full object-cover border border-light-outline-variant shrink-0')
      : '<span class="inline-flex items-center justify-center w-12 h-12 rounded-full bg-light-surface-variant text-light-on-surface-variant font-label text-label-md shrink-0">' + esc(pm.initials) + '</span>';
    var name = '<span data-no-i18n class="font-title text-title-md text-light-on-surface">' + esc(pm.memberName) + '</span>';
    return '<li class="flex items-center gap-gutter-sm p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest">' + pic +
      '<span class="flex flex-col min-w-0">' + (pm.slug ? '<a href="thanh-vien/' + encodeURIComponent(pm.slug) + '" class="hover:underline">' + name + '</a>' : name) +
      '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(pm.responsibility || 'Thành viên') + '</span></span></li>';
  }

  function render(p) {
    document.title = p.title + ' — Meta-mind-crew';
    var st = STATUS[p.status] || STATUS.DOING;
    var links = (p.links || []).map(function (l) {
      return '<a href="' + esc(l.url) + '" target="_blank" rel="noopener" class="inline-flex items-center gap-1.5 h-10 px-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">open_in_new</span>' + esc(l.label) + '</a>';
    }).join('');
    var req = p.myRequest, join = '';
    if (req && req.status === 'PENDING') join = '<span class="inline-flex items-center gap-1 font-label text-label-md text-light-secondary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">hourglass_top</span>Đã gửi yêu cầu, chờ trả lời</span>';
    else if (req && req.status === 'ACCEPTED') join = '<span class="inline-flex items-center gap-1 font-label text-label-md text-light-secondary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">check_circle</span>Bạn đã ở trong dự án</span>';
    else if (p.recruiting) join = '<button type="button" id="join-btn" class="inline-flex items-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md hover:bg-light-primary-container"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">group_add</span>Muốn tham gia dự án</button>';
    app.innerHTML =
      '<section class="py-8 md:py-12 border-b border-light-outline-variant"><div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl grid grid-cols-1 lg:grid-cols-12 gap-gutter-xl items-start">' +
      '<div class="lg:col-span-7 flex flex-col gap-gutter-md">' +
      '<nav aria-label="Đường dẫn" class="font-label text-label-sm text-light-on-surface-variant"><a href="du-an.html" class="hover:underline">Dự án</a> / ' + esc(p.categoryLabel || '') + '</nav>' +
      '<div class="flex flex-wrap items-center gap-gutter-xs"><span class="px-2.5 py-0.5 rounded-sm font-label text-label-sm ' + st[1] + '">' + st[0] + '</span>' +
      (p.year ? '<span class="font-mono text-mono-sm text-light-on-surface-variant">' + esc(p.year) + '</span>' : '') +
      (p.recruiting ? '<span class="px-2.5 py-0.5 rounded-sm border border-light-secondary text-light-secondary font-label text-label-sm">Đang tìm thành viên</span>' : '') + '</div>' +
      '<h1 class="font-headline text-headline-lg text-light-on-surface">' + esc(p.title) + '</h1>' +
      '<p class="font-body text-body-lg text-light-on-surface-variant">' + esc(p.description || '') + '</p>' +
      (p.progress != null ? '<div class="flex flex-col gap-1"><div class="flex justify-between font-label text-label-md"><span>Tiến độ</span><span class="tabular-nums">' + p.progress + '% · ' + p.taskCount.done + '/' + p.taskCount.total + ' việc</span></div>' +
        '<div class="h-3 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuenow="' + p.progress + '" aria-valuemin="0" aria-valuemax="100" aria-label="Tiến độ dự án"><div class="h-full bg-light-primary" style="width:' + p.progress + '%"></div></div></div>' : '') +
      '<div class="flex flex-wrap items-center gap-gutter-sm">' + join +
      '<button type="button" id="follow-btn" aria-pressed="' + !!p.iFollow + '" class="inline-flex items-center gap-1.5 h-11 px-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md hover:bg-light-surface-container-low">' +
      '<span class="material-symbols-outlined text-[20px]" aria-hidden="true">' + (p.iFollow ? 'notifications_active' : 'notification_add') + '</span>' + (p.iFollow ? 'Đang theo dõi' : 'Theo dõi dự án') + ' <span class="text-light-on-surface-variant">(' + (p.followers || 0) + ')</span></button>' +
      links + '</div>' + shareHtml('du-an', p.slug || p.id) + '</div>' +
      '<div class="lg:col-span-5">' + (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="' + esc(p.title) + '" class="w-full aspect-[4/3] object-cover rounded-md border border-light-outline-variant">'
        : '<div class="w-full aspect-[4/3] rounded-md border border-light-outline-variant bg-light-surface-container flex items-center justify-center"><span class="material-symbols-outlined text-[64px] text-light-outline" aria-hidden="true">workspaces</span></div>') + '</div></div></section>' +
      '<section class="py-8 md:py-12 bg-light-surface-container-low"><div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl grid grid-cols-1 lg:grid-cols-12 gap-gutter-xl items-start">' +
      '<div class="lg:col-span-8 flex flex-col gap-gutter-lg">' +
      (p.content ? '<article class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Giới thiệu chi tiết</h2><div class="font-body text-body-md text-light-on-surface whitespace-pre-line">' + ui.richText(p.content) + '</div></article>' : '') +
      '<div class="flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Thành viên tham gia (' + (p.members || []).length + ')</h2><ul class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + (p.members || []).map(memberItem).join('') + '</ul></div></div>' +
      '<aside class="lg:col-span-4 flex flex-col gap-gutter-md">' +
      (p.leaderName ? '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest"><span class="font-label text-label-sm text-light-on-surface-variant">Leader phụ trách</span><p data-no-i18n class="font-title text-title-md">' + esc(p.leaderName) + '</p></div>' : '') +
      (p.milestones && p.milestones.length ? '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs"><h2 class="font-title text-title-md">Các mốc chính</h2><ol class="flex flex-col gap-1">' +
        p.milestones.map(function (x) { return '<li class="flex items-start gap-2 font-body text-body-sm"><span class="material-symbols-outlined text-[18px] ' + (x.status === 'DONE' ? 'text-light-primary' : 'text-light-outline') + '" aria-hidden="true">' + (x.status === 'DONE' ? 'check_circle' : 'radio_button_unchecked') + '</span><span>' + esc(x.title) + (x.dueDate ? ' <span class="text-light-on-surface-variant">· ' + esc(ui.fmtDate(x.dueDate)) + '</span>' : '') + '</span></li>'; }).join('') + '</ol></div>' : '') +
      (p.related && p.related.length ? '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs"><h2 class="font-title text-title-md">Dự án cùng lĩnh vực</h2>' +
        p.related.map(function (r) { return '<a href="du-an/' + encodeURIComponent(r.slug || r.id) + '" class="font-body text-body-md text-light-secondary hover:underline">' + esc(r.title) + '</a>'; }).join('') + '</div>' : '') +
      '</aside></div></section>';
    var fb = document.getElementById('follow-btn');
    if (fb) fb.addEventListener('click', function () {
      if (!MMC.Auth.token()) { ui.toast('Đăng nhập để theo dõi dự án'); setTimeout(function () { location.href = 'dang-nhap.html?next=' + encodeURIComponent(location.pathname); }, 900); return; }
      api.post('/api/follows', { type: 'PROJECT', id: p.id }).then(function (r) { ui.toast(r.following ? 'Bạn sẽ được báo khi dự án có cập nhật' : 'Đã bỏ theo dõi'); load(); }, function (er) { ui.toast(er.message, 'error'); });
    });
    var jb = document.getElementById('join-btn');
    if (jb) jb.addEventListener('click', function () {
      if (!MMC.Auth.token()) { ui.toast('Đăng nhập để gửi yêu cầu tham gia'); setTimeout(function () { location.href = 'dang-nhap.html?next=' + encodeURIComponent(location.pathname); }, 900); return; }
      ui.modal({ title: 'Xin tham gia: ' + p.title, submitLabel: 'Gửi yêu cầu', description: 'Leader dự án nhận thông báo và trả lời bạn qua chuông thông báo.',
        fields: [{ name: 'message', label: 'Giới thiệu ngắn: bạn muốn làm phần nào, có kỹ năng gì?', type: 'textarea', rows: 4, required: true }],
        onSubmit: function (v) { return api.post('/api/projects/' + p.id + '/join', v).then(function (r) { ui.toast(r.message); load(); }); } });
    });
  }
  function load() {
    if (!key) { app.innerHTML = ui.errorBox('Không tìm thấy dự án.'); return; }
    return api.get('/api/public/projects/' + encodeURIComponent(key), { redirectOn401: false }).then(function (d) { render(d.project); }, function (e) {
      app.innerHTML = '<div class="max-w-7xl mx-auto px-gutter-md md:px-gutter-xl py-gutter-xl">' + ui.errorBox(e.status === 404 ? 'Không tìm thấy dự án này hoặc dự án đang ẩn.' : e.message) + '<a href="du-an.html" class="mt-gutter-md inline-block text-light-secondary hover:underline">← Xem tất cả dự án</a></div>';
    });
  }
  load();
})();
