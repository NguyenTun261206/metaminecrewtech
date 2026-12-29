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
        var sub = [ev.location, ev.registrations + ' lượt đăng ký', ev.isOpen ? (past ? 'vẫn mở đăng ký' : 'đang mở đăng ký') : 'đã đóng đăng ký'].filter(Boolean).join(' • ');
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
        { name: 'registrations', label: 'Lượt đăng ký', type: 'number', min: 0, value: ev.registrations || 0 },
        { name: 'isOpen', label: 'Đang mở đăng ký', type: 'checkbox', value: isNew ? true : ev.isOpen },
        { name: 'description', label: 'Mô tả', type: 'textarea', value: ev.description }
      ],
      html: isNew ? '' : '<button type="button" data-delete-event class="self-start font-label text-label-md text-light-primary hover:underline">Xóa sự kiện này</button>',
      onSubmit: function (v) {
        var p = isNew ? api.post('/api/admin/events', v) : api.put('/api/admin/events/' + ev.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã tạo sự kiện' : 'Đã lưu sự kiện'); load(); });
      }
    });
    var del = m.el.querySelector('[data-delete-event]');
    if (del) del.addEventListener('click', function () {
      m.close();
      ui.confirm('Xóa sự kiện "' + ev.title + '"?', 'Có thể khôi phục ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa sự kiện').then(function (ok) {
        if (ok) A.action(null, api.del('/api/admin/events/' + ev.id), 'Đã xóa sự kiện').then(load);
      });
    });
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
