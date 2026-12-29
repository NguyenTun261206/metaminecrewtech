/* Admin › Quản lý sự kiện: sắp diễn ra / đã qua; tạo, sửa, đóng mở đăng ký, xóa */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var events = [], scope = 'upcoming';

  function load() {
    return api.get('/api/admin/events?scope=all').then(function (d) {
      var today = new Date().toLocaleDateString('sv-SE');
      events = d.events.filter(function (ev) { return scope === 'all' || (scope === 'upcoming' ? ev.eventDate >= today : ev.eventDate < today); });
      if (scope === 'past') events.reverse();
      document.getElementById('events-count').textContent = d.upcoming + ' sắp diễn ra';
      ui.renderInto('events-list', events.length ? events.map(function (ev) {
        var past = ev.eventDate < today;
        var sub = [ev.location, ev.registered + ' đăng ký trên web' + (ev.registrations ? ' + ' + ev.registrations + ' ngoài web' : '') + (ev.capacity ? ' / ' + ev.capacity + ' chỗ' : ''), ev.isOpen ? (past ? 'vẫn mở đăng ký' : 'đang mở đăng ký') : 'đã đóng đăng ký'].filter(Boolean).join(' • ');
        return '<button type="button" data-event="' + ev.id + '" class="text-left p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs hover:border-light-outline" title="Bấm để sửa sự kiện">' +
          '<span class="w-full flex items-center justify-between gap-gutter-sm"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(ev.title) + '</span>' +
          '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm ' + (past ? 'text-light-outline' : 'text-light-primary') + ' tabular-nums">' + ui.fmtDate(ev.eventDate) + '</span></span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm ' + (past && ev.isOpen ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(sub) + '</span>' +
          (ev.description ? '<span class="font-body text-body-sm text-light-on-surface-variant line-clamp-2">' + esc(ev.description) + '</span>' : '') + '</button>';
      }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">' + (scope === 'upcoming' ? 'Chưa có sự kiện sắp diễn ra. Bấm "Tạo sự kiện mới".' : 'Không có sự kiện.') + '</p>');
    });
  }

  function modal(ev) {
    var isNew = !ev;
    ev = ev || {};
    var m = ui.modal({
      title: isNew ? 'Tạo sự kiện mới' : 'Sửa sự kiện', submitLabel: isNew ? 'Tạo sự kiện' : 'Lưu thay đổi',
      fields: [
        { name: 'title', label: 'Tên sự kiện', required: true, value: ev.title },
        { name: 'eventDate', label: 'Ngày diễn ra', type: 'date', required: true, value: ev.eventDate },
        { name: 'location', label: 'Địa điểm', value: ev.location, placeholder: 'Hội trường / Trực tuyến' },
        { name: 'capacity', label: 'Số chỗ tối đa (để trống = không giới hạn)', type: 'number', min: 1, value: ev.capacity },
        { name: 'registrations', label: 'Số người đăng ký ngoài web (Zalo, form giấy…)', type: 'number', min: 0, value: ev.registrations || 0 },
        { name: 'isOpen', label: 'Đang mở đăng ký', type: 'checkbox', value: isNew ? true : ev.isOpen },
        { name: 'description', label: 'Mô tả', type: 'textarea', value: ev.description }
      ],
      html: isNew ? '' : '<div class="flex flex-wrap gap-gutter-sm"><button type="button" data-show-regs class="' + A.BTN_MD_SECONDARY + '">Danh sách đăng ký trên web (' + ev.registered + ')</button>' +
        '<button type="button" data-delete-event class="font-label text-label-md text-light-primary hover:underline">Xóa sự kiện này</button></div>',
      onSubmit: function (v) {
        var p = isNew ? api.post('/api/admin/events', v) : api.put('/api/admin/events/' + ev.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã tạo sự kiện' : 'Đã lưu sự kiện'); load(); });
      }
    });
    var regs = m.el.querySelector('[data-show-regs]');
    if (regs) regs.addEventListener('click', function () { m.close(); registrations(ev); });
    var del = m.el.querySelector('[data-delete-event]');
    if (del) del.addEventListener('click', function () {
      m.close();
      ui.confirm('Xóa sự kiện "' + ev.title + '"?', 'Có thể khôi phục ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa sự kiện').then(function (ok) {
        if (ok) A.action(null, api.del('/api/admin/events/' + ev.id), 'Đã xóa sự kiện').then(load);
      });
    });
  }

  function registrations(ev) {
    api.get('/api/admin/events/' + ev.id + '/registrations').then(function (d) {
      var list = d.registrations;
      var m = ui.modal({
        title: 'Đăng ký: ' + ev.title, cancelLabel: 'Đóng', wide: true,
        description: list.length + ' người đăng ký trên web' + (ev.capacity ? ' / ' + ev.capacity + ' chỗ' : '') + '. Thông tin liên lạc cá nhân, chỉ dùng cho ban tổ chức.',
        html: (list.length ? '<div class="overflow-x-auto max-h-[55vh]"><table class="w-full text-left"><thead><tr class="border-b border-light-outline-variant">' +
          ['Họ tên', 'Email', 'Điện thoại', 'Trường', 'Ghi chú', 'Lúc', ''].map(function (h) { return '<th class="py-2 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + h + '</th>'; }).join('') + '</tr></thead><tbody>' +
          list.map(function (r) {
            return '<tr class="border-b border-light-outline-variant font-body text-body-sm"><td class="py-1.5 pr-gutter-sm">' + esc(r.fullName) + '</td><td class="pr-gutter-sm">' + esc(r.email || '') + '</td><td class="pr-gutter-sm">' + esc(r.phone || '') +
              '</td><td class="pr-gutter-sm">' + esc(r.school || '') + '</td><td class="pr-gutter-sm">' + esc(r.note || '') + '</td><td class="pr-gutter-sm whitespace-nowrap">' + esc(A.fmtDateTime(r.createdAt)) +
              '</td><td><button type="button" data-rm-reg="' + r.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></td></tr>';
          }).join('') + '</tbody></table></div>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai đăng ký trên web.</p>') +
          (list.length ? '<button type="button" data-export-regs class="self-start ' + A.BTN_MD_SECONDARY + '">Xuất Excel</button>' : '')
      });
      m.el.addEventListener('click', function (e) {
        var x = e.target.closest('[data-export-regs]');
        if (x) A.download(x, '/api/admin/events/' + ev.id + '/registrations/export');
        var rm = e.target.closest('[data-rm-reg]');
        if (rm) A.action(rm, api.del('/api/admin/events/' + ev.id + '/registrations/' + rm.getAttribute('data-rm-reg')), 'Đã xóa khỏi danh sách').then(function () { m.close(); load().then(function () { registrations(events.filter(function (y) { return y.id === ev.id; })[0] || ev); }); });
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  document.addEventListener('click', function (e) {
    var el = e.target.closest('[data-event]');
    if (!el) return;
    var ev = events.filter(function (x) { return String(x.id) === el.getAttribute('data-event'); })[0];
    if (ev) modal(ev);
  });
  var add = document.getElementById('add-event-btn');
  if (add) add.addEventListener('click', function () { modal(null); });

  A.ready.then(function () {
    if (A.denied) return;
    var head = document.getElementById('events-count');
    var seg = document.createElement('div');
    seg.className = 'flex flex-wrap gap-gutter-xs';
    head.parentNode.insertBefore(seg, head);
    A.segmented(seg, [['upcoming', 'Sắp diễn ra'], ['past', 'Đã qua'], ['all', 'Tất cả']], scope, function (v) { scope = v; ui.load('events-list', load); });
    var list = document.getElementById('events-list');
    list.className = 'grid grid-cols-1 md:grid-cols-2 gap-gutter-sm';
    ui.load('events-list', load);
  });
})();
