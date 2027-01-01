/* Admin › Sự kiện trực tiếp: số người đã điểm danh theo thời gian thực (tự cập nhật 5 giây), người tới theo 10 phút, danh sách chưa tới, nhắn nhanh người vắng */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var sel = document.getElementById('live-event'), box = document.getElementById('live-app');
  var evId = null, timer = null, last = null, q = '';
  function kpi(label, v, sub) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
      '<span class="font-label text-label-md text-light-on-surface-variant">' + esc(label) + '</span><span class="font-headline text-headline-md tabular-nums">' + v + '</span>' +
      (sub ? '<span class="font-label text-label-sm text-light-on-surface-variant">' + sub + '</span>' : '') + '</div>';
  }
  function timeline(t) {
    if (!t.length) return '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa ai điểm danh.</p>';
    var max = Math.max.apply(null, t.map(function (x) { return x.value; }));
    return '<div class="flex items-end gap-1.5 h-32 border-b border-light-outline-variant overflow-x-auto" role="img" aria-label="Người tới theo 10 phút: ' + t.map(function (x) { return x.label + ' ' + x.value; }).join(', ') + '">' +
      t.map(function (x) {
        return '<div class="flex flex-col items-center justify-end h-full gap-0.5 min-w-[34px]"><span class="font-label text-[11px] tabular-nums text-light-on-surface-variant">' + x.value + '</span>' +
          '<div class="w-6 rounded-t bg-light-primary" style="height:' + Math.max(6, Math.round(x.value * 100 / max)) + '%"></div></div>';
      }).join('') + '</div><div class="flex gap-1.5 overflow-x-auto font-label text-[11px] text-light-on-surface-variant" aria-hidden="true">' +
      t.map(function (x) { return '<span class="min-w-[34px] text-center">' + esc(x.label) + '</span>'; }).join('') + '</div>';
  }
  function render(d) {
    last = d;
    var e = d.event, notIn = d.notArrived.filter(function (r) { return !q || (r.fullName + ' ' + (r.school || '')).toLowerCase().indexOf(q) >= 0; });
    var when = ui.fmtDate(e.eventDate) + (e.startTime ? ' · ' + e.startTime + (e.endTime ? '–' + e.endTime : '') : '') + ' · ' + (e.isOnline ? 'Trực tuyến' : (e.location || ''));
    box.innerHTML =
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><div class="flex flex-col"><h2 class="font-title text-title-lg">' + esc(e.title) + '</h2><span class="font-body text-body-sm text-light-on-surface-variant">' + esc(when) + '</span></div>' +
      '<span class="inline-flex items-center gap-1.5 font-label text-label-sm text-light-on-surface-variant"><span class="w-2 h-2 rounded-full bg-light-secondary animate-pulse" aria-hidden="true"></span>Tự cập nhật mỗi 5 giây · ' + esc(ui.fmtTime(d.serverTime)) + '</span></div>' +
      '<div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-md">' + kpi('Đã đăng ký', d.registered, e.capacity ? 'Giới hạn ' + e.capacity : '') + kpi('Đã tới', d.checkedIn, d.rate + '%') +
        kpi('Chưa tới', d.notArrived.length, '') + kpi('Đang online trên web', d.notArrived.filter(function (r) { return r.online; }).length, 'trong số chưa tới') + '</div>' +
      '<div class="h-3 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuemin="0" aria-valuemax="100" aria-valuenow="' + d.rate + '" aria-label="Tỉ lệ đã tới"><div class="h-full bg-light-primary transition-all" style="width:' + d.rate + '%"></div></div>' +
      '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg">' +
        '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md"><h3 class="font-title text-title-md">Người tới theo 10 phút</h3>' + timeline(d.timeline) +
          '<h3 class="font-title text-title-md pt-gutter-sm">Vừa điểm danh</h3>' + (d.recent.length ? '<ul class="flex flex-col divide-y divide-light-outline-variant">' + d.recent.map(function (r) {
            return '<li class="py-1.5 flex justify-between gap-gutter-sm font-body text-body-sm"><span data-no-i18n>' + esc(r.fullName) + '</span><span class="tabular-nums text-light-on-surface-variant">' + esc(ui.fmtTime(r.checkedInAt)) + '</span></li>';
          }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có.</p>') + '</section>' +
        '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md"><div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h3 class="font-title text-title-md">Chưa tới (' + d.notArrived.length + ')</h3>' +
          '<button type="button" id="live-nudge" class="' + A.BTN_SM_ACCENT + '"' + (d.notArrived.some(function (r) { return r.userId; }) ? '' : ' disabled') + '>Nhắn người chưa tới</button></div>' +
          (d.nudgedAt ? '<p class="font-label text-label-sm text-light-on-surface-variant">Đã nhắn lúc ' + esc(ui.fmtTime(d.nudgedAt)) + '</p>' : '') +
          '<input id="live-q" type="search" placeholder="Tìm tên, trường" value="' + esc(q) + '" aria-label="Tìm người chưa tới" class="h-10 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest">' +
          (notIn.length ? '<ul class="flex flex-col divide-y divide-light-outline-variant max-h-[420px] overflow-y-auto">' + notIn.map(function (r) {
            return '<li class="py-1.5 flex items-center justify-between gap-gutter-sm"><span class="flex flex-col min-w-0"><span class="font-body text-body-sm" data-no-i18n>' + esc(r.fullName) + '</span>' +
              '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(r.school || (r.userId ? '' : 'Khách, không có tài khoản')) + '</span></span>' +
              (r.online ? A.badge('Đang online', 'ok') : '') + '</li>';
          }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">' + (d.notArrived.length ? 'Không ai khớp.' : 'Mọi người đã tới đủ.') + '</p>') + '</section></div>';
  }
  function poll() {
    clearTimeout(timer);
    if (!evId) return;
    api.get('/api/admin/events/' + evId + '/live').then(function (d) {
      var f = document.activeElement && document.activeElement.id === 'live-q';
      render(d);
      if (f) { var i = document.getElementById('live-q'); i.focus(); i.setSelectionRange(q.length, q.length); }
    }, function (er) { box.innerHTML = '<p class="font-body text-body-sm text-light-error">' + esc(er.message) + '</p>'; }).then(function () {
      timer = setTimeout(poll, document.hidden ? 30000 : 5000);
    });
  }
  document.addEventListener('visibilitychange', function () { if (!document.hidden) poll(); });
  document.addEventListener('input', function (e) { if (e.target.id === 'live-q') { q = e.target.value.trim().toLowerCase(); if (last) render(last); var i = document.getElementById('live-q'); i.focus(); i.setSelectionRange(i.value.length, i.value.length); } });
  document.addEventListener('click', function (e) {
    if (!e.target.closest('#live-nudge')) return;
    ui.modal({ title: 'Nhắn người chưa tới', description: 'Gửi thông báo trên web (và email/Telegram nếu họ bật) tới người đã đăng ký mà chưa điểm danh. Mỗi 10 phút nhắn tối đa một lần.', submitLabel: 'Gửi',
      fields: [{ name: 'message', label: 'Lời nhắn (để trống dùng câu mặc định)', type: 'textarea', rows: 3, placeholder: 'Sự kiện đang diễn ra tại… Ban tổ chức đang chờ bạn!' }],
      onSubmit: function (v) { return api.post('/api/admin/events/' + evId + '/nudge', v).then(function (r) { ui.toast('Đã nhắn ' + r.count + ' người'); poll(); }); } });
  });
  sel.addEventListener('change', function () { evId = sel.value; try { history.replaceState(null, '', '?id=' + evId); } catch (x) {} poll(); });
  A.ready.then(function () {
    if (A.denied) return;
    api.get('/api/admin/events').then(function (r) {
      var list = (r.events || r.items || r).slice ? (r.events || r.items || r) : [];
      var today = new Date().toISOString().slice(0, 10);
      list.sort(function (a, b) { return Math.abs(new Date(a.eventDate) - new Date(today)) - Math.abs(new Date(b.eventDate) - new Date(today)); });
      if (!list.length) { box.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có sự kiện nào. Tạo ở Quản lý sự kiện.</p>'; return; }
      sel.innerHTML = list.map(function (ev) { return '<option value="' + ev.id + '">' + esc(ui.fmtDate(ev.eventDate) + ' · ' + ev.title) + '</option>'; }).join('');
      var want = new URLSearchParams(location.search).get('id');
      evId = want && list.some(function (ev) { return String(ev.id) === want; }) ? want : String(list[0].id);
      sel.value = evId;
      poll();
    }, function (er) { box.innerHTML = '<p class="font-body text-body-sm text-light-error">' + esc(er.message) + '</p>'; });
  });
})();
