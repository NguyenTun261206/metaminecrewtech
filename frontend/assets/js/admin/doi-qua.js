/* Admin › Điểm thưởng & đổi quà: danh mục quà, duyệt yêu cầu đổi, cộng/trừ điểm, bảng xếp hạng */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null, tab = 'req';
  var ST = { REQUESTED: ['Chờ duyệt', 'warn'], APPROVED: ['Đã duyệt', 'ok'], DELIVERED: ['Đã trao', 'ok'], REJECTED: ['Từ chối', 'muted'], CANCELLED: ['Đã hủy', 'muted'] };
  function render() {
    var pending = d.redemptions.filter(function (x) { return x.status === 'REQUESTED'; }).length;
    A.segmented('dq-tabs', [['req', 'Yêu cầu đổi quà' + (pending ? ' (' + pending + ')' : '')], ['gifts', 'Danh mục quà (' + d.rewards.length + ')'], ['top', 'Bảng xếp hạng & quy tắc']], tab, function (v) { tab = v; render(); });
    var box = document.getElementById('doi-qua-app');
    if (tab === 'gifts') {
      box.innerHTML = d.rewards.length ? '<ul class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-gutter-md">' + d.rewards.map(function (r) {
        return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex gap-gutter-md' + (r.isActive ? '' : ' opacity-60') + '">' +
          (r.imageUrl ? '<img src="' + esc(ui.mediaUrl(r.imageUrl, 128)) + '" alt="" class="w-16 h-16 rounded object-cover shrink-0" loading="lazy">' : '') +
          '<div class="flex flex-col gap-1 min-w-0 flex-1"><span class="font-title text-title-md">' + esc(r.name) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + r.cost + ' điểm · đã đổi ' + r.redeemed + (r.stock != null ? '/' + r.stock : '') + (r.isActive ? '' : ' · đang ẩn') + '</span>' +
          '<div class="flex gap-gutter-xs pt-1"><button type="button" data-edit="' + r.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-del="' + r.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có quà. Bấm "Thêm quà" (áo cộng đồng, sticker, vé ưu tiên sự kiện…).</p>';
      return;
    }
    if (tab === 'top') {
      box.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg items-start"><section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Top 20</h2>' +
        (d.top.length ? '<ol class="flex flex-col gap-1">' + d.top.map(function (t, i) { return '<li class="flex justify-between font-body text-body-sm"><span><b class="inline-block w-6">' + (i + 1) + '</b><span data-no-i18n>' + esc(t.fullName) + '</span> <span class="text-light-on-surface-variant">@' + esc(t.username) + '</span></span><span class="tabular-nums">' + t.total + '</span></li>'; }).join('') + '</ol>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai có điểm.</p>') + '</section>' +
        '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Quy tắc tự tính điểm</h2><ul class="flex flex-col gap-1 font-body text-body-sm">' +
        d.rules.map(function (r) { return '<li class="flex justify-between gap-gutter-xs"><span>' + esc(r.label) + '</span><b>+' + r.points + '</b></li>'; }).join('') + '</ul>' +
        '<p class="font-body text-body-sm text-light-on-surface-variant">Điểm tự tính từ hoạt động thật, không cần nhập tay. Dùng "Cộng/trừ điểm" cho trường hợp đặc biệt (thưởng ban tổ chức, phạt vi phạm).</p></section></div>';
      return;
    }
    box.innerHTML = d.redemptions.length ? '<ul class="flex flex-col gap-gutter-sm">' + d.redemptions.map(function (x) {
      var s = ST[x.status] || [x.status, 'muted'];
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="flex flex-col"><span class="font-title text-title-md">' + esc(x.rewardName) + ' <span class="font-label text-label-sm text-light-on-surface-variant">' + x.cost + ' điểm</span></span>' +
        '<span class="font-body text-body-sm"><span data-no-i18n>' + esc(x.userName) + '</span> @' + esc(x.username) + ' · ' + esc(A.fmtDateTime(x.createdAt)) + (x.note ? ' · ' + esc(x.note) : '') + '</span></span>' +
        '<span class="flex flex-wrap items-center gap-gutter-xs">' + A.badge(s[0], s[1]) +
        (x.status === 'REQUESTED' ? '<button type="button" data-x="' + x.id + '" data-a="approve" class="' + A.BTN_SM_ACCENT + '">Duyệt</button>' : '') +
        (x.status === 'REQUESTED' || x.status === 'APPROVED' ? '<button type="button" data-x="' + x.id + '" data-a="deliver" class="' + A.BTN_SM + '">Đã trao</button><button type="button" data-x="' + x.id + '" data-a="reject" class="' + A.BTN_SM_DANGER + '">Từ chối</button>' : '') + '</span></li>';
    }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có yêu cầu đổi quà.</p>';
  }
  function load() { return api.get('/api/admin/rewards').then(function (r) { d = r; render(); }); }
  function form(r) {
    r = r || { isActive: true };
    ui.modal({ title: r.id ? 'Sửa quà' : 'Thêm quà', submitLabel: 'Lưu',
      fields: [{ name: 'name', label: 'Tên quà', required: true, value: r.name || '' }, { name: 'cost', label: 'Số điểm cần', type: 'number', required: true, min: 1, value: r.cost || 100 },
        { name: 'stock', label: 'Số lượng (để trống = không giới hạn)', type: 'number', min: 0, value: r.stock != null ? r.stock : '' },
        { name: 'description', label: 'Mô tả', type: 'textarea', value: r.description || '' }, { name: 'imageUrl', label: 'Ảnh', type: 'image', value: r.imageUrl || '', purpose: 'OTHER' },
        { name: 'isActive', label: 'Đang cho đổi', type: 'checkbox', value: r.isActive !== false }],
      onSubmit: function (v) { v.cost = +v.cost; v.stock = v.stock === '' ? null : +v.stock; return (r.id ? api.put('/api/admin/rewards/' + r.id, v) : api.post('/api/admin/rewards', v)).then(function () { ui.toast('Đã lưu'); load(); }); } });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#reward-new')) { form(null); return; }
    if (e.target.closest('#points-adjust')) {
      ui.modal({ title: 'Cộng / trừ điểm', submitLabel: 'Xác nhận', description: 'Số âm để trừ điểm. Người nhận được thông báo kèm lý do; thao tác ghi vào nhật ký.',
        fields: [{ name: 'username', label: 'Tên đăng nhập (@…)', required: true }, { name: 'points', label: 'Số điểm', type: 'number', required: true, value: 20 }, { name: 'reason', label: 'Lý do', required: true, placeholder: 'Thưởng ban tổ chức Workshop QR' }],
        onSubmit: function (v) { v.points = +v.points; return api.post('/api/admin/points', v).then(function (r) { ui.toast(r.message); load(); }); } });
      return;
    }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(d.rewards.filter(function (x) { return String(x.id) === ed.getAttribute('data-edit'); })[0]); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) { ui.confirm('Xóa quà?', 'Lịch sử đổi quà vẫn giữ.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/rewards/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }); }); return; }
    var x = e.target.closest('[data-x]');
    if (x) {
      var act = x.getAttribute('data-a'), id = x.getAttribute('data-x');
      ui.modal({ title: act === 'approve' ? 'Duyệt đổi quà' : act === 'deliver' ? 'Xác nhận đã trao quà' : 'Từ chối đổi quà', submitLabel: 'Xác nhận',
        fields: [{ name: 'note', label: act === 'reject' ? 'Lý do (điểm được hoàn lại)' : 'Lời nhắn (giờ, nơi nhận…)', type: 'textarea', rows: 2 }],
        onSubmit: function (v) { return api.post('/api/admin/redemptions/' + id + '/' + act, v).then(function () { ui.toast('Đã cập nhật, thành viên được báo'); load(); }); } });
    }
  });
  A.ready.then(function () { if (!A.denied) ui.load('doi-qua-app', load); });
})();
