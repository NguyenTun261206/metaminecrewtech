/* Admin › Đơn ứng tuyển: xem đơn kèm điểm sơ bộ của AI, duyệt (tạo tài khoản) hoặc từ chối */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var status = 'PENDING', list = [], groups = [];
  var LABEL = { PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', REJECTED: 'Đã từ chối', ALL: 'Tất cả' };
  function scoreCls(s) { return s >= 75 ? 'text-light-secondary' : s >= 50 ? 'text-light-on-surface' : 'text-light-primary'; }
  function load() {
    return api.get('/api/admin/applications?status=' + status).then(function (d) {
      list = d.applications;
      var counts = {}; d.counts.forEach(function (c) { counts[c.status] = c.n; });
      A.segmented('app-tabs', ['PENDING', 'APPROVED', 'REJECTED', 'ALL'].map(function (k) { return [k, LABEL[k] + (counts[k] ? ' (' + counts[k] + ')' : '')]; }), status, function (v) { status = v; ui.load('app-list', load); });
      ui.renderInto('app-list', list.length ? list.map(function (a) {
        return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
          '<div class="flex flex-wrap items-start justify-between gap-gutter-sm"><div class="flex flex-col"><span class="font-title text-title-md" data-no-i18n>' + esc(a.fullName) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc([a.email, a.phone, a.school, a.major, a.yearLabel].filter(Boolean).join(' · ')) + '</span></div>' +
          '<div class="text-right"><span class="font-headline text-headline-md tabular-nums ' + scoreCls(a.aiScore) + '">' + (a.aiScore != null ? a.aiScore : '–') + '</span><span class="block font-label text-label-sm text-light-on-surface-variant">điểm sơ bộ</span></div></div>' +
          '<p class="font-body text-body-sm"><b>Kỹ năng:</b> ' + esc(a.skills) + (a.interests ? ' · <b>Quan tâm:</b> ' + esc(a.interests) : '') + '</p>' +
          '<p class="font-body text-body-md whitespace-pre-line">' + esc(a.motivation) + '</p>' +
          (a.portfolio ? '<a href="' + esc(a.portfolio) + '" target="_blank" rel="noopener" class="self-start text-light-secondary hover:underline break-all">' + esc(a.portfolio) + '</a>' : '') +
          (a.aiNote ? '<p class="font-body text-body-sm text-light-on-surface-variant"><span class="material-symbols-outlined text-[16px] align-middle text-light-primary" aria-hidden="true">smart_toy</span> ' + esc(a.aiNote) + (a.aiGroup ? ' Gợi ý nhóm: <b>' + esc(a.aiGroup) + '</b>.' : '') + '</p>' : '') +
          '<div class="flex flex-wrap items-center gap-gutter-xs pt-1"><span class="font-label text-label-sm text-light-on-surface-variant">Gửi ' + esc(A.fmtDateTime(a.createdAt)) + '</span>' +
          (a.status === 'PENDING' ? '<button type="button" data-approve="' + a.id + '" class="' + A.BTN_SM_ACCENT + '">Duyệt & tạo tài khoản</button><button type="button" data-reject="' + a.id + '" class="' + A.BTN_SM + '">Từ chối</button>'
            : A.badge(LABEL[a.status], a.status === 'APPROVED' ? 'ok' : 'muted') + (a.reviewerName ? '<span class="font-label text-label-sm text-light-on-surface-variant">bởi ' + esc(a.reviewerName) + '</span>' : '')) + '</div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có đơn nào.</li>');
    });
  }
  document.addEventListener('click', function (e) {
    var ap = e.target.closest('[data-approve]');
    if (ap) {
      var a = list.filter(function (x) { return String(x.id) === ap.getAttribute('data-approve'); })[0];
      var gid = '';
      groups.forEach(function (g) { if (g.name === a.aiGroup) gid = g.id; });
      ui.modal({ title: 'Duyệt đơn của ' + a.fullName, submitLabel: 'Duyệt & tạo tài khoản', description: 'Hệ thống tạo tài khoản thành viên với mật khẩu tạm (bắt đổi khi đăng nhập lần đầu) và gửi qua email nếu đã cấu hình.',
        fields: [{ name: 'groupId', label: 'Xếp vào nhóm', type: 'select', value: gid, options: [{ value: '', label: '— Chưa xếp —' }].concat(groups.map(function (g) { return { value: g.id, label: g.name }; })) },
          { name: 'note', label: 'Ghi chú nội bộ', type: 'textarea', rows: 2 }],
        onSubmit: function (v) {
          v.groupId = v.groupId ? Number(v.groupId) : null;
          return api.post('/api/admin/applications/' + a.id + '/approve', v).then(function (r) {
            load();
            if (r.password) ui.showSecret ? ui.showSecret('Tài khoản đã tạo', 'Chưa cấu hình gửi email, bạn tự gửi thông tin này cho ' + a.fullName + ' (' + a.email + '):', 'Tên đăng nhập: ' + r.username + '\nMật khẩu tạm: ' + r.password)
              : ui.modal({ title: 'Tài khoản đã tạo', cancelLabel: 'Đóng', html: '<pre class="p-gutter-sm rounded bg-light-surface-container-low font-mono">Tên đăng nhập: ' + esc(r.username) + '\nMật khẩu tạm: ' + esc(r.password) + '</pre>' });
            else ui.toast('Đã duyệt, thông tin đăng nhập đã gửi qua email');
          });
        } });
    }
    var rj = e.target.closest('[data-reject]');
    if (rj) ui.modal({ title: 'Từ chối đơn', submitLabel: 'Từ chối', fields: [{ name: 'note', label: 'Lý do / góp ý', type: 'textarea', rows: 2 }, { name: 'notify', label: 'Gửi email báo kết quả (lịch sự)', type: 'checkbox', value: true }],
      onSubmit: function (v) { return api.post('/api/admin/applications/' + rj.getAttribute('data-reject') + '/reject', v).then(function () { ui.toast('Đã từ chối'); load(); }); } });
  });
  A.ready.then(function () {
    if (A.denied) return;
    api.get('/api/leader/groups').then(function (d) { groups = d.groups || []; }, function () {});
    ui.load('app-list', load);
  });
})();
