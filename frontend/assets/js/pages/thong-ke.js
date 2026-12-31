/* Thống kê cá nhân: bản đồ hoạt động 12 tháng, chuỗi ngày hoạt động, mục tiêu tháng, điểm thưởng, thứ hạng */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('thong-ke-app'), d = null;

  function iso(dt) { return dt.getFullYear() + '-' + ('0' + (dt.getMonth() + 1)).slice(-2) + '-' + ('0' + dt.getDate()).slice(-2); }
  function card(title, body, extra) {
    return '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-lg">' + title + '</h2>' + (extra || '') + '</div>' + body + '</section>';
  }
  function kpi(icon, label, v, sub) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex items-center gap-gutter-sm">' +
      '<span class="w-11 h-11 rounded-full bg-light-surface-container-low inline-flex items-center justify-center shrink-0"><span class="material-symbols-outlined text-[24px] text-light-primary" aria-hidden="true">' + icon + '</span></span>' +
      '<span class="flex flex-col"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span><span class="font-headline text-headline-md tabular-nums">' + v + '</span>' +
      (sub ? '<span class="font-label text-label-sm text-light-on-surface-variant">' + sub + '</span>' : '') + '</span></div>';
  }
  /** Bản đồ hoạt động kiểu "ô vuông" 53 tuần (cột = tuần, hàng = thứ). */
  function heatmap() {
    var map = {}, max = 1;
    d.days.forEach(function (x) { map[x.day] = x.n; if (x.n > max) max = x.n; });
    var today = new Date(); today.setHours(0, 0, 0, 0);
    var start = new Date(today); start.setDate(start.getDate() - 364 - ((start.getDay() + 6) % 7));
    var cols = [], months = [], lastM = -1;
    for (var w = 0; w < 53; w++) {
      var cells = '';
      for (var r = 0; r < 7; r++) {
        var dt = new Date(start); dt.setDate(start.getDate() + w * 7 + r);
        if (dt > today) { cells += '<span class="w-3 h-3"></span>'; continue; }
        var n = map[iso(dt)] || 0, lv = n === 0 ? 0 : n <= max * 0.25 ? 1 : n <= max * 0.5 ? 2 : n <= max * 0.75 ? 3 : 4;
        var cls = ['bg-light-surface-container-high', 'bg-light-primary/25', 'bg-light-primary/50', 'bg-light-primary/75', 'bg-light-primary'][lv];
        cells += '<span class="w-3 h-3 rounded-[3px] ' + cls + '" title="' + dt.toLocaleDateString('vi-VN') + ': ' + n + ' hoạt động"></span>';
        if (r === 0 && dt.getMonth() !== lastM) { months.push({ w: w, m: dt.getMonth() + 1 }); lastM = dt.getMonth(); }
      }
      cols.push('<div class="flex flex-col gap-[3px]">' + cells + '</div>');
    }
    var mrow = '<div class="relative h-4 font-label text-[11px] text-light-on-surface-variant">' + months.map(function (m) { return '<span class="absolute" style="left:' + (m.w * 15) + 'px">Th' + m.m + '</span>'; }).join('') + '</div>';
    var total = d.days.reduce(function (a, x) { return a + x.n; }, 0);
    return '<div class="overflow-x-auto pb-1"><div class="inline-flex flex-col gap-1 min-w-max">' + mrow + '<div class="flex gap-[3px]" role="img" aria-label="Bản đồ hoạt động 12 tháng: ' + total + ' hoạt động trong ' + d.streak.activeDays + ' ngày">' + cols.join('') + '</div></div></div>' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs font-label text-label-sm text-light-on-surface-variant"><span>' + total + ' hoạt động trong 12 tháng (bài viết, bình luận, chat, điểm danh, việc xong, học bài)</span>' +
      '<span class="flex items-center gap-1">Ít <span class="w-3 h-3 rounded-[3px] bg-light-surface-container-high"></span><span class="w-3 h-3 rounded-[3px] bg-light-primary/25"></span><span class="w-3 h-3 rounded-[3px] bg-light-primary/50"></span><span class="w-3 h-3 rounded-[3px] bg-light-primary/75"></span><span class="w-3 h-3 rounded-[3px] bg-light-primary"></span> Nhiều</span></div>';
  }
  function goals() {
    var any = d.goals.some(function (g) { return g.target > 0; });
    if (!any) return '<p class="font-body text-body-sm text-light-on-surface-variant">Bạn chưa đặt mục tiêu cho tháng ' + d.month + '. Đặt mục tiêu nhỏ (ví dụ 2 bài chia sẻ, 1 sự kiện) để giữ nhịp đều đặn.</p>';
    return '<ul class="flex flex-col gap-gutter-sm">' + d.goals.filter(function (g) { return g.target > 0; }).map(function (g) {
      var pct = Math.min(100, Math.round(g.done / g.target * 100)), ok = g.done >= g.target;
      return '<li class="flex flex-col gap-1"><span class="flex justify-between font-label text-label-md"><span>' + esc(g.label) + '</span><span class="tabular-nums ' + (ok ? 'text-light-secondary' : '') + '">' + g.done + ' / ' + g.target + (ok ? ' ✓' : '') + '</span></span>' +
        '<span class="h-2.5 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + pct + '" aria-label="' + esc(g.label) + '"><span class="block h-full ' + (ok ? 'bg-light-secondary' : 'bg-light-primary') + '" style="width:' + pct + '%"></span></span></li>';
    }).join('') + '</ul>';
  }
  function render() {
    var p = d.points, s = d.streak;
    app.innerHTML = '<div class="grid grid-cols-2 lg:grid-cols-4 gap-gutter-md">' +
      kpi('local_fire_department', 'Chuỗi ngày hoạt động', s.current + ' ngày', 'Dài nhất ' + s.best + ' ngày') +
      kpi('calendar_month', 'Ngày hoạt động (12 tháng)', s.activeDays, '') +
      kpi('stars', 'Điểm thưởng còn', ui.fmtNumber(p.balance), 'Tích lũy ' + ui.fmtNumber(p.total)) +
      kpi('leaderboard', 'Thứ hạng', d.rank.rank ? '#' + d.rank.rank : '–', d.rank.of ? 'trên ' + d.rank.of + ' người' : '') + '</div>' +
      card('Hoạt động 12 tháng', heatmap()) +
      '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg items-start">' +
      card('Mục tiêu tháng ' + d.month, goals(), '<button type="button" id="tk-goals" class="' + ui.BTN_SECONDARY + '">Đặt mục tiêu</button>') +
      card('Điểm thưởng đến từ đâu', p.parts.length ? '<ul class="flex flex-col gap-1 font-body text-body-sm">' + p.parts.map(function (x) {
        return '<li class="flex justify-between gap-gutter-xs"><span>' + esc(x.label) + ' <span class="text-light-on-surface-variant">×' + x.count + '</span></span><span class="tabular-nums font-label text-label-md">+' + x.points + '</span></li>';
      }).join('') + (p.adjusted ? '<li class="flex justify-between"><span>Admin cộng/trừ</span><span class="tabular-nums">' + (p.adjusted > 0 ? '+' : '') + p.adjusted + '</span></li>' : '') +
        (p.spent ? '<li class="flex justify-between text-light-on-surface-variant"><span>Đã đổi quà</span><span class="tabular-nums">−' + p.spent + '</span></li>' : '') + '</ul>'
        : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có điểm. Đăng bài, trả lời câu hỏi, đi sự kiện để tích điểm.</p>',
        '<a href="' + ROOT + 'diem-thuong.html" class="' + ui.BTN_SECONDARY + '">Đổi quà</a>') + '</div>';
  }
  function load() { return api.get('/api/me/stats').then(function (r) { d = r; render(); }); }
  app.addEventListener('click', function (e) {
    if (!e.target.closest('#tk-goals')) return;
    ui.modal({ title: 'Mục tiêu tháng ' + d.month, submitLabel: 'Lưu mục tiêu', description: 'Để 0 nếu không đặt mục tiêu cho mục đó. Tiến độ tự tính từ hoạt động của bạn.',
      fields: d.goals.map(function (g) { return { name: g.key, label: g.label, type: 'number', value: g.target || 0, min: 0, max: 500 }; }),
      onSubmit: function (v) { Object.keys(v).forEach(function (k) { v[k] = +v[k] || 0; }); return api.put('/api/me/goals', v).then(function (r) { ui.toast(r.message); load(); }); } });
  });
  ui.load('thong-ke-app', load);
})();
