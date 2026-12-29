/* Admin: Thành viên & Leader (theo trang Tài khoản của HHT Tuyển sinh) */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var PAGE = 20;
  var state = { q: '', status: 'all', offset: 0, total: 0, users: [], selected: {} };
  var leaders = [];

  // ---------------- Duyệt đề xuất bổ nhiệm Leader ----------------
  function loadNominations() {
    return api.get('/api/admin/nominations').then(function (d) {
      var list = d.nominations;
      document.getElementById('nominations-count').textContent = list.length + ' hồ sơ chờ duyệt';
      var canApprove = A.can('NOMINATION_APPROVE');
      ui.renderInto('nominations-list', list.length ? list.map(function (n) {
        return '<article class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(n.nomineeName) + (n.nomineeSchool ? ' • ' + esc(n.nomineeSchool) : '') + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">Người đề xuất: ' + esc(n.proposerName || '—') + ' • Vị trí: ' + esc(n.position) + '</span>' +
          '<span class="font-label text-label-sm text-light-outline">' + esc(ui.fmtRelative(n.createdAt)) + (n.nomineeUserId ? '' : ' • Chưa có tài khoản') + '</span></div>' +
          (canApprove ? '<div class="flex items-center gap-gutter-sm">' +
            '<button type="button" data-nom="' + n.id + '" data-act="approve" class="' + A.BTN_MD_PRIMARY + '"><span data-design-text-token="label-sm">Duyệt bổ nhiệm</span></button>' +
            '<button type="button" data-nom="' + n.id + '" data-act="reject" class="' + A.BTN_MD_SECONDARY + '"><span data-design-text-token="label-sm">Từ chối</span></button></div>'
            : '<span class="font-label text-label-sm text-light-on-surface-variant">Đang chờ Admin duyệt</span>') +
          '</article>';
      }).join('') : '<p class="md:col-span-2 font-body text-body-sm text-light-on-surface-variant">Không có đề xuất nào đang chờ duyệt.</p>');
    });
  }

  // ---------------- Trạng thái tài khoản ----------------
  function badge(text, tone) {
    var cls = tone === 'bad' ? 'bg-light-surface-variant text-light-primary' : tone === 'warn' ? 'bg-light-surface-container-high text-light-on-surface' : 'bg-light-surface-container-low text-light-secondary';
    return '<span class="inline-flex px-2 py-0.5 rounded-sm border border-light-outline-variant font-label text-label-sm whitespace-nowrap ' + cls + '">' + esc(text) + '</span>';
  }
  function statusBadges(u) {
    var out = [];
    if (u.status === 'LOCKED') out.push(badge('Đã khóa', 'bad'));
    else if (u.tempLocked) out.push(badge('Tạm khóa (nhập sai)', 'warn'));
    else out.push(badge('Hoạt động'));
    if (u.mustChangePw) out.push(badge('Mật khẩu tạm', 'warn'));
    return '<div class="flex flex-wrap gap-1">' + out.join('') + '</div>' +
      '<span class="block mt-1 font-label text-label-sm text-light-outline">' +
      (u.lastLoginAt ? 'Đăng nhập ' + esc(ui.fmtRelative(u.lastLoginAt)) : 'Chưa đăng nhập lần nào') +
      (u.sessions ? ' • ' + u.sessions + ' thiết bị' : '') + '</span>';
  }

  function manageable(u) {
    return u.role === 'MEMBER' ? A.can('STAFF_MANAGEMENT') : A.can('LEADER_MANAGEMENT');
  }

  // ---------------- Quản lý thành viên ----------------
  function memberRow(u) {
    var can = manageable(u);
    var actions = can
      ? '<button type="button" data-user="' + u.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="reset" class="' + A.BTN_SM + '">Cấp mật khẩu</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="' + (u.status === 'LOCKED' ? 'unlock' : 'lock') + '" class="' + A.BTN_SM + '">' + (u.status === 'LOCKED' ? 'Mở khóa' : 'Khóa') + '</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="more" aria-label="Thao tác khác với @' + esc(u.username) + '" class="' + A.BTN_SM + '">Thêm…</button>'
      : '<button type="button" data-user="' + u.id + '" data-act="detail" class="' + A.BTN_SM + '">Xem</button>';
    var study = [u.school, u.major].filter(Boolean).join(' • ') || '—';
    var check = can ? '<input type="checkbox" data-select="' + u.id + '"' + (state.selected[u.id] ? ' checked' : '') + ' aria-label="Chọn @' + esc(u.username) + '" class="w-4 h-4 rounded-sm border-light-outline text-light-primary focus:ring-light-primary">' : '';
    return '<tr class="member-row">' +
      '<td class="py-3 pr-gutter-md"><div class="flex items-start gap-gutter-sm">' + check +
      '<div class="flex flex-col"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(u.fullName) + '</span>' +
      '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant">@' + esc(u.username) + '</span></div></div></td>' +
      '<td class="py-3 px-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(study) + '<span class="block font-label text-label-sm text-light-outline">' + esc(u.email) + '</span></td>' +
      '<td class="py-3 px-gutter-md">' + statusBadges(u) + '</td>' +
      '<td class="py-3 pl-gutter-md"><div class="flex flex-wrap items-center justify-end gap-gutter-xs">' + actions + '</div></td></tr>';
  }

  function renderMembers() {
    var tb = document.getElementById('members-tbody');
    var rows = state.users.length ? state.users.map(memberRow).join('')
      : '<tr><td colspan="4" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Không tìm thấy thành viên phù hợp.</td></tr>';
    if (state.users.length < state.total) {
      rows += '<tr><td colspan="4" class="py-3 text-center"><button type="button" id="members-more" class="' + A.BTN_SM + '">Xem thêm (' + (state.total - state.users.length) + ')</button></td></tr>';
    }
    tb.innerHTML = rows;
    updateToolbar();
  }

  function loadMembers(append) {
    if (!append) state.offset = 0;
    var qs = '?role=MEMBER&status=' + state.status + '&limit=' + PAGE + '&offset=' + state.offset + (state.q ? '&q=' + encodeURIComponent(state.q) : '');
    return api.get('/api/admin/users' + qs).then(function (d) {
      state.total = d.total;
      state.users = append ? state.users.concat(d.users) : d.users;
      renderMembers();
    });
  }

  // ---------------- Quản lý Leader ----------------
  function leaderRow(u) {
    var actions = A.can('LEADER_MANAGEMENT')
      ? '<button type="button" data-user="' + u.id + '" data-act="permissions" class="' + A.BTN_SM_ACCENT + '">Phân quyền</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="demote" class="' + A.BTN_SM + '">Hạ quyền</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="reset" class="' + A.BTN_SM + '">Xuất mật khẩu mới</button>' +
        '<button type="button" data-user="' + u.id + '" data-act="more" aria-label="Thao tác khác với @' + esc(u.username) + '" class="' + A.BTN_SM + '">Thêm…</button>'
      : '<button type="button" data-user="' + u.id + '" data-act="detail" class="' + A.BTN_SM + '">Xem</button>';
    return '<tr>' +
      '<td class="py-3 pr-gutter-md"><div class="flex items-center gap-gutter-sm">' + ui.avatar(u.avatarUrl, u.fullName, 'w-9 h-9 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<div class="flex flex-col"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(u.fullName) + '</span>' +
      '<span data-design-text-token="label-sm" class="font-label text-label-sm text-light-on-surface-variant">' + esc(u.title || '@' + u.username) + '</span>' +
      '<div class="mt-1">' + statusBadges(u) + '</div></div></div></td>' +
      '<td class="py-3 px-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(u.permissions || 'Chưa phân quyền cụ thể') + '</td>' +
      '<td class="py-3 pl-gutter-md"><div class="flex flex-wrap items-center justify-end gap-gutter-xs">' + actions + '</div></td></tr>';
  }

  function loadLeaders() {
    return api.get('/api/admin/leaders').then(function (d) {
      leaders = d.leaders;
      document.getElementById('leaders-tbody').innerHTML = leaders.length ? leaders.map(leaderRow).join('')
        : '<tr><td colspan="3" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Chưa có Leader nào.</td></tr>';
    });
  }

  function findUser(id) {
    id = Number(id);
    return state.users.concat(leaders).filter(function (u) { return u.id === id; })[0];
  }

  function reloadAll() {
    return Promise.all([loadMembers(), loadLeaders(), loadNominations()]);
  }

  // ---------------- Thanh công cụ: lọc thêm, xuất Excel, cấp mật khẩu hàng loạt ----------------
  function selectedIds() {
    return Object.keys(state.selected).filter(function (k) { return state.selected[k]; }).map(Number);
  }

  function updateToolbar() {
    var n = selectedIds().length;
    var b = document.getElementById('bulk-passwords-btn');
    if (b) {
      b.disabled = n === 0;
      b.textContent = n ? 'Cấp mật khẩu tạm & xuất Excel (' + n + ')' : 'Cấp mật khẩu tạm & xuất Excel';
    }
    var c = document.getElementById('bulk-clear-btn');
    if (c) c.hidden = n === 0;
  }

  function buildToolbar() {
    var status = document.getElementById('member-status');
    if (status && !status.querySelector('[value=temp_locked]')) {
      status.insertAdjacentHTML('beforeend', '<option value="temp_locked">Tạm khóa (nhập sai)</option><option value="never_login">Chưa đăng nhập lần nào</option>');
    }
    var section = document.getElementById('members-tbody');
    if (!section) return;
    var wrap = section.closest('section').querySelector('.overflow-x-auto');
    if (!A.can('STAFF_MANAGEMENT') || document.getElementById('member-toolbar')) return;
    var bar = document.createElement('div');
    bar.id = 'member-toolbar';
    bar.className = 'flex flex-wrap items-center justify-between gap-gutter-sm';
    bar.innerHTML =
      '<p class="font-body text-body-sm text-light-on-surface-variant">Tích chọn tài khoản để cấp mật khẩu tạm hàng loạt. Mật khẩu chỉ có trong tệp tải về.</p>' +
      '<div class="flex flex-wrap items-center gap-gutter-xs">' +
      '<button type="button" id="bulk-clear-btn" hidden class="' + A.BTN_SM + '">Bỏ chọn</button>' +
      '<button type="button" id="export-list-btn" class="' + A.BTN_SM + '"><span class="material-symbols-outlined text-[14px] align-middle" aria-hidden="true">download</span> Xuất danh sách Excel</button>' +
      (A.can('LEADER_MANAGEMENT') ? '<button type="button" id="bulk-passwords-btn" disabled class="' + A.BTN_SM_ACCENT + '">Cấp mật khẩu tạm & xuất Excel</button>' : '') +
      '</div>';
    wrap.parentElement.insertBefore(bar, wrap);
    bar.addEventListener('click', function (e) {
      var t = e.target.closest('button');
      if (!t) return;
      if (t.id === 'bulk-clear-btn') { state.selected = {}; renderMembers(); }
      else if (t.id === 'export-list-btn') A.download(t, '/api/admin/users/export', { mode: 'LIST', role: 'all' });
      else if (t.id === 'bulk-passwords-btn') bulkPasswords(t);
    });
  }

  function bulkPasswords(btn) {
    var ids = selectedIds();
    if (!ids.length) return;
    ui.confirm('Cấp mật khẩu tạm mới cho ' + ids.length + ' tài khoản?',
      'Mật khẩu cũ của họ hết hiệu lực ngay, họ bị đăng xuất khỏi mọi thiết bị và phải đổi mật khẩu khi đăng nhập lại. Tệp Excel tải về là tài liệu mật: phát riêng từng người rồi xóa tệp.',
      'Cấp & tải Excel').then(function (ok) {
      if (!ok) return;
      A.download(btn, '/api/admin/users/export', { mode: 'NEW_PASSWORDS', ids: ids, confirm: true }).then(function () {
        state.selected = {};
        reloadAll();
      });
    });
  }

  // ---------------- hộp thoại ----------------
  function accountModal(role) {
    var isLeader = role === 'LEADER';
    ui.modal({
      title: isLeader ? 'Thêm tài khoản Leader' : 'Thêm tài khoản thành viên',
      description: 'Để trống mật khẩu thì hệ thống tạo mật khẩu tạm để bạn gửi cho người dùng. Họ sẽ phải đổi khi đăng nhập lần đầu.',
      submitLabel: 'Tạo tài khoản',
      fields: [
        { name: 'fullName', label: 'Họ và tên', required: true },
        { name: 'username', label: 'Tên đăng nhập', required: true, placeholder: 'vd: minhquan_bk', hint: '3–30 ký tự: chữ thường không dấu, số, _ hoặc .' },
        { name: 'email', label: 'Email', type: 'email', required: true },
        { name: 'school', label: 'Trường' },
        { name: 'major', label: 'Ngành / Lĩnh vực' }
      ].concat(isLeader ? [
        { name: 'title', label: 'Chức danh', placeholder: 'vd: Trưởng ban Truyền thông' },
        { name: 'permissions', label: 'Quyền quản lý', placeholder: 'vd: Quản lý Bài báo & Truyền thông' }
      ] : []).concat([
        { name: 'password', label: 'Tự đặt mật khẩu (không bắt buộc)', type: 'password', hint: 'Ít nhất 8 ký tự, có cả chữ và số' }
      ]),
      onSubmit: function (v) {
        v.role = role;
        v.username = v.username.toLowerCase();
        if (!v.password) delete v.password;
        return api.post('/api/admin/users', v).then(function (r) {
          reloadAll();
          if (r.tempPassword) setTimeout(function () { ui.showSecret('Đã tạo tài khoản @' + r.user.username, 'Mật khẩu tạm thời', r.tempPassword); }, 50);
          else ui.toast('Đã tạo tài khoản @' + r.user.username);
        });
      }
    });
  }

  function editModal(u) {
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
        return api.put('/api/admin/users/' + u.id, v).then(function () { ui.toast('Đã lưu thông tin'); reloadAll(); });
      }
    });
  }

  function setPasswordModal(u) {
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
          .then(function () { ui.toast('Đã đặt mật khẩu mới'); reloadAll(); });
      }
    });
  }

  function permissionsModal(u) {
    ui.modal({
      title: (u.role === 'LEADER' ? 'Phân quyền cho ' : 'Nâng lên Leader: ') + u.fullName, submitLabel: 'Lưu phân quyền',
      description: u.role === 'LEADER' ? '' : 'Tài khoản sẽ được vào trang quản trị với quyền Leader và phải đăng nhập lại.',
      fields: [
        { name: 'title', label: 'Chức danh', value: u.title, placeholder: 'vd: Phụ trách Dự án' },
        { name: 'permissions', label: 'Phạm vi quản lý', value: u.permissions, required: true,
          type: 'select', options: ['Quản lý Bài báo & Truyền thông', 'Quản lý Dự án & Nhóm nghiên cứu', 'Quản lý Sự kiện & Tuyển chọn', 'Quản lý Dữ liệu thành viên', u.permissions].filter(function (x, i, a) { return x && a.indexOf(x) === i; }) }
      ],
      onSubmit: function (v) {
        return api.post('/api/admin/users/' + u.id + '/promote', v).then(function () { ui.toast('Đã cập nhật quyền Leader'); reloadAll(); });
      }
    });
  }

  function nominateModal() {
    ui.modal({
      title: 'Đề xuất bổ nhiệm Leader', submitLabel: 'Gửi đề xuất',
      fields: [
        { name: 'nomineeName', label: 'Họ tên người được đề xuất', required: true },
        { name: 'nomineeSchool', label: 'Trường' },
        { name: 'position', label: 'Vị trí đề xuất', required: true, placeholder: 'vd: Leader nhóm Dữ liệu' }
      ],
      onSubmit: function (v) {
        return api.post('/api/leader/nominations', v).then(function () { ui.toast('Đã gửi đề xuất tới Admin'); loadNominations(); });
      }
    });
  }

  /** Chi tiết + thao tác ít dùng (như trang chi tiết tài khoản của HHT Tuyển sinh). */
  function detailModal(u) {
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
        (x.role === 'MEMBER' && A.can('LEADER_MANAGEMENT') ? btn('promote', 'Nâng lên Leader', A.BTN_SM_ACCENT) : '') +
        (x.id !== A.user.id ? btn('delete', 'Xóa tài khoản', A.BTN_SM_DANGER) : '') + '</div>' : '';
      var logs = (x.recentLogs || []).length ? '<ul class="flex flex-col gap-1 max-h-48 overflow-y-auto">' + x.recentLogs.map(function (l) {
        return '<li class="font-body text-body-sm text-light-on-surface-variant"><span class="font-label text-label-sm text-light-outline">' + esc(ui.fmtRelative(l.createdAt)) + '</span> — ' + esc(l.detail) + '</li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có hoạt động.</p>';
      var m = ui.modal({
        title: x.fullName + ' (@' + x.username + ')', cancelLabel: 'Đóng',
        html: info + acts + '<h3 class="font-title text-title-md text-light-on-surface">Hoạt động gần đây</h3>' + logs
      });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-detail-act]');
        if (!b) return;
        var act = b.getAttribute('data-detail-act');
        var path = '/api/admin/users/' + x.id;
        if (act === 'setpw') { m.close(); setPasswordModal(x); }
        else if (act === 'promote') { m.close(); permissionsModal(x); }
        else if (act === 'clear') A.action(b, api.post(path + '/clear-lockout'), 'Đã gỡ tạm khóa').then(function () { m.close(); reloadAll(); });
        else if (act === 'logoutall') A.action(b, api.post(path + '/logout-all'), function (r) { return 'Đã đăng xuất khỏi ' + r.sessions + ' thiết bị'; }).then(function () { m.close(); reloadAll(); });
        else if (act === 'delete') {
          m.close();
          ui.confirm('Xóa tài khoản @' + x.username + '?', 'Thao tác này không thể hoàn tác. Bài báo, nhật ký của người này vẫn được giữ.', 'Xóa tài khoản').then(function (ok) {
            if (ok) A.action(null, api.del(path), 'Đã xóa tài khoản').then(reloadAll);
          });
        }
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  // ---------------- sự kiện ----------------
  document.addEventListener('change', function (e) {
    var c = e.target.closest('[data-select]');
    if (!c) return;
    state.selected[c.getAttribute('data-select')] = c.checked;
    updateToolbar();
  });

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-nom]');
    if (b) {
      var approve = b.getAttribute('data-act') === 'approve';
      A.action(b, api.post('/api/admin/nominations/' + b.getAttribute('data-nom') + '/' + (approve ? 'approve' : 'reject')),
        function (r) { return r.message || (approve ? 'Đã duyệt bổ nhiệm' : 'Đã từ chối đề xuất'); }).then(reloadAll);
      return;
    }
    if (e.target.id === 'members-more') {
      state.offset += PAGE;
      A.action(e.target, loadMembers(true));
      return;
    }
    var ub = e.target.closest('[data-user]');
    if (!ub) return;
    var u = findUser(ub.getAttribute('data-user'));
    if (!u) return;
    var act = ub.getAttribute('data-act');
    var path = '/api/admin/users/' + u.id;
    if (act === 'edit') editModal(u);
    else if (act === 'detail' || act === 'more') detailModal(u);
    else if (act === 'permissions') permissionsModal(u);
    else if (act === 'reset') {
      ui.confirm((u.role === 'LEADER' ? 'Xuất mật khẩu mới cho Leader @' : 'Cấp mật khẩu mới cho @') + u.username + '?',
        'Mật khẩu cũ không dùng được nữa và người dùng bị đăng xuất khỏi mọi thiết bị.', 'Cấp mật khẩu').then(function (ok) {
        if (!ok) return;
        A.action(ub, api.post(path + '/reset-password')).then(function (r) {
          ui.showSecret('Mật khẩu mới cho @' + r.username, 'Mật khẩu tạm thời', r.tempPassword, r.message);
          reloadAll();
        });
      });
    } else if (act === 'lock') {
      ui.confirm('Khóa tài khoản @' + u.username + '?', 'Người dùng bị đăng xuất ngay và không đăng nhập được cho tới khi mở khóa.', 'Khóa').then(function (ok) {
        if (ok) A.action(ub, api.post(path + '/lock'), 'Đã khóa tài khoản').then(reloadAll);
      });
    } else if (act === 'unlock') {
      A.action(ub, api.post(path + '/unlock'), 'Đã mở khóa tài khoản').then(reloadAll);
    } else if (act === 'demote') {
      ui.confirm('Hạ quyền ' + u.fullName + '?', 'Tài khoản sẽ trở về vai trò thành viên và phải đăng nhập lại.', 'Hạ quyền').then(function (ok) {
        if (ok) A.action(ub, api.post(path + '/demote'), 'Đã hạ quyền về thành viên').then(reloadAll);
      });
    }
  });

  var search = document.getElementById('member-search');
  var t;
  if (search) search.addEventListener('input', function () {
    clearTimeout(t);
    t = setTimeout(function () { state.q = search.value.trim(); loadMembers(); }, 300);
  });
  var status = document.getElementById('member-status');
  if (status) status.addEventListener('change', function () { state.status = status.value; loadMembers(); });

  var addMember = document.getElementById('add-member-btn');
  if (addMember) addMember.addEventListener('click', function () { accountModal('MEMBER'); });
  var addLeader = document.getElementById('add-leader-btn');
  if (addLeader) addLeader.addEventListener('click', function () { accountModal('LEADER'); });

  A.ready.then(function () {
    if (addMember && !A.can('STAFF_MANAGEMENT')) addMember.hidden = true;
    if (addLeader && !A.can('LEADER_MANAGEMENT')) addLeader.hidden = true;
    buildToolbar();
    if (A.can('NOMINATION_PROPOSE') && !A.can('NOMINATION_APPROVE')) {
      // Leader được gửi đề xuất bổ nhiệm
      var head = document.getElementById('nominations-count');
      if (head) {
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = A.BTN_MD_PRIMARY;
        btn.textContent = 'Đề xuất bổ nhiệm';
        btn.addEventListener('click', nominateModal);
        head.parentElement.appendChild(btn);
      }
    }
    ui.load('nominations-list', loadNominations);
    ui.load('members-tbody', function () { return loadMembers(); });
    ui.load('leaders-tbody', loadLeaders);
  });
})();
