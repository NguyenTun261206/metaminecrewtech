/* Dự án: danh sách dự án + lọc theo lĩnh vực */
(function () {
  var ui = MMC.ui, esc = ui.esc;
  var all = [];
  var current = 'all';

  // Nút "Đăng dự án của bạn": thành viên tự đăng, chờ Admin/Leader duyệt
  (function () {
    var h1 = document.querySelector('main h1');
    var p = h1 && h1.parentElement && h1.parentElement.querySelector('p');
    if (!p) return;
    var a = document.createElement('a');
    a.href = MMC.Auth.token() ? 'tai-khoan.html#du-an' : 'dang-nhap.html?next=' + encodeURIComponent('/tai-khoan.html#du-an');
    a.className = 'self-start inline-flex items-center gap-gutter-xs px-gutter-md py-2.5 rounded bg-light-primary text-light-on-primary font-label text-label-lg hover:opacity-90';
    a.innerHTML = '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">add</span>Đăng dự án của bạn';
    p.insertAdjacentElement('afterend', a);
  })();

  var ACTIVE = ['border-light-primary', 'bg-light-primary', 'text-light-on-primary'];
  var IDLE = ['border-light-outline-variant', 'bg-light-surface-container-lowest', 'text-light-on-surface-variant'];

  function memberRow(pm, last) {
    var pic = pm.avatarUrl
      ? ui.avatar(pm.avatarUrl, pm.memberName, 'w-8 h-8 rounded-full object-cover border border-light-outline-variant shrink-0')
      : '<span class="inline-flex items-center justify-center w-8 h-8 rounded-full bg-light-surface-variant text-light-on-surface-variant font-label text-label-sm shrink-0">' + esc(pm.initials) + '</span>';
    return '<li class="flex items-center justify-between gap-gutter-md py-1.5' + (last ? '' : ' border-b border-light-surface-container-high') + '">' +
      '<div class="flex items-center gap-gutter-sm min-w-0">' + pic +
      '<span data-design-text-token="label-md" class="font-label text-label-md text-light-on-surface">' + esc(pm.memberName) + '</span></div>' +
      '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant text-right">' + esc(pm.responsibility) + '</span></li>';
  }

  function card(p) {
    var members = p.members || [];
    return '<article data-category="' + esc(p.category) + '" data-component-id="card-elevated" data-component-type="card" data-component-variant="outlined" class="project-card h-full flex flex-col justify-between gap-gutter-lg p-gutter-lg md:p-gutter-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<div class="flex flex-col gap-gutter-md">' +
      (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="' + esc(p.title) + '" loading="lazy" class="w-full aspect-[16/9] object-cover rounded border border-light-outline-variant">' : '') +
      '<div class="flex items-center justify-between gap-gutter-sm">' +
      '<span data-component-id="badge-status" class="inline-flex items-center justify-center px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-low text-light-primary font-label text-label-sm"><span data-design-text-token="label-sm">' + esc(p.categoryLabel) + '</span></span>' +
      '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">' + esc(p.year || '') + '</span></div>' +
      '<h2 data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface"><a href="du-an/' + encodeURIComponent(p.slug || p.id) + '" class="hover:underline">' + esc(p.title) + '</a></h2>' +
      (p.progress != null ? '<div class="flex items-center gap-gutter-sm"><div class="flex-1 h-2 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuenow="' + p.progress + '" aria-valuemin="0" aria-valuemax="100" aria-label="Tiến độ"><div class="h-full bg-light-primary" style="width:' + p.progress + '%"></div></div><span class="font-label text-label-sm text-light-on-surface-variant tabular-nums">' + p.progress + '%</span></div>' : '') +
      '<div class="flex flex-col gap-gutter-xs"><h3 data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Thông tin dự án phát triển</h3>' +
      '<p data-design-text-token="body-md" class="font-body text-body-md text-light-on-surface text-pretty">' + esc(p.description || '') + '</p></div>' +
      '<div class="flex flex-col gap-gutter-sm pt-gutter-md border-t border-light-outline-variant">' +
      '<div class="flex items-center justify-between gap-gutter-sm"><h3 data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Thành viên tham gia</h3>' +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">Chức năng đảm nhận</span></div>' +
      '<ul class="flex flex-col gap-gutter-sm">' + (members.length ? members.map(function (m, i) { return memberRow(m, i === members.length - 1); }).join('')
        : '<li class="font-body text-body-sm text-light-on-surface-variant">Đang cập nhật thành viên.</li>') + '</ul>' +
      '</div></div>' +
      '<a href="du-an/' + encodeURIComponent(p.slug || p.id) + '" class="mt-gutter-md inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline">Xem chi tiết dự án' + (p.recruiting ? ' · đang tìm thành viên' : '') + '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">arrow_forward</span></a></article>';
  }

  function render() {
    var list = current === 'all' ? all : all.filter(function (p) { return p.category === current; });
    ui.renderInto('projects-list', list.length ? list.map(card).join('') : ui.emptyBox('Chưa có dự án nào trong lĩnh vực này.'));
  }

  document.querySelectorAll('.filter-btn').forEach(function (btn) {
    btn.addEventListener('click', function () {
      current = btn.getAttribute('data-filter');
      document.querySelectorAll('.filter-btn').forEach(function (b) {
        var on = b === btn;
        b.setAttribute('aria-pressed', on ? 'true' : 'false');
        (on ? IDLE : ACTIVE).forEach(function (c) { b.classList.remove(c); });
        (on ? ACTIVE : IDLE).forEach(function (c) { b.classList.add(c); });
      });
      render();
    });
  });

  ui.load('projects-list', function () {
    return MMC.api.get('/api/public/projects').then(function (d) {
      all = d.projects;
      var c = document.getElementById('projects-count');
      if (c) c.textContent = all.length + ' dự án tiêu biểu đang vận hành';
      render();
    });
  });
})();
