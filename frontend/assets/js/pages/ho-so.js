/* Hồ sơ cộng đồng: thông tin, huy hiệu, thống kê, nhóm, bài đã đăng; nhắn riêng, chặn */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var IN_ADMIN = /\/admin\//.test(location.pathname);
  var app = document.getElementById('profile-app');
  var username = (new URLSearchParams(location.search).get('u') || '').toLowerCase();
  var p = null;
  var BADGE_ICON = { first_post: 'edit', sharer: 'campaign', loved: 'favorite', solver: 'verified', talker: 'forum', regular: 'event_available', librarian: 'menu_book', star_month: 'military_tech' };
  if (!username) { app.innerHTML = ui.emptyBox('Không tìm thấy thành viên.'); return; }

  function stat(label, n) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span><span class="font-headline text-headline-md text-light-on-surface tabular-nums">' + n + '</span></div>';
  }

  function render() {
    var me = Auth.user();
    document.title = p.fullName + ' — Meta-mind-crew';
    var actions = '';
    if (p.isMe) actions = IN_ADMIN ? '<button type="button" data-acc="profile" class="' + ui.BTN_SECONDARY + '">Sửa thông tin của tôi</button>'
      : '<a href="tai-khoan.html" class="' + ui.BTN_SECONDARY + '">Sửa hồ sơ của tôi</a>';
    else if (me) actions = '<button type="button" id="pf-dm" class="' + ui.BTN_PRIMARY + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">mail</span>Nhắn riêng</button>' +
      '<button type="button" id="pf-block" class="' + ui.BTN_SECONDARY + '">' + (p.blocked ? 'Bỏ chặn' : 'Chặn tin nhắn') + '</button>';
    else actions = '<a href="dang-nhap.html?next=' + encodeURIComponent('/ho-so.html?u=' + username) + '" class="' + ui.BTN_SECONDARY + '">Đăng nhập để nhắn tin</a>';
    app.innerHTML =
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center gap-gutter-lg">' +
      ui.avatar(p.avatar, p.fullName, 'w-24 h-24 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<div class="flex-1 min-w-[220px] flex flex-col gap-gutter-xs">' +
      '<h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface">' + esc(p.fullName) + '</h1>' +
      '<span class="font-label text-label-md text-light-on-surface-variant">@' + esc(p.username) + (p.badge ? ' · <span class="text-light-secondary">' + esc(p.badge) + '</span>' : '') +
      (p.lastSeenAt ? ' · hoạt động ' + esc(ui.fmtRelative(p.lastSeenAt)) : '') + '</span>' +
      (p.position ? '<span class="font-label text-label-md text-light-primary">' + esc(p.position) + '</span>' : '') +
      '<span class="font-body text-body-md text-light-on-surface-variant">' + esc([p.major, p.school].filter(Boolean).join(' · ')) + '</span>' +
      (p.shortBio ? '<p class="font-body text-body-md text-light-on-surface max-w-prose">' + esc(p.shortBio) + '</p>' : '') +
      (p.groups.length ? '<span class="font-label text-label-sm text-light-on-surface-variant">Nhóm: ' + p.groups.map(function (g) { return esc(g.name) + ' (' + esc(g.roleLabel) + ')'; }).join(', ') + '</span>' : '') +
      '</div><div class="flex flex-wrap gap-gutter-sm">' + actions + (p.profileSlug ? '<a href="' + (IN_ADMIN ? '../' : '') + 'gioi-thieu.html#tv-' + esc(p.profileSlug) + '"' + (IN_ADMIN ? ' target="_blank" rel="noopener"' : '') + ' class="' + ui.BTN_SECONDARY + '">Hồ sơ công khai</a>' : '') + '</div></section>' +
      '<section class="grid grid-cols-2 md:grid-cols-4 gap-gutter-md">' + stat('Bài đã đăng', p.stats.posts) + stat('Bình luận', p.stats.comments) + stat('Lượt Hữu ích nhận', p.stats.likes) + stat('Lời giải hay nhất', p.stats.solved) + '</section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Huy hiệu</h2>' +
      (p.badges.length ? '<ul class="flex flex-wrap gap-gutter-sm">' + p.badges.map(function (b) {
        return '<li class="flex items-center gap-gutter-sm px-gutter-md py-2 rounded border border-light-outline-variant bg-light-surface-container-low" title="' + esc(b.description) + '">' +
          '<span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">' + (BADGE_ICON[b.code] || 'workspace_premium') + '</span>' +
          '<span class="flex flex-col"><span class="font-label text-label-md text-light-on-surface">' + esc(b.label) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(b.description) + '</span></span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có huy hiệu. Đăng bài, trả lời câu hỏi, đi sinh hoạt đều đặn để nhận huy hiệu.</p>') + '</section>' +
      '<section class="flex flex-col gap-gutter-sm"><h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Bài đã đăng</h2><ul id="pf-posts" class="flex flex-col gap-gutter-sm"></ul></section>';
    api.get('/api/community/posts?author=' + encodeURIComponent(p.username) + '&limit=20').then(function (d) {
      document.getElementById('pf-posts').innerHTML = d.posts.length ? d.posts.map(function (x) {
        return '<li><a href="cong-dong.html?post=' + x.id + '" class="block p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low">' +
          '<span class="font-label text-label-sm text-light-primary">' + esc(x.tagLabel) + (x.solvedCommentId ? ' · Đã giải quyết' : '') + '</span>' +
          '<span class="block font-title text-title-md text-light-on-surface">' + esc(x.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtDate(x.createdAt)) + ' · ' + x.likes + ' Hữu ích · ' + x.comments + ' bình luận</span></a></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài nào.</li>';
    });
  }

  document.addEventListener('click', function (e) {
    if (e.target.closest('#pf-dm')) {
      api.post('/api/chat/dm', { username: p.username }).then(function (r) { location.href = 'chat.html#' + r.slug; }, function (er) { ui.toast(er.message, 'error'); });
    }
    if (e.target.closest('#pf-block')) {
      var block = !p.blocked;
      ui.confirm(block ? 'Chặn tin nhắn từ ' + p.fullName + '?' : 'Bỏ chặn ' + p.fullName + '?', block ? 'Người này sẽ không nhắn riêng cho bạn được nữa. Bạn vẫn thấy bài của họ trên bảng tin.' : '', block ? 'Chặn' : 'Bỏ chặn').then(function (ok) {
        if (ok) api.post('/api/chat/block', { userId: p.id, blocked: block }).then(function () { p.blocked = block; ui.toast(block ? 'Đã chặn' : 'Đã bỏ chặn'); render(); });
      });
    }
  });

  ui.load(app, function () { return api.get('/api/community/users/' + encodeURIComponent(username)).then(function (d) { p = d; render(); }); });
})();
