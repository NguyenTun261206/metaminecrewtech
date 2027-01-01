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
      '<a href="thanh-vien/' + encodeURIComponent(m.slug) + '" class="font-label text-label-sm text-light-secondary hover:underline">Hồ sơ</a>' +
      '</div></article>';
  }


  // Số liệu luôn lấy từ dữ liệu thật: thêm trường, thành viên, dự án là số tự nhảy (cập nhật mỗi 60 giây)
  var reduceMotion = window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches;
  function countTo(el, to) {
    var num = el.querySelector('[data-num]') || el;
    var from = parseInt(num.textContent.replace(/\D/g, ''), 10);
    if (isNaN(from)) from = 0;
    if (from === to) { num.textContent = ui.fmtNumber ? ui.fmtNumber(to) : to; return; }
    if (reduceMotion) { num.textContent = ui.fmtNumber ? ui.fmtNumber(to) : to; return; }
    var t0 = null, dur = Math.min(1200, 300 + Math.abs(to - from) * 40);
    function step(t) {
      if (!t0) t0 = t;
      var k = Math.min(1, (t - t0) / dur), v = Math.round(from + (to - from) * (1 - Math.pow(1 - k, 3)));
      num.textContent = ui.fmtNumber ? ui.fmtNumber(v) : v;
      if (k < 1) requestAnimationFrame(step);
      else if (from !== to && el.animate) el.animate([{ color: 'var(--mmc-flash, #760009)' }, { color: '' }], { duration: 900 });
    }
    requestAnimationFrame(step);
  }
  function statsLink() {
    var el = document.getElementById('stat-members');
    if (!el || document.getElementById('stat-more')) return;
    var box = el.parentElement && el.parentElement.parentElement ? el.parentElement.parentElement : el.parentElement;
    var a = document.createElement('a');
    a.id = 'stat-more'; a.href = 'so-lieu.html';
    a.className = 'inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline self-start';
    a.innerHTML = 'Xem số liệu chi tiết<span class="material-symbols-outlined text-[18px]" aria-hidden="true">arrow_forward</span>';
    box.insertAdjacentElement('afterend', a);
  }
  function setStats(s) {
    statsLink();
    [['stat-schools', s.schools], ['stat-projects', s.projects], ['stat-members', s.members]].forEach(function (x) {
      var el = document.getElementById(x[0]);
      if (el) countTo(el, Number(x[1]) || 0);
    });
  }
  setInterval(function () {
    if (document.hidden) return;
    MMC.api.get('/api/public/stats').then(setStats, function () {});
  }, 60000);

  ui.load('home-members', function () {
    return MMC.api.get('/api/public/home').then(function (d) {
      setStats(d.stats);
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
