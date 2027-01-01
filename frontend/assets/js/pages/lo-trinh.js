/* Lộ trình học (công khai): danh sách lộ trình; ?id= xem từng bước, đánh dấu đã xong, thấy bước tiếp theo */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var app = document.getElementById('lo-trinh-app');
  if (!app) return;
  var KIND = { COURSE: ['school', 'Khóa học'], CHALLENGE: ['emoji_events', 'Thử thách'], PROJECT: ['workspaces', 'Dự án'], DOC: ['menu_book', 'Tài liệu'], LINK: ['link', 'Liên kết'] };
  var id = new URLSearchParams(location.search).get('id');
  function bar(done, total) {
    var pct = total ? Math.round(done * 100 / total) : 0;
    return '<div class="flex items-center gap-gutter-sm"><div class="h-2 flex-1 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + pct + '" aria-label="Tiến độ">' +
      '<div class="h-full bg-light-primary" style="width:' + pct + '%"></div></div><span class="font-label text-label-sm tabular-nums text-light-on-surface-variant">' + done + '/' + total + '</span></div>';
  }
  function list(d) {
    if (!d.paths.length) { app.innerHTML = '<p class="font-body text-body-md text-light-on-surface-variant">Chưa có lộ trình nào. Ban điều phối sẽ sớm thêm.</p>'; return; }
    app.innerHTML = '<ul class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-gutter-md">' + d.paths.map(function (p) {
      return '<li><a href="lo-trinh.html?id=' + p.id + '" class="h-full p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest hover:border-light-primary flex flex-col gap-gutter-sm">' +
        '<span class="flex flex-wrap gap-gutter-xs font-label text-label-sm text-light-on-surface-variant"><span class="px-2 py-0.5 rounded-full border border-light-outline-variant">' + esc(p.levelLabel) + '</span>' +
        '<span class="px-2 py-0.5">' + p.steps + ' bước · ' + p.learners + ' người học</span>' + (p.isPublished ? '' : '<span class="px-2 py-0.5 text-light-primary">Bản nháp</span>') + '</span>' +
        '<span class="font-title text-title-lg text-light-on-surface">' + esc(p.title) + '</span>' +
        (p.description ? '<span class="font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(p.description) + '</span>' : '') +
        (p.done != null ? '<span class="mt-auto">' + bar(p.done, p.steps) + '</span>' : '') + '</a></li>';
    }).join('') + '</ul>';
  }
  function detail(p) {
    var done = p.steps.filter(function (s) { return s.done; }).length, me = !!Auth.token();
    document.title = p.title + ' — Lộ trình học — Meta-mind-crew';
    app.innerHTML = '<a href="lo-trinh.html" class="inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline self-start"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">arrow_back</span>Tất cả lộ trình</a>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(p.levelLabel) + ' · ' + p.steps.length + ' bước · ' + p.learners + ' người học' + (p.author ? ' · soạn bởi ' + esc(p.author) : '') + '</span>' +
      '<h2 class="font-headline text-headline-md">' + esc(p.title) + '</h2>' + (p.description ? '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose whitespace-pre-line">' + esc(p.description) + '</p>' : '') +
      (me ? bar(done, p.steps.length) : '<p class="font-body text-body-sm"><a class="text-light-secondary underline" href="dang-nhap.html?next=' + encodeURIComponent(location.pathname.replace(/^\//, '') + location.search) + '">Đăng nhập</a> để đánh dấu bước đã xong và lưu tiến độ.</p>') + '</section>' +
      '<ol class="relative flex flex-col gap-gutter-md">' + p.steps.map(function (s, i) {
        var k = KIND[s.kind] || KIND.LINK;
        var ext = s.link && /^https?:/.test(s.link);
        return '<li class="p-gutter-md rounded-md border ' + (s.next && me ? 'border-light-primary' : 'border-light-outline-variant') + ' bg-light-surface-container-lowest flex gap-gutter-md">' +
          '<span class="w-10 h-10 shrink-0 rounded-full inline-flex items-center justify-center font-label text-label-lg ' + (s.done ? 'bg-light-primary text-light-on-primary' : 'border border-light-outline-variant text-light-on-surface-variant') + '" aria-hidden="true">' +
          (s.done ? '<span class="material-symbols-outlined text-[20px]">check</span>' : (i + 1)) + '</span>' +
          '<div class="flex flex-col gap-1 min-w-0 flex-1"><span class="inline-flex items-center gap-1 font-label text-label-sm text-light-on-surface-variant"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">' + k[0] + '</span>' + k[1] +
          (s.next && me ? ' · <b class="text-light-primary">Bước tiếp theo</b>' : '') + '</span>' +
          '<span class="font-title text-title-md text-light-on-surface">' + esc(s.title) + '</span>' + (s.note ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(s.note) + '</span>' : '') +
          '<div class="flex flex-wrap gap-gutter-xs pt-1">' + (s.link ? '<a href="' + esc(s.link) + '"' + (ext ? ' target="_blank" rel="noopener noreferrer"' : '') + ' class="' + ui.BTN_SECONDARY + '">Mở' + (ext ? ' (trang ngoài)' : '') + '</a>' : '') +
          (me ? '<button type="button" data-step="' + s.id + '" data-done="' + (s.done ? 1 : 0) + '" class="' + (s.done ? ui.BTN_SECONDARY : ui.BTN_PRIMARY) + '">' + (s.done ? 'Bỏ đánh dấu' : 'Đánh dấu đã xong') + '</button>' : '') +
          '</div></div></li>';
      }).join('') + '</ol>';
  }
  function load() { return id ? api.get('/api/paths/' + id).then(detail) : api.get('/api/paths').then(list); }
  app.addEventListener('click', function (e) {
    var b = e.target.closest('[data-step]'); if (!b) return;
    b.disabled = true;
    var on = b.getAttribute('data-done') !== '1';
    (on ? api.post('/api/paths/steps/' + b.getAttribute('data-step') + '/done', {}) : api.del('/api/paths/steps/' + b.getAttribute('data-step') + '/done')).then(function (r) {
      if (r.finished) ui.toast('Chúc mừng, bạn đã hoàn thành lộ trình!');
      load();
    }, function (er) { b.disabled = false; ui.toast(er.message, 'error'); });
  });
  ui.load('lo-trinh-app', load);
})();
