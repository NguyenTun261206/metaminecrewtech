/* Điểm thưởng & đổi quà: số dư, cách tích điểm, quà đổi được, lịch sử, bảng xếp hạng */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('diem-thuong-app'), d = null;
  var ST = { REQUESTED: ['Chờ duyệt', 'text-light-on-surface-variant'], APPROVED: ['Đã duyệt, chờ nhận', 'text-light-secondary'], DELIVERED: ['Đã nhận', 'text-light-primary'], REJECTED: ['Không duyệt, đã hoàn điểm', 'text-light-outline'], CANCELLED: ['Đã hủy', 'text-light-outline'] };
  function render() {
    var p = d.points;
    app.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-lg">' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-md">' +
      '<div class="flex flex-col"><span class="font-label text-label-md text-light-on-surface-variant">Điểm của bạn</span><span class="font-display text-[44px] leading-none font-bold text-light-primary tabular-nums">' + ui.fmtNumber(p.balance) + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">Tích lũy ' + ui.fmtNumber(p.total) + ' · đã đổi ' + ui.fmtNumber(p.spent) + '</span></div>' +
      '<a href="' + ROOT + 'thong-ke.html" class="' + ui.BTN_SECONDARY + '">Xem thống kê của tôi</a></section>' +
      '<section class="flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Quà có thể đổi</h2>' +
      (d.rewards.length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-3 gap-gutter-md">' + d.rewards.map(function (r) {
        var can = r.available && p.balance >= r.cost;
        return '<li class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-hidden flex flex-col">' +
          (r.imageUrl ? '<img src="' + esc(ui.mediaUrl(r.imageUrl, 512)) + '" alt="" loading="lazy" decoding="async" class="w-full aspect-[4/3] object-cover">' : '<span class="w-full aspect-[4/3] bg-light-surface-container-low inline-flex items-center justify-center"><span class="material-symbols-outlined text-[48px] text-light-outline" aria-hidden="true">redeem</span></span>') +
          '<div class="p-gutter-md flex flex-col gap-1 flex-1"><span class="font-title text-title-md">' + esc(r.name) + '</span>' + (r.description ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(r.description) + '</span>' : '') +
          '<span class="mt-auto pt-gutter-xs flex items-center justify-between gap-gutter-xs"><span class="font-title text-title-md text-light-primary tabular-nums">' + ui.fmtNumber(r.cost) + ' điểm</span>' +
          '<button type="button" data-redeem="' + r.id + '"' + (can ? '' : ' disabled') + ' class="' + ui.BTN_PRIMARY + ' disabled:opacity-50">' + (!r.available ? 'Hết quà' : can ? 'Đổi' : 'Chưa đủ điểm') + '</button></span></div></li>';
      }).join('') + '</ul>' : ui.emptyBox('Ban điều phối chưa thêm quà. Bạn vẫn tích điểm bình thường.')) + '</section>' +
      '<section class="flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Lịch sử đổi quà</h2>' + (d.history.length ? '<ul class="flex flex-col gap-gutter-xs">' + d.history.map(function (h) {
        var s = ST[h.status] || [h.status, ''];
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-xs font-body text-body-sm">' +
          '<span><b>' + esc(h.rewardName) + '</b> · ' + h.cost + ' điểm · ' + esc(ui.fmtDate(h.createdAt)) + (h.note ? ' · ' + esc(h.note) : '') + '</span>' +
          '<span class="flex items-center gap-gutter-xs"><span class="font-label text-label-sm ' + s[1] + '">' + s[0] + '</span>' + (h.status === 'REQUESTED' ? '<button type="button" data-cancel="' + h.id + '" class="font-label text-label-sm text-light-primary hover:underline">Hủy</button>' : '') + '</span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa đổi quà nào.</p>') + '</section></div>' +
      '<aside class="lg:col-span-4 flex flex-col gap-gutter-lg"><section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Cách tích điểm</h2>' +
      '<ul class="flex flex-col gap-1 font-body text-body-sm">' + d.rules.map(function (r) { return '<li class="flex justify-between gap-gutter-xs"><span>' + esc(r.label) + '</span><span class="font-label text-label-md text-light-primary whitespace-nowrap">+' + r.points + '</span></li>'; }).join('') + '</ul></section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Bảng xếp hạng</h2>' +
      (d.top.length ? '<ol class="flex flex-col gap-1">' + d.top.map(function (t, i) {
        return '<li class="flex items-center justify-between gap-gutter-xs font-body text-body-sm"><span class="flex items-center gap-gutter-xs"><span class="w-6 text-right font-label text-label-md ' + (i < 3 ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + (i + 1) + '</span>' +
          '<a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(t.username) + '" class="hover:underline">' + esc(t.fullName) + '</a></span><span class="tabular-nums font-label text-label-md">' + ui.fmtNumber(t.total) + '</span></li>';
      }).join('') + '</ol>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai có điểm.</p>') + '</section></aside></div>';
  }
  function load() { return api.get('/api/rewards').then(function (r) { d = r; render(); }); }
  app.addEventListener('click', function (e) {
    var b = e.target.closest('[data-redeem]');
    if (b) {
      var r = d.rewards.filter(function (x) { return String(x.id) === b.getAttribute('data-redeem'); })[0];
      ui.confirm('Đổi ' + r.name + '?', 'Trừ ' + r.cost + ' điểm. Ban điều phối duyệt rồi hẹn bạn nhận quà. Nếu không duyệt, điểm được hoàn lại.', 'Đổi quà').then(function (ok) {
        if (ok) api.post('/api/rewards/' + r.id + '/redeem', {}).then(function (x) { ui.toast(x.message); load(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    var c = e.target.closest('[data-cancel]');
    if (c) api.post('/api/redemptions/' + c.getAttribute('data-cancel') + '/cancel', {}).then(function (x) { ui.toast(x.message); load(); }, function (er) { ui.toast(er.message, 'error'); });
  });
  ui.load('diem-thuong-app', load);
})();
