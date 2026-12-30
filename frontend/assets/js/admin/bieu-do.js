/* Admin › Tổng quan: biểu đồ trực quan (vẽ bằng SVG, không cần thư viện), in / lưu PDF */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin, days = 90;
  var C1 = 'rgb(var(--c-primary))', C2 = 'rgb(var(--c-secondary))', C3 = 'rgb(var(--c-tertiary))';
  function lineChart(rows, keys, colors, labels) {
    var W = 640, H = 220, P = 32, n = rows.length;
    var max = Math.max(1, Math.max.apply(null, rows.map(function (r) { return Math.max.apply(null, keys.map(function (k) { return Number(r[k]) || 0; })); })));
    var x = function (i) { return P + (n <= 1 ? 0 : i * (W - 2 * P) / (n - 1)); }, y = function (v) { return H - P - v * (H - 2 * P) / max; };
    var grid = [0, 0.5, 1].map(function (f) { var v = Math.round(max * f); return '<line x1="' + P + '" x2="' + (W - P) + '" y1="' + y(v) + '" y2="' + y(v) + '" stroke="currentColor" stroke-opacity=".12"/><text x="4" y="' + (y(v) + 4) + '" font-size="11" fill="currentColor" fill-opacity=".6">' + v + '</text>'; }).join('');
    var lines = keys.map(function (k, j) {
      var pts = rows.map(function (r, i) { return x(i) + ',' + y(Number(r[k]) || 0); }).join(' ');
      return '<polyline fill="none" stroke="' + colors[j] + '" stroke-width="2.5" stroke-linejoin="round" points="' + pts + '"/>' +
        rows.map(function (r, i) { return '<circle cx="' + x(i) + '" cy="' + y(Number(r[k]) || 0) + '" r="3" fill="' + colors[j] + '"><title>' + esc(r.week) + ': ' + (r[k] || 0) + ' ' + labels[j] + '</title></circle>'; }).join('');
    }).join('');
    var xl = rows.map(function (r, i) { return i % Math.ceil(n / 6) === 0 ? '<text x="' + x(i) + '" y="' + (H - 8) + '" font-size="11" text-anchor="middle" fill="currentColor" fill-opacity=".6">' + r.week.slice(8, 10) + '/' + r.week.slice(5, 7) + '</text>' : ''; }).join('');
    return '<svg viewBox="0 0 ' + W + ' ' + H + '" class="w-full h-auto text-light-on-surface" role="img" aria-label="Biểu đồ đường">' + grid + lines + xl + '</svg>' +
      '<div class="flex flex-wrap gap-gutter-sm font-label text-label-sm">' + labels.map(function (l, j) { return '<span class="inline-flex items-center gap-1"><span class="w-3 h-3 rounded-sm" style="background:' + colors[j] + '"></span>' + l + '</span>'; }).join('') + '</div>';
  }
  function bars(items, key, unit) {
    var max = Math.max(1, Math.max.apply(null, items.map(function (i) { return Number(i[key]) || 0; })));
    return items.length ? '<ul class="flex flex-col gap-1.5">' + items.map(function (i) {
      var v = Number(i[key]) || 0;
      return '<li class="grid grid-cols-[minmax(0,9rem)_1fr_auto] items-center gap-gutter-sm font-body text-body-sm"><span class="truncate" title="' + esc(i.label || i.name) + '">' + esc(i.label || i.name) + '</span>' +
        '<span class="h-3 rounded-sm bg-light-surface-container-high overflow-hidden"><span class="block h-full bg-light-primary" style="width:' + (100 * v / max) + '%"></span></span><span class="tabular-nums">' + v + (unit || '') + '</span></li>';
    }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có dữ liệu.</p>';
  }
  function card(title, inner) { return '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm min-w-0"><h3 class="font-title text-title-lg">' + title + '</h3>' + inner + '</section>'; }
  function render(d) {
    document.getElementById('charts-body').innerHTML =
      '<div class="grid grid-cols-1 xl:grid-cols-2 gap-gutter-lg">' + card('Tăng trưởng thành viên', lineChart(d.growth, ['total', 'newMembers'], [C1, C2], ['Tổng thành viên', 'Mới trong tuần'])) +
      card('Hoạt động cộng đồng theo tuần', lineChart(d.activity, ['posts', 'comments', 'messages'], [C1, C2, C3], ['Bài viết', 'Bình luận', 'Tin chat'])) + '</div>' +
      '<div class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-4 gap-gutter-lg">' + card('Bài viết theo nhóm', bars(d.groups, 'posts')) + card('Việc xong theo nhóm', bars(d.groups, 'tasksDone')) +
      card('Nguồn truy cập', bars(d.sources, 'n')) + card('Trường của thành viên', bars(d.schools, 'n')) + '</div>';
  }
  function load() { return api.get('/api/admin/charts?days=' + days).then(render); }
  A.ready.then(function () {
    if (A.denied || !A.can('ANALYTICS')) return;
    var main = document.querySelector('main'); if (!main) return;
    var box = document.createElement('section');
    box.className = 'flex flex-col gap-gutter-md mt-gutter-lg';
    box.innerHTML = '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h2 class="font-headline text-headline-md">Biểu đồ</h2><div class="flex flex-wrap gap-gutter-xs" data-no-print><div id="charts-days" role="group" aria-label="Khoảng thời gian" class="flex flex-wrap gap-gutter-xs"></div>' +
      '<button type="button" onclick="window.print()" class="inline-flex items-center gap-1 h-10 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">print</span>In / Lưu PDF</button></div></div>' +
      '<div id="charts-body" class="flex flex-col gap-gutter-lg"><p class="font-body text-body-sm text-light-on-surface-variant">Đang tải biểu đồ…</p></div>';
    (main.querySelector('.max-w-7xl, [class*="max-w"]') || main).appendChild(box);
    A.segmented('charts-days', [[30, '30 ngày'], [90, '90 ngày'], [180, '6 tháng'], [365, '1 năm']], days, function (v) { days = Number(v); ui.load('charts-body', load); });
    ui.load('charts-body', load);
  });
})();
