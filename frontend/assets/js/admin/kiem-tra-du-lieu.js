/* Admin › Kiểm tra dữ liệu: trùng lặp, thiếu liên kết, thiếu thông tin liên lạc… kèm đường tới chỗ sửa */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  // ---------------- Kiểm tra dữ liệu ----------------
  var LEVEL = { error: ['Lỗi', 'text-light-primary'], warn: ['Cần sửa', 'text-light-primary'], info: ['Lưu ý', 'text-light-on-surface-variant'] };
  function loadChecks(log) {
    return api.get('/api/admin/data-check' + (log ? '?log=1' : '')).then(function (d) {
      var bad = d.checks.filter(function (c) { return c.count > 0; });
      var ok = d.checks.length - bad.length;
      ui.renderInto('data-checks', (bad.length ? bad.map(function (c) {
        var lv = LEVEL[c.level] || LEVEL.info;
        return '<li class="flex flex-col gap-gutter-xs p-gutter-sm rounded bg-light-surface-container-low border border-light-outline-variant">' +
          '<div class="flex items-center justify-between gap-gutter-sm"><span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface"><span class="font-label text-label-sm ' + lv[1] + '">' + lv[0] + ' • ' + esc(c.group) + '</span><br>' + esc(c.label) + '</span>' +
          '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm ' + lv[1] + ' tabular-nums whitespace-nowrap">' + c.count + ' ' + esc(c.unit) + '</span></div>' +
          (c.samples.length ? '<details><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Xem ' + Math.min(c.samples.length, 10) + ' mục</summary><ul class="mt-1 pl-4 list-disc font-body text-body-sm text-light-on-surface-variant">' +
            c.samples.map(function (s) { return '<li>' + esc(s) + '</li>'; }).join('') + '</ul></details>' : '') +
          (c.link ? '<a href="' + esc(c.link) + '" class="self-start font-label text-label-sm text-light-primary hover:underline">Đi tới chỗ sửa →</a>' : '') +
          '</li>';
      }).join('') : '') +
        '<li class="px-gutter-sm font-label text-label-sm text-light-secondary">' + (bad.length ? ok + ' mục kiểm tra khác đều ổn' : 'Tất cả ' + ok + ' mục kiểm tra đều ổn') + '</li>');
    });
  }

  var runCheck = document.getElementById('run-data-check');
  if (runCheck) runCheck.addEventListener('click', function () { A.action(runCheck, loadChecks(true), 'Đã chạy kiểm tra toàn bộ dữ liệu'); });
  A.ready.then(function () {
    if (A.denied) return;
    ui.load('data-checks', function () { return loadChecks(false); });
  });
})();
