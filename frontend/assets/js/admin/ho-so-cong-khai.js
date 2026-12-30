/* Admin › Hồ sơ công khai: duyệt bản thành viên tự sửa; thêm, sửa, ẩn/hiện, sắp xếp, xóa hồ sơ trên trang Giới thiệu */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var profiles = [], requests = [], reqStatus = 'PENDING';
  var LABEL = { fullName: 'Họ tên', position: 'Vai trò', shortBio: 'Giới thiệu ngắn', field: 'Lĩnh vực', major: 'Chuyên ngành', school: 'Trường', yearLabel: 'Năm học',
    email: 'Email', contactExtra: 'Liên hệ khác', avatarUrl: 'Ảnh', experiences: 'Kinh nghiệm', achievements: 'Thành tích', certificates: 'Chứng chỉ' };

  function show(v) { return Array.isArray(v) ? v.join(' • ') : (v == null ? '' : String(v)); }

  // ---------------- Hồ sơ chờ duyệt ----------------
  function loadRequests() {
    return api.get('/api/admin/profile-requests?status=' + reqStatus).then(function (d) {
      requests = d.requests; var flow = { twoStep: d.twoStep, isAdmin: d.isAdmin }, step1 = flow.twoStep && !flow.isAdmin;
      ui.renderInto('profile-requests', requests.length ? requests.map(function (r) {
        var cur = r.current || {};
        var rows = Object.keys(LABEL).filter(function (k) { return r.data[k] != null && show(r.data[k]) !== '' || cur[k]; }).map(function (k) {
          var nv = show(r.data[k]), ov = show(cur[k]), changed = r.current && nv !== ov;
          var val = k === 'avatarUrl' ? (nv ? '<img src="' + esc(ui.mediaUrl(nv)) + '" alt="" class="w-12 h-12 rounded object-cover object-[50%_18%] border border-light-outline-variant">' : '—') : esc(nv || '—');
          return '<tr class="border-t border-light-outline-variant align-top"><td class="py-1 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant whitespace-nowrap">' + LABEL[k] + '</td>' +
            '<td class="py-1 font-body text-body-sm ' + (changed ? 'text-light-on-surface' : 'text-light-on-surface-variant') + '">' + val +
            (changed && k !== 'avatarUrl' ? '<span class="block text-light-outline line-through">' + esc(ov || '(trống)') + '</span>' : '') + '</td></tr>';
        }).join('');
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm">' +
          '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(r.data.fullName) +
          ' <span class="font-label text-label-sm text-light-on-surface-variant">@' + esc(r.username) + ' • ' + (r.memberId ? 'sửa hồ sơ có sẵn' : 'hồ sơ mới') + ' • ' + esc(ui.fmtRelative(r.createdAt)) + '</span></span>' +
          (r.status === 'PENDING' && A.can('PROFILE_REVIEW') ? '<div class="flex flex-wrap items-center gap-gutter-xs">' + A.stepChip(r, flow) +
            (step1 && r.leaderOkName ? '' : '<button type="button" data-req="' + r.id + '" data-act="approve" class="' + A.BTN_MD_PRIMARY + '">' + (step1 ? 'Duyệt bước 1' : 'Duyệt') + '</button>') +
            '<button type="button" data-req="' + r.id + '" data-act="reject" class="' + A.BTN_MD_SECONDARY + '">Trả lại</button>' + A.historyBtn('PROFILE', r.id) + '</div>' : A.badge(r.status === 'APPROVED' ? 'Đã duyệt' : 'Đã trả lại', r.status === 'APPROVED' ? 'ok' : 'muted')) + '</div>' +
          (r.reviewNote ? '<span class="font-body text-body-sm">Ghi chú: ' + esc(r.reviewNote) + '</span>' : '') +
          '<details' + (r.status === 'PENDING' ? ' open' : '') + '><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Nội dung ' + (r.current ? '(gạch ngang là giá trị cũ)' : '') + '</summary>' +
          '<table class="mt-1 w-full text-left">' + rows + '</table></details></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có hồ sơ nào ' + (reqStatus === 'PENDING' ? 'chờ duyệt' : 'ở mục này') + '.</li>');
    });
  }

  // ---------------- Hồ sơ đang có ----------------
  function loadProfiles() {
    return api.get('/api/admin/profiles').then(function (d) {
      profiles = d.profiles;
      var can = A.can('CONTENT_MANAGE');
      ui.renderInto('profiles-list', profiles.length ? profiles.map(function (p) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-wrap items-center justify-between gap-gutter-md">' +
          '<div class="flex items-center gap-gutter-md min-w-0">' + ui.avatar(p.avatarUrl, p.fullName, 'w-14 h-14 rounded-md object-cover border border-light-outline-variant shrink-0') +
          '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">' + esc(p.fullName) + '</span>' +
          '<span class="font-label text-label-sm text-light-primary">' + esc(p.position || '—') + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant truncate">' + esc([p.major, p.school].filter(Boolean).join(' • ')) + '</span></div></div>' +
          '<div class="flex flex-wrap items-center gap-gutter-xs">' + A.badge(p.isKeyMember ? 'Đang hiện' : 'Đang ẩn', p.isKeyMember ? 'ok' : 'muted') +
          '<span class="font-label text-label-sm text-light-outline">Thứ tự ' + p.sortOrder + '</span>' +
          (can ? '<button type="button" data-prof="' + p.id + '" data-act="toggle" class="' + A.BTN_SM + '">' + (p.isKeyMember ? 'Ẩn' : 'Hiện') + '</button>' +
            '<button type="button" data-prof="' + p.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
            '<button type="button" data-prof="' + p.id + '" data-act="delete" class="' + A.BTN_SM_DANGER + '">Xóa</button>' : '') +
          '<a href="../gioi-thieu.html#tv-' + esc(p.slug) + '" target="_blank" class="' + A.BTN_SM + '">Xem</a></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có hồ sơ nào. Bấm "Thêm hồ sơ", duyệt hồ sơ thành viên gửi, hoặc nhập cả danh sách ở "Nhập dữ liệu nhanh bằng AI".</li>');
    });
  }

  function modal(p) {
    var isNew = !p;
    p = p || { isKeyMember: true, sortOrder: (profiles.length + 1) };
    var list = function (x) { return Array.isArray(x) ? x.join('\n') : (x || ''); };
    ui.modal({
      title: isNew ? 'Thêm hồ sơ công khai' : 'Sửa hồ sơ: ' + p.fullName, submitLabel: isNew ? 'Thêm hồ sơ' : 'Lưu', wide: true,
      fields: [
        { name: 'avatarUrl', label: 'Ảnh chân dung', type: 'image', value: p.avatarUrl, purpose: 'PROFILE' },
        { name: 'fullName', label: 'Họ và tên', required: true, value: p.fullName },
        { name: 'position', label: 'Vai trò', value: p.position, placeholder: 'vd: Điều phối cộng đồng' },
        { name: 'shortBio', label: 'Giới thiệu ngắn (hiện ở Trang chủ)', type: 'textarea', rows: 2, value: p.shortBio },
        { name: 'field', label: 'Lĩnh vực', value: p.field, placeholder: 'vd: Công nghệ & Hệ thống' },
        { name: 'major', label: 'Chuyên ngành', value: p.major },
        { name: 'school', label: 'Trường', value: p.school },
        { name: 'yearLabel', label: 'Năm học', value: p.yearLabel, placeholder: 'vd: Năm 3' },
        { name: 'email', label: 'Email liên hệ', type: 'email', value: p.email },
        { name: 'contactExtra', label: 'Liên hệ khác', value: p.contactExtra, placeholder: 'vd: fb.com/ten hoặc Zalo / SĐT: …' },
        { name: 'experiences', label: 'Kinh nghiệm (mỗi dòng một ý)', type: 'textarea', value: list(p.experiences) },
        { name: 'achievements', label: 'Thành tích (mỗi dòng một ý)', type: 'textarea', value: list(p.achievements) },
        { name: 'certificates', label: 'Chứng chỉ (mỗi dòng một ý)', type: 'textarea', value: list(p.certificates) },
        { name: 'sortOrder', label: 'Thứ tự hiển thị (số nhỏ lên trước)', type: 'number', min: 0, value: p.sortOrder },
        { name: 'isKeyMember', label: 'Hiện ở Trang chủ và trang Giới thiệu', type: 'checkbox', value: p.isKeyMember }
      ],
      onSubmit: function (v) {
        ['position', 'shortBio', 'field', 'major', 'school', 'yearLabel', 'email', 'contactExtra'].forEach(function (k) { if (v[k] === '' && isNew) delete v[k]; });
        if (!v.avatarUrl) v.avatarUrl = isNew ? null : '';
        var req = isNew ? api.post('/api/admin/profiles', v) : api.put('/api/admin/profiles/' + p.id, v);
        return req.then(function () { ui.toast(isNew ? 'Đã thêm hồ sơ' : 'Đã lưu hồ sơ'); loadProfiles(); });
      }
    });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-req]');
    if (b) {
      var id = b.getAttribute('data-req');
      var r = requests.filter(function (x) { return String(x.id) === id; })[0];
      if (b.getAttribute('data-act') === 'approve') {
        ui.modal({
          title: 'Duyệt hồ sơ của ' + r.data.fullName, submitLabel: 'Duyệt & cập nhật',
          fields: [{ name: 'isKeyMember', label: 'Hiện ở Trang chủ và trang Giới thiệu', type: 'checkbox', value: true }, { name: 'note', label: 'Ghi chú cho thành viên (không bắt buộc)' }],
          onSubmit: function (v) { return api.post('/api/admin/profile-requests/' + id + '/approve', v).then(function (res) { ui.toast(res.message); loadRequests(); loadProfiles(); }); }
        });
      } else {
        ui.modal({
          title: 'Trả lại hồ sơ của ' + r.data.fullName, submitLabel: 'Trả lại',
          fields: [{ name: 'note', label: 'Cần sửa gì?', type: 'textarea', required: true, placeholder: 'vd: Ảnh chưa rõ mặt, bổ sung chuyên ngành' }],
          onSubmit: function (v) { return api.post('/api/admin/profile-requests/' + id + '/reject', v).then(function () { ui.toast('Đã trả lại hồ sơ'); loadRequests(); }); }
        });
      }
      return;
    }
    var pb = e.target.closest('[data-prof]');
    if (!pb) return;
    var p = profiles.filter(function (x) { return String(x.id) === pb.getAttribute('data-prof'); })[0], act = pb.getAttribute('data-act');
    if (act === 'edit') modal(p);
    else if (act === 'toggle') A.action(pb, api.put('/api/admin/profiles/' + p.id, { isKeyMember: !p.isKeyMember }), p.isKeyMember ? 'Đã ẩn hồ sơ' : 'Đã hiện hồ sơ').then(loadProfiles);
    else ui.confirm('Xóa hồ sơ của ' + p.fullName + '?', 'Hồ sơ biến mất khỏi trang Giới thiệu (tài khoản đăng nhập vẫn giữ). Khôi phục được ở Sao lưu & lịch sử.', 'Xóa').then(function (ok) {
      if (ok) A.action(pb, api.del('/api/admin/profiles/' + p.id), 'Đã xóa hồ sơ').then(loadProfiles);
    });
  });
  var add = document.getElementById('add-profile-btn');
  if (add) add.addEventListener('click', function () { modal(null); });

  A.ready.then(function () {
    if (A.denied) return;
    A.segmented('request-tabs', [['PENDING', 'Chờ duyệt'], ['APPROVED', 'Đã duyệt'], ['REJECTED', 'Đã trả lại']], reqStatus, function (v) { reqStatus = v; ui.load('profile-requests', loadRequests); });
    if (A.can('PROFILE_REVIEW')) ui.load('profile-requests', loadRequests); else document.getElementById('profile-requests').closest('section').hidden = true;
    ui.load('profiles-list', loadProfiles);
  });
})();
