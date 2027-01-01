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
        var sub = [ev.isOnline ? 'Trực tuyến' : ev.location, ev.registered + ' đăng ký trên web' + (ev.registrations ? ' + ' + ev.registrations + ' ngoài web' : '') + (ev.capacity ? ' / ' + ev.capacity + ' chỗ' : ''),
          ev.checkedIn ? ev.checkedIn + ' đã quét vé' : '', ev.isOpen ? (past ? 'vẫn mở đăng ký' : 'đang mở đăng ký') : 'đã đóng đăng ký',
          ev.surveyCount ? 'đánh giá ' + ev.surveyAvg + '★ (' + ev.surveyCount + ' phiếu)' : ''].filter(Boolean).join(' • ');
        return '<button type="button" data-event="' + ev.id + '" class="text-left p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs hover:border-light-outline" title="Bấm để sửa sự kiện">' +
          '<span class="w-full flex items-center justify-between gap-gutter-sm"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(ev.title) + '</span>' +
          '<span data-design-text-token="mono-sm" class="font-mono text-mono-sm ' + (past ? 'text-light-outline' : 'text-light-primary') + ' tabular-nums">' + ui.fmtDate(ev.eventDate) + '</span></span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm ' + (past && ev.isOpen ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(sub) + '</span>' +
          (ev.description ? '<span class="font-body text-body-sm text-light-on-surface-variant line-clamp-2">' + esc(ev.description) + '</span>' : '') + '</button>';
      }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">' + (scope === 'upcoming' ? 'Chưa có sự kiện sắp diễn ra. Bấm "Tạo sự kiện mới".' : 'Không có sự kiện.') + '</p>');
    });
  }

  // Biểu mẫu đăng ký: mỗi dòng một câu hỏi "Câu hỏi | loại | lựa chọn 1; lựa chọn 2 | *"
  var TYPE_VI = { text: 'chữ', textarea: 'đoạn', select: 'chọn', checkbox: 'xác nhận' };
  function fieldsToText(ff) {
    return (ff || []).map(function (f) {
      return [f.label, TYPE_VI[f.type] || 'chữ', f.type === 'select' ? (f.options || []).join('; ') : '', f.required ? '*' : ''].join(' | ').replace(/( \| )+$/, '');
    }).join('\n');
  }
  function textToFields(t) {
    var rev = { 'chữ': 'text', 'chu': 'text', 'đoạn': 'textarea', 'doan': 'textarea', 'chọn': 'select', 'chon': 'select', 'xác nhận': 'checkbox', 'xac nhan': 'checkbox' };
    return String(t || '').split('\n').map(function (line) {
      var p = line.split('|').map(function (x) { return x.trim(); });
      if (!p[0]) return null;
      var type = rev[(p[1] || 'chữ').toLowerCase()] || 'text';
      return { label: p[0], type: type, options: type === 'select' ? (p[2] || '').split(';').map(function (x) { return x.trim(); }).filter(Boolean) : [],
        required: p.indexOf('*') > 0 };
    }).filter(Boolean);
  }

  function modal(ev) {
    var isNew = !ev;
    ev = ev || {};
    var m = ui.modal({
      title: isNew ? 'Tạo sự kiện mới' : 'Sửa sự kiện', submitLabel: isNew ? 'Tạo sự kiện' : 'Lưu thay đổi',
      fields: [
        { name: 'title', label: 'Tên sự kiện', required: true, value: ev.title },
        { name: 'eventDate', label: 'Ngày diễn ra', type: 'date', required: true, value: ev.eventDate },
        { name: 'startTime', label: 'Giờ bắt đầu (không bắt buộc)', type: 'time', value: ev.startTime || '' },
        { name: 'endTime', label: 'Giờ kết thúc (không bắt buộc)', type: 'time', value: ev.endTime || '' },
        { name: 'location', label: 'Địa điểm', value: ev.location, placeholder: 'Hội trường / Trực tuyến' },
        { name: 'capacity', label: 'Số chỗ tối đa (để trống = không giới hạn)', type: 'number', min: 1, value: ev.capacity },
        { name: 'registrations', label: 'Số người đăng ký ngoài web (Zalo, form giấy…)', type: 'number', min: 0, value: ev.registrations || 0 },
        { name: 'isOpen', label: 'Đang mở đăng ký', type: 'checkbox', value: isNew ? true : ev.isOpen },
        { name: 'description', label: 'Mô tả', type: 'textarea', value: ev.description },
        { name: 'formText', label: 'Câu hỏi khi đăng ký (biểu mẫu)', type: 'textarea', rows: 4, value: fieldsToText(ev.formFields),
          placeholder: 'Bạn học lớp nào? | chữ | | *\nKỹ năng muốn học | chọn | Thiết kế; Lập trình; Dữ liệu | *\nSize áo | chọn | S; M; L; XL\nĐồng ý chụp ảnh tại sự kiện | xác nhận',
          hint: 'Mỗi dòng một câu hỏi: Câu hỏi | loại (chữ, đoạn, chọn, xác nhận) | các lựa chọn cách nhau dấu ; | * nếu bắt buộc. Tối đa 10 câu.' },
        { name: 'certificateEnabled', label: 'Tự cấp giấy chứng nhận khi điểm danh (quét vé QR hoặc buổi điểm danh gắn với sự kiện)', type: 'checkbox', value: isNew ? true : ev.certificateEnabled !== false },
        { name: 'isOnline', label: 'Sự kiện trực tuyến (tự tạo phòng họp Jitsi, người đăng ký thấy link vào phòng)', type: 'checkbox', value: !!ev.isOnline },
        { name: 'meetLink', label: 'Link phòng họp (để trống = tự tạo khi bật trực tuyến)', value: ev.meetLink || '', placeholder: 'https://meet.google.com/… hoặc https://zoom.us/…' },
        { name: 'surveyEnabled', label: 'Gửi phiếu đánh giá sau sự kiện', type: 'checkbox', value: isNew ? true : ev.surveyEnabled !== false }
      ],
      html: isNew ? '' : '<div class="flex flex-wrap gap-gutter-sm"><button type="button" data-show-regs class="' + A.BTN_MD_SECONDARY + '">Danh sách đăng ký trên web (' + ev.registered + ')</button>' +
        '<a href="su-kien-truc-tiep.html?id=' + ev.id + '" class="' + A.BTN_MD_SECONDARY + '">Xem trực tiếp</a>' +
        '<a href="quet-ve.html" class="' + A.BTN_MD_SECONDARY + '">Quét vé QR tại cửa</a><button type="button" data-survey class="' + A.BTN_MD_SECONDARY + '">Kết quả đánh giá' + (ev.surveyCount ? ' (' + ev.surveyCount + ')' : '') + '</button>' +
        '<button type="button" data-delete-event class="font-label text-label-md text-light-primary hover:underline">Xóa sự kiện này</button></div>',
      onSubmit: function (v) {
        v.formFields = textToFields(v.formText); delete v.formText;
        if (!v.isOnline && !v.meetLink) v.meetLink = '';
        var p = isNew ? api.post('/api/admin/events', v) : api.put('/api/admin/events/' + ev.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã tạo sự kiện' : 'Đã lưu sự kiện'); load(); });
      }
    });
    var sv = m.el.querySelector('[data-survey]');
    if (sv) sv.addEventListener('click', function () { m.close(); survey(ev, false); });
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

  function survey(ev, ai) {
    api.get('/api/admin/surveys/' + ev.id + (ai ? '?ai=1' : '')).then(function (d) {
      var a = d.avg || {}, dist = {};
      (d.distribution || []).forEach(function (x) { dist[x.rating] = x.n; });
      var bar = function (n) { var c = dist[n] || 0, w = d.count ? Math.round(c / d.count * 100) : 0;
        return '<li class="grid grid-cols-[3rem_1fr_3rem] items-center gap-gutter-xs font-body text-body-sm"><span>' + n + '★</span><span class="h-2 rounded-sm bg-light-surface-container-high overflow-hidden"><span class="block h-full bg-light-primary" style="width:' + w + '%"></span></span><span class="text-right tabular-nums">' + c + '</span></li>'; };
      var m = ui.modal({ title: 'Đánh giá: ' + ev.title, wide: true, cancelLabel: 'Đóng',
        description: d.count + ' / ' + d.registered + ' người đã đánh giá.' + (ev.surveySentAt ? ' Phiếu đã gửi ' + A.fmtDateTime(ev.surveySentAt) + '.' : ' Phiếu tự gửi sáng hôm sau sự kiện.'),
        html: '<div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-sm">' + [['Tổng thể', a.rating], ['Nội dung', a.content], ['Tổ chức', a.organize], ['Muốn tham gia lại', a.again]].map(function (k) {
            return '<div class="p-gutter-sm rounded border border-light-outline-variant flex flex-col"><span class="font-label text-label-sm text-light-on-surface-variant">' + k[0] + '</span><span class="font-headline text-headline-md tabular-nums">' + (k[1] != null ? k[1] + '★' : '–') + '</span></div>';
          }).join('') + '</div><ul class="flex flex-col gap-1">' + [5, 4, 3, 2, 1].map(bar).join('') + '</ul>' +
          (d.aiSummary ? '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm whitespace-pre-line"><b>AI tóm tắt góp ý</b>\n' + esc(d.aiSummary) + '</div>' : '') +
          '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-sv-ai class="' + A.BTN_MD_SECONDARY + '">AI tóm tắt góp ý</button><button type="button" data-sv-send class="' + A.BTN_MD_SECONDARY + '">Gửi (lại) phiếu cho người chưa đánh giá</button></div>' +
          (d.comments.length ? '<h3 class="font-title text-title-md">Góp ý (' + d.comments.length + ')</h3><ul class="flex flex-col gap-gutter-xs max-h-[40vh] overflow-y-auto">' + d.comments.map(function (c) {
            return '<li class="p-gutter-sm rounded border border-light-outline-variant font-body text-body-sm"><b>' + c.rating + '★</b> ' + esc(c.comment) + '</li>'; }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có góp ý bằng chữ.</p>') });
      m.el.addEventListener('click', function (e) {
        if (e.target.closest('[data-sv-ai]')) { m.close(); survey(ev, true); }
        var s = e.target.closest('[data-sv-send]');
        if (s) A.action(s, api.post('/api/admin/surveys/' + ev.id + '/send', {}), function (r) { return r.message; });
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  function registrations(ev) {
    api.get('/api/admin/events/' + ev.id + '/registrations').then(function (d) {
      var list = d.registrations, ff = d.formFields || [];
      var m = ui.modal({
        title: 'Đăng ký: ' + ev.title, cancelLabel: 'Đóng', wide: true,
        description: list.length + ' người đăng ký trên web' + (ev.capacity ? ' / ' + ev.capacity + ' chỗ' : '') + '. Thông tin liên lạc cá nhân, chỉ dùng cho ban tổ chức.',
        html: (list.length ? '<div class="overflow-x-auto max-h-[55vh]"><table class="w-full text-left"><thead><tr class="border-b border-light-outline-variant">' +
          ['Họ tên', 'Email', 'Điện thoại', 'Trường', 'Ghi chú'].concat(ff.map(function (f) { return esc(f.label); })).concat(['Lúc', 'Có mặt', 'Chứng nhận', '']).map(function (h) { return '<th class="py-2 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + h + '</th>'; }).join('') + '</tr></thead><tbody>' +
          list.map(function (r) {
            return '<tr class="border-b border-light-outline-variant font-body text-body-sm"><td class="py-1.5 pr-gutter-sm">' + esc(r.fullName) + '</td><td class="pr-gutter-sm">' + esc(r.email || '') + '</td><td class="pr-gutter-sm">' + esc(r.phone || '') +
              '</td><td class="pr-gutter-sm">' + esc(r.school || '') + '</td><td class="pr-gutter-sm">' + esc(r.note || '') + '</td>' +
              ff.map(function (f) { var a = r.answers && r.answers[f.key]; return '<td class="pr-gutter-sm">' + esc(a === true ? 'Có' : a === false ? 'Không' : (a || '')) + '</td>'; }).join('') +
              '<td class="pr-gutter-sm whitespace-nowrap">' + esc(A.fmtDateTime(r.createdAt)) + '</td>' +
              '<td class="pr-gutter-sm whitespace-nowrap">' + (r.checkedInAt ? '<span class="text-light-secondary">' + esc(ui.fmtTime(r.checkedInAt)) + '</span>' : '–') + '</td>' +
              '<td class="pr-gutter-sm whitespace-nowrap">' + (r.certificate ? '<a href="../chung-nhan.html?code=' + encodeURIComponent(r.certificate) + '" target="_blank" rel="noopener" class="text-light-secondary hover:underline">' + esc(r.certificate) + '</a>'
                : (r.userId ? '<button type="button" data-cert="' + r.userId + '" class="' + A.BTN_SM + '">Cấp</button>' : '')) + '</td>' +
              '<td><button type="button" data-rm-reg="' + r.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></td></tr>';
          }).join('') + '</tbody></table></div>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có ai đăng ký trên web.</p>') +
          (list.length ? '<div class="flex flex-wrap gap-gutter-sm"><button type="button" data-export-regs class="' + A.BTN_MD_SECONDARY + '">Xuất Excel</button>' +
            '<button type="button" data-cert-all class="' + A.BTN_MD_SECONDARY + '">Cấp chứng nhận cho tất cả</button>' +
            '<button type="button" data-remind-pv class="' + A.BTN_MD_SECONDARY + '">Xem email nhắc</button></div>' : '')
      });
      m.el.addEventListener('click', function (e) {
        var x = e.target.closest('[data-export-regs]');
        if (x) A.download(x, '/api/admin/events/' + ev.id + '/registrations/export');
        var reopen = function () { m.close(); load().then(function () { registrations(events.filter(function (y) { return y.id === ev.id; })[0] || ev); }); };
        var rp = e.target.closest('[data-remind-pv]');
        if (rp) A.action(rp, api.post('/api/admin/events/' + ev.id + '/reminder-preview', {})).then(function (r) {
          ui.emailPreview('Email nhắc: ' + ev.title, r.page, 'Tự gửi người đăng ký vào ngày ' + ui.fmtDate(r.sendsOn) + ' (1 ngày trước sự kiện), mỗi người có mã vé riêng.');
        });
        var c1 = e.target.closest('[data-cert]');
        if (c1) A.action(c1, api.post('/api/admin/events/' + ev.id + '/certificates', { userIds: [Number(c1.getAttribute('data-cert'))] }), 'Đã cấp giấy chứng nhận').then(reopen);
        var ca = e.target.closest('[data-cert-all]');
        if (ca) ui.confirm('Cấp giấy chứng nhận cho tất cả người đăng ký?', 'Người đã có giấy sẽ không bị cấp trùng. Mỗi người nhận thông báo kèm mã kiểm tra.', 'Cấp chứng nhận').then(function (ok) {
          if (ok) A.action(ca, api.post('/api/admin/events/' + ev.id + '/certificates', { all: true }), null).then(function (r) { if (r) ui.toast(r.message); reopen(); });
        });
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
