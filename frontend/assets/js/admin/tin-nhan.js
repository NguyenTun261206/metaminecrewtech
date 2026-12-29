/* Admin › Tin nhắn & lịch hẹn: toàn bộ tin nhắn thành viên gửi Admin (lọc chưa đọc), lịch hẹn sắp tới */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var filter = 'all', limit = 30;

  var messages = [];
  function renderMessages(list, unread) {
    messages = list;
    document.getElementById('unread-count').textContent = unread + ' chưa đọc';
    ui.renderInto('messages-list', list.length ? list.map(function (m) {
      var who = esc(m.senderName) + (m.senderTitle ? ' • ' + esc(m.senderTitle) : '');
      return '<article data-msg="' + m.id + '" class="p-gutter-md rounded border border-light-outline-variant ' + (m.isRead ? 'bg-light-surface-container-lowest' : 'bg-light-surface-container-low') + ' flex flex-col gap-gutter-sm">' +
        '<div class="flex items-start justify-between gap-gutter-sm"><div class="flex items-start gap-gutter-sm min-w-0">' + ui.avatar(m.senderAvatar, m.senderName, 'w-10 h-10 rounded-full object-cover border border-light-outline-variant shrink-0') +
        '<div class="flex flex-col gap-gutter-xs min-w-0"><span class="font-title text-title-md text-light-on-surface">' + who + (m.isRead ? '' : ' ' + A.badge('Mới', 'warn')) + '</span>' +
        '<p class="font-body text-body-sm text-light-on-surface-variant whitespace-pre-line">' + esc(m.content) + '</p></div></div>' +
        '<span class="font-mono text-mono-sm text-light-on-surface-variant shrink-0 tabular-nums">' + ui.fmtRelative(m.createdAt) + '</span></div>' +
        (m.reply ? '<div class="ml-12 px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm text-light-on-surface whitespace-pre-line"><span class="block font-label text-label-sm text-light-secondary">Đã trả lời ' + esc(ui.fmtRelative(m.repliedAt)) + '</span>' + esc(m.reply) + '</div>' : '') +
        '<div class="flex flex-wrap gap-gutter-xs ml-12">' + (m.senderId ? '<button type="button" data-reply="' + m.id + '" class="' + A.BTN_SM_ACCENT + '">' + (m.reply ? 'Sửa trả lời' : 'Trả lời') + '</button>' : '') +
        (m.isRead ? '' : '<button type="button" data-read="' + m.id + '" class="' + A.BTN_SM + '">Đánh dấu đã đọc</button>') +
        '<button type="button" data-del-msg="' + m.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></article>';
    }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có tin nhắn nào.</p>');
  }

  function apptLabel(iso) {
    var d = new Date(iso), now = new Date();
    var sameDay = d.toDateString() === now.toDateString();
    return sameDay ? ui.fmtTime(iso) : String(d.getDate()).padStart(2, '0') + '/' + String(d.getMonth() + 1).padStart(2, '0');
  }

  function renderAppointments(list) {
    ui.renderInto('appointments-list', list.length ? list.map(function (a, i) {
      var first = i === 0, last = i === list.length - 1;
      return '<li class="flex items-start gap-gutter-md' + (last ? '' : ' pb-gutter-md border-b border-light-outline-variant') + '">' +
        '<span data-design-text-token="mono-sm" class="px-2 py-1 rounded-sm ' + (first ? 'bg-light-surface-variant text-light-primary' : 'bg-light-surface-container-low border border-light-outline-variant text-light-on-surface') + ' font-mono text-mono-sm tabular-nums shrink-0">' + apptLabel(a.startAt) + '</span>' +
        '<div class="flex flex-col gap-gutter-xs flex-1 min-w-0"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(a.title) + '</span>' +
        (a.detail ? '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(a.detail) + '</span>' : '') + '</div>' +
        (A.can('APPOINTMENT_MANAGE') ? '<button type="button" data-del-appt="' + a.id + '" aria-label="Xóa lịch hẹn" class="text-light-on-surface-variant hover:text-light-primary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">delete</span></button>' : '') +
        '</li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có lịch hẹn sắp tới.</li>');
  }

  function loadMessages() {
    return api.get('/api/admin/messages?filter=' + filter + '&limit=' + limit).then(function (d) {
      renderMessages(d.messages, d.unread);
      if (d.messages.length < d.total) document.getElementById('messages-list').insertAdjacentHTML('beforeend',
        '<button type="button" id="messages-more" class="self-center ' + A.BTN_SM + '">Xem thêm (' + (d.total - d.messages.length) + ')</button>');
    });
  }
  function loadAppointments() {
    return api.get('/api/admin/appointments').then(function (d) { renderAppointments(d.appointments); });
  }
  function load() { return Promise.all([A.can('MESSAGE_MANAGE') ? loadMessages() : null, A.can('APPOINTMENT_MANAGE') ? loadAppointments() : null]); }

  document.addEventListener('click', function (e) {
    var rd = e.target.closest('[data-read]');
    if (rd) { A.action(rd, api.post('/api/admin/messages/' + rd.getAttribute('data-read') + '/read')).then(loadMessages); return; }
    var dm = e.target.closest('[data-del-msg]');
    if (dm) { ui.confirm('Xóa tin nhắn này?', 'Không khôi phục được.', 'Xóa').then(function (ok) { if (ok) A.action(dm, api.del('/api/admin/messages/' + dm.getAttribute('data-del-msg')), 'Đã xóa').then(loadMessages); }); return; }
    var rp = e.target.closest('[data-reply]');
    if (rp) {
      var m = messages.filter(function (x) { return String(x.id) === rp.getAttribute('data-reply'); })[0];
      ui.modal({
        title: 'Trả lời ' + m.senderName, submitLabel: 'Gửi trả lời', description: 'Thành viên xem trả lời ở trang Tài khoản của tôi › Tin nhắn với Admin.',
        html: '<p class="px-3 py-2 rounded bg-light-surface-container-low font-body text-body-sm whitespace-pre-line">' + esc(m.content) + '</p>',
        fields: [{ name: 'reply', label: 'Nội dung trả lời', type: 'textarea', rows: 4, required: true, value: m.reply }],
        onSubmit: function (v) { return api.post('/api/admin/messages/' + m.id + '/reply', v).then(function () { ui.toast('Đã gửi trả lời'); loadMessages(); }); }
      });
      return;
    }
    if (e.target.id === 'messages-more') { limit += 30; A.action(e.target, loadMessages()); }
    if (e.target.id === 'read-all-btn') A.action(e.target, api.post('/api/admin/messages/read-all'), function (r) { return 'Đã đánh dấu ' + r.count + ' tin nhắn là đã đọc'; }).then(loadMessages);
    var del = e.target.closest('[data-del-appt]');
    if (del) {
      ui.confirm('Xóa lịch hẹn?', 'Lịch hẹn sẽ bị xóa khỏi danh sách.', 'Xóa').then(function (ok) {
        if (ok) A.action(del, api.del('/api/admin/appointments/' + del.getAttribute('data-del-appt')), 'Đã xóa lịch hẹn').then(loadAppointments);
      });
    }
  });

  var addAppt = document.getElementById('add-appointment');
  if (addAppt) addAppt.addEventListener('click', function () {
    var d = new Date(Date.now() + 3600000);
    var local = new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
    ui.modal({
      title: 'Thêm lịch hẹn', submitLabel: 'Thêm lịch hẹn',
      fields: [
        { name: 'title', label: 'Tiêu đề', required: true, placeholder: 'Ví dụ: Họp giao ban Leader' },
        { name: 'startAt', label: 'Thời gian', type: 'datetime-local', required: true, value: local },
        { name: 'detail', label: 'Ghi chú', placeholder: 'Địa điểm, thành phần tham dự…' }
      ],
      onSubmit: function (v) {
        return api.post('/api/admin/appointments', v).then(function () { ui.toast('Đã thêm lịch hẹn'); loadAppointments(); });
      }
    });
  });

  A.ready.then(function () {
    if (A.denied) return;
    var head = document.getElementById('unread-count');
    var bar = document.createElement('div');
    bar.className = 'flex flex-wrap items-center gap-gutter-sm';
    head.parentNode.insertBefore(bar, head);
    var seg = document.createElement('div');
    seg.className = 'flex gap-gutter-xs';
    bar.appendChild(seg);
    bar.appendChild(head);
    bar.insertAdjacentHTML('beforeend', '<button type="button" id="read-all-btn" class="' + A.BTN_SM + '">Đánh dấu đã đọc hết</button>');
    A.segmented(seg, [['all', 'Tất cả'], ['unread', 'Chưa đọc']], filter, function (v) { filter = v; limit = 30; ui.load('messages-list', loadMessages); });
    if (!A.can('APPOINTMENT_MANAGE')) { var aa = document.getElementById('add-appointment'); if (aa) aa.hidden = true; }
    ui.load('messages-list', load);
  });
})();
