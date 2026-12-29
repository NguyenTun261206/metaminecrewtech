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
  function addDetailLinks() {
    var avg = document.getElementById('visits-avg');
    if (avg && !document.getElementById('visits-detail-link')) {
      var wrap = document.createElement('div');
      wrap.className = 'flex flex-col items-end gap-1';
      avg.parentNode.insertBefore(wrap, avg);
      wrap.appendChild(avg);
      wrap.insertAdjacentHTML('beforeend', '<a id="visits-detail-link" href="luot-truy-cap.html" class="font-label text-label-sm text-light-primary hover:underline">Xem chi tiết lượt truy cập →</a>');
    }
    var reports = document.getElementById('reports-list');
    if (reports && A.can('LEADER_REPORT') && !document.getElementById('leader-report-link')) {
      reports.insertAdjacentHTML('afterend', '<a id="leader-report-link" href="bao-cao.html" class="' + A.BTN_MD_SECONDARY + ' w-full text-center">Xem báo cáo theo kỳ (so với kỳ trước)</a>');
    }
    var msg = document.getElementById('unread-count');
    if (msg && A.can('MESSAGE_MANAGE') && !document.getElementById('messages-link')) {
      msg.insertAdjacentHTML('afterend', '<a id="messages-link" href="tin-nhan.html" class="ml-gutter-sm font-label text-label-sm text-light-primary hover:underline">Tất cả →</a>');
    }
  }

  A.ready.then(function () {
    addDetailLinks();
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
