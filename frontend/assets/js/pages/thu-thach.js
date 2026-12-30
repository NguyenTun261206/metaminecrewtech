/* Thử thách: danh sách đề, nộp bài, chấm điểm (Leader/Admin), bảng xếp hạng */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('thu-thach-app'), list = [], period = 'all';
  var BTN = 'h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-sm hover:bg-light-surface-container-low';
  function fmt(iso) { var d = new Date(iso); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2) + ' ' + d.getDate() + '/' + (d.getMonth() + 1); }
  function left(iso) { var ms = new Date(iso) - Date.now(); if (ms <= 0) return 'Đã hết hạn'; var h = Math.floor(ms / 3600000); return h >= 48 ? 'Còn ' + Math.floor(h / 24) + ' ngày' : 'Còn ' + h + ' giờ'; }

  function card(c, manage) {
    var mine = c.mine;
    return '<article class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs"><span class="font-label text-label-sm ' + (c.open ? 'text-light-secondary' : 'text-light-outline') + '">' + left(c.deadline) + ' · hạn ' + esc(fmt(c.deadline)) + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + c.submissions + ' bài nộp · tối đa ' + c.maxScore + ' điểm</span></div>' +
      '<h2 class="font-title text-title-lg">' + esc(c.title) + '</h2>' +
      '<div class="font-body text-body-md whitespace-pre-line">' + ui.richText(c.body) + '</div>' +
      (mine ? '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm flex flex-col gap-1"><span class="font-label text-label-md">Bài của bạn' +
        (mine.score != null ? ': <span class="text-light-primary">' + mine.score + '/' + c.maxScore + ' điểm</span>' : ' (chờ chấm)') + '</span>' +
        (mine.url ? '<a href="' + esc(mine.url) + '" target="_blank" rel="noopener" class="text-light-secondary hover:underline break-all">' + esc(mine.url) + '</a>' : '') +
        (mine.feedback ? '<span>Nhận xét: ' + esc(mine.feedback) + '</span>' : '') + '</div>' : '') +
      '<div class="flex flex-wrap gap-gutter-xs pt-1">' + (c.open ? '<button type="button" data-submit="' + c.id + '" class="' + ui.BTN_PRIMARY + '">' + (mine ? 'Nộp lại' : 'Nộp bài') + '</button>' : '') +
      (manage ? '<button type="button" data-grade="' + c.id + '" class="' + BTN + '">Xem & chấm bài</button><button type="button" data-del="' + c.id + '" class="' + BTN + ' text-light-primary">Xóa</button>' : '') + '</div></article>';
  }
  function load() {
    return Promise.all([api.get('/api/challenges'), api.get('/api/challenges/leaderboard?period=' + period)]).then(function (r) {
      list = r[0].challenges;
      var nb = document.getElementById('challenge-new'); if (nb) nb.hidden = !r[0].canManage;
      var lb = r[1].leaders;
      app.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-md">' +
        (list.length ? list.map(function (c) { return card(c, r[0].canManage); }).join('') : ui.emptyBox('Chưa có thử thách nào.')) + '</div>' +
        '<aside class="lg:col-span-4 p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
        '<div class="flex items-center justify-between"><h2 class="font-title text-title-lg">Bảng xếp hạng</h2><div class="flex gap-1">' +
        [['all', 'Tất cả'], ['month', 'Tháng này']].map(function (p) { return '<button type="button" data-period="' + p[0] + '" aria-pressed="' + (period === p[0]) + '" class="h-8 px-2.5 rounded-full border font-label text-label-sm ' + (period === p[0] ? 'bg-light-primary text-light-on-primary border-light-primary' : 'border-light-outline-variant') + '">' + p[1] + '</button>'; }).join('') + '</div></div>' +
        (lb.length ? '<ol class="flex flex-col gap-1">' + lb.map(function (x, i) {
          return '<li class="flex items-center gap-gutter-sm py-1.5 border-b border-light-outline-variant"><span class="w-7 text-center font-headline text-title-md ' + (i < 3 ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + (i + 1) + '</span>' +
            ui.avatar(x.avatarUrl, x.fullName, 'w-8 h-8 rounded-full object-cover border border-light-outline-variant') + '<a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(x.username) + '" class="flex-1 truncate hover:underline">' + esc(x.fullName) + '</a>' +
            '<span class="font-label text-label-md tabular-nums">' + x.total + ' điểm</span></li>';
        }).join('') + '</ol>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài nào được chấm.</p>') + '</aside></div>';
    });
  }
  app.addEventListener('click', function (e) {
    var p = e.target.closest('[data-period]'); if (p) { period = p.getAttribute('data-period'); load(); return; }
    var s = e.target.closest('[data-submit]');
    if (s) {
      var c = list.filter(function (x) { return String(x.id) === s.getAttribute('data-submit'); })[0], m = c.mine || {};
      ui.modal({ title: 'Nộp bài: ' + c.title, submitLabel: 'Nộp bài', description: 'Dán đường dẫn bài làm (GitHub, Google Drive, Figma…) và/hoặc mô tả. Có thể nộp lại trước hạn.',
        fields: [{ name: 'url', label: 'Đường dẫn bài làm', type: 'url', value: m.url || '', placeholder: 'https://…' }, { name: 'note', label: 'Mô tả, ghi chú', type: 'textarea', rows: 4, value: m.note || '' }],
        onSubmit: function (v) { return api.post('/api/challenges/' + c.id + '/submit', v).then(function (r) { ui.toast(r.message); load(); }); } });
      return;
    }
    var d = e.target.closest('[data-del]');
    if (d) { ui.confirm('Xóa thử thách này?', 'Các bài nộp cũng bị xóa.', 'Xóa').then(function (ok) { if (ok) api.del('/api/challenges/' + d.getAttribute('data-del')).then(load); }); return; }
    var g = e.target.closest('[data-grade]');
    if (g) {
      var ch = list.filter(function (x) { return String(x.id) === g.getAttribute('data-grade'); })[0];
      api.get('/api/challenges/' + ch.id + '/submissions').then(function (r) {
        var m = ui.modal({ title: 'Chấm bài: ' + ch.title, wide: true, cancelLabel: 'Đóng',
          html: r.submissions.length ? '<ul class="flex flex-col gap-gutter-sm max-h-[60vh] overflow-y-auto">' + r.submissions.map(function (s) {
            return '<li class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-1"><span class="font-title text-title-md" data-no-i18n>' + esc(s.fullName) + '</span>' +
              (s.url ? '<a href="' + esc(s.url) + '" target="_blank" rel="noopener" class="text-light-secondary hover:underline break-all">' + esc(s.url) + '</a>' : '') +
              (s.note ? '<p class="font-body text-body-sm whitespace-pre-line">' + esc(s.note) + '</p>' : '') +
              '<div class="flex flex-wrap items-end gap-gutter-xs"><label class="flex flex-col font-label text-label-sm">Điểm (0–' + ch.maxScore + ')<input type="number" min="0" max="' + ch.maxScore + '" data-score="' + s.id + '" value="' + (s.score != null ? s.score : '') + '" class="w-24 ' + ui.INPUT_CLS + '"></label>' +
              '<label class="flex flex-col flex-1 min-w-[12rem] font-label text-label-sm">Nhận xét<input data-fb="' + s.id + '" value="' + esc(s.feedback || '') + '" class="' + ui.INPUT_CLS + '"></label>' +
              '<button type="button" data-save-grade="' + s.id + '" class="' + ui.BTN_PRIMARY + '">Lưu điểm</button></div></li>';
          }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài nộp.</p>' });
        m.el.addEventListener('click', function (ev) {
          var b = ev.target.closest('[data-save-grade]'); if (!b) return;
          var id = b.getAttribute('data-save-grade');
          api.post('/api/challenge-submissions/' + id + '/grade', { score: Number(m.el.querySelector('[data-score="' + id + '"]').value), feedback: m.el.querySelector('[data-fb="' + id + '"]').value })
            .then(function () { ui.toast('Đã lưu điểm, người nộp nhận thông báo'); load(); }, function (er) { ui.toast(er.message, 'error'); });
        });
      });
    }
  });
  var nb = document.getElementById('challenge-new');
  if (nb) nb.addEventListener('click', function () {
    var d = new Date(Date.now() + 7 * 86400000);
    ui.modal({ title: 'Ra thử thách mới', submitLabel: 'Đăng thử thách', description: 'Mọi thành viên nhận thông báo. Bạn chấm điểm sau hạn nộp.',
      fields: [{ name: 'title', label: 'Tên thử thách', required: true }, { name: 'body', label: 'Đề bài, yêu cầu, tiêu chí chấm', type: 'textarea', rows: 6, required: true },
        { name: 'deadline', label: 'Hạn nộp', type: 'datetime-local', required: true, value: d.toISOString().slice(0, 10) + 'T23:00' }, { name: 'maxScore', label: 'Điểm tối đa', type: 'number', min: 1, max: 1000, value: 100 }],
      onSubmit: function (v) { return api.post('/api/challenges', v).then(function () { ui.toast('Đã đăng thử thách'); load(); }); } });
  });
  ui.load('thu-thach-app', load);
})();
