/* Portfolio công khai: /@ten-dang-nhap (hoặc portfolio.html?u=…). Gom hồ sơ năng lực từ dữ liệu thật: kỹ năng, dự án,
   chứng nhận, thử thách, lộ trình đã xong, sự kiện, bài chia sẻ. In / lưu PDF để nộp kèm CV. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var app = document.getElementById('portfolio-app');
  if (!app) return;
  var m = location.pathname.match(/\/@([A-Za-z0-9._-]+)/);
  var user = m ? m[1] : new URLSearchParams(location.search).get('u');
  var LV = ['', 'Mới học', 'Cơ bản', 'Khá', 'Tốt', 'Thành thạo'];
  var SOCIAL = { github: 'GitHub', linkedin: 'LinkedIn', facebook: 'Facebook', website: 'Website', behance: 'Behance', youtube: 'YouTube' };

  var st = document.createElement('style');
  st.textContent = '@media print{body{background:#fff!important}header,footer,nav,[data-no-print],#mmc-chatbot,.mmc-toasts,#site-banner{display:none!important}' +
    '#portfolio-app{padding:0!important;max-width:none!important}#portfolio-app section{break-inside:avoid;border-color:#ddd!important}@page{size:A4;margin:12mm}}';
  document.head.appendChild(st);

  function sec(title, icon, body) {
    if (!body) return '';
    return '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<h2 class="inline-flex items-center gap-gutter-xs font-title text-title-lg text-light-on-surface"><span class="material-symbols-outlined text-[22px] text-light-primary" aria-hidden="true">' + icon + '</span>' + esc(title) + '</h2>' + body + '</section>';
  }
  function list(arr, f, cls) { return arr && arr.length ? '<ul class="' + (cls || 'flex flex-col gap-gutter-sm') + '">' + arr.map(f).join('') + '</ul>' : ''; }

  function render(d) {
    var u = d.user, cv = d.cv || {};
    var name = u.fullName;
    document.title = name + ' — Portfolio — Meta-mind-crew';
    var meta = document.querySelector('meta[name="description"]');
    if (meta) meta.setAttribute('content', 'Portfolio của ' + name + (u.school ? ', ' + u.school : '') + ' trên Meta-mind-crew: dự án, kỹ năng, chứng nhận.');
    var url = location.origin + '/@' + u.username;
    var socials = Object.keys(d.socials || {}).filter(function (k) { return d.socials[k]; }).map(function (k) {
      return '<a href="' + esc(d.socials[k]) + '" target="_blank" rel="noopener noreferrer me" class="inline-flex items-center gap-1 px-gutter-sm h-9 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">' + esc(SOCIAL[k] || k) + '</a>';
    }).join('');
    var skills = (d.skills || []).length ? '<ul class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + d.skills.map(function (s) {
      var lv = Math.max(1, Math.min(5, s.level || 1));
      return '<li class="flex flex-col gap-1"><span class="flex justify-between gap-gutter-sm font-body text-body-sm"><span class="text-light-on-surface">' + esc(s.name) + '</span><span class="text-light-on-surface-variant">' + LV[lv] + '</span></span>' +
        '<span class="h-1.5 rounded-full bg-light-surface-container-high overflow-hidden" aria-hidden="true"><span class="block h-full bg-light-primary" style="width:' + lv * 20 + '%"></span></span></li>';
    }).join('') + '</ul>' : '';
    var projects = list(d.projects, function (p) {
      return '<li class="flex flex-col gap-0.5"><a href="du-an-chi-tiet.html?id=' + p.id + '" class="font-title text-title-md text-light-on-surface hover:text-light-primary">' + esc(p.title) + '</a>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + [p.year, p.roleLabel].filter(Boolean).map(esc).join(' · ') + '</span>' +
        (p.description ? '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(p.description) + '</p>' : '') + '</li>';
    });
    var exps = list(cv.experiences, function (e) {
      return '<li class="flex flex-col gap-0.5"><span class="flex flex-wrap justify-between gap-gutter-sm"><b class="font-title text-title-md">' + esc(e.title) + (e.org ? ' · ' + esc(e.org) : '') + '</b>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(e.time || '') + '</span></span>' + (e.desc ? '<p class="font-body text-body-sm text-light-on-surface-variant whitespace-pre-line">' + esc(e.desc) + '</p>' : '') + '</li>';
    });
    var certs = list(d.certificates, function (c) {
      return '<li class="flex flex-wrap justify-between gap-gutter-sm font-body text-body-sm"><a href="chung-nhan.html?code=' + encodeURIComponent(c.code) + '" class="text-light-on-surface hover:text-light-primary">' + esc(c.title) + '</a>' +
        '<span class="text-light-on-surface-variant">' + esc(ui.fmtDate(c.issuedAt)) + '</span></li>';
    });
    var achieve = [];
    (d.challenges || []).forEach(function (c) { achieve.push('Thử thách "' + c.title + '": ' + c.score + '/' + c.maxScore + ' điểm'); });
    (d.courses || []).forEach(function (c) { achieve.push('Hoàn thành khóa học "' + c.title + '"'); });
    (d.paths || []).forEach(function (p) { achieve.push('Hoàn thành lộ trình "' + p.title + '"'); });
    if (d.mentorSessions) achieve.push(d.mentorSessions + ' buổi mentor 1-1 đã hướng dẫn');
    if (d.community && d.community.solved) achieve.push(d.community.solved + ' câu trả lời được chọn là lời giải hay nhất');
    var badges = list(d.badges, function (b) { return '<li class="inline-flex items-center gap-1 px-2.5 py-1 rounded-full border border-light-outline-variant font-label text-label-sm" title="' + esc(b.desc || '') + '">' + esc(b.label || b.name || '') + '</li>'; }, 'flex flex-wrap gap-gutter-xs');
    var events = list(d.events, function (e) { return '<li class="flex justify-between gap-gutter-sm font-body text-body-sm"><span>' + esc(e.title) + '</span><span class="text-light-on-surface-variant shrink-0">' + esc(ui.fmtDate(e.eventDate)) + '</span></li>'; });
    var posts = list(d.posts, function (p) { return '<li><a href="cong-dong.html?post=' + p.id + '" class="font-body text-body-sm text-light-on-surface hover:text-light-primary">' + esc(p.title) + '</a></li>'; });

    app.innerHTML =
      (d.isMe && !d.isPublic ? '<p role="status" data-no-print class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-high font-body text-body-sm">Chỉ bạn thấy trang này. Bật "Công khai portfolio" ở <a class="underline text-light-secondary" href="tai-khoan.html#portfolio">Tài khoản của tôi</a> để chia sẻ link.</p>' : '') +
      '<section class="rounded-md border border-light-outline-variant bg-light-surface-container-lowest overflow-hidden">' +
        (d.coverUrl ? '<img src="' + esc(ui.mediaUrl(d.coverUrl, 1200)) + '" alt="" class="w-full h-40 md:h-52 object-cover">' : '<div class="h-24 md:h-32 bg-light-primary" aria-hidden="true"></div>') +
        '<div class="px-gutter-lg pb-gutter-lg flex flex-col gap-gutter-sm"><div class="-mt-12 md:-mt-14">' + ui.avatar(u.avatar, name, 'w-24 h-24 md:w-28 md:h-28 rounded-full object-cover ring-4 ring-light-surface-container-lowest text-headline-md') + '</div>' +
        '<div class="flex flex-wrap items-start justify-between gap-gutter-md"><div class="flex flex-col gap-1 min-w-0"><h1 class="font-headline text-headline-lg text-light-on-surface" data-no-i18n>' + esc(name) + '</h1>' +
          (cv.headline ? '<p class="font-title text-title-md text-light-primary">' + esc(cv.headline) + '</p>' : '') +
          '<p class="font-body text-body-md text-light-on-surface-variant">' + [u.major, u.school, u.yearLabel].filter(Boolean).map(esc).join(' · ') + '</p>' +
          (u.email ? '<a href="mailto:' + esc(u.email) + '" class="font-body text-body-sm text-light-secondary hover:underline self-start">' + esc(u.email) + '</a>' : '') + '</div>' +
          '<div class="flex flex-wrap gap-gutter-xs" data-no-print><button type="button" id="pf-copy" class="' + ui.BTN_SECONDARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">link</span>Chép link</button>' +
          '<button type="button" id="pf-print" class="' + ui.BTN_PRIMARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">picture_as_pdf</span>Lưu PDF</button></div></div>' +
        (cv.summary || d.bioLong ? '<p class="font-body text-body-md text-light-on-surface whitespace-pre-line max-w-prose">' + esc(cv.summary || d.bioLong) + '</p>' : '') +
        (socials ? '<div class="flex flex-wrap gap-gutter-xs">' + socials + '</div>' : '') +
        (badges ? '<div class="pt-1">' + badges + '</div>' : '') + '</div></section>' +
      '<div class="grid grid-cols-1 lg:grid-cols-3 gap-gutter-lg items-start"><div class="lg:col-span-2 flex flex-col gap-gutter-lg">' +
        sec('Dự án', 'workspaces', projects) + sec('Kinh nghiệm', 'work_history', exps) + sec('Thành tích học tập', 'military_tech', list(achieve, function (a) { return '<li class="font-body text-body-sm">' + esc(a) + '</li>'; }, 'flex flex-col gap-1 list-disc pl-5')) +
        sec('Bài chia sẻ gần đây', 'forum', posts) + '</div>' +
      '<div class="flex flex-col gap-gutter-lg">' + sec('Kỹ năng', 'psychology', skills) + sec('Chứng nhận', 'workspace_premium', certs) + sec('Sự kiện đã tham gia', 'event', events) +
        ((d.groups || []).length ? sec('Nhóm', 'groups', list(d.groups, function (g) { return '<li class="font-body text-body-sm">' + esc(g.name) + ' · ' + esc(g.roleLabel) + '</li>'; }, 'flex flex-col gap-1')) : '') + '</div></div>' +
      '<p class="font-label text-label-sm text-light-on-surface-variant">Thành viên Meta-mind-crew từ ' + esc(ui.fmtDate(d.memberSince)) + '. Dự án, chứng nhận, thử thách lấy từ dữ liệu thật trên web. Link: <span class="break-all">' + esc(url) + '</span></p>';
    document.getElementById('pf-print').addEventListener('click', function () { window.print(); });
    document.getElementById('pf-copy').addEventListener('click', function () {
      (navigator.clipboard ? navigator.clipboard.writeText(url) : Promise.reject()).then(function () { ui.toast('Đã chép ' + url); }, function () { ui.toast(url); });
    });
  }
  if (!user) { app.innerHTML = '<p class="font-body text-body-md">Thiếu tên thành viên trong đường dẫn (ví dụ /@ten-dang-nhap).</p>'; return; }
  ui.load('portfolio-app', function () {
    return api.get('/api/public/portfolio/' + encodeURIComponent(user)).then(render, function (er) {
      app.innerHTML = '<div class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm items-start"><h1 class="font-headline text-headline-md">Chưa có portfolio</h1>' +
        '<p class="font-body text-body-md text-light-on-surface-variant">Thành viên này chưa bật công khai portfolio, hoặc đường dẫn chưa đúng.</p><a href="gioi-thieu.html" class="' + ui.BTN_SECONDARY + '">Xem thành viên</a></div>';
    });
  });
})();
