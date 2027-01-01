/* Tình trạng hệ thống (công khai): trạng thái từng thành phần, 30 ngày gần nhất, sự cố. Nếu không gọi được máy chủ thì báo ngay. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var app = document.getElementById('tinh-trang-app');
  if (!app) return;
  var ST = { OK: ['Bình thường', 'bg-light-secondary', 'check_circle', 'text-light-secondary'], SLOW: ['Chậm', 'bg-[#B26B00]', 'warning', 'text-[#8A5300]'], DOWN: ['Đang lỗi', 'bg-light-error', 'error', 'text-light-error'], OFF: ['Chưa bật', 'bg-light-outline', 'do_not_disturb_on', 'text-light-on-surface-variant'] };
  var DAY = { OK: 'bg-light-secondary', PARTIAL: 'bg-[#E0A030]', INCIDENT: 'bg-light-error', NONE: 'bg-light-surface-container-high' };
  var DAY_L = { OK: 'Bình thường', PARTIAL: 'Có lúc gián đoạn', INCIDENT: 'Có sự cố', NONE: 'Chưa theo dõi' };
  var COMP = { API: 'Máy chủ web', DB: 'Cơ sở dữ liệu', MAIL: 'Gửi email', AI: 'Trợ lý AI' };
  function dt(s) { return new Date(s).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit' }); }
  function render(d) {
    var bad = d.components.filter(function (c) { return c.state === 'DOWN' || c.state === 'SLOW'; });
    app.innerHTML =
      '<div role="status" class="p-gutter-lg rounded-md border ' + (bad.length ? 'border-[#B26B00] bg-[#FFF4E0]' : 'border-light-secondary bg-light-surface-container-lowest') + ' flex items-center gap-gutter-md">' +
        '<span class="material-symbols-outlined text-[32px] ' + (bad.length ? 'text-[#8A5300]' : 'text-light-secondary') + '" aria-hidden="true">' + (bad.length ? 'warning' : 'verified') + '</span>' +
        '<div class="flex flex-col"><span class="font-title text-title-lg ' + (bad.length ? 'text-[#1F1B17]' : 'text-light-on-surface') + '">' + (bad.length ? bad.length + ' thành phần đang gặp vấn đề' : 'Mọi thứ đang chạy bình thường') + '</span>' +
        '<span class="font-body text-body-sm ' + (bad.length ? 'text-[#59413E]' : 'text-light-on-surface-variant') + '">Kiểm tra lúc ' + esc(dt(d.checkedAt)) + (d.uptime30 != null ? ' · Thời gian hoạt động 30 ngày: <b>' + d.uptime30 + '%</b>' : '') + '</span></div></div>' +
      '<ul class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest divide-y divide-light-outline-variant">' + d.components.map(function (c) {
        var s = ST[c.state] || ST.OK;
        return '<li class="p-gutter-md flex items-center justify-between gap-gutter-md"><span class="flex flex-col min-w-0"><span class="font-title text-title-md">' + esc(c.name) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(c.detail) + '</span></span>' +
          '<span class="inline-flex items-center gap-1 font-label text-label-md shrink-0 ' + s[3] + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">' + s[2] + '</span>' + s[0] + '</span></li>';
      }).join('') + '</ul>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">30 ngày gần nhất</h2>' +
        '<div class="flex gap-[3px] items-end h-10" role="list">' + d.days.map(function (x) {
          return '<span role="listitem" title="' + esc(x.day.split('-').reverse().join('/') + ': ' + DAY_L[x.state]) + '" aria-label="' + esc(x.day + ': ' + DAY_L[x.state]) + '" class="flex-1 h-full rounded-sm ' + DAY[x.state] + '"></span>';
        }).join('') + '</div><div class="flex justify-between font-label text-label-sm text-light-on-surface-variant"><span>30 ngày trước</span><span>Hôm nay</span></div>' +
        '<div class="flex flex-wrap gap-gutter-md font-label text-label-sm text-light-on-surface-variant">' + Object.keys(DAY).map(function (k) { return '<span class="inline-flex items-center gap-1.5"><span class="w-3 h-3 rounded-sm ' + DAY[k] + '" aria-hidden="true"></span>' + DAY_L[k] + '</span>'; }).join('') + '</div></section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Sự cố gần đây</h2>' +
        (d.incidents.length ? '<ul class="flex flex-col divide-y divide-light-outline-variant">' + d.incidents.map(function (i) {
          return '<li class="py-2 flex flex-wrap justify-between gap-gutter-sm"><span class="flex flex-col"><span class="font-body text-body-md">' + esc(i.title) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(COMP[i.component] || i.component) + ' · ' + esc(dt(i.startedAt)) +
            (i.resolvedAt ? ' → ' + esc(dt(i.resolvedAt)) : '') + '</span></span>' + (i.resolvedAt ? '<span class="font-label text-label-sm text-light-secondary">Đã khắc phục</span>' : '<span class="font-label text-label-sm text-light-error">Đang xử lý</span>') + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Không có sự cố nào trong 30 ngày qua.</p>') + '</section>';
  }
  function down() {
    app.innerHTML = '<div role="alert" class="p-gutter-lg rounded-md border border-light-error bg-light-error-container text-light-on-error-container flex items-center gap-gutter-md">' +
      '<span class="material-symbols-outlined text-[32px]" aria-hidden="true">cloud_off</span><div class="flex flex-col"><span class="font-title text-title-lg">Không liên lạc được máy chủ</span>' +
      '<span class="font-body text-body-sm">Máy chủ có thể đang khởi động lại hoặc gặp sự cố. Trang tự thử lại sau 30 giây.</span></div></div>';
    setTimeout(function () { ui.load('tinh-trang-app', load); }, 30000);
  }
  function load() { return api.get('/api/public/status', { auth: false }).then(render, down); }
  ui.load('tinh-trang-app', load);
  setInterval(function () { if (!document.hidden) api.get('/api/public/status', { auth: false }).then(render, function () {}); }, 60000);
})();
