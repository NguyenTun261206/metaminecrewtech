/* Bài báo: lọc theo thành viên + tìm kiếm theo tiêu đề / nguồn báo */
(function () {
  var ui = MMC.ui, esc = ui.esc;
  var all = [];
  var member = 'all';
  var keyword = '';

  var ACTIVE = ['border-light-primary', 'bg-light-primary', 'text-light-on-primary'];
  var IDLE = ['border-light-outline-variant', 'bg-light-surface-container-lowest', 'text-light-on-surface-variant', 'hover:border-light-outline', 'hover:text-light-on-surface'];
  var BTN_BASE = 'member-filter-btn px-3 py-1.5 rounded border font-label text-label-md transition-colors duration-state-change whitespace-nowrap ';

  function chip(m) {
    return '<div class="inline-flex items-center gap-gutter-xs px-2.5 py-1 rounded-full border border-light-outline-variant bg-light-surface-container-low">' +
      ui.avatar(m.avatarUrl, m.fullName, 'w-5 h-5 rounded-full object-cover') +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface">' + esc(m.fullName) + '</span></div>';
  }

  function card(a) {
    return '<article data-component-id="card-action" data-component-type="card" data-component-variant="action" class="article-card flex flex-col gap-gutter-md p-gutter-lg md:p-gutter-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm">' +
      '<span data-component-id="badge-status" class="inline-flex items-center justify-center px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-low text-light-primary font-label text-label-sm"><span data-design-text-token="label-sm">' + esc(a.source) + '</span></span>' +
      '<time datetime="' + esc(a.publishedDate || '') + '" data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">' + ui.fmtDate(a.publishedDate) + '</time></div>' +
      '<h2 data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface text-balance">' + esc(a.title) + '</h2>' +
      (a.summary ? '<p data-design-text-token="body-md" class="font-body text-body-md text-light-on-surface-variant max-w-3xl text-pretty">' + esc(a.summary) + '</p>' : '') +
      '<footer class="pt-gutter-md border-t border-light-outline-variant flex flex-col sm:flex-row sm:items-center justify-between gap-gutter-md">' +
      '<div class="flex flex-wrap items-center gap-gutter-sm"><span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Người được nhắc đến:</span>' +
      (a.members || []).map(chip).join('') + '</div>' +
      (a.url ? '<a href="' + esc(ui.safeUrl(a.url)) + '" target="_blank" rel="noopener noreferrer" class="inline-flex items-center gap-gutter-xs font-label text-label-lg text-light-secondary hover:underline whitespace-nowrap"><span data-design-text-token="label-lg">Đọc bài viết gốc</span><span class="material-symbols-outlined text-[18px]" aria-hidden="true">open_in_new</span></a>' : '') +
      '</footer></article>';
  }

  function render() {
    var k = keyword.toLowerCase();
    var list = all.filter(function (a) {
      var okMember = member === 'all' || (a.members || []).some(function (m) { return m.slug === member; });
      var okText = !k || a.title.toLowerCase().indexOf(k) >= 0 || a.source.toLowerCase().indexOf(k) >= 0;
      return okMember && okText;
    });
    ui.renderInto('articles-list', list.map(card).join(''));
    var empty = document.getElementById('empty-articles-msg');
    if (empty) empty.hidden = list.length > 0;
  }

  function setActive(btn) {
    document.querySelectorAll('.member-filter-btn').forEach(function (b) {
      var on = b === btn;
      b.setAttribute('aria-pressed', on ? 'true' : 'false');
      (on ? IDLE : ACTIVE).forEach(function (c) { b.classList.remove(c); });
      (on ? ACTIVE : IDLE).forEach(function (c) { b.classList.add(c); });
    });
  }

  function buildFilters(members) {
    var wrap = document.getElementById('member-filters');
    if (!wrap) return;
    members.forEach(function (m) {
      var b = document.createElement('button');
      b.type = 'button';
      b.setAttribute('data-member-filter', m.slug);
      b.setAttribute('aria-pressed', 'false');
      b.className = BTN_BASE + IDLE.join(' ');
      b.innerHTML = '<span data-design-text-token="label-md">' + esc(m.fullName) + '</span>';
      wrap.appendChild(b);
    });
    wrap.addEventListener('click', function (e) {
      var b = e.target.closest('.member-filter-btn');
      if (!b) return;
      member = b.getAttribute('data-member-filter');
      setActive(b);
      render();
    });
  }

  var search = document.getElementById('article-search');
  if (search) {
    var t;
    search.addEventListener('input', function () {
      clearTimeout(t);
      t = setTimeout(function () { keyword = search.value.trim(); render(); }, 150);
    });
  }

  ui.load('articles-list', function () {
    return MMC.api.get('/api/public/articles').then(function (d) {
      all = d.articles;
      var c = document.getElementById('articles-count');
      if (c) c.textContent = all.length + ' bài viết ghi nhận hoạt động thành viên';
      buildFilters(d.members);
      render();
    });
  });
})();
