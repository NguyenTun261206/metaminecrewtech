/* Mentor 1-1: danh sách mentor, đặt lịch, lịch của tôi (người hỏi / mentor) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }
  var app = document.getElementById('mentor-app'), data = null, q = '';
  var ST = { PENDING: ['Chờ mentor nhận', 'text-light-on-surface-variant'], ACCEPTED: ['Đã nhận', 'text-light-secondary'], DECLINED: ['Từ chối', 'text-light-outline'], DONE: ['Đã xong', 'text-light-primary'], CANCELLED: ['Đã hủy', 'text-light-outline'] };
  var BTN = 'h-9 px-gutter-sm rounded border border-light-outline-variant font-label text-label-sm hover:bg-light-surface-container-low';
  var me = MMC.Auth.user() || {};

  function fmt(iso) { var d = new Date(iso); return ('0' + d.getHours()).slice(-2) + ':' + ('0' + d.getMinutes()).slice(-2) + ' ' + d.getDate() + '/' + (d.getMonth() + 1) + '/' + d.getFullYear(); }
  function bookingRow(b, asMentor) {
    var st = ST[b.status] || ST.PENDING, acts = '';
    if (asMentor && b.status === 'PENDING') acts = '<button type="button" data-bk="' + b.id + '" data-act="ACCEPT" class="' + BTN + ' bg-light-primary text-light-on-primary border-light-primary">Nhận</button><button type="button" data-bk="' + b.id + '" data-act="DECLINE" class="' + BTN + '">Từ chối</button>';
    if (asMentor && b.status === 'ACCEPTED') acts = '<button type="button" data-bk="' + b.id + '" data-act="DONE" class="' + BTN + '">Đánh dấu đã xong</button>';
    if ((b.status === 'PENDING' || b.status === 'ACCEPTED') && new Date(b.startAt) > new Date()) acts += '<button type="button" data-bk="' + b.id + '" data-act="CANCEL" class="' + BTN + '">Hủy</button>';
    return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-xs"><span class="font-title text-title-md">' + esc(fmt(b.startAt)) + ' · ' + b.minutes + ' phút</span><span class="font-label text-label-sm ' + st[1] + '">' + st[0] + '</span></div>' +
      '<span class="font-body text-body-sm text-light-on-surface-variant">' + (asMentor ? 'Người hỏi: ' : 'Mentor: ') + '<a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(b.otherUsername) + '" class="text-light-secondary hover:underline">' + esc(b.otherName) + '</a></span>' +
      '<p class="font-body text-body-md whitespace-pre-line">' + esc(b.topic) + '</p>' +
      (asMentor && b.plan ? '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm flex flex-col gap-1"><span class="font-label text-label-md inline-flex items-center gap-1"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">event_note</span>Kế hoạch người hỏi chia sẻ</span>' +
        '<span><b>' + esc(b.plan.goal) + '</b> · tuần ' + b.plan.week + '/' + b.plan.weeks + ' · ' + b.plan.percent + '%</span>' +
        (b.plan.stuck.length ? '<span class="text-light-error">Đang kẹt: ' + b.plan.stuck.map(esc).join('; ') + '</span>' : '') +
        (b.plan.next.length ? '<span class="text-light-on-surface-variant">Việc sắp tới: ' + b.plan.next.map(esc).join('; ') + '</span>' : '') + '</div>' : '') +
      (b.reply ? '<p class="font-body text-body-sm text-light-on-surface-variant">Trả lời: ' + esc(b.reply) + '</p>' : '') +
      (b.meetLink && b.status === 'ACCEPTED' ? '<a href="' + esc(b.meetLink) + '" target="_blank" rel="noopener" class="self-start inline-flex items-center gap-1 font-label text-label-md text-light-secondary hover:underline"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">videocam</span>Vào phòng họp</a>' : '') +
      (acts ? '<div class="flex flex-wrap gap-gutter-xs pt-1">' + acts + '</div>' : '') + '</li>';
  }
  function render(bk) {
    var mentors = data.mentors.filter(function (m) { return m.id !== me.id; });
    app.innerHTML =
      '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start"><div class="lg:col-span-8 flex flex-col gap-gutter-md">' +
      '<form id="mentor-search" role="search" class="flex gap-gutter-xs"><label for="mentor-q" class="sr-only">Tìm mentor</label><input id="mentor-q" value="' + esc(q) + '" placeholder="Tìm theo kỹ năng: SQL, thiết kế, IELTS…" class="flex-1 ' + ui.INPUT_CLS + '"><button class="' + ui.BTN_SECONDARY + '">Tìm</button></form>' +
      (mentors.length ? '<ul class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md">' + mentors.map(function (m) {
        return '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
          '<div class="flex items-center gap-gutter-sm">' + ui.avatar(m.avatarUrl, m.fullName, 'w-12 h-12 rounded-full object-cover border border-light-outline-variant') +
          '<div class="flex flex-col min-w-0"><a data-no-i18n href="' + ROOT + 'ho-so.html?u=' + encodeURIComponent(m.username) + '" class="font-title text-title-md hover:underline truncate">' + esc(m.fullName) + '</a>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant truncate">' + esc([m.school, m.major].filter(Boolean).join(' · ')) + '</span></div></div>' +
          '<div class="flex flex-wrap gap-1">' + String(m.skills || '').split(/[,;]/).filter(function (x) { return x.trim(); }).map(function (s) { return '<span class="px-2 py-0.5 rounded-full bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm">' + esc(s.trim()) + '</span>'; }).join('') + '</div>' +
          (m.bio ? '<p class="font-body text-body-sm text-light-on-surface">' + esc(m.bio) + '</p>' : '') +
          (m.availability ? '<p class="font-body text-body-sm text-light-on-surface-variant"><span class="material-symbols-outlined text-[16px] align-middle" aria-hidden="true">schedule</span> ' + esc(m.availability) + '</p>' : '') +
          '<div class="flex items-center justify-between pt-1"><span class="font-label text-label-sm text-light-on-surface-variant">' + m.sessions + ' buổi đã hỗ trợ</span>' +
          '<button type="button" data-book="' + m.id + '" class="' + ui.BTN_PRIMARY + '">Đặt lịch hỏi</button></div></li>';
      }).join('') + '</ul>' : ui.emptyBox(q ? 'Không có mentor nào khớp "' + q + '".' : 'Chưa có mentor nào. Bạn có thể là người đầu tiên!')) + '</div>' +
      '<aside id="lich" class="lg:col-span-4 flex flex-col gap-gutter-md scroll-mt-24">' +
      '<section class="flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Lịch tôi đã đặt</h2><ul class="flex flex-col gap-gutter-sm">' + (bk.asMentee.length ? bk.asMentee.map(function (b) { return bookingRow(b, false); }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có.</li>') + '</ul></section>' +
      (data.me ? '<section class="flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Người hỏi tôi</h2><ul class="flex flex-col gap-gutter-sm">' + (bk.asMentor.length ? bk.asMentor.map(function (b) { return bookingRow(b, true); }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai đặt lịch.</li>') + '</ul></section>' : '') +
      '</aside></div>';
    var mb = document.getElementById('mentor-become');
    if (mb) mb.innerHTML = '<span class="material-symbols-outlined text-[20px]" aria-hidden="true">volunteer_activism</span>' + (data.me && data.me.active ? 'Sửa hồ sơ mentor' : 'Đăng ký làm mentor');
  }
  function load() {
    return Promise.all([api.get('/api/mentors' + (q ? '?q=' + encodeURIComponent(q) : '')), api.get('/api/mentor-bookings')]).then(function (r) { data = r[0]; render(r[1]); });
  }
  app.addEventListener('submit', function (e) { if (e.target.id === 'mentor-search') { e.preventDefault(); q = document.getElementById('mentor-q').value.trim(); load(); } });
  app.addEventListener('click', function (e) {
    var b = e.target.closest('[data-book]');
    if (b) {
      var m = data.mentors.filter(function (x) { return String(x.id) === b.getAttribute('data-book'); })[0];
      var d = new Date(Date.now() + 2 * 86400000); d.setHours(20, 0, 0, 0);
      var local = d.getFullYear() + '-' + ('0' + (d.getMonth() + 1)).slice(-2) + '-' + ('0' + d.getDate()).slice(-2) + 'T20:00';
      ui.modal({ title: 'Đặt lịch hỏi ' + m.fullName, submitLabel: 'Gửi yêu cầu', description: m.availability ? 'Thời gian rảnh của mentor: ' + m.availability : 'Mentor xác nhận thì lịch tự vào Lịch chung của cả hai.',
        fields: [{ name: 'startAt', label: 'Thời gian', type: 'datetime-local', required: true, value: local },
          { name: 'minutes', label: 'Thời lượng', type: 'select', value: '30', options: [{ value: '30', label: '30 phút' }, { value: '45', label: '45 phút' }, { value: '60', label: '60 phút' }] },
          { name: 'topic', label: 'Bạn muốn hỏi gì? (càng cụ thể càng tốt)', type: 'textarea', rows: 4, required: true, value: PRE.topic || '' }],
        onSubmit: function (v) { v.minutes = Number(v.minutes); return api.post('/api/mentors/' + m.id + '/book', v).then(function (r) { ui.toast(r.message); load(); }); } });
      return;
    }
    var k = e.target.closest('[data-bk]');
    if (k) {
      var act = k.getAttribute('data-act'), id = k.getAttribute('data-bk');
      if (act === 'ACCEPT' || act === 'DECLINE') {
        ui.modal({ title: act === 'ACCEPT' ? 'Nhận lịch hỏi' : 'Từ chối lịch hỏi', submitLabel: act === 'ACCEPT' ? 'Nhận' : 'Từ chối',
          fields: (act === 'ACCEPT' ? [{ name: 'meetLink', label: 'Link phòng họp (Google Meet, Zoom…) – không bắt buộc', type: 'url', placeholder: 'https://meet.google.com/…' }] : [])
            .concat([{ name: 'reply', label: act === 'ACCEPT' ? 'Lời nhắn' : 'Lý do / gợi ý thời gian khác', type: 'textarea', rows: 2 }]),
          onSubmit: function (v) { v.action = act; return api.post('/api/mentor-bookings/' + id + '/reply', v).then(function () { ui.toast('Đã cập nhật'); load(); }); } });
      } else {
        api.post('/api/mentor-bookings/' + id + '/reply', { action: act }).then(function () { ui.toast('Đã cập nhật'); load(); }, function (er) { ui.toast(er.message, 'error'); });
      }
    }
  });
  var mb = document.getElementById('mentor-become');
  if (mb) mb.addEventListener('click', function () {
    var cur = (data && data.me) || {};
    ui.modal({ title: 'Hồ sơ mentor', submitLabel: 'Lưu', description: 'Thành viên khác sẽ thấy bạn trong danh sách mentor và đặt lịch hỏi. Bạn có quyền nhận hoặc từ chối.',
      fields: [{ name: 'skills', label: 'Bạn có thể hỗ trợ về (cách nhau dấu phẩy)', required: true, value: cur.skills || '' },
        { name: 'bio', label: 'Giới thiệu ngắn', type: 'textarea', rows: 3, value: cur.bio || '' },
        { name: 'availability', label: 'Thời gian rảnh (vd: tối thứ 3, 5 sau 20h)', value: cur.availability || '' }],
      html: cur.active ? '<button type="button" id="mentor-stop" class="self-start font-label text-label-sm text-light-primary hover:underline">Tạm ngừng làm mentor</button>' : '',
      onSubmit: function (v) { return api.put('/api/mentors/me', v).then(function (r) { ui.toast(r.message); load(); }); } });
    setTimeout(function () { var s = document.getElementById('mentor-stop'); if (s) s.addEventListener('click', function () { api.del('/api/mentors/me').then(function () { ui.toast('Đã tạm ngừng'); document.querySelector('.mmc-overlay [data-close]').click(); load(); }); }); }, 50);
  });
  // Mở từ AI Planner: ?mentor=ID&topic=… tự mở hộp đặt lịch với lời nhắn soạn sẵn
  var PRE = { id: new URLSearchParams(location.search).get('mentor'), topic: new URLSearchParams(location.search).get('topic') };
  ui.load('mentor-app', function () {
    return load().then(function () {
      if (!PRE.id) return;
      var b = app.querySelector('[data-book="' + PRE.id.replace(/\D/g, '') + '"]');
      if (b) { b.scrollIntoView({ block: 'center' }); b.click(); }
      PRE.id = null; setTimeout(function () { PRE.topic = null; }, 500);
    });
  });
})();
