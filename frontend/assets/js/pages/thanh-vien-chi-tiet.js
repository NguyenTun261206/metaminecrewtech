/* Trang chi tiết thành viên: /thanh-vien/<ten> (hoặc thanh-vien-chi-tiet.html?slug=…) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var mt = location.pathname.match(/\/thanh-vien\/([^/]+)\/?$/);
  var slug = mt ? decodeURIComponent(mt[1]) : new URLSearchParams(location.search).get('slug');
  var app = document.getElementById('member-app');
  function list(items, fn) { return (items || []).filter(Boolean).map(fn).join(''); }
  function textItem(x) { return typeof x === 'string' ? x : (x && (x.title || x.name || x.text)) ? [x.title || x.name || x.text, x.org || x.place, x.year || x.time].filter(Boolean).join(' · ') : ''; }
  function share(kind, s) { return MMC.shareHtml ? MMC.shareHtml(kind, s) : ''; }

  function render(m) {
    document.title = m.fullName + ' — Meta-mind-crew';
    var stat = function (n, l) { return '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col"><span class="font-headline text-headline-md tabular-nums">' + (n || 0) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + l + '</span></div>'; };
    var sec = function (title, inner) { return inner ? '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">' + title + '</h2>' + inner + '</section>' : ''; };
    var exp = list(m.experiences, function (x) { var t = textItem(x); return t ? '<li class="flex gap-2"><span class="text-light-primary" aria-hidden="true">•</span><span>' + esc(t) + '</span></li>' : ''; });
    var ach = list(m.achievements, function (x) { var t = textItem(x); return t ? '<li class="flex gap-2"><span class="material-symbols-outlined text-[18px] text-light-primary" aria-hidden="true">military_tech</span><span>' + esc(t) + '</span></li>' : ''; });
    var cer = list(m.certificates, function (x) { var t = textItem(x); return t ? '<li class="flex gap-2"><span class="material-symbols-outlined text-[18px] text-light-primary" aria-hidden="true">verified</span><span>' + esc(t) + '</span></li>' : ''; });
    app.innerHTML =
      '<section class="py-8 md:py-12 border-b border-light-outline-variant"><div class="max-w-5xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col md:flex-row gap-gutter-xl items-start">' +
      '<div class="w-36 h-36 md:w-44 md:h-44 rounded-md overflow-hidden border border-light-outline-variant bg-light-surface-container shrink-0">' + ui.avatar(m.avatarUrl, m.fullName, 'w-full h-full object-cover') + '</div>' +
      '<div class="flex flex-col gap-gutter-sm min-w-0">' +
      '<nav aria-label="Đường dẫn" class="font-label text-label-sm text-light-on-surface-variant"><a href="gioi-thieu.html" class="hover:underline">Thành viên</a></nav>' +
      '<h1 data-no-i18n class="font-headline text-headline-lg text-light-on-surface">' + esc(m.fullName) + '</h1>' +
      '<p class="font-label text-label-lg text-light-primary">' + esc([m.position, m.field].filter(Boolean).join(' · ')) + '</p>' +
      '<p class="font-body text-body-md text-light-on-surface-variant">' + esc([m.school, m.major, m.yearLabel].filter(Boolean).join(' · ')) + '</p>' +
      (m.shortBio ? '<p class="font-body text-body-lg text-light-on-surface">' + esc(m.shortBio) + '</p>' : '') +
      (m.badges && m.badges.length ? '<div class="flex flex-wrap gap-gutter-xs">' + m.badges.map(function (b) { return '<span title="' + esc(b.hint || '') + '" class="inline-flex items-center gap-1 px-2.5 py-1 rounded-full border border-light-outline-variant bg-light-surface-container-low font-label text-label-sm"><span class="material-symbols-outlined text-[16px] text-light-primary" aria-hidden="true">' + esc(b.icon || 'workspace_premium') + '</span>' + esc(b.label) + '</span>'; }).join('') + '</div>' : '') +
      '<div class="flex flex-wrap gap-gutter-xs pt-1">' + (m.username ? '<a href="ho-so.html?u=' + encodeURIComponent(m.username) + '" class="inline-flex items-center gap-1.5 h-10 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">forum</span>Hoạt động cộng đồng</a>' : '') +
      (m.email ? '<a href="mailto:' + esc(m.email) + '" class="inline-flex items-center gap-1.5 h-10 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">mail</span>Liên hệ</a>' : '') + '</div>' +
      share('thanh-vien', m.slug) + '</div></div></section>' +
      '<section class="py-8 md:py-12 bg-light-surface-container-low"><div class="max-w-5xl mx-auto px-gutter-md md:px-gutter-xl flex flex-col gap-gutter-lg">' +
      (m.stats ? '<div class="grid grid-cols-2 md:grid-cols-5 gap-gutter-sm">' + stat((m.projects || []).length, 'Dự án') + stat((m.articles || []).length, 'Bài báo') + stat(m.stats.posts, 'Bài chia sẻ') + stat(m.stats.challenges, 'Thử thách đã chấm') + stat(m.stats.mentoring, 'Buổi mentor') + '</div>' : '') +
      sec('Dự án đã tham gia', (m.projects || []).length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + m.projects.map(function (p) {
        return '<li><a href="du-an/' + encodeURIComponent(p.slug || p.id) + '" class="flex gap-gutter-sm p-gutter-sm rounded border border-light-outline-variant hover:bg-light-surface-container-low">' +
          (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="" class="w-16 h-12 object-cover rounded">' : '<span class="w-16 h-12 rounded bg-light-surface-container inline-flex items-center justify-center"><span class="material-symbols-outlined text-light-outline" aria-hidden="true">workspaces</span></span>') +
          '<span class="flex flex-col min-w-0"><span class="font-title text-title-md truncate">' + esc(p.title) + '</span><span class="font-body text-body-sm text-light-on-surface-variant">' + esc([p.responsibility, p.year].filter(Boolean).join(' · ')) + '</span></span></a></li>';
      }).join('') + '</ul>' : '') +
      sec('Kinh nghiệm', exp ? '<ul class="flex flex-col gap-1 font-body text-body-md">' + exp + '</ul>' : '') +
      sec('Thành tích', ach ? '<ul class="flex flex-col gap-1 font-body text-body-md">' + ach + '</ul>' : '') +
      sec('Chứng chỉ', cer ? '<ul class="flex flex-col gap-1 font-body text-body-md">' + cer + '</ul>' : '') +
      sec('Bài báo nhắc đến', (m.articles || []).length ? '<ul class="flex flex-col gap-gutter-xs">' + m.articles.map(function (a) { return '<li><a href="' + esc(a.url || '#') + '" target="_blank" rel="noopener" class="font-body text-body-md text-light-secondary hover:underline">' + esc(a.title) + '</a> <span class="font-label text-label-sm text-light-on-surface-variant">' + esc([a.source, a.publishedDate && ui.fmtDate(a.publishedDate)].filter(Boolean).join(' · ')) + '</span></li>'; }).join('') + '</ul>' : '') +
      sec('Giấy chứng nhận trong cộng đồng', (m.certificatesIssued || []).length ? '<ul class="flex flex-col gap-gutter-xs">' + m.certificatesIssued.map(function (c) { return '<li><a href="chung-nhan.html?code=' + encodeURIComponent(c.code) + '" class="font-body text-body-md text-light-secondary hover:underline">' + esc(c.title) + '</a></li>'; }).join('') + '</ul>' : '') +
      '</div></section>';
  }
  if (!slug) { app.innerHTML = ui.errorBox('Không tìm thấy thành viên.'); return; }
  api.get('/api/public/members/' + encodeURIComponent(slug), { redirectOn401: false }).then(function (d) { render(d.member); }, function (e) {
    app.innerHTML = '<div class="max-w-5xl mx-auto px-gutter-md md:px-gutter-xl py-gutter-xl">' + ui.errorBox(e.status === 404 ? 'Không tìm thấy thành viên này.' : e.message) + '<a href="gioi-thieu.html" class="mt-gutter-md inline-block text-light-secondary hover:underline">← Xem tất cả thành viên</a></div>';
  });
})();
