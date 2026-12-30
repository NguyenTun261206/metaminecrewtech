/* Admin › Quản lý Leader: phân quyền, hạ quyền, sửa, xuất mật khẩu mới cho Leader quên mật khẩu */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin, U = MMC.accounts;
  var leaders = [];

  function row(u) {
    var actions = A.can('LEADER_MANAGEMENT')
      ? '<button type="button" data-user="' + u.id + '" data-act="permissions" class="' + A.BTN_SM_ACCENT + '">Phân quyền</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="fineperms" class="' + A.BTN_SM + '">Quyền chi tiết</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="demote" class="' + A.BTN_SM + '">Hạ quyền</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="reset" class="' + A.BTN_SM + '">Xuất mật khẩu mới</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="lock" class="' + A.BTN_SM + '">' + (u.status === 'LOCKED' ? 'Mở khóa' : 'Khóa') + '</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="detail" class="' + A.BTN_SM + '">Thêm…</button>'
      : '<button type="button" data-user="' + u.id + '" data-act="detail" class="' + A.BTN_SM + '">Xem</button>';
    return '<tr><td class="py-3 pr-gutter-md"><div class="flex items-start gap-gutter-sm">' + ui.avatar(u.avatarUrl, u.fullName, 'w-9 h-9 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<div class="flex flex-col"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(u.fullName) + '</span>' +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">' + esc(u.title || '@' + u.username) + '</span>' +
      '<div class="mt-1">' + U.statusBadges(u) + '</div></div></div></td>' +
      '<td class="py-3 px-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(u.permissions || 'Chưa phân quyền cụ thể') + '</td>' +
      '<td class="py-3 pl-gutter-md"><div class="flex flex-wrap items-center justify-end gap-gutter-xs">' + actions + '</div></td></tr>';
  }

  function load() {
    return api.get('/api/admin/leaders').then(function (d) {
      leaders = d.leaders;
      document.getElementById('leaders-tbody').innerHTML = leaders.length ? leaders.map(row).join('')
        : '<tr><td colspan="3" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Chưa có Leader nào. Bấm "Thêm tài khoản Leader" hoặc nâng một thành viên lên Leader.</td></tr>';
    });
  }

  // Phân quyền Leader chi tiết: bật/tắt từng chức năng cho từng Leader
  function finePerms(u, done) {
    api.get('/api/admin/leaders/' + u.id + '/permissions').then(function (d) {
      ui.modal({
        title: 'Quyền chi tiết: ' + d.user.fullName, submitLabel: 'Lưu quyền',
        description: 'Bỏ chọn chức năng Leader này không được dùng. Menu và nút tương ứng tự ẩn; máy chủ cũng chặn. Leader nhận thông báo khi bạn thay đổi.',
        html: '<div class="flex flex-col gap-1 max-h-[55vh] overflow-y-auto">' + d.groups.map(function (g) {
          return '<label class="flex items-center gap-gutter-sm px-gutter-sm py-2 rounded hover:bg-light-surface-container-low font-body text-body-md text-light-on-surface">' +
            '<input type="checkbox" data-perm-key="' + esc(g.key) + '" class="w-5 h-5 rounded-sm border-light-outline text-light-primary focus:ring-light-primary"' + (g.on ? ' checked' : '') + '>' + esc(g.label) + '</label>';
        }).join('') + '</div>',
        onSubmit: function (v, form) {
          var denied = [];
          form.querySelectorAll('[data-perm-key]').forEach(function (c) { if (!c.checked) denied.push(c.getAttribute('data-perm-key')); });
          return api.put('/api/admin/leaders/' + u.id + '/permissions', { denied: denied }).then(function () { ui.toast('Đã lưu quyền chi tiết cho ' + d.user.fullName); done(); });
        }
      });
    }, function (er) { ui.toast(er.message, 'error'); });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-user]');
    if (!b) return;
    var u = leaders.filter(function (x) { return String(x.id) === b.getAttribute('data-user'); })[0];
    if (!u) return;
    var act = b.getAttribute('data-act'), done = function () { load(); };
    if (act === 'permissions') U.permissions(u, done);
    else if (act === 'fineperms') finePerms(u, done);
    else if (act === 'edit') U.edit(u, done);
    else if (act === 'reset') U.resetPassword(u, b, done);
    else if (act === 'lock') U.lock(u, b, done);
    else if (act === 'demote') {
      ui.confirm('Hạ quyền ' + u.fullName + '?', 'Tài khoản trở về vai trò thành viên và phải đăng nhập lại.', 'Hạ quyền').then(function (ok) {
        if (ok) A.action(b, api.post('/api/admin/users/' + u.id + '/demote'), 'Đã hạ quyền về thành viên').then(done);
      });
    } else U.detail(u, done);
  });

  var add = document.getElementById('add-leader-btn');
  if (add) add.addEventListener('click', function () { U.create('LEADER', function () { load(); }); });

  A.ready.then(function () {
    if (A.denied) return;
    if (add) add.hidden = !A.can('LEADER_MANAGEMENT');
    var exp = document.createElement('button');
    exp.type = 'button';
    exp.className = A.BTN_SM;
    exp.textContent = 'Xuất danh sách Leader (Excel)';
    exp.hidden = !A.can('STAFF_MANAGEMENT');
    exp.addEventListener('click', function () { A.download(exp, '/api/admin/users/export', { mode: 'LIST', role: 'LEADER' }); });
    if (add) add.parentElement.insertBefore(exp, add);
    ui.load('leaders-tbody', load);
  });
})();
