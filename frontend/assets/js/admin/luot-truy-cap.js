/* Admin › Lượt truy cập: so với kỳ trước, theo ngày, trang, nguồn đến, thiết bị, giờ trong ngày */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var days = 7;
  var DOW = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];

  function pct(c) {
    if (c === '' || c == null) return '<span class="text-light-outline">chưa có kỳ trước</span>';
    return '<span class="' + (c >= 0 ? 'text-light-secondary' : 'text-light-primary') + '">' + (c >= 0 ? '▲ +' : '▼ ') + String(c).replace('.', ',') + '%</span>';
  }
  function kpi(label, icon, k, note) {
    return '<article class="h-full p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col justify-between gap-gutter-sm">' +
      '<div class="flex items-center justify-between gap-gutter-sm"><span class="font-label text-label-md text-light-on-surface-variant">' + label + '</span>' +
      '<span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">' + icon + '</span></div>' +
      '<span class="font-headline text-headline-lg text-light-on-surface tabular-nums">' + ui.fmtNumber(k.current) + '</span>' +
      '<span class="font-label text-label-sm">' + pct(k.change) + ' <span class="text-light-outline">• kỳ trước ' + ui.fmtNumber(k.previous) + '</span></span>' +
      (note ? '<span class="font-label text-label-sm text-light-on-surface-variant">' + note + '</span>' : '') + '</article>';
  }

  function load() {
    return api.get('/api/admin/visits?days=' + days).then(function (d) {
      var K = d.kpi;
      ui.renderInto('visit-kpi',
        kpi('Lượt xem trang', 'visibility', K.views, String(K.pagesPerSession).replace('.', ',') + ' trang mỗi phiên') +
        kpi('Người truy cập', 'group', K.visitors, '') +
        kpi('Phiên truy cập', 'timer', K.sessions, '') +
        kpi('Người mới', 'person_add', K.newVisitors, d.conversions.registrations + ' tài khoản đăng ký mới'));
      // Theo ngày
      var max = Math.max.apply(null, d.visits.map(function (x) { return x.count; }).concat([1]));
      document.getElementById('visit-avg').textContent = 'Trung bình: ' + ui.fmtNumber(d.visitsAverage) + '/ngày';
      var narrow = d.visits.length > 31;
      ui.renderInto('visit-chart', d.visits.map(function (x) {
        var dt = new Date(x.date + 'T00:00:00');
        var lbl = d.visits.length <= 7 ? DOW[dt.getDay()] : String(dt.getDate()).padStart(2, '0') + '/' + String(dt.getMonth() + 1).padStart(2, '0');
        var hot = x.count >= d.visitsAverage && x.count > 0;
        return '<div class="flex flex-col items-center justify-end gap-1 h-full ' + (narrow ? 'w-3 shrink-0' : 'flex-1 min-w-[1.75rem]') + '" title="' + ui.fmtDate(x.date) + ': ' + x.count + ' lượt xem, ' + x.visitors + ' người">' +
          (narrow ? '' : '<span class="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">' + x.count + '</span>') +
          '<div class="w-full rounded-t-sm ' + (hot ? 'bg-light-primary' : 'bg-light-surface-variant') + '" style="height:' + Math.max(2, Math.round(x.count / max * 75)) + '%"></div>' +
          (narrow ? '' : '<span class="font-label text-label-sm text-light-on-surface-variant whitespace-nowrap">' + lbl + '</span>') + '</div>';
      }).join(''));
      ui.renderInto('visit-pages', A.bars(d.pages, 'label', 'views'));
      ui.renderInto('visit-sources', A.bars(d.sources, 'label', 'visitors'));
      ui.renderInto('visit-devices', A.bars(d.devices, 'label', 'visitors'));
      // Giờ
      var hours = [];
      for (var h = 0; h < 24; h++) hours.push(0);
      d.hours.forEach(function (x) { hours[x.hour] = x.views; });
      var hm = Math.max.apply(null, hours.concat([1]));
      ui.renderInto('visit-hours', hours.map(function (v, i) {
        return '<div class="flex-1 min-w-[1.1rem] flex flex-col items-center justify-end gap-1 h-full" title="' + i + 'h: ' + v + ' lượt xem">' +
          '<div class="w-full rounded-t-sm ' + (v === hm && v > 0 ? 'bg-light-primary' : 'bg-light-surface-variant') + '" style="height:' + Math.max(2, Math.round(v / hm * 80)) + '%"></div>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + (i % 3 === 0 ? i + 'h' : '&nbsp;') + '</span></div>';
      }).join(''));
    });
  }

  A.ready.then(function () {
    if (A.denied) return;
    A.segmented('visit-days', [[7, '7 ngày'], [30, '30 ngày'], [90, '90 ngày']], days, function (v) { days = Number(v); ui.load('visit-kpi', load); });
    ui.load('visit-kpi', load);
  });
})();
