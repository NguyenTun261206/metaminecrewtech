/* Giới thiệu: hồ sơ chi tiết thành viên chủ chốt */
(function () {
  var ui = MMC.ui, esc = ui.esc;

  function block(icon, title, items) {
    return '<div class="flex flex-col gap-gutter-sm">' +
      '<div class="flex items-center gap-gutter-xs text-light-primary">' +
      '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + icon + '</span>' +
      '<h3 data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + title + '</h3></div>' +
      '<ul class="flex flex-col gap-gutter-sm font-body text-body-sm text-light-on-surface-variant">' +
      ((items && items.length) ? items.map(function (t) { return '<li data-design-text-token="body-sm">' + esc(t) + '</li>'; }).join('')
        : '<li data-design-text-token="body-sm">Đang cập nhật.</li>') +
      '</ul></div>';
  }

  function contactExtra(text) {
    // fb.com/..., t.me/..., behance.net/... → liên kết; còn lại (SĐT) để dạng chữ
    if (/^(https?:\/\/)?[\w-]+(\.[\w-]+)+\/\S+$/.test(text) && !/^zalo|sđt/i.test(text)) {
      var href = /^https?:/.test(text) ? text : 'https://' + text;
      return '<a href="' + esc(href) + '" target="_blank" rel="noopener noreferrer" class="font-mono text-mono-sm text-light-on-surface-variant hover:underline">' + esc(text) + '</a>';
    }
    return '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant">' + esc(text) + '</span>';
  }

  function profile(m) {
    var study = [m.major, m.school].filter(Boolean).join(' • ') + (m.yearLabel ? ' (' + m.yearLabel + ')' : '');
    return '<article id="tv-' + esc(m.slug) + '" data-component-id="card-elevated" data-component-type="card" data-component-variant="outlined" class="scroll-mt-24 grid grid-cols-1 lg:grid-cols-12 gap-gutter-xl p-gutter-lg md:p-gutter-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<div class="lg:col-span-4 flex flex-col gap-gutter-md lg:border-r lg:border-light-outline-variant lg:pr-gutter-xl">' +
      '<div class="flex items-start gap-gutter-md">' +
      '<div role="img" aria-label="' + esc(m.fullName) + '" class="w-24 h-24 rounded-md overflow-hidden border border-light-outline-variant bg-light-surface-container shrink-0">' +
      ui.avatar(m.avatarUrl, m.fullName, 'w-full h-full object-cover') + '</div>' +
      '<div class="flex flex-col gap-gutter-xs min-w-0">' +
      '<h2 data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface"><a data-no-i18n href="thanh-vien/' + encodeURIComponent(m.slug) + '" class="hover:underline">' + esc(m.fullName) + '</a></h2>' +
      '<p data-design-text-token="label-md" class="font-label text-label-md text-light-primary">' + esc(m.position) + '</p></div></div>' +
      '<dl class="flex flex-col gap-gutter-sm pt-gutter-sm border-t border-light-outline-variant">' +
      '<div class="flex flex-col gap-gutter-xs"><dt data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Chuyên ngành đang học</dt>' +
      '<dd data-design-text-token="body-md" class="font-body text-body-md text-light-on-surface">' + esc(study) + '</dd></div>' +
      '<div class="flex flex-col gap-gutter-xs"><dt data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Thông tin liên hệ</dt>' +
      '<dd class="flex flex-col gap-gutter-xs font-body text-body-sm text-light-on-surface">' +
      (m.email ? '<a href="mailto:' + esc(m.email) + '" class="text-light-secondary hover:underline"><span data-design-text-token="body-sm">' + esc(m.email) + '</span></a>' : '') +
      (m.contactExtra ? contactExtra(m.contactExtra) : '') +
      '</dd></div></dl></div>' +
      '<div class="lg:col-span-8 grid grid-cols-1 md:grid-cols-3 gap-gutter-lg">' +
      block('work_history', 'Kinh nghiệm', m.experiences) +
      block('emoji_events', 'Thành tích', m.achievements) +
      block('verified', 'Chứng chỉ', m.certificates) +
      '</div></article>';
  }

  ui.load('profiles-list', function () {
    return MMC.api.get('/api/public/members').then(function (d) {
      ui.renderInto('profiles-list', d.members.length ? d.members.map(profile).join('') : ui.emptyBox('Chưa có hồ sơ thành viên.'));
      if (location.hash) {
        var t = document.querySelector(location.hash);
        if (t) t.scrollIntoView();
      }
    });
  });
})();
