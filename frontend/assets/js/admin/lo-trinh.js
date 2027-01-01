/* Admin › Lộ trình học: tạo lộ trình nhiều bước (khóa học, thử thách, dự án, tài liệu, liên kết), sắp xếp, xuất bản */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null, refs = null;
  var KIND = { COURSE: 'Khóa học', CHALLENGE: 'Thử thách', PROJECT: 'Dự án', DOC: 'Tài liệu', LINK: 'Liên kết ngoài' };
  var LEVEL = { BASIC: 'Cơ bản', MID: 'Trung bình', ADVANCED: 'Nâng cao' };
  function render() {
    var box = document.getElementById('path-admin');
    box.innerHTML = d.paths.length ? d.paths.map(function (p) {
      return '<article class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
        '<div class="flex flex-wrap items-start justify-between gap-gutter-sm"><div class="flex flex-col gap-0.5 min-w-0"><h2 class="font-title text-title-md">' + esc(p.title) + '</h2>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(LEVEL[p.level] || '') + ' · ' + p.steps.length + ' bước · ' + p.learners + ' người đang học</span></div>' +
        '<div class="flex flex-wrap items-center gap-gutter-xs">' + A.badge(p.isPublished ? 'Đang công khai' : 'Bản nháp', p.isPublished ? 'ok' : 'muted') +
        '<a href="../lo-trinh.html?id=' + p.id + '" target="_blank" rel="noopener" class="' + A.BTN_SM + '">Xem</a><button type="button" data-edit="' + p.id + '" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-del="' + p.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div>' +
        '<ol class="flex flex-wrap gap-1.5">' + p.steps.map(function (s, i) { return '<li class="px-2 py-0.5 rounded-full border border-light-outline-variant font-label text-label-sm">' + (i + 1) + '. ' + esc(s.title) + '</li>'; }).join('') + '</ol></article>';
    }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có lộ trình. Bấm "Tạo lộ trình", ví dụ "Web cơ bản → React → Dự án thật".</p>';
  }
  function load() { return api.get('/api/admin/paths').then(function (r) { d = r; render(); }); }
  function stepRow(s, i) {
    s = s || { kind: 'LINK' };
    var opts = function (k) {
      if (k === 'LINK') return '';
      var list = (refs && refs[k]) || [];
      return '<select data-f="refId" aria-label="Chọn ' + esc(KIND[k].toLowerCase()) + '" class="h-10 px-2 rounded border border-light-outline-variant bg-light-surface-container-lowest min-w-0 flex-1"><option value="">(Trang danh sách chung)</option>' +
        list.map(function (x) { return '<option value="' + x.id + '"' + (String(s.refId) === String(x.id) ? ' selected' : '') + '>' + esc(x.title) + '</option>'; }).join('') + '</select>';
    };
    return '<li class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-gutter-xs" data-step data-id="' + (s.id || '') + '">' +
      '<div class="flex items-center gap-gutter-xs"><span class="font-label text-label-md w-6 shrink-0 text-light-on-surface-variant" data-no>' + (i + 1) + '.</span>' +
      '<select data-f="kind" aria-label="Loại bước" class="h-10 px-2 rounded border border-light-outline-variant bg-light-surface-container-lowest">' + Object.keys(KIND).map(function (k) { return '<option value="' + k + '"' + (s.kind === k ? ' selected' : '') + '>' + KIND[k] + '</option>'; }).join('') + '</select>' +
      '<input data-f="title" value="' + esc(s.title || '') + '" placeholder="Tên bước" aria-label="Tên bước" class="h-10 px-2 rounded border border-light-outline-variant bg-light-surface-container-lowest min-w-0 flex-1">' +
      '<button type="button" data-up aria-label="Lên" class="w-9 h-9 rounded border border-light-outline-variant inline-flex items-center justify-center"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">arrow_upward</span></button>' +
      '<button type="button" data-rm aria-label="Xóa bước" class="w-9 h-9 rounded border border-light-outline-variant inline-flex items-center justify-center text-light-error"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button></div>' +
      '<div class="flex flex-wrap gap-gutter-xs" data-extra>' + opts(s.kind) + (s.kind === 'LINK' ? '<input data-f="url" value="' + esc(s.url || '') + '" placeholder="https://…" aria-label="Liên kết" class="h-10 px-2 rounded border border-light-outline-variant bg-light-surface-container-lowest min-w-0 flex-1">' : '') +
      '<input data-f="note" value="' + esc(s.note || '') + '" placeholder="Ghi chú (không bắt buộc)" aria-label="Ghi chú" class="h-10 px-2 rounded border border-light-outline-variant bg-light-surface-container-lowest min-w-0 flex-1"></div></li>';
  }
  function readSteps(list) {
    return Array.prototype.map.call(list.querySelectorAll('[data-step]'), function (li) {
      var g = function (f) { var el = li.querySelector('[data-f="' + f + '"]'); return el ? el.value.trim() : ''; };
      return { id: Number(li.getAttribute('data-id')) || null, kind: g('kind'), title: g('title'), url: g('url') || null, note: g('note') || null, refId: Number(g('refId')) || null };
    });
  }
  function form(p) {
    p = p || { level: 'BASIC', steps: [{ kind: 'LINK' }], isPublished: false };
    var ov = ui.modal({ title: p.id ? 'Sửa lộ trình' : 'Tạo lộ trình', submitLabel: 'Lưu', wide: true,
      fields: [{ name: 'title', label: 'Tên lộ trình', required: true, value: p.title || '', placeholder: 'Web cơ bản → React → Dự án thật' },
        { name: 'level', label: 'Mức độ', type: 'select', value: p.level, options: Object.keys(LEVEL).map(function (k) { return { value: k, label: LEVEL[k] }; }) },
        { name: 'description', label: 'Giới thiệu', type: 'textarea', rows: 3, value: p.description || '' },
        { name: 'isPublished', label: 'Công khai cho mọi người', type: 'checkbox', value: !!p.isPublished }],
      html: '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Các bước (theo thứ tự học)</span><ol id="lp-steps" class="flex flex-col gap-gutter-xs"></ol>' +
        '<button type="button" id="lp-add" class="' + A.BTN_SM + ' self-start">+ Thêm bước</button></div>',
      onSubmit: function (v) {
        v.steps = readSteps(document.getElementById('lp-steps'));
        return (p.id ? api.put('/api/admin/paths/' + p.id, v) : api.post('/api/admin/paths', v)).then(function () { ui.toast('Đã lưu lộ trình'); load(); });
      } });
    var list = ov.el.querySelector('#lp-steps');
    var draw = function (steps) { list.innerHTML = steps.map(stepRow).join(''); };
    draw(p.steps.length ? p.steps : [{ kind: 'LINK' }]);
    ov.el.addEventListener('click', function (e) {
      var cur = readSteps(list);
      if (e.target.closest('#lp-add')) { cur.push({ kind: 'LINK' }); draw(cur); list.lastElementChild.querySelector('[data-f="title"]').focus(); return; }
      var li = e.target.closest('[data-step]'); if (!li) return;
      var i = Array.prototype.indexOf.call(list.children, li);
      if (e.target.closest('[data-rm]')) { cur.splice(i, 1); draw(cur.length ? cur : [{ kind: 'LINK' }]); }
      if (e.target.closest('[data-up]') && i > 0) { var t = cur[i]; cur[i] = cur[i - 1]; cur[i - 1] = t; draw(cur); }
    });
    ov.el.addEventListener('change', function (e) { if (e.target.getAttribute('data-f') === 'kind') { var cur = readSteps(list); draw(cur); } });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#path-new')) { form(null); return; }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(d.paths.filter(function (x) { return String(x.id) === ed.getAttribute('data-edit'); })[0]); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) ui.confirm('Xóa lộ trình này?', 'Tiến độ của người đang học lộ trình này cũng bị xóa.', 'Xóa').then(function (ok) {
      if (ok) api.del('/api/admin/paths/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }, function (er) { ui.toast(er.message, 'error'); });
    });
  });
  A.ready.then(function () { if (!A.denied) ui.load('path-admin', function () { return api.get('/api/admin/paths/refs').then(function (r) { refs = r; }).then(load); }); });
})();
