/* Dùng chung cho trang Quản lý thành viên và Quản lý Leader: hiển thị trạng thái, các hộp thoại tài khoản */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;

  function statusBadges(u) {
    var out = [];
    if (u.status === 'LOCKED') out.push(A.badge('Đã khóa', 'bad'));
    else if (u.tempLocked) out.push(A.badge('Tạm khóa (nhập sai)', 'warn'));
    else out.push(A.badge('Hoạt động'));
    if (u.mustChangePw) out.push(A.badge('Mật khẩu tạm', 'warn'));
    return '<div class="flex flex-wrap gap-1">' + out.join('') + '</div>' +
      '<span class="block mt-1 font-label text-label-sm text-light-outline">' +
      (u.lastLoginAt ? 'Đăng nhập ' + esc(ui.fmtRelative(u.lastLoginAt)) : 'Chưa đăng nhập lần nào') +
      (u.sessions ? ' • ' + u.sessions + ' thiết bị' : '') + '</span>';
  }

  function manageable(u) {
    return u.role === 'MEMBER' ? A.can('STAFF_MANAGEMENT') : A.can('LEADER_MANAGEMENT');
  }

  var LEADER_SCOPES = ['Quản lý Bài báo & Truyền thông', 'Quản lý Dự án & Nhóm nghiên cứu', 'Quản lý Sự kiện & Tuyển chọn', 'Quản lý Dữ liệu thành viên'];

  function create(role, done) {
    var isLeader = role === 'LEADER';
    ui.modal({
      title: isLeader ? 'Thêm tài khoản Leader' : 'Thêm tài khoản thành viên',
      description: 'Để trống mật khẩu thì hệ thống tạo mật khẩu tạm để bạn gửi cho người dùng. Họ phải đổi khi đăng nhập lần đầu.',
      submitLabel: 'Tạo tài khoản',
      fields: [
        { name: 'fullName', label: 'Họ và tên', required: true },
        { name: 'username', label: 'Tên đăng nhập', required: true, placeholder: 'vd: minhquan_bk', hint: '3–30 ký tự: chữ thường không dấu, số, _ hoặc .' },
        { name: 'email', label: 'Email', type: 'email', required: true },
        { name: 'school', label: 'Trường' },
        { name: 'major', label: 'Ngành / Lĩnh vực' }
      ].concat(isLeader ? [
        { name: 'title', label: 'Chức danh', placeholder: 'vd: Trưởng ban Truyền thông' },
        { name: 'permissions', label: 'Phạm vi quản lý', type: 'select', options: LEADER_SCOPES }
      ] : []).concat([
        { name: 'password', label: 'Tự đặt mật khẩu (không bắt buộc)', type: 'password', hint: 'Ít nhất 8 ký tự, có cả chữ và số' }
      ]),
      onSubmit: function (v) {
        v.role = role;
        v.username = v.username.toLowerCase();
        if (!v.password) delete v.password;
        return api.post('/api/admin/users', v).then(function (r) {
          done();
          if (r.tempPassword) setTimeout(function () { ui.showSecret('Đã tạo tài khoản @' + r.user.username, 'Mật khẩu tạm thời', r.tempPassword); }, 50);
          else ui.toast('Đã tạo tài khoản @' + r.user.username);
        });
      }
    });
  }

  function edit(u, done) {
    ui.modal({
      title: 'Sửa tài khoản @' + u.username, submitLabel: 'Lưu thay đổi',
      description: 'Đổi tên đăng nhập sẽ đăng xuất người dùng khỏi mọi thiết bị.',
      fields: [
        { name: 'fullName', label: 'Họ và tên', required: true, value: u.fullName },
        { name: 'username', label: 'Tên đăng nhập', required: true, value: u.username },
        { name: 'email', label: 'Email', type: 'email', required: true, value: u.email },
        { name: 'school', label: 'Trường', value: u.school },
        { name: 'major', label: 'Ngành / Lĩnh vực', value: u.major },
        { name: 'title', label: 'Chức danh', value: u.title },
        { name: 'avatarUrl', label: 'Đường dẫn ảnh đại diện', value: u.avatarUrl, placeholder: 'https://…' }
      ],
      onSubmit: function (v) {
        return api.put('/api/admin/users/' + u.id, v).then(function () { ui.toast('Đã lưu thông tin'); done(); });
      }
    });
  }

  function setPassword(u, done) {
    ui.modal({
      title: 'Đặt mật khẩu cho @' + u.username, submitLabel: 'Đặt mật khẩu',
      description: 'Dùng khi người dùng cần một mật khẩu cụ thể. Họ bị đăng xuất khỏi mọi thiết bị.',
      fields: [
        { name: 'newPassword', label: 'Mật khẩu mới', type: 'password', required: true, hint: 'Ít nhất 8 ký tự, có cả chữ và số, không chứa tên đăng nhập' },
        { name: 'confirm', label: 'Nhập lại', type: 'password', required: true },
        { name: 'requireChange', label: 'Bắt đổi mật khẩu ở lần đăng nhập tới', type: 'checkbox', value: true }
      ],
      onSubmit: function (v) {
        if (v.newPassword !== v.confirm) return Promise.reject(new Error('Mật khẩu nhập lại không khớp'));
        return api.post('/api/admin/users/' + u.id + '/set-password', { newPassword: v.newPassword, requireChange: v.requireChange })
          .then(function () { ui.toast('Đã đặt mật khẩu mới'); done(); });
      }
    });
  }

  function permissions(u, done) {
    ui.modal({
      title: (u.role === 'LEADER' ? 'Phân quyền cho ' : 'Nâng lên Leader: ') + u.fullName, submitLabel: 'Lưu phân quyền',
      description: u.role === 'LEADER' ? '' : 'Tài khoản sẽ được vào trang quản trị với quyền Leader và phải đăng nhập lại.',
      fields: [
        { name: 'title', label: 'Chức danh', value: u.title, placeholder: 'vd: Phụ trách Dự án' },
        { name: 'permissions', label: 'Phạm vi quản lý', value: u.permissions, required: true, type: 'select',
          options: LEADER_SCOPES.concat([u.permissions]).filter(function (x, i, a) { return x && a.indexOf(x) === i; }) }
      ],
      onSubmit: function (v) {
        return api.post('/api/admin/users/' + u.id + '/promote', v).then(function () { ui.toast('Đã cập nhật quyền Leader'); done(); });
      }
    });
  }

  function resetPassword(u, btn, done) {
    ui.confirm((u.role === 'LEADER' ? 'Xuất mật khẩu mới cho Leader @' : 'Cấp mật khẩu mới cho @') + u.username + '?',
      'Mật khẩu cũ không dùng được nữa và người dùng bị đăng xuất khỏi mọi thiết bị.', 'Cấp mật khẩu').then(function (ok) {
      if (!ok) return;
      A.action(btn, api.post('/api/admin/users/' + u.id + '/reset-password')).then(function (r) {
        ui.showSecret('Mật khẩu mới cho @' + r.username, 'Mật khẩu tạm thời', r.tempPassword, r.message);
        done();
      });
    });
  }

  function lock(u, btn, done) {
    if (u.status === 'LOCKED') { A.action(btn, api.post('/api/admin/users/' + u.id + '/unlock'), 'Đã mở khóa tài khoản').then(done); return; }
    ui.confirm('Khóa tài khoản @' + u.username + '?', 'Người dùng bị đăng xuất ngay và không đăng nhập được cho tới khi mở khóa.', 'Khóa').then(function (ok) {
      if (ok) A.action(btn, api.post('/api/admin/users/' + u.id + '/lock'), 'Đã khóa tài khoản').then(done);
    });
  }

  function remove(u, done) {
    ui.confirm('Xóa tài khoản @' + u.username + '?', 'Thao tác này không thể hoàn tác. Bài báo, nhật ký của người này vẫn được giữ.', 'Xóa tài khoản').then(function (ok) {
      if (ok) A.action(null, api.del('/api/admin/users/' + u.id), 'Đã xóa tài khoản').then(done);
    });
  }

  /** Chi tiết tài khoản + thao tác ít dùng. */
  function detail(u, done) {
    api.get('/api/admin/users/' + u.id).then(function (d) {
      var x = d.user, can = manageable(x);
      var row = function (k, v) { return '<div class="flex justify-between gap-gutter-md py-1.5 border-b border-light-outline-variant"><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(k) + '</span><span class="font-body text-body-sm text-light-on-surface text-right">' + v + '</span></div>'; };
      var info = '<div class="flex flex-col">' +
        row('Vai trò', esc(A.ROLE_LABEL[x.role] || x.role) + (x.title ? ' • ' + esc(x.title) : '')) +
        row('Email', esc(x.email)) +
        row('Trường / Ngành', esc([x.school, x.major].filter(Boolean).join(' • ') || '—')) +
        row('Trạng thái', statusBadges(x)) +
        row('Đổi mật khẩu gần nhất', esc(x.passwordChangedAt ? ui.fmtRelative(x.passwordChangedAt) : '—')) +
        row('Tạo lúc', esc(ui.fmtDate(x.createdAt))) + '</div>';
      var btn = function (act, label, cls) { return '<button type="button" data-detail-act="' + act + '" class="' + (cls || A.BTN_SM) + '">' + esc(label) + '</button>'; };
      var acts = can ? '<div class="flex flex-wrap gap-gutter-xs">' +
        btn('setpw', 'Đặt mật khẩu cụ thể') +
        (x.tempLocked ? btn('clear', 'Gỡ tạm khóa đăng nhập', A.BTN_SM_ACCENT) : '') +
        btn('logoutall', 'Đăng xuất mọi thiết bị' + (x.sessions ? ' (' + x.sessions + ')' : '')) +
        (x.totpEnabled ? btn('reset2fa', 'Tắt xác thực 2 lớp (mất điện thoại)') : '') +
        (x.role === 'MEMBER' && A.can('LEADER_MANAGEMENT') ? btn('promote', 'Nâng lên Leader', A.BTN_SM_ACCENT) : '') +
        (x.id !== A.user.id ? btn('delete', 'Xóa tài khoản', A.BTN_SM_DANGER) : '') + '</div>' : '';
      var logs = (x.recentLogs || []).length ? '<ul class="flex flex-col gap-1 max-h-48 overflow-y-auto">' + x.recentLogs.map(function (l) {
        return '<li class="font-body text-body-sm text-light-on-surface-variant"><span class="font-label text-label-sm text-light-outline">' + esc(ui.fmtRelative(l.createdAt)) + '</span> — ' + esc(l.detail) + '</li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có hoạt động.</p>';
      var m = ui.modal({ title: x.fullName + ' (@' + x.username + ')', cancelLabel: 'Đóng', html: info + acts + '<h3 class="font-title text-title-md text-light-on-surface">Hoạt động gần đây</h3>' + logs });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-detail-act]');
        if (!b) return;
        var act = b.getAttribute('data-detail-act'), path = '/api/admin/users/' + x.id;
        if (act === 'setpw') { m.close(); setPassword(x, done); }
        else if (act === 'promote') { m.close(); permissions(x, done); }
        else if (act === 'clear') A.action(b, api.post(path + '/clear-lockout'), 'Đã gỡ tạm khóa').then(function () { m.close(); done(); });
        else if (act === 'logoutall') A.action(b, api.post(path + '/logout-all'), function (r) { return 'Đã đăng xuất khỏi ' + r.sessions + ' thiết bị'; }).then(function () { m.close(); done(); });
        else if (act === 'delete') { m.close(); remove(x, done); }
        else if (act === 'reset2fa') ui.confirm('Tắt xác thực 2 lớp của ' + x.fullName + '?', 'Chỉ làm khi đã xác minh đúng người (gọi điện, gặp trực tiếp). Người dùng nên bật lại ngay sau khi đăng nhập.', 'Tắt').then(function (ok) {
          if (ok) A.action(b, api.post(path + '/2fa/reset', {}), 'Đã tắt xác thực 2 lớp').then(function () { m.close(); done(); });
        });
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  MMC.accounts = {
    statusBadges: statusBadges, manageable: manageable, create: create, edit: edit, setPassword: setPassword,
    permissions: permissions, resetPassword: resetPassword, lock: lock, remove: remove, detail: detail
  };
})();
