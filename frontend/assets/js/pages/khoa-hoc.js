/* Khóa học mini: danh sách, học từng bài (video, nội dung, câu hỏi), soạn khóa học (Leader/Admin) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('khoa-hoc-app'), staff = false, adminList = [];
  var params = new URLSearchParams(location.search);

  function embed(url) {
    var y = String(url || '').match(/(?:youtu\.be\/|youtube\.com\/(?:watch\?v=|embed\/|shorts\/))([\w-]{6,})/);
    if (y) return '<div class="aspect-video rounded overflow-hidden border border-light-outline-variant"><iframe src="https://www.youtube-nocookie.com/embed/' + y[1] + '" title="Video bài học" class="w-full h-full" allowfullscreen loading="lazy"></iframe></div>';
    return url ? '<a href="' + esc(url) + '" target="_blank" rel="noopener" class="inline-flex items-center gap-1 text-light-secondary hover:underline"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">play_circle</span>Mở video bài học</a>' : '';
  }
  function list() {
    return api.get('/api/courses').then(function (d) {
      app.innerHTML = d.courses.length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-gutter-md">' + d.courses.map(function (c) {
        var pct = c.lessons ? Math.round(100 * c.done / c.lessons) : 0;
        return '<li class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-hidden flex flex-col">' +
          (c.imageUrl ? '<img src="' + esc(ui.mediaUrl(c.imageUrl)) + '" alt="" class="w-full aspect-[16/9] object-cover">' : '<div class="w-full aspect-[16/9] bg-light-surface-container flex items-center justify-center"><span class="material-symbols-outlined text-[48px] text-light-outline" aria-hidden="true">school</span></div>') +
          '<div class="p-gutter-md flex flex-col gap-gutter-xs flex-1"><h2 class="font-title text-title-lg">' + esc(c.title) + '</h2><p class="font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(c.description || '') + '</p>' +
          '<div class="mt-auto flex flex-col gap-1 pt-gutter-sm"><div class="h-2 rounded-full bg-light-surface-container-high overflow-hidden"><div class="h-full bg-light-primary" style="width:' + pct + '%"></div></div>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + c.done + '/' + c.lessons + ' bài · ' + pct + '%</span>' +
          '<a href="?id=' + c.id + '" class="mt-1 ' + ui.BTN_PRIMARY + '">' + (c.done ? (pct === 100 ? 'Xem lại' : 'Học tiếp') : 'Bắt đầu học') + '</a></div></div></li>';
      }).join('') + '</ul>' : ui.emptyBox('Chưa có khóa học nào.');
      return loadAdmin();
    });
  }
  function course(id) {
    return api.get('/api/courses/' + id).then(function (d) {
      var c = d.course, cur = c.lessons.filter(function (l) { return !l.done; })[0] || c.lessons[0];
      var sel = Number(params.get('bai')) || (cur && cur.id);
      var l = c.lessons.filter(function (x) { return x.id === sel; })[0] || cur;
      var done = c.lessons.filter(function (x) { return x.done; }).length;
      app.innerHTML = '<a href="' + location.pathname + '" class="self-start font-label text-label-md text-light-secondary hover:underline">← Tất cả khóa học</a>' +
        '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">' +
        '<aside class="lg:col-span-4 p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
        '<h1 class="font-title text-title-lg">' + esc(c.title) + '</h1><span class="font-label text-label-sm text-light-on-surface-variant">' + done + '/' + c.lessons.length + ' bài đã xong</span>' +
        (c.certificate ? '<a href="' + ROOT + 'chung-nhan.html?code=' + encodeURIComponent(c.certificate) + '" class="inline-flex items-center gap-1 font-label text-label-md text-light-primary hover:underline"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">workspace_premium</span>Xem giấy chứng nhận</a>' : '') +
        '<ol class="flex flex-col gap-1 pt-gutter-xs">' + c.lessons.map(function (x, i) {
          return '<li><a href="?id=' + c.id + '&bai=' + x.id + '" class="flex items-start gap-2 px-2 py-1.5 rounded ' + (l && x.id === l.id ? 'bg-light-surface-container' : 'hover:bg-light-surface-container-low') + '">' +
            '<span class="material-symbols-outlined text-[18px] ' + (x.done ? 'text-light-primary' : 'text-light-outline') + '" aria-hidden="true">' + (x.done ? 'check_circle' : 'radio_button_unchecked') + '</span><span class="font-body text-body-sm">' + (i + 1) + '. ' + esc(x.title) + '</span></a></li>';
        }).join('') + '</ol></aside>' +
        (l ? '<article class="lg:col-span-8 p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md">' +
          '<h2 class="font-headline text-headline-md">' + esc(l.title) + '</h2>' + embed(l.videoUrl) +
          (l.content ? '<div class="font-body text-body-md whitespace-pre-line">' + ui.richText(l.content) + '</div>' : '') +
          (l.quiz ? '<form id="quiz" class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs"><fieldset class="flex flex-col gap-gutter-xs"><legend class="font-label text-label-lg mb-1">Câu hỏi: ' + esc(l.quiz.question) + '</legend>' +
            l.quiz.options.map(function (o, i) { return '<label class="flex items-center gap-gutter-sm font-body text-body-md"><input type="radio" name="ans" value="' + i + '" class="w-4 h-4"> ' + esc(o) + '</label>'; }).join('') + '</fieldset>' +
            '<button class="self-start ' + ui.BTN_PRIMARY + '">' + (l.done ? 'Trả lời lại' : 'Kiểm tra & hoàn thành bài') + '</button></form>'
            : '<button type="button" id="lesson-done" class="self-start ' + ui.BTN_PRIMARY + '"' + (l.done ? ' disabled' : '') + '>' + (l.done ? 'Đã hoàn thành' : 'Đánh dấu đã học xong') + '</button>') +
          '</article>' : '') + '</div>';
      var next = function (r) {
        if (r.correct === false) { ui.toast(r.message, 'error'); return; }
        if (r.certificate && r.done >= r.total) ui.toast('Chúc mừng! Bạn đã hoàn thành khóa học và được cấp giấy chứng nhận.');
        else ui.toast('Đã hoàn thành bài ' + r.done + '/' + r.total);
        var idx = c.lessons.indexOf(l), nx = c.lessons[idx + 1];
        if (nx) { params.set('bai', nx.id); history.replaceState(null, '', '?' + params.toString()); }
        course(id);
      };
      var q = document.getElementById('quiz');
      if (q) q.addEventListener('submit', function (e) {
        e.preventDefault(); var a = q.querySelector('input[name=ans]:checked');
        if (!a) { ui.toast('Chọn một đáp án', 'error'); return; }
        api.post('/api/courses/lessons/' + l.id + '/done', { answer: Number(a.value) }).then(next, function (er) { ui.toast(er.message, 'error'); });
      });
      var ld = document.getElementById('lesson-done');
      if (ld) ld.addEventListener('click', function () { api.post('/api/courses/lessons/' + l.id + '/done', {}).then(next, function (er) { ui.toast(er.message, 'error'); }); });
    });
  }

  // ---------- Soạn khóa học (Leader/Admin) ----------
  function loadAdmin() {
    return api.get('/api/admin/courses', { redirectOn401: false }).then(function (d) {
      staff = true; adminList = d.courses;
      var nb = document.getElementById('course-new'); if (nb) nb.hidden = false;
      app.insertAdjacentHTML('beforeend', '<section class="p-gutter-lg rounded-md border border-dashed border-light-outline bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Quản lý khóa học</h2><ul class="flex flex-col gap-gutter-xs">' +
        d.courses.map(function (c) {
          return '<li class="flex flex-wrap items-center justify-between gap-gutter-xs py-1.5 border-b border-light-outline-variant"><span class="font-body text-body-md">' + esc(c.title) + ' <span class="font-label text-label-sm text-light-on-surface-variant">· ' + c.lessons.length + ' bài · ' + c.learners + ' người học · ' + c.finished + ' hoàn thành · ' + (c.isPublished ? 'đang hiện' : 'bản nháp') + '</span></span>' +
            '<span class="flex gap-gutter-xs"><button type="button" data-edit-course="' + c.id + '" class="h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-sm">Sửa</button><button type="button" data-del-course="' + c.id + '" class="h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-sm text-light-primary">Xóa</button></span></li>';
        }).join('') + '</ul></section>');
    }, function () { /* thành viên thường: không có quyền soạn */ });
  }
  function lessonBlock(l, i) {
    l = l || {}; var q = l.quiz || {};
    return '<fieldset data-lesson class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-gutter-xs"><legend class="px-1 font-label text-label-md">Bài ' + (i + 1) + '</legend>' +
      '<input data-f="title" value="' + esc(l.title || '') + '" placeholder="Tên bài học *" class="' + ui.INPUT_CLS + '">' +
      '<input data-f="videoUrl" value="' + esc(l.videoUrl || '') + '" placeholder="Link video YouTube (không bắt buộc)" class="' + ui.INPUT_CLS + '">' +
      '<textarea data-f="content" rows="3" placeholder="Nội dung bài học" class="' + ui.INPUT_CLS + '">' + esc(l.content || '') + '</textarea>' +
      '<input data-f="question" value="' + esc(q.question || '') + '" placeholder="Câu hỏi kiểm tra (không bắt buộc)" class="' + ui.INPUT_CLS + '">' +
      '<input data-f="options" value="' + esc((q.options || []).join('; ')) + '" placeholder="Các đáp án, cách nhau dấu ; (đáp án đúng đặt * ở đầu, vd: *SELECT; DELETE)" class="' + ui.INPUT_CLS + '">' +
      '<button type="button" data-rm-lesson class="self-end font-label text-label-sm text-light-primary hover:underline">Bỏ bài này</button></fieldset>';
  }
  function editor(c) {
    c = c || { lessons: [{}], isPublished: false };
    var lessons = (c.lessons || []).map(function (l) {
      var q = l.quiz; if (q && q.options) q = Object.assign({}, q, { options: q.options.map(function (o, i) { return (i === q.answer ? '*' : '') + o; }) });
      return Object.assign({}, l, { quiz: q });
    });
    var m = ui.modal({ title: c.id ? 'Sửa khóa học' : 'Tạo khóa học', submitLabel: 'Lưu khóa học', wide: true,
      fields: [{ name: 'imageUrl', label: 'Ảnh bìa', type: 'image', value: c.imageUrl, purpose: 'OTHER' }, { name: 'title', label: 'Tên khóa học', required: true, value: c.title },
        { name: 'description', label: 'Mô tả', type: 'textarea', rows: 2, value: c.description }, { name: 'isPublished', label: 'Hiện cho thành viên học', type: 'checkbox', value: c.isPublished }],
      html: '<div id="lessons" class="flex flex-col gap-gutter-sm max-h-[45vh] overflow-y-auto">' + lessons.map(lessonBlock).join('') + '</div><button type="button" id="add-lesson" class="self-start h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-sm">+ Thêm bài</button>',
      onSubmit: function (v, form) {
        v.lessons = [].map.call(form.querySelectorAll('[data-lesson]'), function (b) {
          var g = function (k) { return b.querySelector('[data-f=' + k + ']').value.trim(); };
          var opts = g('options').split(';').map(function (x) { return x.trim(); }).filter(Boolean), ans = 0;
          opts = opts.map(function (o, i) { if (o.charAt(0) === '*') { ans = i; return o.slice(1).trim(); } return o; });
          return { title: g('title'), videoUrl: g('videoUrl'), content: g('content'), quiz: g('question') ? { question: g('question'), options: opts, answer: ans } : null };
        }).filter(function (l) { return l.title; });
        return (c.id ? api.put('/api/admin/courses/' + c.id, v) : api.post('/api/admin/courses', v)).then(function () { ui.toast('Đã lưu khóa học'); route(); });
      } });
    m.el.addEventListener('click', function (e) {
      if (e.target.id === 'add-lesson') { var box = m.el.querySelector('#lessons'); box.insertAdjacentHTML('beforeend', lessonBlock({}, box.children.length)); }
      var rm = e.target.closest('[data-rm-lesson]'); if (rm) rm.closest('[data-lesson]').remove();
    });
  }
  app.addEventListener('click', function (e) {
    var ed = e.target.closest('[data-edit-course]');
    if (ed) editor(adminList.filter(function (c) { return String(c.id) === ed.getAttribute('data-edit-course'); })[0]);
    var dl = e.target.closest('[data-del-course]');
    if (dl) ui.confirm('Xóa khóa học này?', 'Tiến độ của người học cũng bị xóa. Giấy chứng nhận đã cấp vẫn còn.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/courses/' + dl.getAttribute('data-del-course')).then(route); });
  });
  var nb = document.getElementById('course-new'); if (nb) nb.addEventListener('click', function () { editor(null); });
  function route() { params = new URLSearchParams(location.search); return params.get('id') ? course(params.get('id')) : list(); }
  ui.load('khoa-hoc-app', route);
})();
