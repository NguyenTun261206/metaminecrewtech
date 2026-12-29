/* Admin › Duyệt Leader: đề xuất bổ nhiệm do Leader khác gửi; Admin duyệt hoặc từ chối */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var status = 'PENDING';
  var LABEL = { PENDING: 'Chờ duyệt', APPROVED: 'Đã duyệt', REJECTED: 'Đã từ chối' };

  function load() {
    return api.get('/api/admin/nominations?status=' + status).then(function (d) {
      var list = d.nominations, canApprove = A.can('NOMINATION_APPROVE');
      document.getElementById('nominations-count').textContent = list.length + ' hồ sơ ' + LABEL[status].toLowerCase();
      ui.renderInto('nominations-list', list.length ? list.map(function (n) {
        return '<article class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(n.nomineeName) + (n.nomineeSchool ? ' • ' + esc(n.nomineeSchool) : '') + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">Người đề xuất: ' + esc(n.proposerName || '—') + ' • Vị trí: ' + esc(n.position) + '</span>' +
          '<span class="font-label text-label-sm text-light-outline">Gửi ' + esc(ui.fmtRelative(n.createdAt)) + (n.decidedAt ? ' • xử lý ' + esc(ui.fmtRelative(n.decidedAt)) : '') + (n.nomineeUserId ? '' : ' • Chưa có tài khoản') + '</span></div>' +
          (status !== 'PENDING' ? A.badge(LABEL[status], status === 'APPROVED' ? 'ok' : 'muted')
            : canApprove ? '<div class="flex items-center gap-gutter-sm">' +
              '<button type="button" data-nom="' + n.id + '" data-act="approve" class="' + A.BTN_MD_PRIMARY + '">Duyệt bổ nhiệm</button>' +
              '<button type="button" data-nom="' + n.id + '" data-act="reject" class="' + A.BTN_MD_SECONDARY + '">Từ chối</button></div>'
            : '<span class="font-label text-label-sm text-light-on-surface-variant">Đang chờ Admin duyệt</span>') + '</article>';
      }).join('') : '<p class="md:col-span-2 font-body text-body-sm text-light-on-surface-variant">Không có đề xuất nào ' + LABEL[status].toLowerCase() + '.</p>');
    });
  }

  function nominate() {
    ui.modal({
      title: 'Đề xuất bổ nhiệm Leader', submitLabel: 'Gửi đề xuất',
      description: 'Đề xuất được gửi tới Admin. Nếu người này đã có tài khoản, khi duyệt hệ thống tự nâng lên Leader.',
      fields: [
        { name: 'nomineeName', label: 'Họ tên người được đề xuất', required: true },
        { name: 'nomineeSchool', label: 'Trường' },
        { name: 'position', label: 'Vị trí đề xuất', required: true, placeholder: 'vd: Leader nhóm Dữ liệu' }
      ],
      onSubmit: function (v) { return api.post('/api/leader/nominations', v).then(function () { ui.toast('Đã gửi đề xuất tới Admin'); load(); }); }
    });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-nom]');
    if (!b) return;
    var approve = b.getAttribute('data-act') === 'approve';
    var go = function () {
      A.action(b, api.post('/api/admin/nominations/' + b.getAttribute('data-nom') + '/' + (approve ? 'approve' : 'reject')),
        function (r) { return r.message || (approve ? 'Đã duyệt bổ nhiệm' : 'Đã từ chối đề xuất'); }).then(load);
    };
    if (approve) go();
    else ui.confirm('Từ chối đề xuất này?', 'Người đề xuất sẽ thấy đề xuất ở trạng thái Đã từ chối.', 'Từ chối').then(function (ok) { if (ok) go(); });
  });

  A.ready.then(function () {
    if (A.denied) return;
    var head = document.getElementById('nominations-count');
    var bar = document.createElement('div');
    bar.className = 'flex flex-wrap items-center gap-gutter-sm';
    head.parentNode.insertBefore(bar, head);
    var seg = document.createElement('div');
    seg.className = 'flex flex-wrap gap-gutter-xs';
    bar.appendChild(seg);
    bar.appendChild(head);
    A.segmented(seg, [['PENDING', 'Chờ duyệt'], ['APPROVED', 'Đã duyệt'], ['REJECTED', 'Đã từ chối']], status, function (v) { status = v; ui.load('nominations-list', load); });
    if (A.can('NOMINATION_PROPOSE')) {
      var btn = document.createElement('button');
      btn.type = 'button';
      btn.className = A.BTN_MD_PRIMARY;
      btn.textContent = 'Đề xuất bổ nhiệm';
      btn.addEventListener('click', nominate);
      bar.appendChild(btn);
    }
    ui.load('nominations-list', load);
  });
})();
