/* Việc làm & thực tập: đăng tin, ứng tuyển kèm CV, gợi ý tin hợp kỹ năng, duyệt tin */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname + location.search)); return; }
  var app = document.getElementById('viec-lam-app'), data = null;
  var params = new URLSearchParams(location.search);
  var state = { view: params.get('view') || 'open', kind: '', q: '', sort: '' };
  var BTN = 'inline-flex items-center gap-1 h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low';
  var TAB = 'h-9 px-gutter-sm rounded border font-label text-label-md';
  function icon(n) { return '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + n + '</span>'; }
  function tab(view, label, badge) {
    var on = state.view === view;
    return '<button type="button" data-view="' + view + '" aria-pressed="' + on + '" class="' + TAB + ' ' + (on ? 'border-light-primary bg-light-surface-container-low text-light-primary' : 'border-light-outline-variant text-light-on-surface-variant hover:bg-light-surface-container-low') + '">' +
      label + (badge ? ' <span class="ml-1 inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">' + badge + '</span>' : '') + '</button>';
  }
  function skillChips(s) {
    return String(s || '').split(/[,;]/).filter(function (x) { return x.trim(); }).slice(0, 8).map(function (x) {
      return '<span class="px-2 py-0.5 rounded-full bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm">' + esc(x.trim()) + '</span>';
    }).join('');
  }
  function card(j) {
    var meta = [j.location, j.salary, j.deadline ? 'Hạn ' + ui.fmtDate(j.deadline) : ''].filter(Boolean).map(esc).join(' · ');
    var acts = '<button type="button" data-open="' + j.id + '" class="' + BTN + '">Xem chi tiết</button>';
    if (j.mine) acts += '<button type="button" data-edit="' + j.id + '" class="' + BTN + '">Sửa</button>' +
      (j.status === 'OPEN' || j.status === 'CLOSED' ? '<button type="button" data-apps="' + j.id + '" class="' + BTN + '">' + icon('folder_shared') + 'Hồ sơ (' + (j.applicants || 0) + ')</button>' : '');
    else if (data.canModerate && j.status === 'OPEN') acts += '<button type="button" data-apps="' + j.id + '" class="' + BTN + '">Hồ sơ (' + (j.applicants || 0) + ')</button>';
    if (data.canModerate && j.status === 'PENDING') acts += '<button type="button" data-review="' + j.id + '" data-a="APPROVE" class="' + BTN + ' border-light-primary text-light-primary">Duyệt</button><button type="button" data-review="' + j.id + '" data-a="REJECT" class="' + BTN + '">Từ chối</button>';
    var st = j.status === 'PENDING' ? 'Chờ duyệt' : j.status === 'CLOSED' ? 'Đã đóng' : j.status === 'REJECTED' ? 'Chưa được duyệt' : '';
    return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
      '<div class="flex flex-wrap items-start justify-between gap-gutter-xs"><div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">' + esc(j.title) + '</span>' +
      '<span class="font-label text-label-md text-light-secondary">' + esc(j.company) + '</span></div>' +
      '<div class="flex flex-wrap gap-1"><span class="px-2 py-0.5 rounded-full border border-light-outline-variant font-label text-label-sm">' + esc(j.kindLabel) + '</span>' +
      (j.match > 0 ? '<span class="px-2 py-0.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">Hợp ' + j.match + ' kỹ năng</span>' : '') +
      (st ? '<span class="px-2 py-0.5 rounded-full border border-light-outline font-label text-label-sm">' + st + '</span>' : '') +
      (j.myStatusLabel ? '<span class="px-2 py-0.5 rounded-full bg-light-secondary-container text-light-on-secondary-container font-label text-label-sm">' + esc(j.myStatusLabel) + '</span>' : '') + '</div></div>' +
      (meta ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + meta + '</p>' : '') +
      (j.skills ? '<div class="flex flex-wrap gap-1">' + skillChips(j.skills) + '</div>' : '') +
      (j.reviewNote && j.mine && j.status === 'REJECTED' ? '<p class="font-body text-body-sm text-light-primary">Lý do: ' + esc(j.reviewNote) + '</p>' : '') +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs pt-1"><span class="font-body text-body-sm text-light-on-surface-variant" data-no-i18n>' + esc(j.postedName || '') + '</span>' +
      '<div class="flex flex-wrap gap-gutter-xs">' + acts + '</div></div></li>';
  }
  function render() {
    var kinds = data.kinds;
    app.innerHTML = '<div class="flex flex-col gap-gutter-md">' +
      '<div role="group" aria-label="Danh sách" class="flex flex-wrap gap-gutter-xs">' + tab('open', 'Đang tuyển') + tab('applied', 'Tôi đã ứng tuyển') + tab('mine', 'Tin tôi đăng') +
      (data.canModerate ? tab('pending', 'Chờ duyệt', data.pending) : '') + '</div>' +
      '<form id="job-search" role="search" class="flex flex-wrap gap-gutter-xs"><label for="job-q" class="sr-only">Tìm việc</label><input id="job-q" value="' + esc(state.q) + '" placeholder="Vị trí, công ty, kỹ năng…" class="flex-1 min-w-[200px] ' + ui.INPUT_CLS + '">' +
      '<label for="job-kind" class="sr-only">Loại</label><select id="job-kind" class="' + ui.INPUT_CLS + ' w-auto"><option value="">Mọi loại</option>' + Object.keys(kinds).map(function (k) { return '<option value="' + k + '"' + (state.kind === k ? ' selected' : '') + '>' + esc(kinds[k]) + '</option>'; }).join('') + '</select>' +
      (state.view === 'open' ? '<label class="inline-flex items-center gap-1 font-label text-label-md"><input type="checkbox" id="job-match"' + (state.sort === 'match' ? ' checked' : '') + '> Hợp kỹ năng trước</label>' : '') +
      '<button class="' + ui.BTN_SECONDARY + '">Tìm</button></form>' +
      (state.view === 'open' && !data.hasSkills ? '<p class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm">Thêm kỹ năng ở <a href="' + ROOT + 'ho-so.html?me=1" class="text-light-secondary hover:underline">trang cá nhân</a> để được gợi ý và báo tin hợp với bạn.</p>' : '') +
      (data.jobs.length ? '<ul class="flex flex-col gap-gutter-sm">' + data.jobs.map(card).join('') + '</ul>' : ui.emptyBox(state.view === 'open' ? 'Chưa có tin tuyển dụng nào đang mở.' : 'Chưa có tin nào.')) + '</div>';
  }
  function load() {
    var q = ['view=' + state.view];
    if (state.kind) q.push('kind=' + state.kind);
    if (state.q) q.push('q=' + encodeURIComponent(state.q));
    if (state.sort) q.push('sort=' + state.sort);
    return api.get('/api/jobs?' + q.join('&')).then(function (d) { data = d; render(); });
  }
  function find(id) { return data.jobs.filter(function (x) { return String(x.id) === String(id); })[0]; }

  function form(j) {
    j = j || {};
    var kinds = data ? data.kinds : { INTERN: 'Thực tập', JOB: 'Việc làm', PARTTIME: 'Bán thời gian', FREELANCE: 'Dự án tự do' };
    ui.modal({ title: j.id ? 'Sửa tin tuyển dụng' : 'Đăng tin tuyển dụng', wide: true, submitLabel: j.id ? 'Lưu' : 'Đăng tin',
      description: data && data.canModerate ? 'Tin của bạn hiện ngay.' : 'Tin sẽ hiện sau khi Admin/Leader duyệt. Người có kỹ năng hợp sẽ được báo.',
      fields: [{ name: 'title', label: 'Vị trí', required: true, value: j.title || '' }, { name: 'company', label: 'Công ty / đơn vị', required: true, value: j.company || '' },
        { name: 'kind', label: 'Loại', type: 'select', value: j.kind || 'INTERN', options: Object.keys(kinds).map(function (k) { return { value: k, label: kinds[k] }; }) },
        { name: 'location', label: 'Địa điểm', value: j.location || '', placeholder: 'Hà Nội / Online' }, { name: 'salary', label: 'Mức lương, phụ cấp', value: j.salary || '' },
        { name: 'skills', label: 'Kỹ năng cần (cách nhau dấu phẩy)', value: j.skills || '', placeholder: 'SQL, Excel, Python' },
        { name: 'description', label: 'Mô tả công việc', type: 'textarea', rows: 5, required: true, value: j.description || '' },
        { name: 'requirements', label: 'Yêu cầu', type: 'textarea', rows: 3, value: j.requirements || '' },
        { name: 'applyUrl', label: 'Link ứng tuyển ngoài (không bắt buộc)', value: j.applyUrl || '', placeholder: 'https://…' },
        { name: 'deadline', label: 'Hạn nộp', type: 'date', value: j.deadline || '' }].concat(j.id && (j.status === 'OPEN' || j.status === 'CLOSED') ? [{ name: 'closed', label: 'Đã đóng tin (không nhận thêm hồ sơ)', type: 'checkbox', value: j.status === 'CLOSED' }] : []),
      onSubmit: function (v) {
        if (j.id && v.closed !== undefined) { v.status = v.closed ? 'CLOSED' : 'OPEN'; delete v.closed; }
        if (!v.deadline) v.deadline = null;
        return (j.id ? api.put('/api/jobs/' + j.id, v) : api.post('/api/jobs', v)).then(function (r) { ui.toast(r.message || 'Đã lưu'); load(); });
      } });
  }

  function openJob(j) {
    var m = ui.modal({ title: j.title, description: j.company + ' · ' + j.kindLabel, wide: true, cancelLabel: 'Đóng',
      html: '<div class="flex flex-col gap-gutter-sm font-body text-body-md">' +
        '<p class="text-light-on-surface-variant">' + [j.location, j.salary, j.deadline ? 'Hạn nộp ' + ui.fmtDate(j.deadline) : ''].filter(Boolean).map(esc).join(' · ') + '</p>' +
        (j.skills ? '<div class="flex flex-wrap gap-1">' + skillChips(j.skills) + '</div>' : '') +
        '<h3 class="font-title text-title-md">Mô tả</h3><p class="whitespace-pre-line">' + esc(j.description) + '</p>' +
        (j.requirements ? '<h3 class="font-title text-title-md">Yêu cầu</h3><p class="whitespace-pre-line">' + esc(j.requirements) + '</p>' : '') +
        '<div class="flex flex-wrap gap-gutter-xs pt-gutter-sm">' + (!j.mine && j.status === 'OPEN' ? (j.myStatus && j.myStatus !== 'WITHDRAWN'
          ? '<span class="font-label text-label-md text-light-secondary">Bạn đã ứng tuyển: ' + esc(j.myStatusLabel) + '</span><button type="button" data-withdraw class="' + BTN + '">Rút hồ sơ</button>'
          : '<button type="button" data-apply class="' + ui.BTN_PRIMARY + '">' + icon('send') + 'Ứng tuyển kèm CV</button>') : '') +
        (j.applyUrl ? '<a href="' + esc(j.applyUrl) + '" target="_blank" rel="noopener" class="' + BTN + '">' + icon('open_in_new') + 'Trang ứng tuyển của công ty</a>' : '') + '</div></div>' });
    var ap = m.el.querySelector('[data-apply]');
    if (ap) ap.addEventListener('click', function () { m.close(); apply(j); });
    var wd = m.el.querySelector('[data-withdraw]');
    if (wd) wd.addEventListener('click', function () {
      api.post('/api/job-applications/' + j.myAppId + '/status', { status: 'WITHDRAWN' }).then(function () { m.close(); ui.toast('Đã rút hồ sơ'); load(); }, function (er) { ui.toast(er.message, 'error'); });
    });
  }

  function apply(j) {
    ui.modal({ title: 'Ứng tuyển: ' + j.title, submitLabel: 'Gửi hồ sơ', description: 'CV của bạn (tạo từ hồ sơ trên web) được gửi kèm. Người đăng tin chỉ xem được CV khi bạn ứng tuyển.',
      fields: [{ name: 'message', label: 'Lời nhắn cho người tuyển', type: 'textarea', rows: 5, required: true, placeholder: 'Giới thiệu ngắn, vì sao bạn hợp vị trí này, thời gian có thể làm…' }],
      html: '<a href="' + ROOT + 'cv.html" target="_blank" rel="noopener" class="self-start inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline">' + icon('description') + 'Xem và sửa CV của tôi</a>',
      onSubmit: function (v) { return api.post('/api/jobs/' + j.id + '/apply', v).then(function (r) { ui.toast(r.message); load(); }); } });
  }

  function applications(id) {
    api.get('/api/jobs/' + id + '/applications').then(function (d) {
      var m = ui.modal({ title: 'Hồ sơ ứng tuyển', wide: true, cancelLabel: 'Đóng',
        html: d.applications.length ? '<ul class="flex flex-col gap-gutter-sm">' + d.applications.map(function (a) {
          var cv = a.cvSnapshot || {}, u = cv.user || {}, c = cv.cv || {};
          return '<li class="p-gutter-md rounded border border-light-outline-variant flex flex-col gap-gutter-xs">' +
            '<div class="flex flex-wrap items-center justify-between gap-gutter-xs"><span class="font-title text-title-md" data-no-i18n>' + esc(a.fullName) + '</span>' +
            '<select data-app="' + a.id + '" aria-label="Trạng thái hồ sơ" class="h-9 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md">' +
            ['VIEWED', 'INTERVIEW', 'ACCEPTED', 'DECLINED'].map(function (s) { return '<option value="' + s + '"' + (a.status === s ? ' selected' : '') + '>' + esc(d.statuses[s]) + '</option>'; }).join('') + '</select></div>' +
            '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc([c.headline, u.school, u.major, u.email, c.phone].filter(Boolean).join(' · ')) + '</p>' +
            '<p class="font-body text-body-md whitespace-pre-line">' + esc(a.message) + '</p>' +
            '<a href="' + ROOT + 'cv.html?u=' + encodeURIComponent(a.username) + '" target="_blank" rel="noopener" class="self-start inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline">' + icon('description') + 'Xem CV đầy đủ</a></li>';
        }).join('') + '</ul>' : ui.emptyBox('Chưa có ai ứng tuyển.') });
      m.el.addEventListener('change', function (e) {
        var s = e.target.closest('[data-app]');
        if (s) api.post('/api/job-applications/' + s.getAttribute('data-app') + '/status', { status: s.value }).then(function () { ui.toast('Đã cập nhật, ứng viên được báo'); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }, function (er) { ui.toast(er.message, 'error'); });
  }

  app.addEventListener('click', function (e) {
    var v = e.target.closest('[data-view]');
    if (v) { state.view = v.getAttribute('data-view'); load(); return; }
    var o = e.target.closest('[data-open]');
    if (o) { openJob(find(o.getAttribute('data-open'))); return; }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(find(ed.getAttribute('data-edit'))); return; }
    var ap = e.target.closest('[data-apps]');
    if (ap) { applications(ap.getAttribute('data-apps')); return; }
    var rv = e.target.closest('[data-review]');
    if (rv) {
      var id = rv.getAttribute('data-review'), act = rv.getAttribute('data-a');
      if (act === 'APPROVE') api.post('/api/admin/jobs/' + id + '/review', { action: 'APPROVE' }).then(function () { ui.toast('Đã duyệt, tin đã hiện'); load(); }, function (er) { ui.toast(er.message, 'error'); });
      else ui.modal({ title: 'Từ chối tin', submitLabel: 'Từ chối', fields: [{ name: 'note', label: 'Lý do (người đăng sẽ thấy)', type: 'textarea', required: true }],
        onSubmit: function (val) { return api.post('/api/admin/jobs/' + id + '/review', { action: 'REJECT', note: val.note }).then(function () { ui.toast('Đã từ chối'); load(); }); } });
    }
  });
  app.addEventListener('submit', function (e) {
    if (e.target.id !== 'job-search') return;
    e.preventDefault();
    state.q = document.getElementById('job-q').value.trim(); state.kind = document.getElementById('job-kind').value;
    var mt = document.getElementById('job-match'); state.sort = mt && mt.checked ? 'match' : '';
    load();
  });
  var nb = document.getElementById('job-new');
  if (nb) nb.addEventListener('click', function () { form(null); });
  ui.load('viec-lam-app', function () {
    return load().then(function () {
      var open = params.get('id');
      if (open) { var j = find(open); if (j) openJob(j); else api.get('/api/jobs?view=open').then(function (d) { var x = d.jobs.filter(function (y) { return String(y.id) === open; })[0]; if (x) openJob(x); }); }
    });
  });
})();
