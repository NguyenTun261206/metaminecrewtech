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

  // Hoạt động cộng đồng (v3): bài mới trên bảng tin + kênh chat sôi nổi
  ui.load('home-posts', function () {
    return MMC.api.get('/api/public/community/highlights').then(function (d) {
      var row = 'flex flex-col gap-1 py-gutter-sm border-t border-light-outline-variant first:border-t-0';
      document.getElementById('home-posts').innerHTML = d.posts.length ? d.posts.map(function (p) {
        return '<li><a href="cong-dong.html?post=' + p.id + '" class="' + row + ' group">' +
          '<span class="font-label text-label-sm text-light-primary">' + esc(p.tagLabel) + '</span>' +
          '<span class="font-title text-title-md text-light-on-surface group-hover:underline">' + esc(p.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(p.authorName) + ' · ' + p.comments + ' bình luận · ' + esc(ui.fmtRelative(p.createdAt)) + '</span></a></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài nào. <a href="cong-dong.html" class="text-light-primary hover:underline">Chia sẻ bài đầu tiên</a></li>';
      document.getElementById('home-online').textContent = d.online > 0 ? d.online + ' người đang online' : '';
      var logged = !!MMC.Auth.token();
      document.getElementById('home-channels').innerHTML = d.channels.map(function (c) {
        return '<li><a href="chat.html#' + esc(c.slug) + '" class="flex justify-between gap-gutter-sm py-gutter-sm border-t border-light-outline-variant first:border-t-0 group">' +
          '<span class="flex flex-col gap-1 min-w-0"><span class="font-title text-title-md text-light-on-surface group-hover:underline"># ' + esc(c.slug) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant truncate">' + esc(c.last || c.description || '') + '</span></span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant whitespace-nowrap">' + (c.lastAt ? esc(ui.fmtRelative(c.lastAt)) : 'Chưa có tin') + '</span></a></li>';
      }).join('') + (logged ? '' : '<li class="pt-gutter-sm"><a href="dang-nhap.html?next=%2Fchat.html" class="font-label text-label-md text-light-primary hover:underline">Đăng nhập để vào chat</a></li>');
    });
  });
})();
