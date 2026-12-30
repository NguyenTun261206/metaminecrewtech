/* Admin › Ngân sách thu chi: ghi khoản thu/chi theo sự kiện, dự án, nhóm; ảnh hóa đơn; tổng hợp; xuất Excel */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null, f = { kind: '', eventId: '', projectId: '', from: '', to: '' };
  function money(n) { return ui.fmtNumber(n) + 'đ'; }
  function qs() {
    var q = [];
    Object.keys(f).forEach(function (k) { if (f[k]) q.push(k + '=' + encodeURIComponent(f[k])); });
    return q.length ? '?' + q.join('&') : '';
  }
  function kpi(label, v, cls) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span>' +
      '<span class="font-headline text-headline-md tabular-nums ' + (cls || '') + '">' + v + '</span></div>';
  }
  function render() {
    var t = d.totals, bal = t.income - t.expense;
    var opt = function (arr, key, labelKey, cur, empty) { return '<option value="">' + empty + '</option>' + arr.map(function (x) { return '<option value="' + x.id + '"' + (String(cur) === String(x.id) ? ' selected' : '') + '>' + esc(x[labelKey]) + '</option>'; }).join(''); };
    var app = document.getElementById('ngan-sach-app');
    app.innerHTML =
      '<div class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-md">' + kpi('Tổng thu', money(t.income), 'text-light-secondary') + kpi('Tổng chi', money(t.expense), 'text-light-primary') + kpi('Còn lại', money(bal), bal < 0 ? 'text-light-primary' : '') + '</div>' +
      '<form id="bg-filter" class="flex flex-wrap items-end gap-gutter-xs p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<label class="flex flex-col gap-1 font-label text-label-sm">Loại<select name="kind" class="' + ui.INPUT_CLS + ' w-auto"><option value="">Thu và chi</option><option value="INCOME"' + (f.kind === 'INCOME' ? ' selected' : '') + '>Chỉ thu</option><option value="EXPENSE"' + (f.kind === 'EXPENSE' ? ' selected' : '') + '>Chỉ chi</option></select></label>' +
      '<label class="flex flex-col gap-1 font-label text-label-sm">Sự kiện<select name="eventId" class="' + ui.INPUT_CLS + ' w-auto max-w-[220px]">' + opt(d.events, 'id', 'title', f.eventId, 'Tất cả') + '</select></label>' +
      '<label class="flex flex-col gap-1 font-label text-label-sm">Dự án<select name="projectId" class="' + ui.INPUT_CLS + ' w-auto max-w-[220px]">' + opt(d.projects, 'id', 'title', f.projectId, 'Tất cả') + '</select></label>' +
      '<label class="flex flex-col gap-1 font-label text-label-sm">Từ ngày<input type="date" name="from" value="' + esc(f.from) + '" class="' + ui.INPUT_CLS + ' w-auto"></label>' +
      '<label class="flex flex-col gap-1 font-label text-label-sm">Đến ngày<input type="date" name="to" value="' + esc(f.to) + '" class="' + ui.INPUT_CLS + ' w-auto"></label>' +
      '<button class="' + A.BTN_MD_SECONDARY + ' h-11">Lọc</button></form>' +
      '<div class="grid grid-cols-1 xl:grid-cols-3 gap-gutter-lg items-start"><section class="xl:col-span-2 p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm overflow-x-auto">' +
      '<h2 class="font-title text-title-lg">Sổ thu chi (' + d.entries.length + ')</h2>' +
      (d.entries.length ? '<table class="w-full min-w-[640px] font-body text-body-sm"><thead><tr class="text-left text-light-on-surface-variant border-b border-light-outline-variant"><th class="py-2 pr-2">Ngày</th><th class="pr-2">Hạng mục</th><th class="pr-2">Thuộc</th><th class="pr-2 text-right">Số tiền</th><th class="pr-2">Ghi chú</th><th></th></tr></thead><tbody>' +
        d.entries.map(function (b) {
          return '<tr class="border-b border-light-outline-variant align-top"><td class="py-2 pr-2 whitespace-nowrap">' + esc(ui.fmtDate(b.occurredOn)) + '</td><td class="pr-2">' + esc(b.category) + '</td>' +
            '<td class="pr-2">' + esc(b.eventTitle || b.projectTitle || b.groupName || '–') + '</td>' +
            '<td class="pr-2 text-right tabular-nums whitespace-nowrap ' + (b.kind === 'INCOME' ? 'text-light-secondary' : 'text-light-primary') + '">' + (b.kind === 'INCOME' ? '+' : '−') + money(b.amount) + '</td>' +
            '<td class="pr-2">' + esc(b.note || '') + (b.receiptUrl ? ' <a href="' + esc(ui.mediaUrl(b.receiptUrl)) + '" target="_blank" rel="noopener" class="text-light-secondary hover:underline">Hóa đơn</a>' : '') +
            '<span class="block text-light-on-surface-variant font-label text-label-sm" data-no-i18n>' + esc(b.createdName || '') + '</span></td>' +
            '<td class="whitespace-nowrap">' + (b.canEdit ? '<button type="button" data-edit="' + b.id + '" class="' + A.BTN_SM + '">Sửa</button> <button type="button" data-del="' + b.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button>' : '') + '</td></tr>';
        }).join('') + '</tbody></table>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có khoản nào. Bấm "Ghi khoản thu chi" để bắt đầu.</p>') + '</section>' +
      '<aside class="flex flex-col gap-gutter-lg"><section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Chi theo hạng mục</h2>' +
      A.bars(d.byCategory.filter(function (c) { return c.kind === 'EXPENSE'; }), 'category', 'total') + '</section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Theo sự kiện</h2>' +
      (d.byEvent.length ? '<ul class="flex flex-col gap-1 font-body text-body-sm">' + d.byEvent.map(function (e) {
        return '<li class="flex justify-between gap-gutter-xs"><span class="truncate">' + esc(e.title) + '</span><span class="tabular-nums whitespace-nowrap">+' + money(e.income) + ' / −' + money(e.expense) + '</span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có.</p>') + '</section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">12 tháng gần đây</h2>' +
      (d.byMonth.length ? '<ul class="flex flex-col gap-1 font-body text-body-sm">' + d.byMonth.map(function (m) {
        return '<li class="flex justify-between"><span>' + esc(m.month) + '</span><span class="tabular-nums"><span class="text-light-secondary">+' + money(m.income) + '</span> / <span class="text-light-primary">−' + money(m.expense) + '</span></span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có.</p>') + '</section></aside></div>';
  }
  function load() { return api.get('/api/admin/budget' + qs()).then(function (r) { d = r; render(); }); }
  function form(b) {
    b = b || { kind: 'EXPENSE', occurredOn: new Date().toLocaleDateString('sv-SE') };
    var sel = function (arr, labelKey) { return [{ value: '', label: '— Không —' }].concat(arr.map(function (x) { return { value: String(x.id), label: x[labelKey] }; })); };
    ui.modal({ title: b.id ? 'Sửa khoản thu chi' : 'Ghi khoản thu chi', submitLabel: 'Lưu',
      fields: [{ name: 'kind', label: 'Loại', type: 'select', value: b.kind, options: [{ value: 'EXPENSE', label: 'Chi' }, { value: 'INCOME', label: 'Thu' }] },
        { name: 'amount', label: 'Số tiền (đồng)', type: 'number', required: true, value: b.amount || '', min: 1 },
        { name: 'category', label: 'Hạng mục', type: 'select', value: b.category || 'Khác', options: d.categories },
        { name: 'occurredOn', label: 'Ngày', type: 'date', value: b.occurredOn },
        { name: 'eventId', label: 'Thuộc sự kiện', type: 'select', value: b.eventId ? String(b.eventId) : '', options: sel(d.events, 'title') },
        { name: 'projectId', label: 'Thuộc dự án', type: 'select', value: b.projectId ? String(b.projectId) : '', options: sel(d.projects, 'title') },
        { name: 'groupId', label: 'Thuộc nhóm', type: 'select', value: b.groupId ? String(b.groupId) : '', options: sel(d.groups, 'name') },
        { name: 'note', label: 'Ghi chú', type: 'textarea', rows: 2, value: b.note || '' },
        { name: 'receiptUrl', label: 'Ảnh hóa đơn', type: 'image', value: b.receiptUrl || '', purpose: 'OTHER' }],
      onSubmit: function (v) {
        ['eventId', 'projectId', 'groupId'].forEach(function (k) { v[k] = v[k] ? +v[k] : null; });
        return (b.id ? api.put('/api/admin/budget/' + b.id, v) : api.post('/api/admin/budget', v)).then(function () { ui.toast('Đã lưu'); load(); });
      } });
  }
  document.addEventListener('submit', function (e) {
    if (e.target.id !== 'bg-filter') return;
    e.preventDefault();
    var fd = new FormData(e.target);
    Object.keys(f).forEach(function (k) { f[k] = fd.get(k) || ''; });
    ui.load('ngan-sach-app', load);
  });
  document.addEventListener('click', function (e) {
    if (e.target.closest('#budget-new')) { form(null); return; }
    if (e.target.closest('#budget-export')) { A.download(e.target.closest('#budget-export'), '/api/admin/budget/export' + qs(), undefined, 'so-thu-chi.xlsx'); return; }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(d.entries.filter(function (x) { return String(x.id) === ed.getAttribute('data-edit'); })[0]); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) ui.confirm('Xóa khoản này?', 'Việc xóa được ghi vào nhật ký thao tác.', 'Xóa').then(function (ok) {
      if (ok) api.del('/api/admin/budget/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }, function (er) { ui.toast(er.message, 'error'); });
    });
  });
  A.ready.then(function () { if (!A.denied) ui.load('ngan-sach-app', load); });
})();
