/* Admin: Tổng quan & Phân tích */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;

  var PAGE_LABEL = { 'du-an': 'Trang Dự án', 'bai-bao': 'Trang Bài Báo', 'dang-ky': 'Trang Đăng ký mới' };
  var REPORT_STATUS = {
    READY: ['Sẵn sàng', 'text-light-primary'],
    APPROVED: ['Đã duyệt', 'text-light-secondary'],
    DRAFT: ['Đang soạn', 'text-light-on-surface-variant']
  };

  function kpi(label, icon, iconCls, value, note, noteCls) {
    return '<article data-component-id="card-elevated" class="h-full p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col justify-between gap-gutter-sm">' +
      '<div class="flex items-center justify-between gap-gutter-sm"><span data-design-text-token="label-md" class="font-label text-label-md text-light-on-surface-variant">' + label + '</span>' +
      '<span class="material-symbols-outlined text-[20px] ' + iconCls + '" aria-hidden="true">' + icon + '</span></div>' +
      '<div class="flex items-baseline justify-between gap-gutter-sm"><span data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface tabular-nums">' + value + '</span>' +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm ' + noteCls + ' tabular-nums">' + note + '</span></div></article>';
  }

  function renderKpi(k) {
    var growth = k.weeklyGrowth == null ? 'Tuần đầu ghi nhận' : (k.weeklyGrowth >= 0 ? '+' : '') + String(k.weeklyGrowth).replace('.', ',') + '%';
    ui.renderInto('kpi-cards',
      kpi('Tổng thành viên', 'group', 'text-light-primary', ui.fmtNumber(k.totalMembers), '+' + k.newMembersThisMonth + ' tháng này', 'text-light-secondary') +
      kpi('Leader điều phối', 'verified_user', 'text-light-primary', ui.fmtNumber(k.leaders), k.pendingNominations + ' chờ duyệt', 'text-light-on-surface-variant') +
      kpi('Lượt truy cập tuần', 'trending_up', 'text-light-secondary', ui.fmtNumber(k.weeklyVisits), growth, 'text-light-secondary') +
      kpi('Bài báo chờ duyệt', 'article', 'text-light-primary', ui.fmtNumber(k.pendingArticles), k.pendingArticles ? 'Cần xử lý' : 'Đã xử lý hết', k.pendingArticles ? 'text-light-primary' : 'text-light-secondary'));
  }

  function renderVisits(days, avg) {
    var max = Math.max.apply(null, days.map(function (d) { return d.count; }).concat([1]));
    document.getElementById('visits-avg').textContent = 'Trung bình: ' + ui.fmtNumber(avg) + '/ngày';
    ui.renderInto('visits-chart', days.map(function (d) {
      var pct = Math.max(3, Math.round(d.count / max * 72));
      var hot = d.count >= avg && d.count > 0;
      return '<div class="flex flex-col items-center gap-gutter-xs h-full justify-end" title="' + ui.fmtDate(d.date) + ': ' + d.count + ' lượt">' +
        '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">' + ui.fmtNumber(d.count) + '</span>' +
        '<div class="mmc-bar w-full ' + (hot ? 'bg-light-primary' : 'bg-light-surface-variant') + ' rounded-t-sm" style="height:' + pct + '%"></div>' +
        '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">' + d.label + '</span></div>';
    }).join(''));
  }

  function renderTopPages(rows) {
    var map = {};
    rows.forEach(function (r) { map[r.page] = r.count; });
    ui.renderInto('top-pages', Object.keys(PAGE_LABEL).map(function (p) {
      return '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + PAGE_LABEL[p] + '</span>' +
        '<span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface tabular-nums">' + ui.fmtNumber(map[p] || 0) + ' lượt</span></div>';
    }).join(''));
  }

  function renderReports(list) {
    ui.renderInto('reports-list', list.length ? list.slice(0, 3).map(function (r) {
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

  function renderMessages(list, unread) {
    document.getElementById('unread-count').textContent = unread + ' chưa đọc';
    ui.renderInto('messages-list', list.length ? list.map(function (m) {
      var who = esc(m.senderName) + (m.senderTitle ? ' • ' + esc(m.senderTitle) : '');
      return '<article data-msg="' + m.id + '" class="p-gutter-md rounded border border-light-outline-variant ' + (m.isRead ? 'bg-light-surface-container-lowest' : 'bg-light-surface-container-low cursor-pointer') + ' flex flex-col sm:flex-row sm:items-center justify-between gap-gutter-sm"' + (m.isRead ? '' : ' title="Bấm để đánh dấu đã đọc"') + '>' +
        '<div class="flex items-start gap-gutter-sm min-w-0">' + ui.avatar(m.senderAvatar, m.senderName, 'w-10 h-10 rounded-full object-cover border border-light-outline-variant shrink-0') +
        '<div class="flex flex-col gap-gutter-xs min-w-0"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + who + '</span>' +
        '<p data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(m.content) + '</p></div></div>' +
        '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant shrink-0 tabular-nums">' + ui.fmtRelative(m.createdAt) + '</span></article>';
    }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có tin nhắn nào.</p>');
  }

  function apptLabel(iso) {
    var d = new Date(iso), now = new Date();
    var sameDay = d.toDateString() === now.toDateString();
    return sameDay ? ui.fmtTime(iso) : String(d.getDate()).padStart(2, '0') + '/' + String(d.getMonth() + 1).padStart(2, '0');
  }

  function renderAppointments(list) {
    ui.renderInto('appointments-list', list.length ? list.map(function (a, i) {
      var first = i === 0, last = i === list.length - 1;
      return '<li class="flex items-start gap-gutter-md' + (last ? '' : ' pb-gutter-md border-b border-light-outline-variant') + '">' +
        '<span data-design-text-token="mono-sm" class="px-2 py-1 rounded-sm ' + (first ? 'bg-light-surface-variant text-light-primary' : 'bg-light-surface-container-low border border-light-outline-variant text-light-on-surface') + ' font-mono text-mono-sm tabular-nums shrink-0">' + apptLabel(a.startAt) + '</span>' +
        '<div class="flex flex-col gap-gutter-xs flex-1 min-w-0"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(a.title) + '</span>' +
        (a.detail ? '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(a.detail) + '</span>' : '') + '</div>' +
        (A.can('APPOINTMENT_MANAGE') ? '<button type="button" data-del-appt="' + a.id + '" aria-label="Xóa lịch hẹn" class="text-light-on-surface-variant hover:text-light-primary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">delete</span></button>' : '') +
        '</li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có lịch hẹn sắp tới.</li>');
  }

  function load() {
    return api.get('/api/admin/dashboard').then(function (d) {
      document.getElementById('updated-at').textContent = 'Cập nhật: ' + d.updatedAt;
      renderKpi(d.kpi);
      renderVisits(d.visits, d.visitsAverage);
      renderTopPages(d.topPages);
      renderReports(d.reports);
      renderMessages(d.messages, d.unreadMessages);
      renderAppointments(d.appointments);
    });
  }

  // ---------------- Lượt truy cập chi tiết (so với kỳ trước, nguồn, thiết bị, giờ) ----------------
  function pct(c) {
    if (c === '' || c == null) return '<span class="text-light-outline">—</span>';
    return '<span class="' + (c >= 0 ? 'text-light-secondary' : 'text-light-primary') + '">' + (c >= 0 ? '▲ +' : '▼ ') + String(c).replace('.', ',') + '%</span>';
  }
  function bars(rows, labelKey, valueKey) {
    var max = Math.max.apply(null, rows.map(function (r) { return r[valueKey]; }).concat([1]));
    return '<ul class="flex flex-col gap-1">' + rows.map(function (r) {
      return '<li class="grid grid-cols-[minmax(0,9rem)_1fr_auto] items-center gap-gutter-sm font-body text-body-sm"><span class="truncate text-light-on-surface">' + esc(r[labelKey]) + '</span>' +
        '<span class="h-2 rounded-sm bg-light-surface-container-high overflow-hidden"><span class="block h-full bg-light-primary" style="width:' + Math.max(2, Math.round(r[valueKey] / max * 100)) + '%"></span></span>' +
        '<span class="font-mono text-mono-sm tabular-nums text-light-on-surface-variant">' + ui.fmtNumber(r[valueKey]) + '</span></li>';
    }).join('') + '</ul>';
  }
  function visitsModal(days) {
    api.get('/api/admin/visits?days=' + days).then(function (d) {
      var K = d.kpi;
      var card = function (label, k) {
        return '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span>' +
          '<span class="font-headline text-headline-md text-light-on-surface tabular-nums">' + ui.fmtNumber(k.current) + '</span>' +
          '<span class="font-label text-label-sm">' + pct(k.change) + ' <span class="text-light-outline">(kỳ trước ' + ui.fmtNumber(k.previous) + ')</span></span></div>';
      };
      var hours = [];
      for (var h = 0; h < 24; h++) hours.push({ label: (h < 10 ? '0' : '') + h + 'h', views: 0 });
      d.hours.forEach(function (x) { hours[x.hour].views = x.views; });
      var peak = hours.slice().sort(function (a, b) { return b.views - a.views; }).slice(0, 3).filter(function (x) { return x.views; });
      var m = ui.modal({
        title: 'Lượt truy cập ' + days + ' ngày qua', wide: true, cancelLabel: 'Đóng',
        description: 'So với ' + days + ' ngày liền trước. Người truy cập đếm theo mã ngẫu nhiên lưu trên máy họ (không lưu IP); bot không được tính.',
        html: '<div class="flex flex-wrap gap-gutter-xs">' + [7, 30, 90].map(function (n) {
          return '<button type="button" data-vdays="' + n + '" class="px-3 py-1 rounded border font-label text-label-sm ' + (n === days ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant') + '">' + n + ' ngày</button>';
        }).join('') + '</div>' +
          '<div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-sm">' + card('Lượt xem trang', K.views) + card('Người truy cập', K.visitors) + card('Phiên truy cập', K.sessions) + card('Người mới', K.newVisitors) + '</div>' +
          '<p class="font-body text-body-sm text-light-on-surface-variant">Trung bình ' + String(K.pagesPerSession).replace('.', ',') + ' trang/phiên • ' + d.conversions.registrations + ' tài khoản đăng ký mới • ' + d.conversions.aiQuestions + ' câu hỏi gửi trợ lý AI' +
          (peak.length ? ' • Giờ đông nhất: ' + peak.map(function (x) { return x.label; }).join(', ') : '') + '</p>' +
          '<div class="grid grid-cols-1 md:grid-cols-3 gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs"><h3 class="font-title text-title-md">Trang được xem</h3>' + (d.pages.length ? bars(d.pages, 'label', 'views') : '<p class="font-body text-body-sm text-light-outline">Chưa có dữ liệu</p>') + '</div>' +
          '<div class="flex flex-col gap-gutter-xs"><h3 class="font-title text-title-md">Nguồn đến (người)</h3>' + (d.sources.length ? bars(d.sources, 'label', 'visitors') : '<p class="font-body text-body-sm text-light-outline">Chưa có dữ liệu</p>') + '</div>' +
          '<div class="flex flex-col gap-gutter-xs"><h3 class="font-title text-title-md">Thiết bị (người)</h3>' + (d.devices.length ? bars(d.devices, 'label', 'visitors') : '<p class="font-body text-body-sm text-light-outline">Chưa có dữ liệu</p>') + '</div></div>'
      });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-vdays]');
        if (b) { m.close(); visitsModal(Number(b.getAttribute('data-vdays'))); }
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  // ---------------- Báo cáo lãnh đạo theo kỳ (in được) ----------------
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
  function leaderModal(days) {
    api.get('/api/admin/reports/leader?days=' + days).then(function (d) {
      var body = leaderHtml(d);
      var m = ui.modal({
        title: 'Báo cáo lãnh đạo theo kỳ', wide: true, cancelLabel: 'Đóng',
        html: '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><div class="flex flex-wrap gap-gutter-xs">' + [7, 30, 90].map(function (n) {
          return '<button type="button" data-ldays="' + n + '" class="px-3 py-1 rounded border font-label text-label-sm ' + (n === days ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant') + '">' + n + ' ngày</button>';
        }).join('') + '</div><button type="button" data-print class="' + A.BTN_MD_SECONDARY + '"><span class="material-symbols-outlined text-[16px] align-middle" aria-hidden="true">print</span> In / Lưu PDF</button></div>' +
          '<div class="mmc-report max-h-[60vh] overflow-y-auto font-body text-body-sm"><style>.mmc-report h1{font-size:1.1rem;font-weight:600}.mmc-report h2{font-weight:600;margin:.8rem 0 .3rem}.mmc-report table{width:100%}.mmc-report td,.mmc-report th{padding:.25rem .4rem;border-bottom:1px solid var(--tw-color-outline-variant,#ddd)}.mmc-report .num{text-align:right}.mmc-report .two{display:grid;gap:1rem}@media(min-width:768px){.mmc-report .two{grid-template-columns:1fr 1fr}}.mmc-report ul{list-style:disc;padding-left:1.2rem}</style>' + body + '</div>'
      });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-ldays]');
        if (b) { m.close(); leaderModal(Number(b.getAttribute('data-ldays'))); return; }
        if (e.target.closest('[data-print]')) {
          var w = window.open('', '_blank');
          if (!w) { ui.toast('Trình duyệt chặn cửa sổ in, hãy cho phép cửa sổ bật lên', 'error'); return; }
          w.document.write('<!doctype html><html lang="vi"><head><meta charset="utf-8"><title>Báo cáo lãnh đạo ' + esc(d.period.to) + '</title><style>' + REPORT_CSS + '</style></head><body>' + body + '</body></html>');
          w.document.close();
          w.focus();
          setTimeout(function () { w.print(); }, 300);
        }
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  function addDetailButtons() {
    var avg = document.getElementById('visits-avg');
    if (avg && A.can('ANALYTICS') && !document.getElementById('visits-detail-btn')) {
      var b = document.createElement('button');
      b.type = 'button';
      b.id = 'visits-detail-btn';
      b.className = 'font-label text-label-sm text-light-primary hover:underline';
      b.textContent = 'Xem chi tiết';
      b.addEventListener('click', function () { visitsModal(7); });
      var wrap = document.createElement('div');
      wrap.className = 'flex flex-col items-end gap-1';
      avg.parentNode.insertBefore(wrap, avg);
      wrap.appendChild(avg);
      wrap.appendChild(b);
    }
    var reports = document.getElementById('reports-list');
    if (reports && A.can('LEADER_REPORT') && !document.getElementById('leader-report-btn')) {
      var r = document.createElement('button');
      r.type = 'button';
      r.id = 'leader-report-btn';
      r.className = A.BTN_MD_SECONDARY + ' w-full';
      r.textContent = 'Xem báo cáo theo kỳ (so với kỳ trước)';
      r.addEventListener('click', function () { leaderModal(30); });
      reports.insertAdjacentElement('afterend', r);
    }
  }

  A.ready.then(function () {
    addDetailButtons();
    if (!A.can('APPOINTMENT_MANAGE')) { var aa = document.getElementById('add-appointment'); if (aa) aa.hidden = true; }
    ui.load('kpi-cards', load);
  });

  // Xuất báo cáo lãnh đạo
  var exportBtn = document.getElementById('export-report-btn');
  var toast = document.getElementById('report-toast');
  if (exportBtn) exportBtn.addEventListener('click', function () {
    A.action(exportBtn, api.post('/api/admin/reports/generate')).then(function (r) {
      document.getElementById('report-toast-text').textContent = r.message;
      toast.hidden = false;
      load();
    });
  });
  var closeToast = document.getElementById('close-toast');
  if (closeToast) closeToast.addEventListener('click', function () { toast.hidden = true; });

  document.addEventListener('click', function (e) {
    var msg = e.target.closest('[data-msg]');
    if (msg && A.can('MESSAGE_MANAGE') && msg.classList.contains('cursor-pointer')) {
      api.post('/api/admin/messages/' + msg.getAttribute('data-msg') + '/read').then(load);
    }
    var rep = e.target.closest('[data-report]');
    if (rep) {
      var order = ['DRAFT', 'READY', 'APPROVED'];
      var next = order[(order.indexOf(rep.getAttribute('data-status')) + 1) % order.length];
      A.action(rep, api.put('/api/admin/reports/' + rep.getAttribute('data-report'), { status: next }), 'Đã cập nhật trạng thái báo cáo').then(load);
    }
    var del = e.target.closest('[data-del-appt]');
    if (del) {
      ui.confirm('Xóa lịch hẹn?', 'Lịch hẹn sẽ bị xóa khỏi danh sách.', 'Xóa').then(function (ok) {
        if (ok) A.action(del, api.del('/api/admin/appointments/' + del.getAttribute('data-del-appt')), 'Đã xóa lịch hẹn').then(load);
      });
    }
  });

  var addAppt = document.getElementById('add-appointment');
  if (addAppt) addAppt.addEventListener('click', function () {
    var d = new Date(Date.now() + 3600000);
    var local = new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    ui.modal({
      title: 'Thêm lịch hẹn', submitLabel: 'Thêm lịch hẹn',
      fields: [
        { name: 'title', label: 'Tiêu đề', required: true, placeholder: 'Ví dụ: Họp giao ban Leader' },
        { name: 'startAt', label: 'Thời gian', type: 'datetime-local', required: true, value: local },
        { name: 'detail', label: 'Ghi chú', placeholder: 'Địa điểm, thành phần tham dự…' }
      ],
      onSubmit: function (v) {
        return api.post('/api/admin/appointments', v).then(function () { ui.toast('Đã thêm lịch hẹn'); load(); });
      }
    });
  });
})();
