/* Trang chủ: số liệu cộng đồng + thẻ thành viên chủ chốt */
(function () {
  var ui = MMC.ui, esc = ui.esc;

  function memberCard(m) {
    return '<article data-component-id="card-elevated" data-component-type="card" data-component-variant="outlined" class="h-full flex flex-col gap-gutter-md p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<div class="flex items-center gap-gutter-md">' +
      '<div data-component-id="avatar-image" role="img" aria-label="' + esc(m.fullName) + '" class="w-14 h-14 rounded-full overflow-hidden border border-light-outline-variant bg-light-surface-container shrink-0">' +
      ui.avatar(m.avatarUrl, m.fullName, 'w-full h-full object-cover') + '</div>' +
      '<div class="flex flex-col gap-gutter-xs min-w-0">' +
      '<h3 data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(m.fullName) + '</h3>' +
      '<p data-design-text-token="label-sm" class="font-label text-label-sm text-light-primary">' + esc(m.position) + '</p>' +
      '</div></div>' +
      '<p data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant flex-1">' + esc(m.shortBio) + '</p>' +
      '<div class="pt-gutter-sm border-t border-light-outline-variant flex items-center justify-between gap-gutter-sm">' +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">' + esc(m.field) + '</span>' +
      '<a href="gioi-thieu.html#tv-' + esc(m.slug) + '" class="font-label text-label-sm text-light-secondary hover:underline">Hồ sơ</a>' +
      '</div></article>';
  }

  ui.load('home-members', function () {
    return MMC.api.get('/api/public/home').then(function (d) {
      var s = d.stats;
      document.getElementById('stat-schools').textContent = s.schools + ' trường';
      document.getElementById('stat-projects').textContent = s.projects + ' dự án';
      document.getElementById('stat-members').textContent = s.membersLabel + ' bạn';
      ui.renderInto('home-members', d.members.length ? d.members.map(memberCard).join('') : ui.emptyBox('Chưa có thành viên chủ chốt.'));
    });
  });
})();
