/* Admin › Báo cáo lãnh đạo: báo cáo theo kỳ so với kỳ trước (in / lưu PDF) và lịch sử các gói báo cáo đã xuất */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var days = 30, last = null;

  function leaderHtml(d) {
    var P = d.period;
    var rows = d.kpis.map(function (k) {
      return '<tr><td>' + esc(k.label) + '</td><td class="num">' + ui.fmtNumber(k.current) + '</td><td class="num">' + ui.fmtNumber(k.previous) + '</td><td class="num">' +
        (k.change == null ? '—' : (k.change >= 0 ? '+' : '') + String(k.change).replace('.', ',') + '%') + '</td></tr>';
    }).join('');
    var funnel = d.funnel.map(function (f) { return '<tr><td>' + esc(f.label) + '</td><td class="num">' + f.count + '</td></tr>'; }).join('');
    var leaders = d.leaders.length ? d.leaders.map(function (l) {
      return '<tr><td>' + esc(l.fullName) + (l.title ? ' <small>(' + esc(l.title) + ')</small>' : '') + '</td><td class="num">' + l.actions + '</td><td class="num">' + l.nominations + '</td><td class="num">' + l.articles + '</td></tr>';
    }).join('') : '<tr><td colspan="4">Chưa có Leader</td></tr>';
    var ev = d.upcomingEvents.length ? d.upcomingEvents.map(function (e) { return '<li>' + ui.fmtDate(e.eventDate) + ' – ' + esc(e.title) + (e.location ? ' (' + esc(e.location) + ')' : '') + '</li>'; }).join('') : '<li>Chưa có sự kiện sắp tới</li>';
    return '<h1>Báo cáo lãnh đạo Meta-mind-crew</h1><p class="sub">Kỳ ' + ui.fmtDate(P.from) + ' – ' + ui.fmtDate(P.to) + ' (' + P.days + ' ngày), so với ' + ui.fmtDate(P.previousFrom) + ' – ' + ui.fmtDate(P.previousTo) + '</p>' +
      '<h2>Chỉ số chính</h2><table><thead><tr><th>Chỉ số</th><th class="num">Kỳ này</th><th class="num">Kỳ trước</th><th class="num">Thay đổi</th></tr></thead><tbody>' + rows + '</tbody></table>' +
      '<div class="two"><div><h2>Phễu thí sinh tiềm năng</h2><table><tbody>' + funnel + '</tbody></table></div>' +
      '<div><h2>Sự kiện sắp tới</h2><ul>' + ev + '</ul><h2>Trang xem nhiều</h2><ul>' + d.topPages.map(function (p) { return '<li>' + esc(p.label) + ': ' + ui.fmtNumber(p.views) + ' lượt</li>'; }).join('') + '</ul></div></div>' +
      '<h2>Hoạt động của Leader trong kỳ</h2><table><thead><tr><th>Leader</th><th class="num">Thao tác</th><th class="num">Đề xuất bổ nhiệm</th><th class="num">Bài báo gửi</th></tr></thead><tbody>' + leaders + '</tbody></table>';
  }
  var REPORT_CSS = 'body{font-family:"Be Vietnam Pro",Arial,sans-serif;color:#1d1b1a;margin:24px;font-size:13px}h1{font-size:20px;margin:0}h2{font-size:15px;margin:18px 0 6px}.sub{color:#5f5e5b;margin:4px 0 12px}' +
    'table{width:100%;border-collapse:collapse}th,td{border-bottom:1px solid #ddd;padding:5px 6px;text-align:left}.num{text-align:right;font-variant-numeric:tabular-nums}.two{display:grid;grid-template-columns:1fr 1fr;gap:24px}ul{margin:0;padding-left:18px}small{color:#5f5e5b}';
  var REPORT_STATUS = {
    READY: ['Sẵn sàng', 'text-light-primary'],
    APPROVED: ['Đã duyệt', 'text-light-secondary'],
    DRAFT: ['Đang soạn', 'text-light-on-surface-variant']
  };

  function renderReports(list) {
    ui.renderInto('reports-list', list.length ? list.map(function (r) {
      var st = REPORT_STATUS[r.status] || [r.status, 'text-light-on-surface-variant'];
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-start justify-between gap-gutter-md">' +
        '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(r.title) + '</span>' +
        '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(r.summary) + '</span></div>' +
        (A.can('REPORT_MANAGE')
          ? '<button type="button" data-report="' + r.id + '" data-status="' + r.status + '" title="Đổi trạng thái" class="font-label text-label-sm ' + st[1] + ' shrink-0 hover:underline">' + st[0] + '</button>'
          : '<span data-design-text-token="label-sm" class="font-label text-label-sm ' + st[1] + ' shrink-0">' + st[0] + '</span>') +
        '</li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có báo cáo. Bấm "Xuất báo cáo lãnh đạo" để tạo.</li>');
  }


  function loadPeriod() {
    return api.get('/api/admin/reports/leader?days=' + days).then(function (d) {
      last = d;
      ui.renderInto('leader-report', '<div class="mmc-report font-body text-body-sm text-light-on-surface"><style>.mmc-report h1{font-size:1.1rem;font-weight:600}.mmc-report .sub{color:inherit;opacity:.75}.mmc-report h2{font-weight:600;margin:1rem 0 .35rem}' +
        '.mmc-report table{width:100%}.mmc-report td,.mmc-report th{padding:.35rem .5rem;border-bottom:1px solid rgba(0,0,0,.08);text-align:left}.mmc-report .num{text-align:right;font-variant-numeric:tabular-nums}' +
        '.mmc-report .two{display:grid;gap:1.5rem}@media(min-width:768px){.mmc-report .two{grid-template-columns:1fr 1fr}}.mmc-report ul{list-style:disc;padding-left:1.2rem}</style>' + leaderHtml(d) + '</div>');
    });
  }
  function loadReports() {
    return api.get('/api/admin/reports').then(function (d) { renderReports(d.reports); });
  }

  document.addEventListener('click', function (e) {
    var rep = e.target.closest('[data-report]');
    if (rep) {
      var order = ['DRAFT', 'READY', 'APPROVED'];
      var next = order[(order.indexOf(rep.getAttribute('data-status')) + 1) % order.length];
      A.action(rep, api.put('/api/admin/reports/' + rep.getAttribute('data-report'), { status: next }), 'Đã cập nhật trạng thái báo cáo').then(loadReports);
    }
  });

  var printBtn = document.getElementById('print-report-btn');
  if (printBtn) printBtn.addEventListener('click', function () {
    if (!last) return;
    var w = window.open('', '_blank');
    if (!w) { ui.toast('Trình duyệt chặn cửa sổ in, hãy cho phép cửa sổ bật lên', 'error'); return; }
    w.document.write('<!doctype html><html lang="vi"><head><meta charset="utf-8"><title>Báo cáo lãnh đạo ' + esc(last.period.to) + '</title><style>' + REPORT_CSS + '</style></head><body>' + leaderHtml(last) + '</body></html>');
    w.document.close();
    w.focus();
    setTimeout(function () { w.print(); }, 300);
  });
  var exportBtn = document.getElementById('export-report-btn');
  if (exportBtn) exportBtn.addEventListener('click', function () {
    A.action(exportBtn, api.post('/api/admin/reports/generate')).then(function (r) {
      var t = document.getElementById('report-toast');
      t.textContent = r.message;
      t.hidden = false;
      loadReports();
    });
  });

  // Phân tích tuần (AI, có phương án dự phòng theo luật khi chưa có khóa AI)
  function loadInsight() {
    return api.get('/api/admin/insight').then(function (d) {
      var s = d.stats || {}, kpi = function (n, l) { return '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col"><span class="font-headline text-headline-md tabular-nums">' + (n || 0) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + l + '</span></div>'; };
      var groups = (d.groups || []).map(function (g) {
        return '<tr class="border-b border-light-outline-variant"><td class="py-1.5 pr-gutter-sm">' + esc(g.name) + '</td><td class="pr-gutter-sm">' + esc(g.leader || 'chưa có') + '</td><td class="pr-gutter-sm tabular-nums">' + g.members + '</td><td class="pr-gutter-sm tabular-nums">' + g.posts + '</td><td class="pr-gutter-sm tabular-nums">' + g.done + '</td><td class="tabular-nums ' + (g.overdue ? 'text-light-primary' : '') + '">' + g.overdue + '</td></tr>';
      }).join('');
      var text = d.ai ? '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-md text-light-on-surface whitespace-pre-line"><span class="inline-flex items-center gap-1 font-label text-label-sm text-light-primary mb-1"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">smart_toy</span>AI nhận xét</span>\n' + esc(d.ai) + '</div>'
        : '<ul class="flex flex-col gap-1 font-body text-body-md text-light-on-surface">' + d.rules.map(function (r) { return '<li class="flex gap-2"><span class="text-light-primary" aria-hidden="true">•</span><span>' + esc(r) + '</span></li>'; }).join('') + '</ul>' +
          '<p class="font-body text-body-sm text-light-on-surface-variant">Nhận xét theo luật cố định. Thêm khóa AI ở Quản lý AI để có phân tích chi tiết hơn.</p>';
      document.getElementById('weekly-insight').innerHTML =
        '<div class="grid grid-cols-2 md:grid-cols-4 xl:grid-cols-8 gap-gutter-sm">' + kpi(s.members, 'Thành viên') + kpi(s.newMembers, 'Mới tuần này') + kpi(s.idleMembers, 'Lâu không hoạt động') + kpi(s.posts, 'Bài tuần này') +
        kpi(s.messages, 'Tin chat') + kpi(s.pending, 'Bài chờ duyệt') + kpi(s.reports, 'Báo cáo vi phạm') + kpi(s.overdue, 'Việc quá hạn') + '</div>' + text +
        (groups ? '<div class="overflow-x-auto"><table class="w-full text-left font-body text-body-sm"><thead><tr class="border-b border-light-outline-variant">' +
          ['Nhóm', 'Leader', 'Thành viên', 'Bài 7 ngày', 'Việc xong', 'Quá hạn'].map(function (h) { return '<th class="py-2 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + h + '</th>'; }).join('') + '</tr></thead><tbody>' + groups + '</tbody></table></div>' : '');
    });
  }
  var ir = document.getElementById('insight-refresh');
  if (ir) ir.addEventListener('click', function () { ui.load('weekly-insight', loadInsight); });

  A.ready.then(function () {
    ui.load('weekly-insight', loadInsight);
    if (A.denied) return;
    A.segmented('report-days', [[7, '7 ngày'], [30, '30 ngày'], [90, '90 ngày'], [365, '1 năm']], days, function (v) { days = Number(v); ui.load('leader-report', loadPeriod); });
    ui.load('leader-report', loadPeriod);
    ui.load('reports-list', loadReports);
  });
})();
