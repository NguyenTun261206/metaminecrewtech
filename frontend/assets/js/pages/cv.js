/* Tạo CV từ hồ sơ: gom dự án, chứng nhận, kỹ năng, hoạt động thật trên web; sửa phần tự viết; in / lưu PDF */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  if (!MMC.Auth.token()) { location.replace('dang-nhap.html?next=' + encodeURIComponent(location.pathname + location.search)); return; }
  var app = document.getElementById('cv-app');
  var other = new URLSearchParams(location.search).get('u');
  var d = null, cv = null;
  var SECTIONS = { skills: 'Kỹ năng', experiences: 'Kinh nghiệm', projects: 'Dự án', certificates: 'Chứng nhận', events: 'Sự kiện đã tham gia', challenges: 'Thử thách', courses: 'Khóa học', community: 'Hoạt động cộng đồng' };
  var LV = ['', 'Mới học', 'Cơ bản', 'Khá', 'Tốt', 'Thành thạo'];

  var st = document.createElement('style');
  st.textContent = '@media print{body{background:#fff!important}header,footer,nav,[data-no-print],#mmc-chatbot,.mmc-toasts,#site-banner{display:none!important}main,section{padding:0!important;margin:0!important;border:0!important;background:#fff!important}' +
    '#cv-paper{box-shadow:none!important;border:0!important;width:100%!important;max-width:none!important;padding:0!important}@page{size:A4;margin:14mm}}' +
    '#cv-paper{font-family:Inter,system-ui,sans-serif;color:#1F1B17}#cv-paper h3{break-after:avoid}#cv-paper li{break-inside:avoid}';
  document.head.appendChild(st);

  function hidden(k) { return (cv.hide || []).indexOf(k) >= 0; }
  function sec(k, body) {
    if (!body || hidden(k)) return '';
    return '<section class="flex flex-col gap-1.5"><h3 class="text-[13px] font-bold uppercase tracking-wide border-b border-current pb-0.5" style="color:var(--cv-accent)">' + SECTIONS[k] + '</h3>' + body + '</section>';
  }
  function paper() {
    var u = d.user, tpl = cv.template || 'classic', compact = tpl === 'compact';
    var contact = [u.email, cv.phone, cv.address, u.school].filter(Boolean).map(esc).join(' · ');
    var socials = Object.keys(d.socials || {}).map(function (k) { return esc(d.socials[k].replace(/^https?:\/\/(www\.)?/, '')); }).join(' · ');
    var skills = (d.skills || []).length ? '<ul class="grid grid-cols-2 gap-x-4 gap-y-1">' + d.skills.map(function (s) { return '<li>' + esc(s.name) + ' <span class="opacity-70">– ' + LV[s.level] + '</span></li>'; }).join('') + '</ul>' : '';
    var exps = (cv.experiences || []).concat(((d.profile || {}).experiences || []).map(function (e) { return typeof e === 'string' ? { title: e } : { title: e.title || e.role || '', org: e.org || e.company || '', time: e.time || e.period || '', desc: e.desc || e.description || '' }; }));
    var expHtml = exps.length ? '<ul class="flex flex-col gap-2">' + exps.map(function (e) {
      return '<li><div class="flex justify-between gap-2"><b>' + esc(e.title) + (e.org ? ' – ' + esc(e.org) : '') + '</b><span class="opacity-70 shrink-0">' + esc(e.time || '') + '</span></div>' + (e.desc ? '<p class="whitespace-pre-line">' + esc(e.desc) + '</p>' : '') + '</li>';
    }).join('') + '</ul>' : '';
    var list = function (arr, f) { return arr && arr.length ? '<ul class="flex flex-col gap-1">' + arr.map(f).join('') + '</ul>' : ''; };
    var projects = list(d.projects, function (p) { return '<li><b>' + esc(p.title) + '</b>' + (p.year ? ' (' + p.year + ')' : '') + (p.roleLabel ? ' – ' + esc(p.roleLabel) : '') + (p.description ? '<p class="opacity-80 line-clamp-2">' + esc(p.description) + '</p>' : '') + '</li>'; });
    var certs = list(d.certificates, function (c) { return '<li>' + esc(c.title) + ' <span class="opacity-70">(' + esc(ui.fmtDate(c.issuedAt)) + ', mã ' + esc(c.code) + ')</span></li>'; });
    var certsProfile = list(((d.profile || {}).certificates || []), function (c) { return '<li>' + esc(typeof c === 'string' ? c : (c.title || c.name || '')) + '</li>'; });
    var events = list(d.events, function (e) { return '<li>' + esc(e.title) + ' <span class="opacity-70">(' + esc(ui.fmtDate(e.eventDate)) + ')</span></li>'; });
    var ch = list(d.challenges, function (c) { return '<li>' + esc(c.title) + ' – ' + c.score + '/' + c.maxScore + ' điểm</li>'; });
    var courses = list(d.courses, function (c) { return '<li>Hoàn thành khóa ' + esc(c.title) + '</li>'; });
    var cm = d.community || {}, comm = [];
    if (cm.posts) comm.push(cm.posts + ' bài chia sẻ kinh nghiệm');
    if (cm.solved) comm.push(cm.solved + ' câu trả lời được chọn là lời giải hay nhất');
    if (d.mentorSessions) comm.push('Mentor ' + d.mentorSessions + ' buổi hỗ trợ 1-1');
    (d.groups || []).forEach(function (g) { comm.push(g.roleLabel + ' – ' + g.name); });
    var achieve = list(((d.profile || {}).achievements || []), function (a) { return '<li>' + esc(typeof a === 'string' ? a : (a.title || '')) + '</li>'; });
    var head = '<div class="flex items-center gap-4">' + (u.avatar ? ui.avatar(u.avatar, u.fullName, 'w-20 h-20 rounded-full object-cover shrink-0') : '') +
      '<div class="flex flex-col gap-0.5"><h2 class="text-[26px] font-bold leading-tight" data-no-i18n>' + esc(u.fullName) + '</h2>' + (cv.headline ? '<p class="text-[15px] font-semibold" style="color:var(--cv-accent)">' + esc(cv.headline) + '</p>' : '') +
      '<p class="text-[12.5px] opacity-80">' + contact + '</p>' + (socials ? '<p class="text-[12.5px] opacity-80">' + socials + '</p>' : '') +
      (u.major ? '<p class="text-[12.5px]">' + esc(u.major) + (u.yearLabel ? ' · ' + esc(u.yearLabel) : '') + '</p>' : '') + '</div></div>';
    var main = (cv.summary ? '<p class="whitespace-pre-line">' + esc(cv.summary) + '</p>' : '') + sec('experiences', expHtml) + sec('projects', projects) +
      sec('certificates', certs + certsProfile + (achieve ? '<p class="font-semibold mt-1">Thành tích</p>' + achieve : '')) + sec('challenges', ch) + sec('courses', courses);
    var side = sec('skills', skills) + sec('events', events) + sec('community', comm.length ? '<ul class="flex flex-col gap-1">' + comm.map(function (x) { return '<li>' + esc(x) + '</li>'; }).join('') + '</ul>' : '');
    var accent = tpl === 'modern' ? '#2B5F8A' : '#8B1D1D';
    var body = tpl === 'modern'
      ? '<div class="grid grid-cols-[1fr_2fr] gap-6"><div class="flex flex-col gap-4 p-4 -m-2 rounded" style="background:#EEF3F8">' + side + '</div><div class="flex flex-col gap-4">' + main + '</div></div>'
      : '<div class="flex flex-col gap-4">' + main + side + '</div>';
    return '<div id="cv-paper" style="--cv-accent:' + accent + '" class="w-full max-w-[820px] mx-auto bg-white leading-relaxed p-8 md:p-10 rounded border border-light-outline-variant shadow-sm flex flex-col ' + (compact ? 'text-[12.5px] gap-3' : 'text-[13.5px] gap-5') + '">' + head + body +
      '<p class="text-[10.5px] opacity-60 pt-2 border-t">CV tạo từ hồ sơ Meta-mind-crew. Chứng nhận kiểm tra được tại ' + esc(location.origin) + '/chung-nhan.html</p></div>';
  }

  function expRow(e) {
    e = e || {};
    return '<div data-exp class="flex flex-col gap-1 p-gutter-sm rounded border border-light-outline-variant"><div class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-xs">' +
      '<input data-k="title" aria-label="Vị trí" value="' + esc(e.title || '') + '" placeholder="Vị trí / vai trò" class="' + ui.INPUT_CLS + '">' +
      '<input data-k="org" aria-label="Nơi làm" value="' + esc(e.org || '') + '" placeholder="Nơi làm" class="' + ui.INPUT_CLS + '">' +
      '<input data-k="time" aria-label="Thời gian" value="' + esc(e.time || '') + '" placeholder="06/2025 – nay" class="' + ui.INPUT_CLS + '"></div>' +
      '<textarea data-k="desc" aria-label="Mô tả" rows="2" placeholder="Bạn đã làm gì, kết quả ra sao" class="' + ui.INPUT_CLS + '">' + esc(e.desc || '') + '</textarea>' +
      '<button type="button" data-rm-exp class="self-end font-label text-label-sm text-light-primary hover:underline">Bỏ dòng này</button></div>';
  }
  function editor() {
    var L = function (t) { return '<span class="font-label text-label-md">' + t + '</span>'; };
    return '<aside data-no-print class="lg:col-span-5 flex flex-col gap-gutter-md p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
      '<h2 class="font-title text-title-lg">Sửa CV</h2>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">Dự án, chứng nhận, sự kiện, thử thách, khóa học tự lấy từ hoạt động của bạn trên web. Kỹ năng và mạng xã hội sửa ở <a href="ho-so.html?me=1" class="text-light-secondary hover:underline">trang cá nhân</a>.</p>' +
      '<label class="flex flex-col gap-1">' + L('Chức danh') + '<input id="cv-headline" value="' + esc(cv.headline || '') + '" placeholder="Sinh viên năm 3 · Phân tích dữ liệu" class="' + ui.INPUT_CLS + '"></label>' +
      '<label class="flex flex-col gap-1">' + L('Giới thiệu bản thân') + '<textarea id="cv-summary" rows="4" class="' + ui.INPUT_CLS + '">' + esc(cv.summary || '') + '</textarea></label>' +
      '<button type="button" id="cv-ai" class="' + ui.BTN_SECONDARY + ' self-start"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">auto_awesome</span>AI viết chức danh và giới thiệu</button>' +
      '<div class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm"><label class="flex flex-col gap-1">' + L('Số điện thoại') + '<input id="cv-phone" value="' + esc(cv.phone || '') + '" class="' + ui.INPUT_CLS + '"></label>' +
      '<label class="flex flex-col gap-1">' + L('Nơi ở') + '<input id="cv-address" value="' + esc(cv.address || '') + '" placeholder="Hà Nội" class="' + ui.INPUT_CLS + '"></label></div>' +
      '<label class="flex items-center gap-gutter-xs font-body text-body-sm"><input id="cv-email" type="checkbox"' + (cv.showEmail !== false ? ' checked' : '') + '> Hiện email trên CV</label>' +
      '<label class="flex flex-col gap-1">' + L('Mẫu CV') + '<select id="cv-tpl" class="' + ui.INPUT_CLS + '">' + [['classic', 'Cổ điển'], ['modern', 'Hiện đại, 2 cột'], ['compact', 'Gọn, 1 trang']].map(function (t) { return '<option value="' + t[0] + '"' + (cv.template === t[0] ? ' selected' : '') + '>' + t[1] + '</option>'; }).join('') + '</select></label>' +
      '<fieldset class="flex flex-col gap-gutter-xs"><legend class="font-label text-label-md mb-1">Kinh nghiệm thêm (làm thêm, CLB, thực tập…)</legend><div id="cv-exps" class="flex flex-col gap-gutter-xs">' + (cv.experiences || []).map(expRow).join('') + '</div>' +
      '<button type="button" id="cv-add-exp" class="' + ui.BTN_SECONDARY + ' self-start">+ Thêm kinh nghiệm</button></fieldset>' +
      '<fieldset class="flex flex-col gap-1"><legend class="font-label text-label-md mb-1">Ẩn mục</legend><div class="grid grid-cols-2 gap-1">' + Object.keys(SECTIONS).map(function (k) {
        return '<label class="flex items-center gap-1 font-body text-body-sm"><input type="checkbox" data-hide="' + k + '"' + (hidden(k) ? ' checked' : '') + '> ' + SECTIONS[k] + '</label>';
      }).join('') + '</div></fieldset>' +
      '<label class="flex items-start gap-gutter-xs font-body text-body-sm"><input id="cv-public" type="checkbox"' + (d.isPublic ? ' checked' : '') + '> Cho thành viên khác xem CV (người tuyển dụng bạn ứng tuyển luôn xem được)</label>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" id="cv-save" class="' + ui.BTN_PRIMARY + '">Lưu CV</button><button type="button" data-print class="' + ui.BTN_SECONDARY + '">In / Lưu PDF</button></div></aside>';
  }
  function collect() {
    cv.headline = document.getElementById('cv-headline').value.trim();
    cv.summary = document.getElementById('cv-summary').value.trim();
    cv.phone = document.getElementById('cv-phone').value.trim();
    cv.address = document.getElementById('cv-address').value.trim();
    cv.showEmail = document.getElementById('cv-email').checked;
    cv.template = document.getElementById('cv-tpl').value;
    cv.experiences = [].map.call(document.querySelectorAll('[data-exp]'), function (r) {
      var o = {}; r.querySelectorAll('[data-k]').forEach(function (i) { o[i.getAttribute('data-k')] = i.value.trim(); }); return o;
    }).filter(function (e) { return e.title; });
    cv.hide = [].filter.call(document.querySelectorAll('[data-hide]'), function (c) { return c.checked; }).map(function (c) { return c.getAttribute('data-hide'); });
    d.isPublic = document.getElementById('cv-public').checked;
  }
  function preview() { document.getElementById('cv-preview').innerHTML = paper(); }
  function render() {
    cv = Object.assign({ template: 'classic', experiences: [], hide: [], showEmail: true }, d.cv || {});
    if (other) {
      document.title = 'CV ' + d.user.fullName + ' — Meta-mind-crew';
      app.innerHTML = '<div data-no-print class="flex justify-end"><button type="button" data-print class="' + ui.BTN_PRIMARY + '">In / Lưu PDF</button></div><div id="cv-preview"></div>';
      preview(); return;
    }
    app.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">' + editor() + '<div class="lg:col-span-7 lg:sticky lg:top-24" id="cv-preview"></div></div>';
    preview();
  }
  app.addEventListener('input', function () { if (!other && document.getElementById('cv-headline')) { collect(); preview(); } });
  app.addEventListener('change', function () { if (!other && document.getElementById('cv-headline')) { collect(); preview(); } });
  app.addEventListener('click', function (e) {
    if (e.target.closest('[data-print]')) { window.print(); return; }
    if (e.target.closest('#cv-add-exp')) { document.getElementById('cv-exps').insertAdjacentHTML('beforeend', expRow()); return; }
    var rm = e.target.closest('[data-rm-exp]');
    if (rm) { rm.closest('[data-exp]').remove(); collect(); preview(); return; }
    if (e.target.closest('#cv-save')) {
      collect();
      api.put('/api/me/cv', Object.assign({}, cv, { isPublic: d.isPublic })).then(function (r) { ui.toast(r.message); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    var ai = e.target.closest('#cv-ai');
    if (ai) {
      ai.disabled = true;
      api.post('/api/me/cv/ai', {}).then(function (r) {
        if (r.headline) document.getElementById('cv-headline').value = r.headline;
        if (r.summary) document.getElementById('cv-summary').value = r.summary;
        collect(); preview(); ui.toast('AI đã viết, bạn xem lại rồi bấm Lưu CV');
      }, function (er) { ui.toast(er.message, 'error'); }).then(function () { ai.disabled = false; });
    }
  });
  ui.load('cv-app', function () {
    return api.get(other ? '/api/cv/' + encodeURIComponent(other) : '/api/me/cv').then(function (r) { d = r; render(); });
  });
})();
