/* Admin › Thành viên vắng lâu: lọc theo số ngày, gửi lời hỏi thăm (tin nhắn riêng + thông báo) với nội dung gợi ý sẵn */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var days = 21;
  function render(d) {
    A.segmented('days-chips', [['14', '2 tuần'], ['21', '3 tuần'], ['30', '1 tháng'], ['60', '2 tháng']], String(days), function (v) { days = Number(v); ui.load('vang-lau-app', load); });
    var box = document.getElementById('vang-lau-app');
    box.innerHTML = d.members.length ? d.members.map(function (m) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="flex items-center gap-gutter-sm min-w-0">' + ui.avatar(m.avatar, m.fullName, 'w-10 h-10') +
        '<span class="flex flex-col min-w-0"><span class="font-title text-title-md" data-no-i18n>' + esc(m.fullName) + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">Vắng ' + m.days + ' ngày' + (m.groups ? ' · ' + esc(m.groups) : ' · Chưa vào nhóm') + (m.school ? ' · ' + esc(m.school) : '') +
        ' · ' + m.events + ' sự kiện, ' + m.posts + ' bài đã đăng</span>' +
        (m.lastNudgedAt ? '<span class="font-label text-label-sm text-light-secondary">Đã hỏi thăm ' + esc(ui.fmtRelative(m.lastNudgedAt)) + '</span>' : '') + '</span></span>' +
        '<button type="button" data-care="' + m.id + '" data-name="' + esc(m.fullName) + '" class="' + A.BTN_SM_ACCENT + '">Gửi lời hỏi thăm</button></li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có thành viên nào vắng quá ' + days + ' ngày. Tuyệt!</li>';
  }
  function load() { return api.get('/api/admin/inactive?days=' + days).then(render); }
  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-care]');
    if (!b) return;
    var id = b.getAttribute('data-care');
    A.action(b, api.post('/api/admin/inactive/' + id + '/draft', {})).then(function (r) {
      ui.modal({ title: 'Hỏi thăm ' + b.getAttribute('data-name'), description: 'Gửi thành tin nhắn riêng trong Chat, kèm thông báo. Sửa lại cho tự nhiên trước khi gửi.', submitLabel: 'Gửi',
        fields: [{ name: 'text', label: 'Tin nhắn', type: 'textarea', rows: 6, value: r.text, required: true }],
        onSubmit: function (v) { return api.post('/api/admin/inactive/' + id + '/send', v).then(function () { ui.toast('Đã gửi lời hỏi thăm'); load(); }); } });
    });
  });
  A.ready.then(function () { if (!A.denied) ui.load('vang-lau-app', load); });
})();
