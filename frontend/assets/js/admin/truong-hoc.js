/* Admin › Danh mục trường: duyệt tên trường lạ, gộp trường trùng, thêm/sửa/xóa */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var state = { status: 'PENDING', q: '', province: '', page: 1 }, last = null, timer = null;
  var KIND = { DH: 'Đại học', HV: 'Học viện', CD: 'Cao đẳng', KHAC: 'Khác' };
  var ST = { ACTIVE: ['Trong danh mục', 'ok'], PENDING: ['Chờ duyệt', 'warn'], HIDDEN: ['Đang ẩn', 'muted'] };

  function load() {
    var qs = '?status=' + state.status + '&page=' + state.page + (state.q ? '&q=' + encodeURIComponent(state.q) : '') + (state.province ? '&province=' + encodeURIComponent(state.province) : '');
    return api.get('/api/admin/schools' + qs).then(function (d) {
      last = d;
      if (state.status === 'PENDING' && d.pending === 0 && !state.q && state.page === 1 && !load.switched) { load.switched = true; state.status = 'ACTIVE'; return load(); }
      A.segmented('school-tabs', [['PENDING', 'Chờ duyệt (' + d.pending + ')'], ['ACTIVE', 'Trong danh mục'], ['HIDDEN', 'Đang ẩn'], ['ALL', 'Tất cả']], state.status, function (v) { state.status = v; state.page = 1; load(); });
      var sel = document.getElementById('school-province');
      if (sel && sel.options.length <= 1) d.provinces.forEach(function (p) { var o = document.createElement('option'); o.value = p.province; o.textContent = p.province + ' (' + p.n + ')'; sel.appendChild(o); });
      ui.renderInto('school-list', d.items.length ? d.items.map(row).join('') :
        '<li class="py-gutter-md font-body text-body-sm text-light-on-surface-variant">' + (state.status === 'PENDING' ? 'Không có tên trường nào chờ duyệt.' : 'Không có trường phù hợp.') + '</li>');
      var pages = Math.max(1, Math.ceil(d.total / 50));
      document.getElementById('school-pager').innerHTML = '<span class="font-label text-label-sm text-light-on-surface-variant">' + d.total + ' trường · trang ' + state.page + '/' + pages + '</span><span class="flex gap-gutter-xs">' +
        '<button type="button" data-page="-1" class="' + A.BTN_SM + '"' + (state.page <= 1 ? ' disabled' : '') + '>Trước</button><button type="button" data-page="1" class="' + A.BTN_SM + '"' + (state.page >= pages ? ' disabled' : '') + '>Sau</button></span>';
    });
  }
  function row(s) {
    var st = ST[s.status] || [s.status, 'muted'];
    return '<li class="py-gutter-sm flex flex-wrap items-center justify-between gap-gutter-sm">' +
      '<span class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface" data-no-i18n>' + esc(s.name) + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(KIND[s.kind] || s.kind) + (s.province ? ' · ' + esc(s.province) : '') + (s.code ? ' · mã ' + esc(s.code) : '') +
      (s.shortNames ? ' · ' + esc(s.shortNames) : '') + ' · ' + s.used + ' hồ sơ</span></span>' +
      '<span class="flex flex-wrap items-center gap-gutter-xs">' + A.badge(st[0], st[1]) +
      (s.status === 'PENDING' ? '<button type="button" data-s="' + s.id + '" data-a="approve" class="' + A.BTN_SM_ACCENT + '">Duyệt</button>' : '') +
      '<button type="button" data-s="' + s.id + '" data-a="merge" class="' + A.BTN_SM + '">Gộp vào…</button>' +
      '<button type="button" data-s="' + s.id + '" data-a="edit" class="' + A.BTN_SM + '">Sửa</button>' +
      (s.used == 0 ? '<button type="button" data-s="' + s.id + '" data-a="del" class="' + A.BTN_SM_DANGER + '">Xóa</button>' : '') + '</span></li>';
  }
  function loadDups() {
    return api.get('/api/admin/schools/duplicates').then(function (d) {
      var seen = {}, items = d.items.filter(function (x) { if (seen[x.sourceId]) return false; seen[x.sourceId] = 1; return true; });
      ui.renderInto('school-dups', items.length ? '<section class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm" aria-label="Gợi ý gộp">' +
        '<h2 class="font-title text-title-md">Có thể là cùng một trường (' + items.length + ')</h2><ul class="flex flex-col gap-gutter-xs">' + items.map(function (x) {
          return '<li class="flex flex-wrap items-center justify-between gap-gutter-sm font-body text-body-sm"><span data-no-i18n>"' + esc(x.sourceName) + '" → <b>' + esc(x.targetName) + '</b></span>' +
            '<button type="button" data-merge-src="' + x.sourceId + '" data-merge-dst="' + x.targetId + '" class="' + A.BTN_SM_ACCENT + '">Gộp</button></li>';
        }).join('') + '</ul></section>' : '');
    });
  }
  function reloadAll() { loadDups(); return load(); }

  function form(s) {
    s = s || {};
    ui.modal({ title: s.id ? 'Sửa trường' : 'Thêm trường', submitLabel: 'Lưu',
      description: s.id && s.used ? 'Đổi tên thì ' + s.used + ' hồ sơ đang ghi tên cũ được đổi theo.' : 'Tên chuẩn đầy đủ, ví dụ "Đại học Bách khoa Hà Nội".',
      fields: [{ name: 'name', label: 'Tên trường', required: true, value: s.name || '' },
        { name: 'kind', label: 'Loại', type: 'select', value: s.kind || 'DH', options: Object.keys(KIND).map(function (k) { return { value: k, label: KIND[k] }; }) },
        { name: 'code', label: 'Mã tuyển sinh (nếu có)', value: s.code || '', placeholder: 'BKA' },
        { name: 'shortNames', label: 'Tên viết tắt (cách nhau dấu cách)', value: s.shortNames || '', placeholder: 'HUST BKHN' },
        { name: 'province', label: 'Tỉnh/thành', value: s.province || '' },
        { name: 'status', label: 'Trạng thái', type: 'select', value: s.status || 'ACTIVE', options: [{ value: 'ACTIVE', label: 'Trong danh mục' }, { value: 'PENDING', label: 'Chờ duyệt' }, { value: 'HIDDEN', label: 'Ẩn (không gợi ý)' }] }],
      onSubmit: function (v) { return (s.id ? api.put('/api/admin/schools/' + s.id, v) : api.post('/api/admin/schools', v)).then(function () { ui.toast('Đã lưu'); reloadAll(); }); } });
  }
  function merge(s) {
    ui.modal({ title: 'Gộp "' + s.name + '" vào trường khác', submitLabel: 'Gộp',
      description: 'Gõ để tìm trường đúng. ' + s.used + ' hồ sơ đang ghi "' + s.name + '" sẽ chuyển sang tên trường bạn chọn, rồi tên này bị xóa khỏi danh mục.',
      fields: [{ name: 'target', label: 'Trường đúng', required: true, type: 'school' }],
      onSubmit: function (v) {
        return api.get('/api/schools/resolve?name=' + encodeURIComponent(v.target)).then(function (r) {
          if (!r.match) throw new Error('Chọn một trường có trong danh mục (bấm vào gợi ý)');
          return api.get('/api/admin/schools?status=ALL&q=' + encodeURIComponent(r.match)).then(function (d) {
            var t = d.items.filter(function (x) { return x.name === r.match; })[0];
            if (!t) throw new Error('Không tìm thấy trường đích');
            return api.post('/api/admin/schools/' + s.id + '/merge', { targetId: t.id }).then(function (x) { ui.toast('Đã gộp, cập nhật ' + x.updated + ' hồ sơ'); reloadAll(); });
          });
        });
      } });
  }

  document.addEventListener('click', function (e) {
    if (e.target.closest('#school-new')) return form(null);
    var nb = e.target.closest('#school-normalize');
    if (nb) return A.action(nb, api.post('/api/admin/schools/normalize')).then(function (r) { ui.toast('Đã chuẩn hóa ' + r.updated + ' dòng dữ liệu'); reloadAll(); });
    var pg = e.target.closest('[data-page]');
    if (pg) { state.page += +pg.getAttribute('data-page'); return load(); }
    var m = e.target.closest('[data-merge-src]');
    if (m) return A.action(m, api.post('/api/admin/schools/' + m.getAttribute('data-merge-src') + '/merge', { targetId: +m.getAttribute('data-merge-dst') })).then(function (x) { ui.toast('Đã gộp, cập nhật ' + x.updated + ' hồ sơ'); reloadAll(); });
    var b = e.target.closest('[data-s]');
    if (!b || !last) return;
    var s = last.items.filter(function (x) { return String(x.id) === b.getAttribute('data-s'); })[0];
    var a = b.getAttribute('data-a');
    if (a === 'edit') form(s);
    else if (a === 'merge') merge(s);
    else if (a === 'approve') form(Object.assign({}, s, { status: 'ACTIVE' }));
    else if (a === 'del') ui.confirm('Xóa "' + s.name + '"?', 'Không có hồ sơ nào dùng tên này.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/schools/' + s.id).then(function () { ui.toast('Đã xóa'); reloadAll(); }); });
  });
  document.addEventListener('input', function (e) {
    if (e.target.id !== 'school-q') return;
    clearTimeout(timer);
    timer = setTimeout(function () { state.q = e.target.value.trim(); state.page = 1; if (state.q && state.status === 'PENDING') state.status = 'ALL'; load(); }, 250);
  });
  document.addEventListener('change', function (e) { if (e.target.id === 'school-province') { state.province = e.target.value; state.page = 1; load(); } });
  A.ready.then(function () { if (!A.denied) { loadDups(); ui.load('school-list', load); } });
})();
