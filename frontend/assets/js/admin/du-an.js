/* Admin › Quản lý dự án: ảnh, lĩnh vực, năm, mô tả, Leader phụ trách, người tham gia & vai trò, ẩn/hiện */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var projects = [], cats = {}, leaders = [], profiles = [], filter = '';

  function load() {
    return Promise.all([api.get('/api/admin/projects'), api.get('/api/public/config', { auth: false }).catch(function () { return {}; })]).then(function (res) {
      projects = res[0].projects;
      cats = res[1].categories || cats;
      if (!document.querySelector('#project-tabs [data-seg]')) {
        A.segmented('project-tabs', [['', 'Tất cả']].concat(Object.keys(cats).map(function (k) { return [k, cats[k]]; })), filter, function (v) { filter = v; render(); });
      }
      render();
    });
  }

  function render() {
    var list = projects.filter(function (p) { return !filter || p.category === filter; });
    ui.renderInto('projects-list', list.length ? list.map(function (p) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col sm:flex-row gap-gutter-md">' +
        (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="" class="w-full sm:w-40 h-28 rounded object-cover border border-light-outline-variant shrink-0">' : '') +
        '<div class="flex-1 flex flex-col gap-1 min-w-0"><div class="flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="font-title text-title-md text-light-on-surface">' + esc(p.title) + '</span>' +
        '<span class="flex gap-1">' + A.badge(p.categoryLabel || p.category) + A.badge(p.isPublished ? 'Đang hiện' : 'Đang ẩn', p.isPublished ? 'ok' : 'muted') + '</span></div>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + (p.year || '—') + ' • Leader: ' + esc(p.leaderName || 'chưa gắn') + ' • ' + p.members.length + ' người tham gia</span>' +
        (p.description ? '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-2">' + esc(p.description) + '</p>' : '') +
        '<div class="flex flex-wrap gap-gutter-xs pt-1"><button type="button" data-proj="' + p.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-proj="' + p.id + '" data-act="toggle" class="' + A.BTN_SM + '">' + (p.isPublished ? 'Ẩn' : 'Hiện') + '</button>' +
        '<button type="button" data-proj="' + p.id + '" data-act="delete" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div></li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có dự án nào. Bấm "Thêm dự án" hoặc nhập cả danh sách ở "Nhập dữ liệu nhanh bằng AI".</li>');
  }

  function memberRow(m) {
    m = m || {};
    return '<div data-member-row class="grid grid-cols-[1fr_1fr_auto] gap-gutter-xs items-center">' +
      '<input list="mmc-profiles" data-m="memberName" value="' + esc(m.memberName || '') + '" placeholder="Tên người tham gia" class="' + ui.INPUT_CLS + '">' +
      '<input data-m="responsibility" value="' + esc(m.responsibility || '') + '" placeholder="Vai trò, vd: Phân tích dữ liệu" class="' + ui.INPUT_CLS + '">' +
      '<button type="button" data-remove-member aria-label="Bỏ người này" class="w-9 h-9 inline-flex items-center justify-center rounded border border-light-outline-variant hover:bg-light-surface-variant"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button></div>';
  }

  function modal(p) {
    var isNew = !p;
    p = p || { isPublished: true, year: new Date().getFullYear(), members: [], sortOrder: projects.length + 1 };
    var m = ui.modal({
      title: isNew ? 'Thêm dự án' : 'Sửa dự án', submitLabel: isNew ? 'Thêm dự án' : 'Lưu', wide: true,
      fields: [
        { name: 'imageUrl', label: 'Ảnh dự án', type: 'image', value: p.imageUrl, purpose: 'PROJECT' },
        { name: 'title', label: 'Tên dự án', required: true, value: p.title },
        { name: 'category', label: 'Lĩnh vực', type: 'select', value: p.category || Object.keys(cats)[0], options: Object.keys(cats).map(function (k) { return { value: k, label: cats[k] }; }) },
        { name: 'year', label: 'Năm', type: 'number', min: 2000, max: 2100, value: p.year },
        { name: 'leaderUserId', label: 'Leader phụ trách', type: 'select', value: p.leaderUserId || '',
          options: [{ value: '', label: '— Chưa gắn —' }].concat(leaders.map(function (l) { return { value: l.id, label: l.fullName + (l.role === 'ADMIN' ? ' (Admin)' : '') }; })) },
        { name: 'description', label: 'Mô tả', type: 'textarea', rows: 4, value: p.description },
        { name: 'sortOrder', label: 'Thứ tự hiển thị', type: 'number', min: 0, value: p.sortOrder },
        { name: 'isPublished', label: 'Hiện trên trang Dự án', type: 'checkbox', value: p.isPublished }
      ],
      html: '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md text-light-on-surface">Người tham gia</span><div id="member-rows" class="flex flex-col gap-gutter-xs">' +
        (p.members.length ? p.members.map(memberRow).join('') : memberRow()) + '</div>' +
        '<button type="button" id="add-member-row" class="self-start ' + A.BTN_SM + '">+ Thêm người</button>' +
        '<datalist id="mmc-profiles">' + profiles.map(function (x) { return '<option value="' + esc(x.fullName) + '">'; }).join('') + '</datalist></div>',
      onSubmit: function (v) {
        v.leaderUserId = v.leaderUserId ? Number(v.leaderUserId) : null;
        v.imageUrl = v.imageUrl || null;
        v.members = [].map.call(m.el.querySelectorAll('[data-member-row]'), function (row) {
          var name = row.querySelector('[data-m=memberName]').value.trim();
          var prof = profiles.filter(function (x) { return x.fullName === name; })[0];
          return { memberName: name, slug: prof ? prof.slug : '', responsibility: row.querySelector('[data-m=responsibility]').value.trim() };
        }).filter(function (x) { return x.memberName; });
        var req = isNew ? api.post('/api/admin/projects', v) : api.put('/api/admin/projects/' + p.id, v);
        return req.then(function () { ui.toast(isNew ? 'Đã thêm dự án' : 'Đã lưu dự án'); load(); });
      }
    });
    m.el.addEventListener('click', function (e) {
      if (e.target.closest('#add-member-row')) document.getElementById('member-rows').insertAdjacentHTML('beforeend', memberRow());
      var rm = e.target.closest('[data-remove-member]');
      if (rm) rm.closest('[data-member-row]').remove();
    });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-proj]');
    if (!b) return;
    var p = projects.filter(function (x) { return String(x.id) === b.getAttribute('data-proj'); })[0], act = b.getAttribute('data-act');
    if (act === 'edit') modal(p);
    else if (act === 'toggle') A.action(b, api.put('/api/admin/projects/' + p.id, { isPublished: !p.isPublished }), p.isPublished ? 'Đã ẩn dự án' : 'Đã hiện dự án').then(load);
    else ui.confirm('Xóa dự án "' + p.title + '"?', 'Khôi phục được ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa').then(function (ok) {
      if (ok) A.action(b, api.del('/api/admin/projects/' + p.id), 'Đã xóa dự án').then(load);
    });
  });
  var add = document.getElementById('add-project-btn');
  if (add) add.addEventListener('click', function () { modal(null); });

  A.ready.then(function (me) {
    if (A.denied) return;
    api.get('/api/admin/leaders').then(function (d) { leaders = [me].concat(d.leaders); }).catch(function () {});
    api.get('/api/admin/profiles').then(function (d) { profiles = d.profiles; }).catch(function () {});
    ui.load('projects-list', load);
  });
})();
