/* Hồ sơ cộng đồng (trang cá nhân tùy chỉnh): ảnh bìa, giới thiệu, kỹ năng có mức độ, mạng xã hội, bài ghim,
   theo dõi, dự án đã làm, huy hiệu, thống kê, bài đã đăng; nhắn riêng, chặn */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  var app = document.getElementById('profile-app');
  var qs = new URLSearchParams(location.search);
  var username = (qs.get('u') || '').toLowerCase();
  if (!username && qs.get('me') && Auth.user()) username = String(Auth.user().username || '').toLowerCase();
  var p = null;
  var BADGE_ICON = { first_post: 'edit', sharer: 'campaign', loved: 'favorite', solver: 'verified', talker: 'forum', regular: 'event_available', librarian: 'menu_book', star_month: 'military_tech' };
  var SOCIAL = { facebook: ['Facebook', 'public'], github: ['GitHub', 'code'], linkedin: ['LinkedIn', 'work'], tiktok: ['TikTok', 'music_note'], youtube: ['YouTube', 'smart_display'], website: ['Website', 'language'] };
  var LV = ['', 'Mới học', 'Cơ bản', 'Khá', 'Tốt', 'Thành thạo'];
  if (!username) { app.innerHTML = ui.emptyBox('Không tìm thấy thành viên.'); return; }

  function stat(label, n) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span><span class="font-headline text-headline-md text-light-on-surface tabular-nums">' + n + '</span></div>';
  }
  function card(title, body) {
    return '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">' + title + '</h2>' + body + '</section>';
  }

  function render() {
    var me = Auth.user();
    document.title = p.fullName + ' — Meta-mind-crew';
    var actions = '';
    if (p.isMe) actions = '<button type="button" id="pf-edit" class="' + ui.BTN_PRIMARY + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">brush</span>Chỉnh trang cá nhân</button>' +
      (IN_ADMIN ? '<button type="button" data-acc="profile" class="' + ui.BTN_SECONDARY + '">Sửa thông tin</button>' : '<a href="tai-khoan.html" class="' + ui.BTN_SECONDARY + '">Tài khoản của tôi</a>') +
      '<a href="' + ROOT + 'cv.html"' + (IN_ADMIN ? ' target="_blank" rel="noopener"' : '') + ' class="' + ui.BTN_SECONDARY + '">CV của tôi</a>';
    else if (me) actions = '<button type="button" id="pf-follow" aria-pressed="' + !!p.iFollow + '" class="' + (p.iFollow ? ui.BTN_SECONDARY : ui.BTN_PRIMARY) + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">' + (p.iFollow ? 'how_to_reg' : 'person_add') + '</span>' + (p.iFollow ? 'Đang theo dõi' : 'Theo dõi') + '</button>' +
      '<button type="button" id="pf-dm" class="' + ui.BTN_SECONDARY + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">mail</span>Nhắn riêng</button>' +
      '<button type="button" id="pf-block" class="' + ui.BTN_SECONDARY + '">' + (p.blocked ? 'Bỏ chặn' : 'Chặn tin nhắn') + '</button>' +
      (p.cvPublic ? '<a href="' + ROOT + 'cv.html?u=' + encodeURIComponent(p.username) + '" target="_blank" rel="noopener" class="' + ui.BTN_SECONDARY + '">Xem CV</a>' : '');
    else actions = '<a href="' + ROOT + 'dang-nhap.html?next=' + encodeURIComponent('/ho-so.html?u=' + username) + '" class="' + ui.BTN_SECONDARY + '">Đăng nhập để theo dõi, nhắn tin</a>';
    var cover = p.coverUrl ? ui.mediaUrl(p.coverUrl, 512) : '';
    var socials = p.socials && Object.keys(p.socials).length ? '<div class="flex flex-wrap gap-gutter-xs">' + Object.keys(p.socials).map(function (k) {
      var s = SOCIAL[k] || [k, 'link'];
      return '<a href="' + esc(p.socials[k]) + '" target="_blank" rel="noopener nofollow" class="inline-flex items-center gap-1 h-8 px-gutter-sm rounded-full border border-light-outline-variant font-label text-label-sm hover:bg-light-surface-container-low">' +
        '<span class="material-symbols-outlined text-[16px]" aria-hidden="true">' + s[1] + '</span>' + s[0] + '</a>';
    }).join('') + '</div>' : '';
    var skills = p.skillsJson && p.skillsJson.length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + p.skillsJson.map(function (s) {
      return '<li class="flex flex-col gap-1"><span class="flex justify-between font-label text-label-md"><span>' + esc(s.name) + '</span><span class="text-light-on-surface-variant">' + LV[s.level] + '</span></span>' +
        '<span class="h-2 rounded-full bg-light-surface-container-high overflow-hidden" role="img" aria-label="' + esc(s.name) + ': ' + LV[s.level] + '"><span class="block h-full bg-light-primary" style="width:' + (s.level * 20) + '%"></span></span></li>';
    }).join('') + '</ul>' : '';

    app.innerHTML =
      '<section class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-hidden">' +
      '<div class="h-36 md:h-48 bg-light-surface-container-high bg-cover bg-center"' + (cover ? ' style="background-image:url(\'' + esc(cover).replace(/'/g, '%27') + '\')"' : '') + ' role="img" aria-label="Ảnh bìa"></div>' +
      '<div class="px-gutter-lg pb-gutter-lg flex flex-wrap items-end gap-gutter-lg -mt-12">' +
      ui.avatar(p.avatar, p.fullName, 'w-24 h-24 rounded-full object-cover border-4 border-light-surface-container-lowest bg-light-surface-container-lowest shrink-0') +
      '<div class="flex-1 min-w-[220px] flex flex-col gap-gutter-xs pt-14">' +
      '<h1 data-design-text-token="headline-lg" class="font-headline text-headline-lg text-light-on-surface" data-no-i18n>' + esc(p.fullName) + '</h1>' +
      '<span class="font-label text-label-md text-light-on-surface-variant">@' + esc(p.username) + (p.badge ? ' · <span class="text-light-secondary">' + esc(p.badge) + '</span>' : '') +
      (p.lastSeenAt ? ' · hoạt động ' + esc(ui.fmtRelative(p.lastSeenAt)) : '') + '</span>' +
      '<span class="font-label text-label-md text-light-on-surface"><b id="pf-followers">' + p.followers + '</b> người theo dõi · đang theo dõi <b>' + p.following + '</b></span>' +
      (p.position ? '<span class="font-label text-label-md text-light-primary">' + esc(p.position) + '</span>' : '') +
      '<span class="font-body text-body-md text-light-on-surface-variant">' + esc([p.major, p.school].filter(Boolean).join(' · ')) + '</span>' +
      (p.shortBio ? '<p class="font-body text-body-md text-light-on-surface max-w-prose">' + esc(p.shortBio) + '</p>' : '') + socials +
      (p.groups.length ? '<span class="font-label text-label-sm text-light-on-surface-variant">Nhóm: ' + p.groups.map(function (g) { return esc(g.name) + ' (' + esc(g.roleLabel) + ')'; }).join(', ') + '</span>' : '') +
      '</div><div class="flex flex-wrap gap-gutter-sm">' + actions + (p.profileSlug ? '<a href="' + ROOT + 'thanh-vien/' + esc(p.profileSlug) + '"' + (IN_ADMIN ? ' target="_blank" rel="noopener"' : '') + ' class="' + ui.BTN_SECONDARY + '">Hồ sơ công khai</a>' : '') + '</div></div></section>' +
      '<section class="grid grid-cols-2 md:grid-cols-4 gap-gutter-md">' + stat('Bài đã đăng', p.stats.posts) + stat('Bình luận', p.stats.comments) + stat('Lượt Hữu ích nhận', p.stats.likes) + stat('Lời giải hay nhất', p.stats.solved) + '</section>' +
      '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-lg">' +
      (p.bioLong ? card('Giới thiệu', '<p class="font-body text-body-md text-light-on-surface whitespace-pre-line">' + esc(p.bioLong) + '</p>') : '') +
      (p.pinnedPost ? card('<span class="material-symbols-outlined text-[20px] align-middle text-light-primary" aria-hidden="true">push_pin</span> Bài ghim',
        '<a href="' + ROOT + 'cong-dong.html?post=' + p.pinnedPost.id + '" class="block p-gutter-md rounded border border-light-outline-variant hover:bg-light-surface-container-low"><span class="block font-title text-title-md">' + esc(p.pinnedPost.title) + '</span>' +
        '<span class="block font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(p.pinnedPost.excerpt) + '</span></a>') : '') +
      '<section class="flex flex-col gap-gutter-sm"><h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">Bài đã đăng</h2><ul id="pf-posts" class="flex flex-col gap-gutter-sm"></ul></section></div>' +
      '<aside class="lg:col-span-4 flex flex-col gap-gutter-lg">' +
      (skills ? card('Kỹ năng', skills) : p.isMe ? card('Kỹ năng', '<p class="font-body text-body-sm text-light-on-surface-variant">Thêm kỹ năng để được gợi ý việc làm, nhóm học và đồng đội phù hợp.</p>') : '') +
      (p.projects && p.projects.length ? card('Dự án', '<ul class="flex flex-col gap-1">' + p.projects.map(function (x) {
        return '<li><a href="' + ROOT + (x.slug ? 'du-an/' + encodeURIComponent(x.slug) : 'du-an-chi-tiet.html?id=' + x.id) + '"' + (IN_ADMIN ? ' target="_blank" rel="noopener"' : '') + ' class="font-label text-label-md text-light-secondary hover:underline">' + esc(x.title) + '</a></li>';
      }).join('') + '</ul>') : '') +
      card('Huy hiệu', p.badges.length ? '<ul class="flex flex-col gap-gutter-xs">' + p.badges.map(function (b) {
        return '<li class="flex items-center gap-gutter-sm px-gutter-sm py-2 rounded border border-light-outline-variant bg-light-surface-container-low" title="' + esc(b.description) + '">' +
          '<span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">' + (BADGE_ICON[b.code] || 'workspace_premium') + '</span>' +
          '<span class="flex flex-col"><span class="font-label text-label-md text-light-on-surface">' + esc(b.label) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(b.description) + '</span></span></li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có huy hiệu. Đăng bài, trả lời câu hỏi, đi sinh hoạt đều đặn để nhận huy hiệu.</p>') +
      '</aside></div>';
    api.get('/api/community/posts?author=' + encodeURIComponent(p.username) + '&limit=20').then(function (d) {
      p._posts = d.posts;
      document.getElementById('pf-posts').innerHTML = d.posts.length ? d.posts.map(function (x) {
        return '<li><a href="' + ROOT + 'cong-dong.html?post=' + x.id + '" class="block p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low">' +
          '<span class="font-label text-label-sm text-light-primary">' + esc(x.tagLabel) + (x.solvedCommentId ? ' · Đã giải quyết' : '') + '</span>' +
          '<span class="block font-title text-title-md text-light-on-surface">' + esc(x.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtDate(x.createdAt)) + ' · ' + x.likes + ' Hữu ích · ' + x.comments + ' bình luận</span></a></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bài nào.</li>';
    });
  }

  function skillRow(s) {
    s = s || { name: '', level: 3 };
    return '<div data-skill class="flex gap-gutter-xs items-center"><input aria-label="Tên kỹ năng" value="' + esc(s.name) + '" placeholder="SQL, Thiết kế, IELTS…" class="flex-1 ' + ui.INPUT_CLS + '">' +
      '<select aria-label="Mức độ" class="w-32 ' + ui.INPUT_CLS + '">' + [1, 2, 3, 4, 5].map(function (l) { return '<option value="' + l + '"' + (+s.level === l ? ' selected' : '') + '>' + LV[l] + '</option>'; }).join('') + '</select>' +
      '<button type="button" data-rm-skill aria-label="Bỏ kỹ năng" class="w-10 h-10 shrink-0 rounded border border-light-outline-variant"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button></div>';
  }
  function editPage() {
    var posts = (p._posts || []).map(function (x) { return { value: String(x.id), label: x.title }; });
    var m = ui.modal({ title: 'Chỉnh trang cá nhân', wide: true, submitLabel: 'Lưu trang',
      description: 'Ảnh đại diện, họ tên, trường, ngành sửa ở Tài khoản của tôi.',
      fields: [{ name: 'coverUrl', label: 'Ảnh bìa', type: 'image', value: p.coverUrl || '', purpose: 'OTHER' },
        { name: 'bioLong', label: 'Giới thiệu về bạn', type: 'textarea', rows: 5, value: p.bioLong || '', placeholder: 'Bạn đang học gì, quan tâm gì, muốn tìm ai cùng làm…' },
        { name: 'pinnedPostId', label: 'Bài ghim lên đầu', type: 'select', value: p.pinnedPost ? String(p.pinnedPost.id) : '', options: [{ value: '', label: '(Không ghim)' }].concat(posts) }],
      html: '<fieldset class="flex flex-col gap-gutter-xs"><legend class="font-label text-label-md mb-1">Kỹ năng (tối đa 20)</legend><div id="pe-skills" class="flex flex-col gap-gutter-xs">' +
        ((p.skillsJson && p.skillsJson.length ? p.skillsJson : [null]).map(skillRow).join('')) + '</div>' +
        '<button type="button" id="pe-add-skill" class="' + ui.BTN_SECONDARY + ' self-start">+ Thêm kỹ năng</button></fieldset>' +
        '<fieldset class="grid grid-cols-1 md:grid-cols-2 gap-gutter-sm"><legend class="font-label text-label-md mb-1">Mạng xã hội</legend>' + Object.keys(SOCIAL).map(function (k) {
          return '<label class="flex flex-col gap-1 font-label text-label-sm">' + SOCIAL[k][0] + '<input data-social="' + k + '" value="' + esc((p.socials || {})[k] || '') + '" placeholder="https://…" class="' + ui.INPUT_CLS + '"></label>';
        }).join('') + '</fieldset>',
      onSubmit: function (v) {
        v.skills = [].map.call(m.el.querySelectorAll('[data-skill]'), function (r) { return { name: r.querySelector('input').value.trim(), level: +r.querySelector('select').value }; }).filter(function (s) { return s.name; });
        v.socials = {};
        m.el.querySelectorAll('[data-social]').forEach(function (i) { if (i.value.trim()) v.socials[i.getAttribute('data-social')] = i.value.trim(); });
        v.pinnedPostId = v.pinnedPostId ? +v.pinnedPostId : null;
        return api.put('/api/me/page', v).then(function (r) { ui.toast(r.message); return load(); });
      } });
    m.el.addEventListener('click', function (e) {
      if (e.target.closest('#pe-add-skill')) { var box = m.el.querySelector('#pe-skills'); if (box.children.length < 20) box.insertAdjacentHTML('beforeend', skillRow()); }
      var rm = e.target.closest('[data-rm-skill]');
      if (rm) rm.closest('[data-skill]').remove();
    });
  }

  document.addEventListener('click', function (e) {
    if (e.target.closest('#pf-edit')) { editPage(); return; }
    if (e.target.closest('#pf-follow')) {
      api.post('/api/follows', { type: 'USER', id: p.id }).then(function (r) { p.iFollow = r.following; p.followers = r.followers; render(); ui.toast(r.following ? 'Đã theo dõi. Bạn sẽ được báo khi ' + p.fullName + ' đăng bài.' : 'Đã bỏ theo dõi'); }, function (er) { ui.toast(er.message, 'error'); });
    }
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

  function load() { return api.get('/api/community/users/' + encodeURIComponent(username)).then(function (d) { p = d; render(); }); }
  ui.load(app, load);
})();
