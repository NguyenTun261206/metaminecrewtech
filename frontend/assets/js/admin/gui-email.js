/* Admin › Gửi email thành viên: chọn người nhận, AI soạn giúp, xem trước số người nhận, lịch sử gửi */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INP = ui.INPUT_CLS, groups = [], events = [], cfg = {};

  function audience() {
    var t = document.getElementById('em-type').value, x = document.getElementById('em-target');
    if (t === 'GROUP' || t === 'EVENT') return x.value ? t + ':' + x.value : '';
    if (t === 'USER') return x.value.trim() ? 'USER:' + x.value.trim() : '';
    return t;
  }
  function audienceLabel() {
    var t = document.getElementById('em-type'), x = document.getElementById('em-target');
    var base = t.options[t.selectedIndex].text;
    if (x && x.tagName === 'SELECT' && x.value) return base + ': ' + x.options[x.selectedIndex].text;
    if (x && x.tagName === 'INPUT' && x.value) return base + ': ' + x.value.trim();
    return base;
  }
  function targetField() {
    var t = document.getElementById('em-type').value, box = document.getElementById('em-target-box');
    if (t === 'GROUP') box.innerHTML = '<label class="flex flex-col gap-1"><span class="font-label text-label-md">Nhóm</span><select id="em-target" class="' + INP + '">' +
      (groups.length ? groups.map(function (g) { return '<option value="' + g.id + '">' + esc(g.name) + ' (' + g.memberCount + ' người)</option>'; }).join('') : '<option value="">Chưa có nhóm</option>') + '</select></label>';
    else if (t === 'EVENT') box.innerHTML = '<label class="flex flex-col gap-1"><span class="font-label text-label-md">Sự kiện</span><select id="em-target" class="' + INP + '">' +
      (events.length ? events.map(function (e) { return '<option value="' + e.id + '">' + esc(e.title) + ' · ' + esc(ui.fmtDate(e.eventDate)) + ' (' + e.registered + ' đăng ký)</option>'; }).join('') : '<option value="">Chưa có sự kiện</option>') + '</select></label>';
    else if (t === 'USER') box.innerHTML = '<label class="flex flex-col gap-1"><span class="font-label text-label-md">Tên đăng nhập hoặc email</span><input id="em-target" class="' + INP + '" placeholder="vd: minhquan_bk"></label>';
    else box.innerHTML = '';
    preview();
  }
  var pt = null;
  function preview() {
    clearTimeout(pt);
    pt = setTimeout(function () {
      var a = audience(), out = document.getElementById('em-count');
      if (!a) { out.textContent = 'Chọn người nhận'; return; }
      api.get('/api/admin/email/preview?audience=' + encodeURIComponent(a)).then(function (d) {
        out.innerHTML = '<b>' + d.recipients + '</b> người sẽ nhận' + (d.optedOut ? ' · ' + d.optedOut + ' người đã tắt nhận email chung' : '') +
          (d.unverified ? ' · ' + d.unverified + ' tài khoản chưa xác thực email (không gửi)' : '');
      }, function (e) { out.textContent = e.message; });
    }, 250);
  }
  function render() {
    var box = document.getElementById('email-compose');
    box.innerHTML = (cfg.mailEnabled ? '' : '<p class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm">Web chưa bật gửi email. Đặt RESEND_API_KEY và MAIL_FROM trong cấu hình máy chủ (dịch vụ metamindcrew-api) rồi tải lại trang.</p>') +
      '<div class="grid grid-cols-1 md:grid-cols-2 gap-gutter-md"><label class="flex flex-col gap-1"><span class="font-label text-label-md">Gửi tới</span><select id="em-type" class="' + INP + '">' +
      '<option value="ALL">Tất cả thành viên</option><option value="MEMBERS">Chỉ thành viên thường</option><option value="LEADERS">Leader và Admin</option><option value="GROUP">Một nhóm</option><option value="EVENT">Người đăng ký sự kiện</option><option value="USER">Một người</option></select></label>' +
      '<div id="em-target-box"></div></div>' +
      '<p id="em-count" role="status" class="font-body text-body-sm text-light-on-surface-variant">Đang đếm…</p>' +
      '<details class="rounded border border-light-outline-variant p-gutter-sm"><summary class="cursor-pointer font-label text-label-md">AI soạn giúp</summary><div class="flex flex-col gap-gutter-sm pt-gutter-sm">' +
      '<textarea id="em-idea" rows="2" class="' + INP + '" placeholder="Ý chính, vd: mời workshop Git cơ bản tối thứ 6 tuần này 19h phòng B2, mang laptop"></textarea>' +
      '<button type="button" id="em-ai" class="' + A.BTN_SM + ' self-start">Soạn bằng AI</button></div></details>' +
      '<label class="flex flex-col gap-1"><span class="font-label text-label-md">Tiêu đề *</span><input id="em-subject" maxlength="200" class="' + INP + '"></label>' +
      '<label class="flex flex-col gap-1"><span class="font-label text-label-md">Nội dung *</span><textarea id="em-body" rows="10" maxlength="10000" class="' + INP + '" placeholder="Viết như tin nhắn bình thường. Cách một dòng trống để sang đoạn mới, **chữ** để in đậm. Lời chào \'Chào <tên>\' được thêm tự động."></textarea></label>' +
      '<div class="flex flex-wrap gap-gutter-sm justify-end"><button type="button" id="em-preview" class="' + ui.BTN_SECONDARY + '">Xem trước</button><button type="button" id="em-test" class="' + ui.BTN_SECONDARY + '">Gửi thử cho tôi</button><button type="button" id="em-send" class="' + ui.BTN_PRIMARY + '"' + (cfg.mailEnabled ? '' : ' disabled') + '>Gửi email</button></div>';
    targetField();
  }
  function loadHistory() {
    return api.get('/api/admin/email/history').then(function (d) {
      ui.renderInto('email-history', d.items.length ? d.items.map(function (c) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-1"><span class="font-label text-label-md" data-no-i18n>' + esc(c.subject) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(c.audience) + ' · ' + esc(A.fmtDateTime(c.createdAt)) + (c.byName ? ' · ' + esc(c.byName) : '') + '</span>' +
          '<span class="font-label text-label-sm">' + (c.finishedAt ? 'Đã gửi ' + c.sent + '/' + c.recipients + (c.failed ? ' · ' + c.failed + ' lỗi' : '') : 'Đang gửi ' + c.sent + '/' + c.recipients + '…') + '</span></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa gửi đợt nào.</li>');
    });
  }
  function loadNewsletter() {
    return api.get('/api/admin/newsletter/preview').then(function (d) {
      var c = d.counts, parts = [];
      if (c.projects) parts.push(c.projects + ' dự án mới');
      if (c.events) parts.push(c.events + ' sự kiện sắp tới');
      if (c.posts) parts.push(c.posts + ' bài nổi bật');
      if (c.articles) parts.push(c.articles + ' bài báo');
      if (c.newMembers) parts.push(c.newMembers + ' thành viên mới');
      ui.renderInto('newsletter-box',
        '<p class="font-body text-body-sm text-light-on-surface">' + (d.enabled ? 'Tự gửi <b>' + esc(d.nextRun) + '</b> mỗi tuần' : 'Đang <b>tắt</b> tự gửi (bật ở Điều khiển hệ thống)') +
          (d.sentThisWeek ? ' · tuần này <b>đã gửi</b>' : '') + '.</p>' +
        '<p class="font-body text-body-sm text-light-on-surface-variant">' + (d.empty ? '7 ngày qua chưa có dự án, sự kiện hay bài nổi bật nào nên bản tin sẽ không gửi.' : 'Tuần này có: ' + esc(parts.join(', ')) + '.') +
          ' Người nhận: <b>' + d.recipients + '</b>.</p>' +
        '<div class="flex flex-wrap gap-gutter-xs"><button type="button" id="nl-preview" class="' + A.BTN_SM + '">Xem trước</button>' +
        '<button type="button" id="nl-test" class="' + A.BTN_SM + '"' + (d.mailEnabled ? '' : ' disabled') + '>Gửi thử cho tôi</button>' +
        '<button type="button" id="nl-send" data-n="' + d.recipients + '" class="' + A.BTN_SM + '"' + (d.mailEnabled && !d.empty && !d.sentThisWeek ? '' : ' disabled') + '>Gửi ngay</button></div>');
    });
  }
  function payload(aud) {
    return { audience: aud, audienceLabel: aud.indexOf('USER:') === 0 && aud !== audience() ? 'Gửi thử' : audienceLabel(), subject: document.getElementById('em-subject').value.trim(), body: document.getElementById('em-body').value };
  }
  document.addEventListener('change', function (e) { if (e.target.id === 'em-type') targetField(); else if (e.target.id === 'em-target') preview(); });
  document.addEventListener('input', function (e) { if (e.target.id === 'em-target' && e.target.tagName === 'INPUT') preview(); });
  document.addEventListener('click', function (e) {
    var ai = e.target.closest('#em-ai');
    if (ai) return A.action(ai, api.post('/api/ai/assist', { kind: 'email_draft', idea: document.getElementById('em-idea').value })).then(function (r) {
      document.getElementById('em-subject').value = r.subject || ''; document.getElementById('em-body').value = r.body || ''; ui.toast('AI đã soạn, bạn đọc lại trước khi gửi');
    });
    var pv = e.target.closest('#em-preview');
    if (pv) return A.action(pv, api.post('/api/admin/email/render', { subject: document.getElementById('em-subject').value, body: document.getElementById('em-body').value })).then(function (r) {
      ui.emailPreview('Xem trước: ' + r.subject, r.page);
    });
    var nlv = e.target.closest('#nl-preview');
    if (nlv) return A.action(nlv, api.get('/api/admin/newsletter/preview')).then(function (r) { ui.emailPreview('Xem trước: ' + r.subject, r.page, 'Nội dung tự lấy từ 7 ngày qua. Lời chào dùng tên từng người.'); });
    var nlt = e.target.closest('#nl-test');
    if (nlt) return A.action(nlt, api.post('/api/admin/newsletter/send', { test: true })).then(function (r) { ui.toast(r.message); });
    var nls = e.target.closest('#nl-send');
    if (nls) return ui.confirm('Gửi bản tin tuần ngay?', 'Gửi tới ' + nls.getAttribute('data-n') + ' người. Mỗi tuần chỉ nên gửi một lần.', 'Gửi').then(function (ok) {
      if (ok) A.action(nls, api.post('/api/admin/newsletter/send', {})).then(function (r) { ui.toast(r.message); loadNewsletter(); loadHistory(); setTimeout(loadHistory, 15000); });
    });
    var test = e.target.closest('#em-test');
    if (test) { var me = MMC.Auth.user(); return A.action(test, api.post('/api/admin/email/send', payload('USER:' + me.username))).then(function (r) { ui.toast(r.message); loadHistory(); }); }
    var send = e.target.closest('#em-send');
    if (!send) return;
    var p = payload(audience());
    if (!p.audience) return ui.toast('Chọn người nhận', 'error');
    if (!p.subject || !p.body.trim()) return ui.toast('Nhập tiêu đề và nội dung', 'error');
    ui.confirm('Gửi email "' + p.subject + '"?', document.getElementById('em-count').textContent + '. Email đã gửi không thu hồi được.', 'Gửi').then(function (ok) {
      if (ok) A.action(send, api.post('/api/admin/email/send', p)).then(function (r) { ui.toast(r.message); loadHistory(); setTimeout(loadHistory, 15000); });
    });
  });
  A.ready.then(function () {
    if (A.denied) return;
    Promise.all([api.cached('/api/public/config', 60000, { auth: false }).catch(function () { return {}; }),
      api.get('/api/leader/groups').catch(function () { return { groups: [] }; }),
      api.get('/api/admin/events?scope=all').catch(function () { return { events: [] }; })]).then(function (r) {
      cfg = r[0]; groups = r[1].groups || []; events = (r[2].events || []).slice().reverse();
      render();
    });
    ui.load('email-history', loadHistory);
    ui.load('newsletter-box', loadNewsletter);
  });
})();
