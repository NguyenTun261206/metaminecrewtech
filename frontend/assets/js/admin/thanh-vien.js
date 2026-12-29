/* Admin › Quản lý thành viên: tìm/lọc, thêm, sửa, khóa, xóa, cấp lại mật khẩu, xuất Excel */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin, U = MMC.accounts;
  var PAGE = 20;
  var state = { q: '', status: 'all', offset: 0, total: 0, users: [], selected: {} };

  function row(u) {
    var can = U.manageable(u);
    var actions = can
      ? '<button type="button" data-user="' + u.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="reset" class="' + A.BTN_SM + '">Cấp mật khẩu</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="lock" class="' + A.BTN_SM + '">' + (u.status === 'LOCKED' ? 'Mở khóa' : 'Khóa') + '</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="detail" aria-label="Thao tác khác với @' + esc(u.username) + '" class="' + A.BTN_SM + '">Thêm…</button>'
      : '<button type="button" data-user="' + u.id + '" data-act="detail" class="' + A.BTN_SM + '">Xem</button>';
    var check = can ? '<input type="checkbox" data-select="' + u.id + '"' + (state.selected[u.id] ? ' checked' : '') + ' aria-label="Chọn @' + esc(u.username) + '" class="mt-1 w-4 h-4 rounded-sm border-light-outline text-light-primary focus:ring-light-primary">' : '';
    return '<tr><td class="py-3 pr-gutter-md"><div class="flex items-start gap-gutter-sm">' + check +
      '<div class="flex flex-col"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(u.fullName) + '</span>' +
      '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant">@' + esc(u.username) + '</span></div></div></td>' +
      '<td class="py-3 px-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc([u.school, u.major].filter(Boolean).join(' • ') || '—') +
      '<span class="block font-label text-label-sm text-light-outline">' + esc(u.email) + '</span></td>' +
      '<td class="py-3 px-gutter-md">' + U.statusBadges(u) + '</td>' +
      '<td class="py-3 pl-gutter-md"><div class="flex flex-wrap items-center justify-end gap-gutter-xs">' + actions + '</div></td></tr>';
  }

  function render() {
    var rows = state.users.length ? state.users.map(row).join('')
      : '<tr><td colspan="4" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">' +
        (state.q || state.status !== 'all' ? 'Không tìm thấy thành viên phù hợp.' : 'Chưa có thành viên nào. Bấm "Thêm tài khoản" hoặc dùng "Nhập dữ liệu nhanh bằng AI" để nhập cả danh sách.') + '</td></tr>';
    if (state.users.length < state.total) rows += '<tr><td colspan="4" class="py-3 text-center"><button type="button" id="members-more" class="' + A.BTN_SM + '">Xem thêm (' + (state.total - state.users.length) + ')</button></td></tr>';
    document.getElementById('members-tbody').innerHTML = rows;
    toolbar();
  }

  function load(append) {
    if (!append) state.offset = 0;
    var qs = '?role=MEMBER&status=' + state.status + '&limit=' + PAGE + '&offset=' + state.offset + (state.q ? '&q=' + encodeURIComponent(state.q) : '');
    return api.get('/api/admin/users' + qs).then(function (d) {
      state.total = d.total;
      state.users = append ? state.users.concat(d.users) : d.users;
      render();
    });
  }

  function selectedIds() {
    return Object.keys(state.selected).filter(function (k) { return state.selected[k]; }).map(Number);
  }

  function toolbar() {
    var n = selectedIds().length;
    var b = document.getElementById('bulk-passwords-btn');
    if (b) { b.disabled = n === 0; b.textContent = 'Cấp mật khẩu tạm & xuất Excel' + (n ? ' (' + n + ')' : ''); }
    var c = document.getElementById('bulk-clear-btn');
    if (c) c.hidden = n === 0;
  }

  function buildToolbar() {
    var status = document.getElementById('member-status');
    if (status && !status.querySelector('[value=temp_locked]')) {
      status.insertAdjacentHTML('beforeend', '<option value="temp_locked">Tạm khóa (nhập sai)</option><option value="never_login">Chưa đăng nhập lần nào</option>');
    }
    if (!A.can('STAFF_MANAGEMENT')) return;
    var wrap = document.getElementById('members-tbody').closest('.overflow-x-auto');
    var bar = document.createElement('div');
    bar.className = 'flex flex-wrap items-center justify-between gap-gutter-sm';
    bar.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">Tích chọn tài khoản để cấp mật khẩu tạm hàng loạt. Mật khẩu chỉ có trong tệp tải về.</p>' +
      '<div class="flex flex-wrap items-center gap-gutter-xs">' +
      '<button type="button" id="bulk-clear-btn" hidden class="' + A.BTN_SM + '">Bỏ chọn</button>' +
      '<button type="button" id="export-list-btn" class="' + A.BTN_SM + '">Xuất danh sách Excel</button>' +
      (A.can('LEADER_MANAGEMENT') ? '<button type="button" id="bulk-passwords-btn" disabled class="' + A.BTN_SM_ACCENT + '">Cấp mật khẩu tạm & xuất Excel</button>' : '') + '</div>';
    wrap.parentElement.insertBefore(bar, wrap);
    bar.addEventListener('click', function (e) {
      var t = e.target.closest('button');
      if (!t) return;
      if (t.id === 'bulk-clear-btn') { state.selected = {}; render(); }
      else if (t.id === 'export-list-btn') A.download(t, '/api/admin/users/export', { mode: 'LIST', role: 'MEMBER' });
      else if (t.id === 'bulk-passwords-btn') {
        var ids = selectedIds();
        ui.confirm('Cấp mật khẩu tạm mới cho ' + ids.length + ' tài khoản?',
          'Mật khẩu cũ hết hiệu lực ngay, họ bị đăng xuất khỏi mọi thiết bị và phải đổi mật khẩu khi đăng nhập lại. Tệp Excel tải về là tài liệu mật: phát riêng từng người rồi xóa tệp.',
          'Cấp & tải Excel').then(function (ok) {
          if (ok) A.download(t, '/api/admin/users/export', { mode: 'NEW_PASSWORDS', ids: ids, confirm: true }).then(function () { state.selected = {}; load(); });
        });
      }
    });
  }

  document.addEventListener('change', function (e) {
    var c = e.target.closest('[data-select]');
    if (c) { state.selected[c.getAttribute('data-select')] = c.checked; toolbar(); }
  });
  document.addEventListener('click', function (e) {
    if (e.target.id === 'members-more') { state.offset += PAGE; A.action(e.target, load(true)); return; }
    var b = e.target.closest('[data-user]');
    if (!b) return;
    var u = state.users.filter(function (x) { return String(x.id) === b.getAttribute('data-user'); })[0];
    if (!u) return;
    var done = function () { load(); }, act = b.getAttribute('data-act');
    if (act === 'edit') U.edit(u, done);
    else if (act === 'reset') U.resetPassword(u, b, done);
    else if (act === 'lock') U.lock(u, b, done);
    else U.detail(u, done);
  });

  var search = document.getElementById('member-search'), t;
  if (search) search.addEventListener('input', function () {
    clearTimeout(t);
    t = setTimeout(function () { state.q = search.value.trim(); load(); }, 300);
  });
  var status = document.getElementById('member-status');
  if (status) status.addEventListener('change', function () { state.status = status.value; load(); });
  var add = document.getElementById('add-member-btn');
  if (add) add.addEventListener('click', function () { U.create('MEMBER', function () { load(); }); });

  A.ready.then(function () {
    if (A.denied) return;
    if (add) add.hidden = !A.can('STAFF_MANAGEMENT');
    buildToolbar();
    ui.load('members-tbody', function () { return load(); });
  });
})();
