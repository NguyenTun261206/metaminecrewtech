/* Admin › Có gì mới: đăng tin thay đổi của web (AI viết lại từ ghi chú), chọn người xem, theo dõi số người đã xem */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null;
  function render() {
    document.getElementById('cl-admin').innerHTML = d.entries.length ? d.entries.map(function (c) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
        '<div class="flex flex-wrap items-start justify-between gap-gutter-sm"><div class="flex flex-col min-w-0"><span class="font-title text-title-md">' + (c.version ? '<span class="text-light-secondary">' + esc(c.version) + '</span> · ' : '') + esc(c.title) + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtDate(c.createdAt)) + (c.author ? ' · ' + esc(c.author) : '') + ' · ' + c.seenBy + ' người đã xem</span></div>' +
        '<div class="flex flex-wrap items-center gap-gutter-xs">' + (c.audience === 'STAFF' ? A.badge('Chỉ ban điều phối', 'warn') : '') + A.badge(c.isPublished ? 'Đã đăng' : 'Nháp', c.isPublished ? 'ok' : 'muted') +
        '<button type="button" data-edit="' + c.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-del="' + c.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div>' +
        '<div class="font-body text-body-sm mmc-md">' + ui.md(c.body) + '</div></li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có tin nào. Sau mỗi lần cập nhật web, đăng một tin ngắn để mọi người biết có gì mới.</li>';
  }
  function load() { return api.get('/api/admin/changelog').then(function (r) { d = r; render(); }); }
  function form(c) {
    c = c || { audience: 'ALL', isPublished: true };
    var ov = ui.modal({ title: c.id ? 'Sửa tin' : 'Đăng tin Có gì mới', submitLabel: 'Lưu', wide: true,
      fields: [{ name: 'version', label: 'Phiên bản (không bắt buộc)', value: c.version || '', placeholder: 'v14' },
        { name: 'title', label: 'Tiêu đề', required: true, value: c.title || '' },
        { name: 'body', label: 'Nội dung (mỗi dòng "- " là một ý)', type: 'textarea', rows: 7, required: true, value: c.body || '' },
        { name: 'audience', label: 'Ai được xem', type: 'select', value: c.audience, options: [{ value: 'ALL', label: 'Mọi người' }, { value: 'STAFF', label: 'Chỉ ban điều phối (Admin, Leader)' }] },
        { name: 'isPublished', label: 'Đăng ngay', type: 'checkbox', value: c.isPublished !== false }],
      html: '<button type="button" id="cl-ai" class="' + A.BTN_SM + ' self-start"><span class="material-symbols-outlined text-[16px] align-middle" aria-hidden="true">auto_awesome</span> AI viết lại từ nội dung đang có</button>',
      onSubmit: function (v) { return (c.id ? api.put('/api/admin/changelog/' + c.id, v) : api.post('/api/admin/changelog', v)).then(function () { ui.toast('Đã lưu'); load(); }); } });
    ov.el.addEventListener('click', function (e) {
      var b = e.target.closest('#cl-ai'); if (!b) return;
      var body = ov.el.querySelector('[name="body"]');
      A.action(b, api.post('/api/admin/changelog/ai', { notes: body.value })).then(function (r) {
        if (r.title) ov.el.querySelector('[name="title"]').value = r.title;
        if (r.body) body.value = r.body;
      });
    });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#cl-new')) { form(null); return; }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(d.entries.filter(function (x) { return String(x.id) === ed.getAttribute('data-edit'); })[0]); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) ui.confirm('Xóa tin này?', '', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/changelog/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }); });
  });
  A.ready.then(function () { if (!A.denied) ui.load('cl-admin', load); });
})();
