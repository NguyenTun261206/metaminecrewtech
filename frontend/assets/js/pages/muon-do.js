/* Mượn đồ của cộng đồng: xem đồ đang có, gửi yêu cầu mượn, theo dõi lượt mượn của tôi */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  if (!MMC.Auth.token()) { location.replace('dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('muon-do-app'), assets = [];
  var ST = { REQUESTED: 'text-light-on-surface-variant', APPROVED: 'text-light-secondary', REJECTED: 'text-light-outline', RETURNED: 'text-light-primary', CANCELLED: 'text-light-outline' };
  function iso(d) { return d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2); }
  function load() {
    return Promise.all([api.get('/api/assets'), api.get('/api/me/loans')]).then(function (r) {
      assets = r[0].assets;
      var loans = r[1].loans;
      app.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-md">' +
        (assets.length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-md">' + assets.map(function (a) {
          return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex gap-gutter-md">' +
            (a.imageUrl ? '<img src="' + esc(ui.mediaUrl(a.imageUrl, 128)) + '" alt="" class="w-20 h-20 rounded object-cover border border-light-outline-variant shrink-0" loading="lazy">' : '<span class="w-20 h-20 rounded bg-light-surface-container-low border border-light-outline-variant inline-flex items-center justify-center shrink-0"><span class="material-symbols-outlined text-[32px] text-light-outline" aria-hidden="true">inventory_2</span></span>') +
            '<div class="flex flex-col gap-1 min-w-0 flex-1"><span class="font-title text-title-md">' + esc(a.name) + '</span>' +
            '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(a.category) + (a.code ? ' · ' + esc(a.code) : '') + '</span>' +
            (a.note ? '<span class="font-body text-body-sm line-clamp-2">' + esc(a.note) + '</span>' : '') +
            '<span class="font-label text-label-sm ' + (a.status === 'AVAILABLE' ? 'text-light-secondary' : 'text-light-outline') + '">' + esc(a.statusLabel) + (a.busyUntil ? ' (đến ' + esc(ui.fmtDate(a.busyUntil)) + ')' : '') + '</span>' +
            '<button type="button" data-borrow="' + a.id + '" class="' + ui.BTN_SECONDARY + ' self-start mt-1">Xin mượn</button></div></li>';
        }).join('') + '</ul>' : ui.emptyBox('Ban điều phối chưa thêm đồ dùng nào để cho mượn.')) + '</div>' +
        '<aside class="lg:col-span-4 flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Lượt mượn của tôi</h2>' +
        (loans.length ? '<ul class="flex flex-col gap-gutter-sm">' + loans.map(function (l) {
          return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
            '<div class="flex justify-between gap-gutter-xs"><span class="font-title text-title-md">' + esc(l.assetName) + '</span><span class="font-label text-label-sm ' + (ST[l.status] || '') + '">' + esc(l.statusLabel) + '</span></div>' +
            '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(ui.fmtDate(l.fromDate)) + ' → ' + esc(ui.fmtDate(l.dueDate)) + '</span>' +
            '<span class="font-body text-body-sm">' + esc(l.purpose) + '</span>' + (l.note ? '<span class="font-body text-body-sm text-light-on-surface-variant">Ghi chú: ' + esc(l.note) + '</span>' : '') +
            (l.status === 'REQUESTED' ? '<button type="button" data-cancel="' + l.id + '" class="self-start font-label text-label-sm text-light-primary hover:underline">Hủy yêu cầu</button>' : '') + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa mượn gì.</p>') + '</aside></div>';
    });
  }
  app.addEventListener('click', function (e) {
    var b = e.target.closest('[data-borrow]');
    if (b) {
      var a = assets.filter(function (x) { return String(x.id) === b.getAttribute('data-borrow'); })[0];
      var t = new Date(), due = new Date(Date.now() + 3 * 86400000);
      ui.modal({ title: 'Xin mượn ' + a.name, submitLabel: 'Gửi yêu cầu', description: 'Ban điều phối duyệt rồi hẹn bạn nhận đồ. Bạn được nhắc trước hạn trả.',
        fields: [{ name: 'fromDate', label: 'Ngày mượn', type: 'date', required: true, value: iso(t) }, { name: 'dueDate', label: 'Ngày trả', type: 'date', required: true, value: iso(due) },
          { name: 'purpose', label: 'Mượn để làm gì', type: 'textarea', required: true, placeholder: 'Quay video sự kiện X của nhóm Y' }],
        onSubmit: function (v) { return api.post('/api/assets/' + a.id + '/borrow', v).then(function (r) { ui.toast(r.message); load(); }); } });
      return;
    }
    var c = e.target.closest('[data-cancel]');
    if (c) api.post('/api/loans/' + c.getAttribute('data-cancel') + '/cancel', {}).then(function () { ui.toast('Đã hủy'); load(); }, function (er) { ui.toast(er.message, 'error'); });
  });
  ui.load('muon-do-app', load);
})();
