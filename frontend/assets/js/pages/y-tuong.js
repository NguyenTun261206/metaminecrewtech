/* Ý tưởng cộng đồng: gửi ý tưởng, bình chọn, Admin chuyển thành dự án */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('y-tuong-app'), data = null;
  var state = { kind: '', status: '', sort: 'top' };
  var CHIP = 'inline-flex items-center px-2 py-0.5 rounded-full border font-label text-label-sm';
  var ST_CLS = { OPEN: 'border-light-outline-variant text-light-on-surface-variant', PLANNED: 'border-light-secondary text-light-secondary', CONVERTED: 'border-light-primary text-light-primary',
    DONE: 'border-light-primary bg-light-primary text-light-on-primary', REJECTED: 'border-light-outline-variant text-light-outline' };
  var TAB = 'h-9 px-gutter-sm rounded border font-label text-label-md';

  function tab(key, val, label) {
    var on = state[key] === val;
    return '<button type="button" data-f="' + key + '" data-v="' + esc(val) + '" aria-pressed="' + on + '" class="' + TAB + ' ' +
      (on ? 'border-light-primary bg-light-surface-container-low text-light-primary' : 'border-light-outline-variant text-light-on-surface-variant hover:bg-light-surface-container-low') + '">' + esc(label) + '</button>';
  }
  function card(i) {
    var acts = '';
    if (i.mine || data.canManage) acts += '<button type="button" data-del="' + i.id + '" class="' + TAB + ' border-light-outline-variant hover:bg-light-surface-container-low">Xóa</button>';
    if (data.canManage && i.status !== 'CONVERTED') acts += '<button type="button" data-status="' + i.id + '" class="' + TAB + ' border-light-outline-variant hover:bg-light-surface-container-low">Đổi trạng thái</button>' +
      '<button type="button" data-convert="' + i.id + '" class="' + TAB + ' border-light-primary text-light-primary hover:bg-light-surface-container-low">Chuyển thành dự án</button>';
    var proj = i.projectId ? (IN_ADMIN ? '<a href="du-an.html" class="text-light-secondary hover:underline">Mở trong Quản lý dự án</a>'
      : i.projectSlug ? '<a href="du-an/' + encodeURIComponent(i.projectSlug) + '" class="text-light-secondary hover:underline">Xem dự án</a>' : 'Dự án đang chuẩn bị, sẽ công khai sớm') : '';
    return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex gap-gutter-md">' +
      '<button type="button" data-vote="' + i.id + '" aria-pressed="' + !!i.voted + '" aria-label="Bình chọn ' + esc(i.title) + '" class="shrink-0 w-14 flex flex-col items-center justify-center gap-0.5 rounded border ' +
      (i.voted ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low') + '">' +
      '<span class="material-symbols-outlined text-[22px]" aria-hidden="true">arrow_upward</span><span class="font-title text-title-md">' + i.votes + '</span></button>' +
      '<div class="flex flex-col gap-gutter-xs min-w-0 flex-1">' +
      '<div class="flex flex-wrap items-center gap-gutter-xs"><span class="' + CHIP + ' border-light-outline-variant">' + esc(i.kindLabel) + '</span><span class="' + CHIP + ' ' + (ST_CLS[i.status] || '') + '">' + esc(i.statusLabel) + '</span></div>' +
      '<h3 class="font-title text-title-md text-light-on-surface">' + esc(i.title) + '</h3>' +
      '<p class="font-body text-body-md text-light-on-surface whitespace-pre-line">' + esc(i.body) + '</p>' +
      (i.adminNote ? '<p class="px-gutter-sm py-gutter-xs rounded bg-light-surface-container-low font-body text-body-sm text-light-on-surface"><b>Phản hồi của Admin:</b> ' + esc(i.adminNote) + '</p>' : '') +
      (proj ? '<p class="font-body text-body-sm">' + proj + '</p>' : '') +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs pt-1"><span class="font-body text-body-sm text-light-on-surface-variant">' +
      (i.authorName ? '<a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(i.authorUsername) + '" class="hover:underline">' + esc(i.authorName) + '</a> · ' : '') + esc(ui.fmtRelative ? ui.fmtRelative(i.createdAt) : ui.fmtDate(i.createdAt)) + '</span>' +
      (acts ? '<div class="flex flex-wrap gap-gutter-xs">' + acts + '</div>' : '') + '</div></div></li>';
  }
  function render() {
    var kinds = data.kinds, sts = data.statuses;
    app.innerHTML = '<div class="flex flex-col gap-gutter-md">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><div role="group" aria-label="Loại ý tưởng" class="flex flex-wrap gap-gutter-xs">' + tab('kind', '', 'Tất cả') +
      Object.keys(kinds).map(function (k) { return tab('kind', k, kinds[k]); }).join('') + '</div>' +
      '<div class="flex flex-wrap items-center gap-gutter-xs"><label for="idea-status" class="sr-only">Trạng thái</label><select id="idea-status" class="h-9 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md">' +
      '<option value="">Mọi trạng thái</option>' + Object.keys(sts).map(function (k) { return '<option value="' + k + '"' + (state.status === k ? ' selected' : '') + '>' + esc(sts[k]) + '</option>'; }).join('') + '</select>' +
      tab('sort', 'top', 'Nhiều bình chọn') + tab('sort', 'new', 'Mới nhất') + '</div></div>' +
      (data.ideas.length ? '<ul class="flex flex-col gap-gutter-sm">' + data.ideas.map(card).join('') + '</ul>' : ui.emptyBox('Chưa có ý tưởng nào. Bấm "Gửi ý tưởng" để mở đầu!')) + '</div>';
  }
  function load() {
    var q = [];
    if (state.kind) q.push('kind=' + state.kind);
    if (state.status) q.push('status=' + state.status);
    if (state.sort === 'new') q.push('sort=new');
    return api.get('/api/ideas' + (q.length ? '?' + q.join('&') : '')).then(function (d) { data = d; render(); });
  }

  function newIdea() {
    var kinds = data ? data.kinds : { PROJECT: 'Dự án', EVENT: 'Sự kiện', WEB: 'Cải tiến web', OTHER: 'Khác' };
    var m = ui.modal({ title: 'Gửi ý tưởng', submitLabel: 'Gửi', description: 'Ý tưởng được nhiều người bình chọn sẽ được Admin xem xét, có thể thành dự án hoặc sự kiện thật.',
      fields: [{ name: 'title', label: 'Tên ý tưởng', required: true },
        { name: 'kind', label: 'Loại', type: 'select', value: 'PROJECT', options: Object.keys(kinds).map(function (k) { return { value: k, label: kinds[k] }; }) },
        { name: 'body', label: 'Mô tả', type: 'textarea', rows: 6, required: true, placeholder: 'Vấn đề là gì? Bạn muốn làm thế nào? Cần ai giúp?' }],
      html: '<div class="flex flex-col gap-gutter-xs"><button type="button" data-ai class="' + ui.BTN_SECONDARY + ' self-start"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">auto_awesome</span>AI viết rõ và kiểm tra trùng</button>' +
        '<div data-ai-out class="font-body text-body-sm text-light-on-surface-variant"></div></div>',
      onSubmit: function (v) { return api.post('/api/ideas', v).then(function (d) { ui.toast(d.message); load(); }); } });
    m.el.querySelector('[data-ai]').addEventListener('click', function () {
      var f = m.el.querySelector('form'), out = m.el.querySelector('[data-ai-out]'), btn = this;
      if (!f.elements.body.value.trim()) { out.textContent = 'Hãy viết vài câu mô tả trước.'; return; }
      btn.disabled = true; out.textContent = 'Đang xử lý…';
      api.post('/api/ideas/ai', { title: f.elements.title.value, body: f.elements.body.value }).then(function (r) {
        if (r.title) f.elements.title.value = r.title;
        if (r.body) f.elements.body.value = r.body;
        out.innerHTML = (r.similar && r.similar.length ? '<b>Có ý tưởng gần giống:</b> ' + r.similar.map(function (s) { return esc(s.title); }).join('; ') + '. Bạn có thể bình chọn ý tưởng đó thay vì gửi mới.' : 'Không thấy ý tưởng trùng.') +
          (r.body ? '' : ' (AI chưa bật, chỉ kiểm tra trùng.)');
      }, function (er) { out.textContent = er.message; }).then(function () { btn.disabled = false; });
    });
  }

  app.addEventListener('click', function (e) {
    var t = e.target.closest('[data-f]');
    if (t) { state[t.getAttribute('data-f')] = t.getAttribute('data-v'); load(); return; }
    var v = e.target.closest('[data-vote]');
    if (v) {
      v.disabled = true;
      api.post('/api/ideas/' + v.getAttribute('data-vote') + '/vote', {}).then(function () { load(); }, function (er) { ui.toast(er.message, 'error'); v.disabled = false; });
      return;
    }
    var d = e.target.closest('[data-del]');
    if (d) {
      ui.confirm('Xóa ý tưởng này?', 'Các lượt bình chọn cũng bị xóa.', 'Xóa').then(function (ok) {
        if (ok) api.del('/api/ideas/' + d.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    var s = e.target.closest('[data-status]');
    if (s) {
      var id = s.getAttribute('data-status'), it = data.ideas.filter(function (x) { return String(x.id) === id; })[0];
      ui.modal({ title: 'Đổi trạng thái ý tưởng', description: it.title, submitLabel: 'Lưu',
        fields: [{ name: 'status', label: 'Trạng thái', type: 'select', value: it.status, options: Object.keys(data.statuses).filter(function (k) { return k !== 'CONVERTED'; }).map(function (k) { return { value: k, label: data.statuses[k] }; }) },
          { name: 'note', label: 'Phản hồi cho mọi người (không bắt buộc)', type: 'textarea', value: it.adminNote || '' }],
        onSubmit: function (val) { return api.post('/api/admin/ideas/' + id + '/status', val).then(function () { ui.toast('Đã cập nhật, người bình chọn được báo'); load(); }); } });
      return;
    }
    var c = e.target.closest('[data-convert]');
    if (c) {
      ui.confirm('Chuyển thành dự án?', 'Tạo một dự án ẩn từ ý tưởng này. Bạn bổ sung thông tin ở Quản lý dự án rồi mới công khai.', 'Chuyển').then(function (ok) {
        if (ok) api.post('/api/admin/ideas/' + c.getAttribute('data-convert') + '/convert', {}).then(function (r) { ui.toast(r.message); load(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });
  app.addEventListener('change', function (e) { if (e.target.id === 'idea-status') { state.status = e.target.value; load(); } });
  var nb = document.getElementById('idea-new');
  if (nb) nb.addEventListener('click', newIdea);
  ui.load('y-tuong-app', load);
})();
