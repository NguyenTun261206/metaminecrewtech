/* Admin › Duyệt bài báo: chờ duyệt / đã đăng / yêu cầu sửa / từ chối; duyệt, yêu cầu sửa, từ chối, sửa, xóa */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var status = 'PENDING', list = [], flow = {};
  var LABEL = { PENDING: 'Chờ duyệt', APPROVED: 'Đã đăng', REVISION: 'Yêu cầu sửa', REJECTED: 'Từ chối', ALL: 'Tất cả' };

  function card(a) {
    var mentioned = (a.members || []).map(function (m) { return m.fullName; }).join(', ') || '—';
    var acts = '';
    var step1 = flow.twoStep && !flow.isAdmin;
    if (a.status !== 'APPROVED') acts += step1 && a.leaderOkName ? '<span class="font-label text-label-sm text-light-on-surface-variant">Đã qua bước 1, chờ Admin duyệt cuối</span>'
      : '<button type="button" data-article="' + a.id + '" data-act="approve" class="' + A.BTN_MD_PRIMARY + '">' + (step1 ? 'Duyệt bước 1' : 'Duyệt đăng') + '</button>';
    if (a.status === 'PENDING' || a.status === 'APPROVED') acts += '<button type="button" data-article="' + a.id + '" data-act="revision" class="' + A.BTN_MD_SECONDARY + '">Yêu cầu sửa</button>';
    if (a.status !== 'REJECTED') acts += '<button type="button" data-article="' + a.id + '" data-act="reject" class="' + A.BTN_MD_SECONDARY + '">' + (a.status === 'APPROVED' ? 'Gỡ bài' : 'Từ chối') + '</button>';
    acts += '<button type="button" data-article="' + a.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>';
    if (A.can('ARTICLE_DELETE')) acts += '<button type="button" data-article="' + a.id + '" data-act="delete" class="' + A.BTN_SM_DANGER + '">Xóa</button>';
    acts += A.historyBtn('ARTICLE', a.id);
    return '<article class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><span data-design-text-token="label-sm" class="font-label text-label-sm text-light-primary">' + esc(a.source) + '</span>' +
      '<span class="flex flex-wrap items-center gap-gutter-sm">' + (a.status === 'PENDING' ? A.stepChip(a, flow) : '') + (status === 'ALL' ? A.badge(LABEL[a.status] || a.status, a.status === 'APPROVED' ? 'ok' : a.status === 'PENDING' ? 'warn' : 'muted') : '') +
      '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">' + ui.fmtDate(a.publishedDate || a.createdAt) + '</span></span></div>' +
      '<h3 data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' +
      (a.url ? '<a href="' + esc(ui.safeUrl(a.url)) + '" target="_blank" rel="noopener noreferrer" class="hover:underline">' + esc(a.title) + '</a>' : esc(a.title)) + '</h3>' +
      (a.summary ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(a.summary) + '</p>' : '') +
      '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">Người gửi: ' + esc(a.submittedName || '—') + ' • Thành viên nhắc đến: ' + esc(mentioned) + '</span>' +
      (a.url ? '' : '<span class="font-label text-label-sm text-light-primary">Chưa có liên kết nguồn</span>') +
      (a.reviewNote ? '<span class="font-body text-body-sm text-light-on-surface">Ghi chú duyệt: ' + esc(a.reviewNote) + '</span>' : '') +
      '<div class="flex flex-wrap items-center gap-gutter-xs pt-gutter-xs">' + acts + '</div></article>';
  }

  function load() {
    return api.get('/api/admin/articles?status=' + status).then(function (d) {
      list = d.articles; flow = { twoStep: d.twoStep, isAdmin: d.isAdmin };
      var counts = {};
      (d.counts || []).forEach(function (c) { counts[c.status] = c.count; });
      document.getElementById('pending-count').textContent = (counts.PENDING || 0) + ' chờ duyệt';
      ui.renderInto('pending-articles', list.length ? list.map(card).join('')
        : '<p class="font-body text-body-sm text-light-on-surface-variant">' + (status === 'PENDING' ? 'Không còn bài báo nào chờ duyệt.' : 'Không có bài báo nào.') + '</p>');
    });
  }

  function editModal(a) {
    var isNew = !a;
    a = a || {};
    ui.modal({
      title: isNew ? 'Thêm bài báo' : 'Sửa bài báo', submitLabel: isNew ? 'Thêm & đăng' : 'Lưu',
      description: isNew ? 'Bài do Admin/Leader thêm được đăng ngay.' : '',
      fields: [
        { name: 'title', label: 'Tiêu đề', required: true, value: a.title },
        { name: 'source', label: 'Nguồn báo', required: true, value: a.source, placeholder: 'vd: VnExpress' },
        { name: 'publishedDate', label: 'Ngày đăng', type: 'date', value: a.publishedDate },
        { name: 'url', label: 'Liên kết bài viết', type: 'url', value: a.url, placeholder: 'https://…' },
        { name: 'summary', label: 'Tóm tắt', type: 'textarea', value: a.summary }
      ],
      onSubmit: function (v) {
        Object.keys(v).forEach(function (k) { if (v[k] === '') v[k] = null; });
        var p = isNew ? api.post('/api/admin/articles', v) : api.put('/api/admin/articles/' + a.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã thêm bài báo' : 'Đã lưu'); load(); });
      }
    });
  }

  document.addEventListener('click', function (e) {
    var ab = e.target.closest('[data-article]');
    if (!ab) return;
    var id = ab.getAttribute('data-article'), act = ab.getAttribute('data-act');
    var a = list.filter(function (x) { return String(x.id) === id; })[0];
    if (act === 'approve') { A.action(ab, api.post('/api/admin/articles/' + id + '/approve'), function (r) { return r.message || 'Đã duyệt đăng bài báo'; }).then(load); return; }
    if (act === 'edit') { editModal(a); return; }
    if (act === 'delete') {
      ui.confirm('Xóa bài báo "' + a.title + '"?', 'Có thể khôi phục ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa').then(function (ok) {
        if (ok) A.action(ab, api.del('/api/admin/articles/' + id), 'Đã xóa bài báo').then(load);
      });
      return;
    }
    ui.modal({
      title: act === 'revision' ? 'Yêu cầu sửa bài báo' : 'Từ chối bài báo',
      submitLabel: act === 'revision' ? 'Gửi yêu cầu sửa' : 'Từ chối',
      fields: [{ name: 'note', label: 'Ghi chú cho người gửi', type: 'textarea', required: act === 'revision', placeholder: 'vd: Bổ sung liên kết nguồn bài viết' }],
      onSubmit: function (v) {
        return api.post('/api/admin/articles/' + id + '/' + (act === 'revision' ? 'request-revision' : 'reject'), v).then(function () {
          ui.toast(act === 'revision' ? 'Đã gửi yêu cầu sửa' : 'Đã từ chối bài báo');
          load();
        });
      }
    });
  });

  A.ready.then(function () {
    if (A.denied) return;
    var head = document.getElementById('pending-count');
    var bar = document.createElement('div');
    bar.className = 'flex flex-wrap items-center gap-gutter-sm';
    head.parentNode.insertBefore(bar, head);
    var seg = document.createElement('div');
    seg.className = 'flex flex-wrap gap-gutter-xs';
    bar.appendChild(seg);
    bar.appendChild(head);
    var add = document.createElement('button');
    add.type = 'button';
    add.className = A.BTN_MD_PRIMARY;
    add.textContent = 'Thêm bài báo';
    add.addEventListener('click', function () { editModal(null); });
    bar.appendChild(add);
    A.segmented(seg, Object.keys(LABEL).map(function (k) { return [k, LABEL[k]]; }), status, function (v) { status = v; ui.load('pending-articles', load); });
    ui.load('pending-articles', load);
  });
})();
