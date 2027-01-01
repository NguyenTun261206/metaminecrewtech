/* Có gì mới (công khai): danh sách tin thay đổi; đánh dấu đã xem */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var app = document.getElementById('co-gi-moi-app');
  if (!app) return;
  function render(d) {
    app.innerHTML = d.entries.length ? '<ol class="flex flex-col gap-gutter-md max-w-3xl">' + d.entries.map(function (c) {
      var fresh = d.seen != null && c.id > d.seen;
      return '<li class="p-gutter-lg rounded-md border ' + (fresh ? 'border-light-primary' : 'border-light-outline-variant') + ' bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
        '<span class="flex flex-wrap items-center gap-gutter-xs font-label text-label-sm text-light-on-surface-variant">' + (c.version ? '<span class="px-2 py-0.5 rounded-full bg-light-surface-container-high text-light-on-surface">' + esc(c.version) + '</span>' : '') +
        '<time datetime="' + esc(c.createdAt) + '">' + esc(ui.fmtDate(c.createdAt)) + '</time>' + (fresh ? '<span class="text-light-primary font-bold">Mới</span>' : '') + (c.audience === 'STAFF' ? '<span>· Chỉ ban điều phối</span>' : '') + '</span>' +
        '<h2 class="font-title text-title-lg">' + esc(c.title) + '</h2><div class="font-body text-body-md mmc-md">' + ui.md(c.body) + '</div></li>';
    }).join('') + '</ol>' : '<p class="font-body text-body-md text-light-on-surface-variant">Chưa có tin nào.</p>';
    if (d.latest) { MMC.whatsNew && MMC.whatsNew.markSeen(d.latest); }
  }
  ui.load('co-gi-moi-app', function () { return api.get('/api/changelog').then(render); });
})();
