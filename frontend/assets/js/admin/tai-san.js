/* Admin › Tài sản & mượn đồ: danh sách đồ dùng, duyệt yêu cầu mượn, ghi nhận trả, nhắc quá hạn */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null, tab = 'loans';
  function render() {
    var pending = d.loans.filter(function (l) { return l.status === 'REQUESTED'; }).length;
    A.segmented('ts-tabs', [['loans', 'Yêu cầu & đang mượn' + (pending ? ' (' + pending + ' chờ)' : '')], ['assets', 'Đồ dùng (' + d.assets.length + ')']], tab, function (v) { tab = v; render(); });
    var box = document.getElementById('tai-san-app');
    if (tab === 'assets') {
      box.innerHTML = d.assets.length ? '<ul class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-gutter-md">' + d.assets.map(function (a) {
        return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex gap-gutter-md">' +
          (a.imageUrl ? '<img src="' + esc(ui.mediaUrl(a.imageUrl, 128)) + '" alt="" class="w-16 h-16 rounded object-cover shrink-0" loading="lazy">' : '') +
          '<div class="flex flex-col gap-1 min-w-0 flex-1"><span class="font-title text-title-md">' + esc(a.name) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(a.category) + (a.code ? ' · ' + esc(a.code) : '') + ' · ' + a.loans + ' lượt mượn</span>' +
          '<span>' + A.badge(a.statusLabel, a.status === 'AVAILABLE' ? 'ok' : a.status === 'BORROWED' ? 'warn' : 'bad') + '</span>' +
          (a.note ? '<span class="font-body text-body-sm">' + esc(a.note) + '</span>' : '') +
          '<div class="flex gap-gutter-xs pt-1"><button type="button" data-edit="' + a.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-del="' + a.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có đồ dùng. Bấm "Thêm đồ dùng" (máy chiếu, máy ảnh, loa, banner…).</p>';
      return;
    }
    var loans = d.loans.filter(function (l) { return l.status === 'REQUESTED' || l.status === 'APPROVED'; });
    var done = d.loans.filter(function (l) { return l.status !== 'REQUESTED' && l.status !== 'APPROVED'; }).slice(0, 30);
    var row = function (l) {
      return '<li class="p-gutter-md rounded border ' + (l.overdue ? 'border-light-primary' : 'border-light-outline-variant') + ' bg-light-surface-container-lowest flex flex-wrap items-start justify-between gap-gutter-sm">' +
        '<div class="flex flex-col gap-0.5 min-w-0"><span class="font-title text-title-md">' + esc(l.assetName) + '</span>' +
        '<span class="font-body text-body-sm"><span data-no-i18n>' + esc(l.userName || 'Không rõ') + '</span> · ' + esc(ui.fmtDate(l.fromDate)) + ' → ' + esc(ui.fmtDate(l.dueDate)) + (l.overdue ? ' · <b class="text-light-primary">quá hạn</b>' : '') + '</span>' +
        '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(l.purpose) + '</span>' + (l.note ? '<span class="font-body text-body-sm text-light-on-surface-variant">Ghi chú: ' + esc(l.note) + '</span>' : '') + '</div>' +
        '<div class="flex flex-wrap items-center gap-gutter-xs">' + A.badge(l.statusLabel, l.status === 'APPROVED' ? 'warn' : l.status === 'RETURNED' ? 'ok' : 'muted') +
        (l.status === 'REQUESTED' ? '<button type="button" data-loan="' + l.id + '" data-a="approve" class="' + A.BTN_SM_ACCENT + '">Duyệt</button><button type="button" data-loan="' + l.id + '" data-a="reject" class="' + A.BTN_SM + '">Từ chối</button>' : '') +
        (l.status === 'APPROVED' ? '<button type="button" data-loan="' + l.id + '" data-a="return" class="' + A.BTN_SM_ACCENT + '">Đã trả</button>' : '') + '</div></li>';
    };
    box.innerHTML = '<ul class="flex flex-col gap-gutter-sm">' + (loans.length ? loans.map(row).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có yêu cầu chờ duyệt hay đồ đang cho mượn.</li>') + '</ul>' +
      (done.length ? '<h3 class="font-title text-title-md pt-gutter-md">Lịch sử gần đây</h3><ul class="flex flex-col gap-gutter-sm">' + done.map(row).join('') + '</ul>' : '');
  }
  function load() { return api.get('/api/admin/assets').then(function (r) { d = r; render(); }); }
  function form(a) {
    a = a || { status: 'AVAILABLE' };
    ui.modal({ title: a.id ? 'Sửa đồ dùng' : 'Thêm đồ dùng', submitLabel: 'Lưu',
      fields: [{ name: 'name', label: 'Tên', required: true, value: a.name || '' }, { name: 'code', label: 'Mã (nếu có)', value: a.code || '' },
        { name: 'category', label: 'Loại', value: a.category || '', placeholder: 'Thiết bị, Văn phòng phẩm, Trang trí…' },
        { name: 'status', label: 'Tình trạng', type: 'select', value: a.status, options: Object.keys(d.statuses).map(function (k) { return { value: k, label: d.statuses[k] }; }) },
        { name: 'note', label: 'Ghi chú (nơi để, cách dùng…)', type: 'textarea', value: a.note || '' }, { name: 'imageUrl', label: 'Ảnh', type: 'image', value: a.imageUrl || '', purpose: 'OTHER' }],
      onSubmit: function (v) { return (a.id ? api.put('/api/admin/assets/' + a.id, v) : api.post('/api/admin/assets', v)).then(function () { ui.toast('Đã lưu'); load(); }); } });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#asset-new')) { form(null); return; }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(d.assets.filter(function (x) { return String(x.id) === ed.getAttribute('data-edit'); })[0]); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) { ui.confirm('Xóa đồ dùng này?', 'Lịch sử mượn của đồ này cũng bị xóa.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/assets/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }, function (er) { ui.toast(er.message, 'error'); }); }); return; }
    var l = e.target.closest('[data-loan]');
    if (l) {
      var act = l.getAttribute('data-a'), id = l.getAttribute('data-loan');
      ui.modal({ title: act === 'approve' ? 'Duyệt cho mượn' : act === 'reject' ? 'Từ chối cho mượn' : 'Ghi nhận đã trả', submitLabel: 'Xác nhận',
        fields: [{ name: 'note', label: act === 'approve' ? 'Lời nhắn (giờ, nơi nhận đồ…)' : act === 'reject' ? 'Lý do' : 'Tình trạng khi trả', type: 'textarea', rows: 2 }],
        onSubmit: function (v) { return api.post('/api/admin/loans/' + id + '/' + act, v).then(function () { ui.toast('Đã cập nhật, người mượn được báo'); load(); }); } });
    }
  });
  A.ready.then(function () { if (!A.denied) ui.load('tai-san-app', load); });
})();
