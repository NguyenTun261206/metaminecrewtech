/* Admin › Nhật ký hệ thống / Nhật ký thao tác: lọc theo thao tác, người làm, ngày, từ khóa; xem chi tiết cũ → mới; xuất CSV */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INPUT = 'w-full px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-body text-body-sm focus:border-light-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-light-primary';
  var fmtDateTime = A.fmtDateTime;
  var logState = { type: '', action: '', actor: '', from: '', to: '', q: '', offset: 0, limit: 30, logs: [], total: 0 };
  var ACTIONS = {};

  function logQuery(extra) {
    var p = [];
    ['type', 'action', 'actor', 'from', 'to', 'q'].forEach(function (k) { if (logState[k]) p.push(k + '=' + encodeURIComponent(logState[k])); });
    return p.concat(extra || []).join('&');
  }

  function loadLogs(reset) {
    if (reset) { logState.offset = 0; logState.logs = []; }
    return api.get('/api/admin/logs?' + logQuery(['limit=' + logState.limit, 'offset=' + logState.offset])).then(function (d) {
      ACTIONS = d.actions;
      fillActionFilter();
      logState.total = d.total;
      logState.logs = logState.offset ? logState.logs.concat(d.logs) : d.logs;
      var today = new Date().toDateString();
      document.getElementById('logs-date').textContent = (d.scope === 'SELF' ? 'Thao tác của bạn • ' : '') + d.total + ' dòng';
      var rows = logState.logs.map(function (l, i) {
        var dt = new Date(l.createdAt);
        var when = dt.toDateString() === today ? ui.fmtTime(l.createdAt) : String(dt.getDate()).padStart(2, '0') + '/' + String(dt.getMonth() + 1).padStart(2, '0') + ' ' + ui.fmtTime(l.createdAt);
        var sys = l.logType === 'SYSTEM';
        return '<tr data-log="' + i + '" class="cursor-pointer hover:bg-light-surface-container-low"><td class="py-3 pr-gutter-md font-mono text-mono-sm text-light-on-surface-variant tabular-nums whitespace-nowrap">' + when + '</td>' +
          '<td class="py-3 px-gutter-md font-title text-title-md text-light-on-surface">' + esc(l.actorName) + '</td>' +
          '<td class="py-3 px-gutter-md"><span class="px-2 py-0.5 rounded-sm bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm whitespace-nowrap ' + (sys ? 'text-light-on-surface-variant' : 'text-light-primary') + '">' + (sys ? 'Nhật ký hệ thống' : 'Nhật ký thao tác') + '</span>' +
          (l.actionLabel ? '<span class="block mt-1 font-label text-label-sm text-light-outline whitespace-nowrap">' + esc(l.actionLabel) + '</span>' : '') + '</td>' +
          '<td class="py-3 pl-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(l.detail) + (l.payload ? ' <span class="text-light-primary" aria-hidden="true">›</span>' : '') + '</td></tr>';
      }).join('');
      if (logState.logs.length < d.total) rows += '<tr><td colspan="4" class="py-3 text-center"><button type="button" id="logs-more" class="' + A.BTN_SM + '">Xem thêm (' + (d.total - logState.logs.length) + ')</button></td></tr>';
      document.getElementById('logs-tbody').innerHTML = rows || '<tr><td colspan="4" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Không có nhật ký phù hợp.</td></tr>';
    });
  }

  function fillActionFilter() {
    var sel = document.getElementById('log-action');
    if (!sel || sel.options.length > 1) return;
    Object.keys(ACTIONS).forEach(function (k) { sel.add(new Option(ACTIONS[k], k)); });
  }

  function logDetailModal(l) {
    var payload = l.payload ? Object.keys(l.payload).map(function (k) {
      var v = l.payload[k];
      var val = v && typeof v === 'object' && 'from' in v ? '<s class="text-light-outline">' + esc(String(v.from)) + '</s> → <b>' + esc(String(v.to)) + '</b>' : esc(typeof v === 'object' ? JSON.stringify(v) : String(v));
      return '<tr class="border-t border-light-outline-variant"><td class="py-1 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + esc(k) + '</td><td class="py-1 font-body text-body-sm text-light-on-surface break-all">' + val + '</td></tr>';
    }).join('') : '';
    ui.modal({
      title: l.actionLabel || 'Nhật ký', cancelLabel: 'Đóng',
      html: '<p class="font-body text-body-md text-light-on-surface">' + esc(l.detail) + '</p>' +
        '<p class="font-label text-label-sm text-light-on-surface-variant">' + esc(fmtDateTime(l.createdAt)) + ' • ' + esc(l.actorName) + (l.ip ? ' • IP ' + esc(l.ip) : '') +
        (l.targetType ? ' • ' + esc(l.targetType) + (l.targetId ? ' #' + esc(l.targetId) : '') : '') + '</p>' +
        (payload ? '<table class="w-full text-left">' + payload + '</table>' : '')
    });
  }

  function addLogFilters() {
    var dateEl = document.getElementById('logs-date');
    if (!dateEl || document.getElementById('log-filters')) return;
    var head = dateEl.parentNode;
    var f = document.createElement('div');
    f.id = 'log-filters';
    f.className = 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-gutter-sm';
    f.innerHTML = '<select id="log-action" aria-label="Lọc theo thao tác" class="' + INPUT + ' lg:col-span-2"><option value="">Mọi thao tác</option></select>' +
      '<input id="log-actor" type="search" placeholder="Người thực hiện" aria-label="Người thực hiện" class="' + INPUT + '">' +
      '<input id="log-from" type="date" aria-label="Từ ngày" class="' + INPUT + '">' +
      '<input id="log-to" type="date" aria-label="Đến ngày" class="' + INPUT + '">' +
      '<div class="flex gap-gutter-xs"><input id="log-q" type="search" placeholder="Tìm nội dung, IP" aria-label="Tìm trong nhật ký" class="' + INPUT + '">' +
      '<button type="button" id="log-export" title="Xuất CSV theo bộ lọc" aria-label="Xuất CSV" class="' + A.BTN_SM + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">download</span></button></div>';
    head.parentNode.insertBefore(f, head.nextSibling);
    var t;
    ['log-action', 'log-actor', 'log-from', 'log-to', 'log-q'].forEach(function (id) {
      var el = document.getElementById(id);
      el.addEventListener(el.tagName === 'SELECT' || el.type === 'date' ? 'change' : 'input', function () {
        clearTimeout(t);
        t = setTimeout(function () {
          logState.action = document.getElementById('log-action').value;
          logState.actor = document.getElementById('log-actor').value.trim();
          logState.from = document.getElementById('log-from').value;
          logState.to = document.getElementById('log-to').value;
          logState.q = document.getElementById('log-q').value.trim();
          loadLogs(true).catch(function (e) { ui.toast(e.message, 'error'); });
        }, 300);
      });
    });
    document.getElementById('log-export').addEventListener('click', function (e) {
      A.download(e.currentTarget, '/api/admin/logs/export?' + logQuery());
    });
  }

  document.addEventListener('click', function (e) {
    var t = e.target, x;
    if (t.id === 'logs-more') { logState.offset = logState.logs.length; A.action(t, loadLogs()); return; }
    if ((x = t.closest('[data-log]'))) { logDetailModal(logState.logs[Number(x.getAttribute('data-log'))]); }
  });

  A.ready.then(function () {
    if (A.denied) return;
    var sec = document.querySelector('[data-log-type]');
    logState.type = sec ? sec.getAttribute('data-log-type') : '';
    addLogFilters();
    ui.load('logs-tbody', function () { return loadLogs(true); });
  });
})();
