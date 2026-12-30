/* Admin › Sao lưu & lịch sử: bản sao lưu (tự động 02:00 / thủ công), tải về, khôi phục; lịch sử thay đổi từng dòng */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INPUT = 'w-full px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-body text-body-sm focus:border-light-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-light-primary';
  var fmtDateTime = A.fmtDateTime;
  function fmtSize(b) {
    if (b > 1048576) return (b / 1048576).toFixed(1).replace('.', ',') + ' MB';
    return Math.max(1, Math.round(b / 1024)) + ' KB';
  }

  var histTab = 'backups', revTable = '';
  function histTabs() {
    var list = document.getElementById('backups-list');
    if (!list || document.getElementById('hist-tabs') || !A.can('REVISION_RESTORE')) return;
    var t = document.createElement('div');
    t.id = 'hist-tabs';
    t.className = 'flex flex-wrap gap-gutter-xs';
    list.parentNode.insertBefore(t, list);
    renderHistTabs();
  }
  function renderHistTabs() {
    var t = document.getElementById('hist-tabs');
    if (!t) return;
    t.innerHTML = [['backups', 'Bản sao lưu'], ['revisions', 'Lịch sử thay đổi']].map(function (x) {
      var on = histTab === x[0];
      return '<button type="button" data-hist="' + x[0] + '" aria-pressed="' + on + '" class="px-3 py-1.5 rounded border font-label text-label-sm ' +
        (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant') + '">' + x[1] + '</button>';
    }).join('') + (histTab === 'revisions' ? '<select id="rev-table" aria-label="Lọc bảng" class="px-2 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm"><option value="">Mọi loại</option>' +
      [['members', 'Hồ sơ công khai'], ['projects', 'Dự án'], ['articles', 'Bài báo'], ['events', 'Sự kiện'], ['candidates', 'Thí sinh tiềm năng'], ['settings', 'Cấu hình']].map(function (o) {
        return '<option value="' + o[0] + '"' + (revTable === o[0] ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('') + '</select>' : '');
  }

  function loadBackups() {
    return api.get('/api/admin/backups').then(function (d) {
      ui.renderInto('backups-list', d.backups.length ? d.backups.slice(0, 8).map(function (b) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs min-w-0"><span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface tabular-nums truncate">' + esc(b.fileName) + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + fmtDateTime(b.createdAt) + ' • ' + fmtSize(b.sizeBytes) + ' • ' + (b.kind === 'AUTO' ? 'Tự động' : 'Thủ công' + (b.createdByName ? ' (' + esc(b.createdByName) + ')' : '')) + '</span></div>' +
          '<div class="flex items-center gap-gutter-xs shrink-0">' +
          '<button type="button" data-backup-dl="' + b.id + '" aria-label="Tải xuống ' + esc(b.fileName) + '" title="Tải xuống" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">download</span></button>' +
          '<button type="button" data-backup-offsite="' + b.id + '" title="Gửi bản này qua Telegram/email của Admin" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface hover:bg-light-surface-container">Gửi ra ngoài</button>' +
          '<button type="button" data-backup-restore="' + b.id + '" data-name="' + esc(b.fileName) + '" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-secondary hover:bg-light-surface-container">Khôi phục</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bản sao lưu nào. Bấm "Sao lưu ngay".</li>');
    });
  }

  var revisions = [];
  function loadRevisions() {
    return api.get('/api/admin/revisions?limit=30' + (revTable ? '&table=' + revTable : '')).then(function (d) {
      revisions = d.revisions;
      ui.renderInto('backups-list', revisions.length ? revisions.map(function (r) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex items-start justify-between gap-gutter-md">' +
          '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface truncate">' + esc(r.title) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(r.tableLabel) + ' #' + esc(r.rowKey) + ' • ' + (r.op === 'DELETE' ? '<b class="text-light-primary">đã xóa</b>' : 'đã sửa ' + esc((r.changed || []).join(', '))) + '</span>' +
          '<span class="font-label text-label-sm text-light-outline">Bản trước ' + esc(fmtDateTime(r.createdAt)) + '</span></div>' +
          '<div class="flex gap-1 shrink-0"><button type="button" data-rev-view="' + r.id + '" class="' + A.BTN_SM + '">Xem</button>' +
          '<button type="button" data-rev-restore="' + r.id + '" class="' + A.BTN_SM_ACCENT + '">' + (r.op === 'DELETE' && !r.exists ? 'Thêm lại' : 'Về bản này') + '</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có thay đổi nào được lưu vết.</li>');
    });
  }

  function loadHistory() { return histTab === 'revisions' ? loadRevisions() : loadBackups(); }

  var backupBtn = document.getElementById('backup-now-btn');
  if (backupBtn) backupBtn.addEventListener('click', function () {
    A.action(backupBtn, api.post('/api/admin/backups')).then(function (r) {
      var t = document.getElementById('backup-toast');
      document.getElementById('backup-toast-text').textContent = 'Đã tạo bản sao lưu thủ công ' + r.backup.fileName + ' lúc ' + fmtDateTime(r.backup.createdAt).split(' • ').reverse().join(' — ') + ' thành công.';
      t.hidden = false;
      setTimeout(function () { t.hidden = true; }, 6000);
      histTab = 'backups'; renderHistTabs();
      loadBackups();
    });
  });

  document.addEventListener('click', function (e) {
    var t = e.target, x;
    if ((x = t.closest('[data-hist]'))) { histTab = x.getAttribute('data-hist'); renderHistTabs(); ui.load('backups-list', loadHistory); return; }
    if ((x = t.closest('[data-backup-offsite]'))) { A.action(x, api.post('/api/admin/backups/' + x.getAttribute('data-backup-offsite') + '/offsite', {}), function (r) { return r.message; }); return; }
    if ((x = t.closest('[data-backup-dl]'))) { A.download(x, '/api/admin/backups/' + x.getAttribute('data-backup-dl') + '/download'); return; }
    if ((x = t.closest('[data-backup-restore]'))) {
      var name = x.getAttribute('data-name'), bid = x.getAttribute('data-backup-restore');
      ui.confirm('Khôi phục ' + name + '?',
        'Toàn bộ tài khoản, hồ sơ, dự án, bài báo, sự kiện, thí sinh và cấu hình hiện tại sẽ được thay bằng dữ liệu trong bản sao lưu. Hệ thống tự sao lưu trạng thái hiện tại trước khi khôi phục. Mọi người (kể cả bạn) sẽ phải đăng nhập lại.',
        'Khôi phục dữ liệu').then(function (ok) {
        if (ok) A.action(x, api.post('/api/admin/backups/' + bid + '/restore', { confirm: true }), function (r) { return r.message; }).then(function () {
          setTimeout(function () { MMC.Auth.clear(); location.href = '../dang-nhap.html?next=' + encodeURIComponent(location.pathname); }, 1800);
        });
      });
      return;
    }
    if ((x = t.closest('[data-rev-view]'))) {
      var r = revisions.filter(function (y) { return String(y.id) === x.getAttribute('data-rev-view'); })[0];
      if (r) ui.modal({
        title: r.tableLabel + ' #' + r.rowKey + ' — bản trước ' + fmtDateTime(r.createdAt), cancelLabel: 'Đóng', wide: true,
        html: '<table class="w-full text-left">' + Object.keys(r.oldData).map(function (k) {
          var ch = (r.changed || []).indexOf(k) >= 0;
          var v = r.oldData[k];
          return '<tr class="border-t border-light-outline-variant"><td class="py-1 pr-gutter-sm font-label text-label-sm ' + (ch ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(k) + (ch ? ' (đã đổi)' : '') + '</td>' +
            '<td class="py-1 font-body text-body-sm text-light-on-surface break-all">' + esc(v == null ? '' : typeof v === 'object' ? JSON.stringify(v) : String(v)) + '</td></tr>';
        }).join('') + '</table>'
      });
      return;
    }
    if ((x = t.closest('[data-rev-restore]'))) {
      var rv = revisions.filter(function (y) { return String(y.id) === x.getAttribute('data-rev-restore'); })[0];
      ui.confirm('Khôi phục ' + rv.tableLabel.toLowerCase() + ' "' + rv.title + '"?', rv.op === 'DELETE' && !rv.exists ? 'Dòng đã xóa sẽ được thêm lại.' : 'Dữ liệu hiện tại được đưa về bản trước ' + fmtDateTime(rv.createdAt) + '. Bản hiện tại vẫn được lưu vết để hoàn tác.', 'Khôi phục').then(function (ok) {
        if (ok) A.action(x, api.post('/api/admin/revisions/' + rv.id + '/restore'), function (res) { return res.message; }).then(function () { loadRevisions(); });
      });
      return;
    }
  });
  document.addEventListener('change', function (e) {
    if (e.target.id === 'rev-table') { revTable = e.target.value; ui.load('backups-list', loadRevisions); }
  });

  A.ready.then(function () {
    if (A.denied) return;
    // Xuất toàn bộ dữ liệu ra Excel (mỗi loại một tệp, gói trong .zip)
    if (A.can('STAFF_MANAGEMENT')) {
      var main = document.getElementById('backups-list').closest('section');
      var ex = document.createElement('section');
      ex.className = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-md';
      ex.innerHTML = '<div class="flex flex-col gap-gutter-xs"><h2 class="font-title text-title-lg">Xuất toàn bộ dữ liệu ra Excel</h2><p class="font-body text-body-sm text-light-on-surface-variant">Tài khoản, hồ sơ, dự án, sự kiện và đăng ký, bài báo, thí sinh, nhóm, đơn ứng tuyển, chứng nhận. Mỗi loại một tệp .xlsx trong một gói .zip. Có thông tin cá nhân, chỉ dùng nội bộ.</p></div>' +
        '<button type="button" id="export-all" class="inline-flex items-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">download</span>Tải gói Excel</button>';
      main.parentNode.insertBefore(ex, main);
      document.getElementById('export-all').addEventListener('click', function () { A.download(this, '/api/admin/export/all', undefined, 'meta-mind-crew-du-lieu.zip'); });
    }
    var hint = document.getElementById('backups-list').closest('section').querySelector('p');
    if (hint) hint.textContent = 'Bản sao lưu toàn bộ dữ liệu (giữ 14 bản gần nhất) và lịch sử thay đổi từng hồ sơ, dự án, bài báo, sự kiện, thí sinh, cấu hình';
    if (A.can('BACKUP')) { if (A.can('REVISION_RESTORE')) histTabs(); ui.load('backups-list', loadBackups); }
    if (A.isAdmin) {
      var sec = document.getElementById('backups-list').closest('section');
      sec.insertAdjacentHTML('afterend', '<section aria-label="Xóa toàn bộ dữ liệu" class="p-gutter-lg rounded-md border border-light-error bg-light-surface-container-lowest flex flex-col gap-gutter-md">' +
        '<div class="flex flex-col gap-gutter-xs pb-gutter-md border-b border-light-outline-variant"><h2 class="font-title text-title-lg text-light-primary">Xóa toàn bộ dữ liệu để bắt đầu lại</h2>' +
        '<p class="font-body text-body-sm text-light-on-surface-variant">Xóa hết thành viên, Leader, hồ sơ, dự án, bài báo, sự kiện, thí sinh, tin nhắn, thống kê truy cập. Giữ lại tài khoản Admin, cấu hình, khóa AI, các bản sao lưu và nhật ký. Hệ thống tự sao lưu ngay trước khi xóa để khôi phục được.</p></div>' +
        '<button type="button" id="reset-data-btn" class="self-start inline-flex items-center gap-gutter-xs px-gutter-md h-10 rounded border border-light-error bg-light-error-container text-light-on-error-container font-label text-label-md hover:opacity-90"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">delete_forever</span>Xóa toàn bộ dữ liệu…</button></section>');
      document.getElementById('reset-data-btn').addEventListener('click', function () {
        ui.modal({
          title: 'Xóa toàn bộ dữ liệu?', submitLabel: 'Xóa toàn bộ dữ liệu',
          description: 'Tất cả tài khoản không phải Admin và mọi nội dung sẽ bị xóa. Hệ thống tự tạo bản sao lưu trước khi xóa. Gõ đúng XOA TOAN BO DU LIEU để xác nhận.',
          fields: [{ name: 'confirm', label: 'Gõ: XOA TOAN BO DU LIEU', required: true }],
          onSubmit: function (v) {
            return api.post('/api/admin/system/reset-data', { confirm: v.confirm }).then(function (r) { ui.toast(r.message); histTab = 'backups'; renderHistTabs(); loadBackups(); });
          }
        });
      });
    }
    else { histTab = 'revisions'; ui.load('backups-list', loadRevisions); if (backupBtn) backupBtn.hidden = true; }
  });
})();
