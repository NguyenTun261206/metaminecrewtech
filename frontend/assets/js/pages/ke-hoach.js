/* AI Planner – Kế hoạch của tôi: lập kế hoạch theo tuần từ tài nguyên có thật, đặt chỗ trong kế hoạch, theo dõi, dời lịch, bị kẹt, nhìn lại tuần */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  var TICK = new URLSearchParams(location.search).get('tick');
  if (TICK) {   // bấm "Đã xong" từ email thứ Hai (không cần đăng nhập)
    var box = document.getElementById('ke-hoach-app');
    history.replaceState(null, '', location.pathname);
    api.post('/api/public/planner/tick', { t: TICK }, { auth: false }).then(function (r) {
      box.innerHTML = '<section class="p-gutter-lg rounded-md border border-light-secondary bg-light-surface-container-lowest flex flex-col gap-gutter-sm max-w-xl"><span class="material-symbols-outlined text-[36px] text-light-secondary" aria-hidden="true">task_alt</span>' +
        '<h2 class="font-title text-title-lg">' + (r.already ? 'Việc này đã xong từ trước' : 'Đã đánh dấu xong!') + '</h2><p class="font-body text-body-md">' + esc(r.title) + '</p>' +
        '<a href="' + ROOT + 'ke-hoach.html" class="' + ui.BTN_PRIMARY + ' self-start">Mở kế hoạch của tôi</a></section>';
    }, function (er) {
      box.innerHTML = '<section class="p-gutter-lg rounded-md border border-light-error bg-light-surface-container-lowest flex flex-col gap-gutter-sm max-w-xl"><h2 class="font-title text-title-lg">Không đánh dấu được</h2><p class="font-body text-body-md">' + esc(er.message) + '</p>' +
        '<a href="' + ROOT + 'ke-hoach.html" class="' + ui.BTN_PRIMARY + ' self-start">Mở kế hoạch của tôi</a></section>';
    });
    return;
  }
  if (!MMC.Auth.token()) { location.replace(ROOT + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname.replace(/^\//, ''))); return; }
  var app = document.getElementById('ke-hoach-app');
  if (!app) return;
  var state = null, showForm = false, prefill = null;

  var DAYS = [['T2', 'T2'], ['T3', 'T3'], ['T4', 'T4'], ['T5', 'T5'], ['T6', 'T6'], ['T7', 'T7'], ['CN', 'CN']];
  var PARTS = [['SANG', 'Sáng'], ['CHIEU', 'Chiều'], ['TOI', 'Tối']];
  var KIND_ICON = { PATH_STEP: 'route', COURSE: 'school', CHALLENGE: 'emoji_events', DOC: 'menu_book', EVENT: 'event', MENTOR: 'co_present', PROJECT: 'workspaces', BUDDY: 'group_add', JOB: 'work', MILESTONE: 'flag', SELF: 'edit_note', FIND: 'travel_explore' };
  var KIND_TONE = { EVENT: 'border-light-primary text-light-primary', MENTOR: 'border-light-secondary text-light-secondary', PROJECT: 'border-light-tertiary text-light-tertiary', MILESTONE: 'border-light-primary text-light-primary', FIND: 'border-light-error text-light-error' };
  var CARD = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md';
  var BTN_SM = 'inline-flex items-center justify-center gap-1 px-gutter-md py-1.5 rounded border font-label text-label-md';

  function link(h) { return !h ? null : /^https?:/.test(h) ? h : ROOT + h; }
  function dm(iso) { if (!iso) return ''; var p = String(iso).slice(0, 10).split('-'); return p[2] + '/' + p[1]; }
  function icon(n, cls) { return '<span class="material-symbols-outlined ' + (cls || 'text-[18px]') + '" aria-hidden="true">' + n + '</span>'; }
  function chip(it) {
    return '<span class="inline-flex items-center gap-1 px-2 py-0.5 rounded-full border font-label text-label-sm ' + (KIND_TONE[it.kind] || 'border-light-outline-variant text-light-on-surface-variant') + '">' + icon(KIND_ICON[it.kind] || 'task', 'text-[14px]') + esc(it.kindLabel) + '</span>';
  }

  // ---------------- Form lập kế hoạch ----------------
  function formHtml(p) {
    p = p || {};
    var slots = p.slots || ['T3_TOI', 'T5_TOI', 'CN_SANG'];
    var grid = '<div class="overflow-x-auto"><table class="w-full min-w-[320px] border-separate border-spacing-1"><thead><tr><th class="w-14"></th>' + DAYS.map(function (d) { return '<th class="font-label text-label-sm text-light-on-surface-variant">' + d[1] + '</th>'; }).join('') + '</tr></thead><tbody>' +
      PARTS.map(function (pt) {
        return '<tr><th scope="row" class="font-label text-label-sm text-light-on-surface-variant text-left">' + pt[1] + '</th>' + DAYS.map(function (d) {
          var code = d[0] + '_' + pt[0], on = slots.indexOf(code) >= 0;
          return '<td><button type="button" data-slot="' + code + '" aria-pressed="' + on + '" aria-label="' + pt[1] + ' ' + d[1] + '" class="w-full h-9 rounded border ' +
            (on ? 'bg-light-primary border-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low') + '">' + (on ? icon('check', 'text-[16px]') : '') + '</button></td>';
        }).join('') + '</tr>';
      }).join('') + '</tbody></table></div>';
    var today = new Date(), min = new Date(today.getTime() + 7 * 864e5), max = new Date(today.getTime() + 182 * 864e5);
    function iso(d) { return d.toISOString().slice(0, 10); }
    return '<form id="plan-form" novalidate class="' + CARD + '">' +
      '<div class="flex items-center gap-gutter-sm"><span class="w-10 h-10 rounded-full bg-light-primary text-light-on-primary inline-flex items-center justify-center">' + icon('auto_awesome', 'text-[22px]') + '</span>' +
      '<div><h2 class="font-title text-title-lg">Lập kế hoạch với AI</h2><p class="font-body text-body-sm text-light-on-surface-variant">Càng cụ thể, kế hoạch càng sát. ' + (state && state.aiAvailable ? 'AI sẽ chọn từ tài nguyên có trên web.' : 'Chưa bật AI: web xếp theo quy tắc từ tài nguyên có sẵn.') + '</p></div></div>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Mục tiêu <span class="text-light-primary">*</span></span>' +
      '<textarea name="goal" rows="2" maxlength="300" required class="' + ui.INPUT_CLS + '" placeholder="Ví dụ: Xin được thực tập Data Analyst trong 3 tháng">' + esc(p.goal || '') + '</textarea></label>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Trình độ hiện tại</span>' +
      '<input name="level" maxlength="120" value="' + esc(p.level || '') + '" class="' + ui.INPUT_CLS + '" placeholder="Ví dụ: Biết Excel cơ bản, chưa học SQL"></label>' +
      '<fieldset class="flex flex-col gap-gutter-xs"><legend class="font-label text-label-md mb-gutter-xs">Buổi rảnh trong tuần <span class="text-light-primary">*</span> <span class="font-body text-body-sm text-light-on-surface-variant">(bấm để chọn)</span></legend>' + grid + '</fieldset>' +
      '<div class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-sm">' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Hạn chót</span><input type="date" name="deadline" min="' + iso(min) + '" max="' + iso(max) + '" value="' + esc(p.deadline || '') + '" class="' + ui.INPUT_CLS + '"></label>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Giờ mỗi tuần</span><input type="number" name="hoursPerWeek" min="1" max="60" value="' + esc(p.hoursPerWeek || '') + '" class="' + ui.INPUT_CLS + '" placeholder="Tự tính"></label>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Thích học kiểu</span><select name="style" class="' + ui.INPUT_CLS + '">' +
      [['', 'Không chọn'], ['PROJECT', 'Làm dự án'], ['VIDEO', 'Xem video'], ['READ', 'Đọc tài liệu']].map(function (o) { return '<option value="' + o[0] + '"' + (p.learnStyle === o[0] ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('') + '</select></label></div>' +
      '<p data-error hidden class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm"></p>' +
      '<div class="flex flex-wrap items-center gap-gutter-sm"><button type="submit" class="' + ui.BTN_PRIMARY + '">' + icon('auto_awesome') + 'Lập kế hoạch</button>' +
      (state && (state.active || state.draft) ? '<button type="button" data-act="cancel-form" class="' + ui.BTN_SECONDARY + '">Quay lại</button>' : '') +
      '<span class="font-label text-label-sm text-light-on-surface-variant">Còn ' + (state ? state.generatesLeft : '') + ' lượt lập hôm nay</span></div></form>';
  }
  function introHtml() {
    var steps = [['edit_note', 'Nói mục tiêu và giờ rảnh', 'AI hiểu bạn muốn gì, có bao nhiêu thời gian, hạn tới khi nào.'],
      ['travel_explore', 'AI chọn từ web', 'Bước lộ trình, khóa học, tài liệu, sự kiện, mentor, dự án đang tìm người, bạn học cùng mục tiêu.'],
      ['calendar_month', 'Xếp vào từng tuần', 'Không vượt giờ rảnh; sự kiện giữ đúng ngày giờ; có mốc kiểm tra.'],
      ['task_alt', 'Đặt chỗ, theo dõi, tự dời lịch', 'Đăng ký, xin tham gia trong một lần bấm. Trễ việc thì AI dời lịch, 19:00 nhắc việc ngày mai.']];
    return '<aside class="' + CARD + ' bg-light-surface-container-low"><h2 class="font-title text-title-md">AI Planner làm gì?</h2><ol class="flex flex-col gap-gutter-md">' + steps.map(function (s, i) {
      return '<li class="flex gap-gutter-sm"><span class="w-9 h-9 shrink-0 rounded-full border border-light-outline-variant bg-light-surface-container-lowest inline-flex items-center justify-center text-light-primary">' + icon(s[0]) + '</span>' +
        '<span class="flex flex-col"><span class="font-label text-label-lg">' + (i + 1) + '. ' + s[1] + '</span><span class="font-body text-body-sm text-light-on-surface-variant">' + s[2] + '</span></span></li>';
    }).join('') + '</ol><p class="font-body text-body-sm text-light-on-surface-variant">Kế hoạch là riêng tư. Chỉ Leader nhóm bạn thấy tiến độ nếu bạn bật chia sẻ.</p></aside>';
  }

  // ---------------- Danh sách việc theo tuần ----------------
  function itemHtml(it, opts) {
    opts = opts || {};
    var done = it.status === 'DONE', skipped = it.status === 'SKIPPED';
    var a = it.action, act = '';
    if (a) {
      if (a.done) act = '<span class="inline-flex items-center gap-1 font-label text-label-md text-light-secondary">' + icon('check_circle') + esc(a.label) + '</span>';
      else if (a.type === 'link') act = '<a href="' + esc(link(a.href)) + '" class="' + BTN_SM + ' border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low">' + esc(a.label) + '</a>';
      else act = '<button type="button" data-book="' + it.id + '" class="' + BTN_SM + ' border-light-primary bg-light-primary text-light-on-primary hover:bg-light-primary-container">' + esc(a.label) + '</button>';
    }
    var open = it.link ? '<a href="' + esc(link(it.link)) + '" class="' + BTN_SM + ' border-transparent text-light-secondary hover:underline">Mở' + icon('arrow_outward', 'text-[16px]') + '</a>' : '';
    var check = opts.track ? '<button type="button" data-done="' + it.id + '" data-on="' + (done ? 0 : 1) + '" role="checkbox" aria-checked="' + done + '" aria-label="' + (done ? 'Bỏ đánh dấu xong: ' : 'Đánh dấu xong: ') + esc(it.title) + '" class="mt-0.5 w-6 h-6 shrink-0 rounded border inline-flex items-center justify-center ' +
      (done ? 'bg-light-primary border-light-primary text-light-on-primary' : 'border-light-outline hover:border-light-primary') + '">' + (done ? icon('check', 'text-[16px]') : '') + '</button>' : '';
    var tools = opts.track && !done && !skipped
      ? (it.kind === 'MILESTONE' && (MMC.siteConfig || {}).plannerQuiz !== false ? '<button type="button" data-quiz="' + it.id + '" class="' + BTN_SM + ' border-light-primary text-light-primary bg-light-surface-container-lowest hover:bg-light-surface-container-low">' + icon('quiz', 'text-[16px]') + 'Kiểm tra nhanh 5 câu</button>' : '') +
        '<button type="button" data-stuck="' + it.id + '" class="' + BTN_SM + ' border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low">' + icon('help', 'text-[16px]') + 'Bị kẹt</button>' +
        '<button type="button" data-skip="' + it.id + '" class="' + BTN_SM + ' border-transparent text-light-on-surface-variant hover:underline">Bỏ qua</button>'
      : (opts.track && skipped ? '<button type="button" data-unskip="' + it.id + '" class="' + BTN_SM + ' border-transparent text-light-secondary hover:underline">Làm lại</button>' : '');
    var remove = opts.draft ? '<button type="button" data-del="' + it.id + '" aria-label="Bỏ việc này khỏi kế hoạch" class="w-8 h-8 shrink-0 rounded inline-flex items-center justify-center text-light-on-surface-variant hover:bg-light-surface-container-low">' + icon('close') + '</button>' : '';
    return '<li class="p-gutter-md rounded border ' + (it.stuckAt && !done ? 'border-light-error' : 'border-light-outline-variant') + ' bg-light-surface-container-lowest flex gap-gutter-sm' + (done || skipped ? ' opacity-70' : '') + '">' + check +
      '<div class="flex-1 min-w-0 flex flex-col gap-1"><div class="flex flex-wrap items-center gap-gutter-xs">' + chip(it) +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(it.slot || '') + (it.dueDate && it.kind !== 'EVENT' ? ' · ' + dm(it.dueDate) : '') + ' · ' + Number(it.hours) + ' giờ</span>' +
      (it.stuckAt && !done ? '<span class="font-label text-label-sm text-light-error">Đang kẹt</span>' : '') +
      (it.autoDone && done ? '<span class="font-label text-label-sm text-light-secondary" title="Web thấy bạn đã làm việc này (nộp bài, điểm danh, gửi đơn…)">AI tự đánh dấu</span>' : '') + '</div>' +
      '<span class="font-title text-title-md text-light-on-surface' + (done || skipped ? ' line-through' : '') + '">' + esc(it.title) + '</span>' +
      (it.detail ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.detail) + '</span>' : '') +
      '<div class="flex flex-wrap items-center gap-gutter-xs pt-1">' + act + open + tools + '</div></div>' + remove + '</li>';
  }
  function weeksHtml(p, opts) {
    var byWeek = {};
    p.items.forEach(function (it) { (byWeek[it.week] = byWeek[it.week] || []).push(it); });
    var cw = p.stats.week, html = '', lastPhase = null;
    Object.keys(byWeek).map(Number).sort(function (a, b) { return a - b; }).forEach(function (w) {
      var list = byWeek[w], ph = list[0].phase;
      if (ph && ph !== lastPhase) { html += '<h3 class="font-label text-label-lg text-light-primary uppercase tracking-wide pt-gutter-sm">' + esc(ph) + '</h3>'; lastPhase = ph; }
      var h = list.reduce(function (s, x) { return s + (x.status === 'SKIPPED' ? 0 : Number(x.hours)); }, 0);
      var doneN = list.filter(function (x) { return x.status === 'DONE'; }).length;
      var isOpen = opts.draft ? w <= 3 : w === cw;
      html += '<details class="rounded-md border border-light-outline-variant bg-light-surface-container-low"' + (isOpen ? ' open' : '') + '>' +
        '<summary class="cursor-pointer px-gutter-md py-gutter-sm flex flex-wrap items-center gap-gutter-sm"><span class="font-title text-title-md">Tuần ' + w + '</span>' +
        (opts.track && w === cw ? '<span class="px-2 py-0.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">Tuần này</span>' : '') +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + list.length + ' việc · ' + (Math.round(h * 10) / 10) + ' giờ' + (opts.track ? ' · xong ' + doneN + '/' + list.length : '') + '</span></summary>' +
        '<ul class="flex flex-col gap-gutter-xs p-gutter-sm pt-0">' + list.map(function (it) { return itemHtml(it, opts); }).join('') + '</ul></details>';
    });
    return html;
  }

  // ---------------- Nháp ----------------
  function draftHtml(p) {
    var bookable = p.items.filter(function (it) { return it.action && it.action.type === 'book' && !it.action.done; }).length;
    return '<section class="' + CARD + '">' +
      '<div class="flex flex-wrap items-start justify-between gap-gutter-md"><div class="flex flex-col gap-gutter-xs max-w-prose">' +
      '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-on-surface-variant">' + icon(p.engine === 'ai' ? 'auto_awesome' : 'rule', 'text-[16px]') + ({ ai: 'AI xếp', template: 'Theo mẫu', pair: 'Học cặp' }[p.engine] || 'Xếp theo quy tắc') + ' · bản nháp' + (p.autopilot ? ' · AI lập sẵn (Tự lái)' : '') + '</span>' +
      '<h2 class="font-headline text-headline-md">' + esc(p.goal) + '</h2><p class="font-body text-body-md text-light-on-surface-variant">' + esc(p.summary || '') + '</p>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">' + p.weeks + ' tuần, từ ' + dm(p.startDate) + ' · khoảng ' + p.hoursPerWeek + ' giờ mỗi tuần · ' + p.items.length + ' việc</p></div>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="start" class="' + ui.BTN_PRIMARY + '">' + icon('play_arrow') + 'Bắt đầu kế hoạch</button>' +
      '<button type="button" data-act="regen" class="' + ui.BTN_SECONDARY + '">' + icon('refresh') + 'Lập lại</button>' +
      '<button type="button" data-act="discard" class="' + ui.BTN_SECONDARY + '">Bỏ nháp</button></div></div>' +
      (state.active ? '<p class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm">Bạn đang có kế hoạch "' + esc(state.active.goal) + '". Bắt đầu kế hoạch mới sẽ lưu trữ kế hoạch cũ. <button type="button" data-act="show-active" class="text-light-secondary underline">Xem kế hoạch đang chạy</button></p>' : '') +
      '</section>' +
      (bookable ? '<div class="sticky top-2 z-10 p-gutter-md rounded-md border border-light-primary bg-light-surface-container-lowest shadow-sm flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="font-body text-body-md"><b>' + bookable + ' việc</b> cần đặt chỗ: đăng ký sự kiện, xin tham gia dự án, rủ bạn học.</span>' +
        '<button type="button" data-act="book-all" class="' + ui.BTN_PRIMARY + '">' + icon('done_all') + 'Đặt tất cả (' + bookable + ')</button></div>' : '') +
      '<section class="flex flex-col gap-gutter-sm">' + weeksHtml(p, { draft: true }) + '</section>';
  }

  // ---------------- Đang chạy ----------------
  function kpi(ic, label, v, sub, tone) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex items-center gap-gutter-sm">' +
      '<span class="w-11 h-11 rounded-full bg-light-surface-container-low inline-flex items-center justify-center shrink-0 text-light-primary">' + icon(ic, 'text-[24px]') + '</span>' +
      '<span class="flex flex-col min-w-0"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span><span class="font-headline text-headline-md tabular-nums">' + v + '</span>' +
      (sub ? '<span class="font-label text-label-sm ' + (tone || 'text-light-on-surface-variant') + '">' + sub + '</span>' : '') + '</span></div>';
  }
  function strip(p) {
    var byWeek = {};
    p.items.forEach(function (it) { var w = byWeek[it.week] = byWeek[it.week] || { n: 0, d: 0, m: false }; if (it.status !== 'SKIPPED') { w.n++; if (it.status === 'DONE') w.d++; } if (it.kind === 'MILESTONE' || it.kind === 'CHALLENGE') w.m = true; });
    var out = '';
    for (var w = 1; w <= p.weeks; w++) {
      var x = byWeek[w] || { n: 0, d: 0 }, full = x.n && x.d === x.n, cur = w === p.stats.week;
      out += '<li class="flex flex-col items-center gap-1 min-w-[40px]"><span title="Tuần ' + w + ': xong ' + x.d + '/' + x.n + '" class="w-full h-8 rounded inline-flex items-center justify-center font-label text-label-sm ' +
        (full ? 'bg-light-primary text-light-on-primary' : cur ? 'border-2 border-light-primary text-light-primary' : x.d ? 'bg-light-surface-container-high' : 'border border-light-outline-variant text-light-on-surface-variant') + '">' +
        (x.m ? icon('flag', 'text-[14px]') : w) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">T' + w + '</span></li>';
    }
    return '<ol class="flex gap-gutter-xs overflow-x-auto pb-1" aria-label="Tiến độ theo tuần">' + out + '</ol>';
  }
  function activeHtml(p) {
    var s = p.stats, cw = s.week;
    var week = p.items.filter(function (it) { return it.week === cw && it.status !== 'SKIPPED'; });
    var wDone = week.filter(function (it) { return it.status === 'DONE'; }).length;
    var late = s.forecast && s.endDate && s.forecast > s.endDate;
    var diff = late ? Math.round((new Date(s.forecast) - new Date(s.endDate)) / 864e5) : 0;
    var rv = p.reviews && p.reviews[0];
    return '<section class="flex flex-wrap items-start justify-between gap-gutter-md"><div class="flex flex-col gap-gutter-xs max-w-prose">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">Kế hoạch đang chạy · tuần ' + cw + '/' + s.weeks + '</span><h2 class="font-headline text-headline-md">' + esc(p.goal) + '</h2></div>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="busy" class="' + ui.BTN_SECONDARY + '">' + icon('event_busy') + 'Tuần này bận</button>' +
      '<button type="button" data-act="add" class="' + ui.BTN_SECONDARY + '">' + icon('add') + 'Thêm việc</button>' +
      '<button type="button" data-act="new" class="' + ui.BTN_SECONDARY + '">' + icon('auto_awesome') + 'Kế hoạch mới</button></div></section>' +
      '<div class="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-gutter-sm">' +
      kpi('donut_large', 'Tiến độ', s.percent + '%', s.doneItems + '/' + s.items + ' việc · ' + s.hoursDone + '/' + s.hoursTotal + ' giờ') +
      kpi('event_available', 'Dự báo xong', s.forecast ? dm(s.forecast) : '—', s.forecast ? (late ? 'Chậm ' + diff + ' ngày so với hạn ' + dm(s.endDate) : 'Kịp hạn ' + dm(s.endDate)) : 'Hạn ' + dm(s.endDate), late ? 'text-light-error' : 'text-light-secondary') +
      kpi('checklist', 'Tuần này', wDone + '/' + week.length, week.length ? 'việc đã xong' : 'không có việc') +
      kpi('local_fire_department', 'Chuỗi ngày học', s.streak + ' ngày', s.streak ? 'Giữ lửa nhé!' : 'Tick một việc để bắt đầu') + '</div>' +
      '<form id="plan-cmd" class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
        '<label for="plan-cmd-in" class="font-label text-label-md inline-flex items-center gap-1">' + icon('keyboard_voice', 'text-[18px] text-light-primary') + 'Nói với AI Planner</label>' +
        '<div class="flex gap-gutter-xs"><input id="plan-cmd-in" maxlength="300" class="' + ui.INPUT_CLS + ' flex-1" placeholder="Ví dụ: xong SQL cơ bản · tuần sau thêm 2 giờ ôn SQL · dời Workshop sang tuần 5 · tuần này bận">' +
        '<button type="button" data-act="mic" aria-label="Nói bằng giọng" class="' + ui.BTN_SECONDARY + ' !px-gutter-sm">' + icon('mic') + '</button><button type="submit" class="' + ui.BTN_PRIMARY + '">Làm</button></div>' +
        '<div class="flex flex-wrap gap-gutter-xs">' + ['tuần này bận', 'tuần sau thêm 1 giờ ôn lại bài'].map(function (x) { return '<button type="button" data-cmd="' + esc(x) + '" class="px-2 py-0.5 rounded-full border border-light-outline-variant font-label text-label-sm hover:bg-light-surface-container-low">' + esc(x) + '</button>'; }).join('') + '</div></form>' +
      (p.replanNote ? '<div class="p-gutter-md rounded-md border border-light-secondary bg-light-surface-container-lowest flex gap-gutter-sm items-start">' + icon('auto_awesome', 'text-[22px] text-light-secondary') +
        '<div class="flex-1"><p class="font-label text-label-lg">AI đã dời lịch</p><p class="font-body text-body-sm text-light-on-surface-variant">' + esc(p.replanNote) + '</p></div></div>' : '') +
      '<div class="grid grid-cols-1 lg:grid-cols-3 gap-gutter-lg items-start">' +
      '<section class="lg:col-span-2 flex flex-col gap-gutter-sm"><h3 class="font-title text-title-lg">Việc tuần ' + cw + '</h3>' +
      (week.length ? '<ul class="flex flex-col gap-gutter-xs">' + week.map(function (it) { return itemHtml(it, { track: true }); }).join('') + '</ul>' : '<p class="font-body text-body-md text-light-on-surface-variant">Tuần này không có việc. Ôn lại bài cũ hoặc làm trước việc tuần sau.</p>') +
      '<h3 class="font-title text-title-lg pt-gutter-md">Cả kế hoạch</h3>' + strip(p) + '<div class="flex flex-col gap-gutter-sm">' + weeksHtml(p, { track: true }) + '</div></section>' +
      '<aside class="flex flex-col gap-gutter-md">' +
      '<section class="' + CARD + '"><div class="flex items-center justify-between gap-gutter-xs"><h3 class="font-title text-title-md">Nhìn lại tuần</h3><button type="button" data-act="review" class="' + BTN_SM + ' border-light-outline-variant">' + icon('refresh', 'text-[16px]') + 'Viết lại</button></div>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant whitespace-pre-line">' + (rv ? '<b>Tuần ' + rv.week + ':</b> ' + esc(rv.text) : 'Chủ nhật 8:00 AI tự nhìn lại tuần và gợi ý tuần tới.') + '</p></section>' +
      '<section class="' + CARD + '"><h3 class="font-title text-title-md">Kết nối</h3><ul class="flex flex-col gap-gutter-sm font-body text-body-sm">' +
      '<li class="flex gap-gutter-xs">' + icon('calendar_month', 'text-[18px] text-light-primary') + '<span>Việc có trên <a class="text-light-secondary underline" href="' + ROOT + (IN_ADMIN ? 'admin/' : '') + 'lich.html">Lịch chung</a>, tải file .ics để thêm vào Google Calendar.</span></li>' +
      '<li class="flex gap-gutter-xs">' + icon('notifications', 'text-[18px] text-light-primary') + '<span>19:00 nhắc việc ngày mai. Nhận qua Telegram: gõ <code>/kehoach</code> với bot (<a class="text-light-secondary underline" href="' + ROOT + (IN_ADMIN ? 'admin/' : '') + 'thong-bao.html#cai-dat">kết nối</a>).</span></li>' +
      '<li class="flex gap-gutter-xs">' + icon('smart_toy', 'text-[18px] text-light-primary') + '<span>Hỏi trợ lý "tuần này mình làm gì?" để nhận câu trả lời theo kế hoạch của bạn.</span></li></ul></section>' +
      partnerHtml(p) +
      '<section class="' + CARD + '"><h3 class="font-title text-title-md inline-flex items-center gap-1">' + icon('auto_mode', 'text-[20px] text-light-primary') + 'Tự động</h3>' +
      toggle('autopilot', p.autopilot, 'Tự lái', 'AI tự đặt chỗ việc trong 14 ngày tới (đăng ký sự kiện, gửi đơn dự án, rủ bạn học) và lập sẵn kế hoạch tiếp theo khi bạn xong. Luôn báo lại những gì đã làm.') +
      toggle('weeklyEmail', p.weeklyEmail !== false, 'Email việc tuần', '7:00 thứ Hai gửi danh sách việc tuần mới, bấm "Đã xong" ngay trong email.') +
      toggle('shareWithMentor', p.shareWithMentor, 'Cho mentor xem kế hoạch', 'Khi bạn đặt lịch, mentor thấy mục tiêu, tiến độ và chỗ bạn đang kẹt để chuẩn bị trước.') + '</section>' +
      '<section class="' + CARD + '"><label class="flex items-start gap-gutter-sm font-body text-body-sm"><input type="checkbox" data-act="share" class="mt-0.5 w-4 h-4 rounded-sm border-light-outline text-light-primary"' + (p.shareWithLeader ? ' checked' : '') + '>' +
      '<span><b>Chia sẻ tiến độ với Leader nhóm</b><br><span class="text-light-on-surface-variant">Leader thấy % tiến độ và việc bạn đang kẹt để hỗ trợ. Tắt thì chỉ mình bạn thấy.</span></span></label>' +
      '<button type="button" data-act="archive" class="self-start font-label text-label-md text-light-error hover:underline">Dừng kế hoạch này</button></section>' +
      '</aside></div>';
  }

  function invitesHtml() {
    if (!state.invites || !state.invites.length) return '';
    return state.invites.map(function (i) {
      return '<section class="p-gutter-md rounded-md border border-light-primary bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="flex items-center gap-gutter-sm">' + icon('group', 'text-[24px] text-light-primary') + '<span class="font-body text-body-md"><b data-no-i18n>' + esc(i.fromName) + '</b> mời bạn học cặp: <b>' + esc(i.goal) + '</b> (' + i.weeks + ' tuần). Nhận lời thì bạn có kế hoạch giống hệt, hai người thấy tiến độ của nhau.</span></span>' +
        '<span class="flex gap-gutter-xs"><button type="button" data-inv-accept="' + i.id + '" class="' + ui.BTN_PRIMARY + '">Nhận lời</button><button type="button" data-inv-decline="' + i.id + '" class="' + ui.BTN_SECONDARY + '">Từ chối</button></span></section>';
    }).join('');
  }
  function templatesHtml(list) {
    if (!list.length) return '';
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-md inline-flex items-center gap-1">' + icon('bolt', 'text-[20px] text-light-primary') + 'Hoặc dùng mẫu có sẵn</h2>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">Dùng buổi rảnh bạn chọn ở trên</span></div><ul class="grid grid-cols-1 md:grid-cols-2 gap-gutter-sm">' + list.map(function (t) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1"><span class="font-title text-title-md">' + esc(t.title) + '</span>' +
          (t.description ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(t.description) + '</span>' : '') +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + t.weeks + ' tuần · ~' + t.hoursPerWeek + ' giờ/tuần · ' + t.items + ' việc' + (t.uses ? ' · ' + t.uses + ' người đã dùng' : '') + '</span>' +
          '<button type="button" data-tpl="' + t.id + '" class="' + BTN_SM + ' self-start mt-1 border-light-primary text-light-primary hover:bg-light-surface-container">Dùng mẫu này</button></li>';
      }).join('') + '</ul></section>';
  }
  function toggle(key, on, title, desc) {
    return '<label class="flex items-start gap-gutter-sm font-body text-body-sm"><input type="checkbox" data-toggle="' + key + '" class="mt-0.5 w-4 h-4 rounded-sm border-light-outline text-light-primary"' + (on ? ' checked' : '') + '>' +
      '<span><b>' + title + '</b><br><span class="text-light-on-surface-variant">' + desc + '</span></span></label>';
  }
  function partnerHtml(p) {
    if (p.partner) {
      var x = p.partner;
      return '<section class="' + CARD + '"><h3 class="font-title text-title-md inline-flex items-center gap-1">' + icon('group', 'text-[20px] text-light-primary') + 'Học cặp</h3>' +
        '<div class="flex items-center gap-gutter-sm">' + ui.avatar(x.avatar, x.name, 'w-10 h-10 rounded-full') + '<span class="flex flex-col"><span class="font-title text-title-md" data-no-i18n>' + esc(x.name) + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + (x.status === 'DONE' ? 'Đã hoàn thành kế hoạch' : 'Tuần này ' + x.weekDone + '/' + x.weekTotal + ' việc · chuỗi ' + x.streak + ' ngày') + '</span></span></div>' +
        '<div class="flex flex-col gap-1"><span class="flex justify-between font-label text-label-sm"><span>Bạn ' + p.stats.percent + '%</span><span>' + esc(x.name.split(' ').pop()) + ' ' + x.percent + '%</span></span>' +
        '<span class="relative h-2 rounded-full bg-light-surface-container-high overflow-hidden"><span class="absolute inset-y-0 left-0 bg-light-primary" style="width:' + p.stats.percent + '%"></span></span>' +
        '<span class="relative h-2 rounded-full bg-light-surface-container-high overflow-hidden"><span class="absolute inset-y-0 left-0 bg-light-secondary" style="width:' + x.percent + '%"></span></span></div>' +
        '<div class="flex flex-wrap gap-gutter-xs"><a href="' + ROOT + (IN_ADMIN ? 'admin/' : '') + 'chat.html?dm=' + encodeURIComponent(x.username) + '" class="' + BTN_SM + ' border-light-outline-variant">Nhắn tin</a><button type="button" data-act="leave-pair" class="' + BTN_SM + ' border-transparent text-light-on-surface-variant hover:underline">Rời học cặp</button></div></section>';
    }
    return '<section class="' + CARD + '"><h3 class="font-title text-title-md inline-flex items-center gap-1">' + icon('group_add', 'text-[20px] text-light-primary') + 'Học cặp</h3>' +
      (p.pendingInvite ? '<p class="font-body text-body-sm">Đang chờ <b data-no-i18n>' + esc(p.pendingInvite.toName) + '</b> nhận lời.</p>' :
        '<p class="font-body text-body-sm text-light-on-surface-variant">Mời một người cùng theo kế hoạch này: hai bạn thấy tiến độ của nhau, ai chậm hơn được AI nhắc.</p>' +
        '<form id="plan-invite" class="flex gap-gutter-xs"><input name="username" required class="' + ui.INPUT_CLS + ' flex-1" placeholder="Tên đăng nhập, vd: lananh"><button type="submit" class="' + ui.BTN_SECONDARY + '">Mời</button></form>') + '</section>';
  }
  function historyHtml(list) {
    if (!list.length) return '';
    return '<section class="' + CARD + '"><h2 class="font-title text-title-md">Kế hoạch trước đây</h2><ul class="flex flex-col gap-gutter-xs">' + list.map(function (h) {
      return '<li class="flex flex-wrap items-center justify-between gap-gutter-xs font-body text-body-sm"><span>' + (h.status === 'DONE' ? icon('verified', 'text-[18px] text-light-primary') + ' ' : '') + esc(h.goal) + '</span>' +
        '<span class="text-light-on-surface-variant">' + (h.status === 'DONE' ? 'Hoàn thành ' + ui.fmtDate(h.finishedAt) : 'Đã dừng') + ' · ' + h.doneItems + '/' + h.items + ' việc</span></li>';
    }).join('') + '</ul></section>';
  }

  // ---------------- Vẽ ----------------
  var viewActive = false;
  function render() {
    var s = state;
    if (!s.enabled) { app.innerHTML = ui.emptyBox ? ui.emptyBox('AI Planner đang tạm tắt. Ban điều phối sẽ bật lại sớm.') : '<p>AI Planner đang tạm tắt.</p>'; return; }
    if (showForm || (!s.draft && !s.active)) {
      app.innerHTML = invitesHtml() + '<div class="grid grid-cols-1 lg:grid-cols-5 gap-gutter-lg items-start"><div class="lg:col-span-3 flex flex-col gap-gutter-md">' + formHtml(prefill) + '<div id="plan-templates"></div></div><div class="lg:col-span-2">' + introHtml() + '</div></div><div id="plan-history"></div>';
      api.get('/api/planner/history').then(function (h) { var el = document.getElementById('plan-history'); if (el) el.innerHTML = historyHtml(h.plans); }).catch(function () {});
      if (s.templates) api.get('/api/planner/templates').then(function (t) { var el = document.getElementById('plan-templates'); if (el) el.innerHTML = templatesHtml(t.templates); }).catch(function () {});
      bindForm();
      return;
    }
    app.innerHTML = invitesHtml() + (s.draft && !viewActive ? draftHtml(s.draft) : activeHtml(s.active));
  }
  // v17: kiểm tra nhanh cuối giai đoạn (AI ra 5 câu; dưới 60% thì AI thêm bài ôn vào tuần sau)
  function quiz(id, btn) {
    btn.disabled = true; var old = btn.innerHTML; btn.innerHTML = icon('hourglass_top', 'text-[16px]') + 'AI đang ra đề…';
    api.post('/api/planner/items/' + id + '/quiz', {}).then(function (q) {
      btn.disabled = false; btn.innerHTML = old;
      var wrap = document.createElement('div');
      wrap.className = 'fixed inset-0 z-50 bg-black/50 flex items-end sm:items-center justify-center p-0 sm:p-gutter-md';
      wrap.innerHTML = '<div role="dialog" aria-modal="true" aria-labelledby="qz-t" class="w-full sm:max-w-2xl max-h-[92dvh] overflow-y-auto rounded-t-md sm:rounded-md bg-light-surface-container-lowest p-gutter-lg flex flex-col gap-gutter-md">' +
        '<div class="flex items-start gap-gutter-sm"><h2 id="qz-t" class="flex-1 font-title text-title-lg">' + esc(q.title) + '</h2><button type="button" data-x aria-label="Đóng" class="w-9 h-9 rounded inline-flex items-center justify-center hover:bg-light-surface-container-low">' + icon('close') + '</button></div>' +
        '<form class="flex flex-col gap-gutter-md">' + q.questions.map(function (x, i) {
          return '<fieldset class="flex flex-col gap-gutter-xs" data-q="' + i + '"><legend class="font-title text-title-md pb-1">' + (i + 1) + '. ' + esc(x.q) + '</legend>' + x.options.map(function (o, k) {
            return '<label class="flex items-start gap-gutter-xs p-gutter-sm rounded border border-light-outline-variant cursor-pointer hover:bg-light-surface-container-low font-body text-body-md"><input type="radio" name="q' + i + '" value="' + k + '" required class="mt-1">' + esc(o) + '</label>';
          }).join('') + '<p data-ex class="font-body text-body-sm" hidden></p></fieldset>';
        }).join('') + '<div data-res hidden class="p-gutter-md rounded bg-light-surface-container-low font-body text-body-md"></div>' +
        '<div class="flex gap-gutter-xs"><button type="submit" class="' + ui.BTN_PRIMARY + '">Nộp bài</button><button type="button" data-x class="' + ui.BTN_SECONDARY + '">Để sau</button></div></form></div>';
      document.body.appendChild(wrap);
      var close = function () { wrap.remove(); };
      wrap.addEventListener('click', function (e) { if (e.target === wrap || e.target.closest('[data-x]')) { close(); reload(); } });
      wrap.addEventListener('keydown', function (e) { if (e.key === 'Escape') { close(); reload(); } });
      var form = wrap.querySelector('form');
      form.querySelector('input').focus();
      form.addEventListener('submit', function (e) {
        e.preventDefault();
        var ans = q.questions.map(function (x, i) { var c = form.querySelector('input[name=q' + i + ']:checked'); return c ? Number(c.value) : -1; });
        var sb = form.querySelector('button[type=submit]'); sb.disabled = true;
        api.post('/api/planner/quizzes/' + q.quizId + '/submit', { answers: ans }).then(function (r) {
          r.review.forEach(function (rv, i) {
            var fs = form.querySelector('[data-q="' + i + '"]'), ex = fs.querySelector('[data-ex]');
            fs.querySelectorAll('label').forEach(function (l, k) { if (k === rv.correct) l.classList.add('border-light-secondary', 'bg-light-surface-container-low'); else if (k === rv.picked) l.classList.add('border-light-error'); });
            fs.querySelectorAll('input').forEach(function (inp) { inp.disabled = true; });
            ex.hidden = false; ex.className = 'font-body text-body-sm ' + (rv.ok ? 'text-light-secondary' : 'text-light-error');
            ex.textContent = (rv.ok ? 'Đúng. ' : 'Chưa đúng. ') + (rv.explain || '');
          });
          var res = form.querySelector('[data-res]'); res.hidden = false;
          res.innerHTML = '<b>' + r.score + '/' + r.total + '</b> · ' + esc(r.message);
          sb.remove(); form.querySelector('[data-x]').textContent = 'Đóng';
          res.scrollIntoView({ block: 'nearest' });
        }, function (er) { sb.disabled = false; ui.toast(er.message, 'error'); });
      });
    }, function (er) { btn.disabled = false; btn.innerHTML = old; ui.toast(er.message, 'error'); });
  }
  function reload() { return api.get('/api/planner').then(function (d) { state = d; if (!d.draft) viewActive = false; render(); }); }

  function bindForm() {
    var f = document.getElementById('plan-form'); if (!f) return;
    f.addEventListener('click', function (e) {
      var b = e.target.closest('[data-slot]'); if (!b) return;
      var on = b.getAttribute('aria-pressed') !== 'true';
      b.setAttribute('aria-pressed', on);
      b.className = 'w-full h-9 rounded border ' + (on ? 'bg-light-primary border-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low');
      b.innerHTML = on ? icon('check', 'text-[16px]') : '';
    });
    f.addEventListener('submit', function (e) {
      e.preventDefault();
      var err = f.querySelector('[data-error]'), btn = f.querySelector('button[type=submit]');
      var body = { goal: f.goal.value.trim(), level: f.level.value.trim(), deadline: f.deadline.value || null, style: f.style.value || null,
        hoursPerWeek: f.hoursPerWeek.value ? Number(f.hoursPerWeek.value) : null,
        slots: [].slice.call(f.querySelectorAll('[data-slot][aria-pressed=true]')).map(function (x) { return x.getAttribute('data-slot'); }) };
      prefill = { goal: body.goal, level: body.level, deadline: body.deadline, hoursPerWeek: body.hoursPerWeek, learnStyle: body.style, slots: body.slots };
      if (body.goal.length < 5) { err.textContent = 'Hãy viết mục tiêu cụ thể hơn.'; err.hidden = false; return; }
      if (!body.slots.length) { err.textContent = 'Chọn ít nhất một buổi rảnh.'; err.hidden = false; return; }
      err.hidden = true; btn.disabled = true;
      btn.innerHTML = '<span class="material-symbols-outlined text-[18px] animate-spin" aria-hidden="true">progress_activity</span>Đang xếp kế hoạch…';
      api.post('/api/planner/generate', body).then(function () { showForm = false; viewActive = false; return reload(); }).then(function () { window.scrollTo({ top: app.offsetTop - 80, behavior: 'smooth' }); }, function (er) {
        btn.disabled = false; btn.innerHTML = icon('auto_awesome') + 'Lập kế hoạch'; err.textContent = er.message; err.hidden = false;
      });
    });
  }

  function plan() { return viewActive || !state.draft ? state.active : state.draft; }

  function stuck(id) {
    var it = plan().items.filter(function (x) { return x.id === id; })[0];
    ui.modal({ title: 'Bị kẹt: ' + it.title, description: 'Mô tả chỗ kẹt (không bắt buộc), trợ lý sẽ gợi ý cách gỡ, mentor và soạn sẵn câu hỏi cho Cộng đồng.', submitLabel: 'Nhờ gợi ý',
      fields: [{ name: 'note', label: 'Kẹt ở đâu?', type: 'textarea', rows: 3, placeholder: 'Ví dụ: Không hiểu khi nào dùng LEFT JOIN' }],
      onSubmit: function (v) {
        return api.post('/api/planner/items/' + id + '/stuck', { note: v.note }).then(function (r) {
          reload();
          var srcs = (r.sources || []).slice(0, 4).map(function (s) { return '<li><a class="text-light-secondary underline" href="' + esc(link(s.link || s.url || '')) + '">' + esc(s.title) + '</a></li>'; }).join('');
          var ms = r.mentors.map(function (m) { return '<li class="flex items-center justify-between gap-gutter-xs"><span><b>' + esc(m.name) + '</b> · ' + esc(m.skills) + '</span><a class="' + BTN_SM + ' border-light-outline-variant" href="' + esc(link(m.href)) + '">Đặt lịch</a></li>'; }).join('');
          ui.modal({ title: 'Cách gỡ', wide: true, cancelLabel: 'Đóng', submitLabel: 'Đăng câu hỏi lên Cộng đồng',
            html: '<div class="flex flex-col gap-gutter-md"><section class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg inline-flex items-center gap-1">' + icon('smart_toy') + 'Trợ lý gợi ý</h3><div class="font-body text-body-md">' + (ui.md ? ui.md(r.answer) : esc(r.answer)) + '</div>' + (srcs ? '<ul class="list-disc pl-5 font-body text-body-sm">' + srcs + '</ul>' : '') + '</section>' +
              (ms ? '<section class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg inline-flex items-center gap-1">' + icon('co_present') + 'Mentor đúng kỹ năng</h3><ul class="flex flex-col gap-gutter-xs font-body text-body-sm">' + ms + '</ul></section>' : '') +
              '<section class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg inline-flex items-center gap-1">' + icon('forum') + 'Hỏi Cộng đồng</h3><input name="ptitle" class="' + ui.INPUT_CLS + '" value="' + esc(r.postDraft.title) + '"><textarea name="pbody" rows="4" class="' + ui.INPUT_CLS + '">' + esc(r.postDraft.body) + '</textarea></section></div>',
            onSubmit: function (_, form) {
              return api.post('/api/community/posts', { tag: 'HOI_DAP', title: form.ptitle.value.trim(), body: form.pbody.value.trim() }).then(function () { ui.toast('Đã đăng câu hỏi lên Cộng đồng'); }, function (er) { ui.toast(er.message, 'error'); return true; });
            } });
        });
      } });
  }

  app.addEventListener('click', function (e) {
    var t = e.target.closest('button, input[data-act]'); if (!t) return;
    var a = t.getAttribute('data-act');
    var p = state && plan();
    if (t.hasAttribute('data-done')) {
      t.disabled = true;
      api.post('/api/planner/items/' + t.getAttribute('data-done') + '/done', { done: t.getAttribute('data-on') === '1' }).then(function (r) {
        if (r.finished) ui.toast('Chúc mừng, bạn đã hoàn thành kế hoạch! Đã ghi vào portfolio.');
        reload();
      }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if (t.hasAttribute('data-book')) {
      t.disabled = true;
      api.post('/api/planner/items/' + t.getAttribute('data-book') + '/book', {}).then(function (r) {
        if (r.needManual && r.href) { ui.toast(r.message); location.href = link(r.href); return; }
        ui.toast(r.message, r.ok ? undefined : 'error'); reload();
      }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if (t.hasAttribute('data-stuck')) return stuck(Number(t.getAttribute('data-stuck')));
    if (t.hasAttribute('data-quiz')) return quiz(Number(t.getAttribute('data-quiz')), t);
    if (t.hasAttribute('data-skip') || t.hasAttribute('data-unskip')) {
      var sid = t.getAttribute('data-skip') || t.getAttribute('data-unskip');
      api.post('/api/planner/items/' + sid + '/skip', { skip: t.hasAttribute('data-skip') }).then(reload, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if (t.hasAttribute('data-del')) { api.del('/api/planner/items/' + t.getAttribute('data-del')).then(reload); return; }
    if (t.hasAttribute('data-inv-accept')) { t.disabled = true; api.post('/api/planner/invites/' + t.getAttribute('data-inv-accept') + '/accept', {}).then(function () { ui.toast('Đã nhận lời học cặp'); showForm = false; viewActive = true; return reload(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); }); return; }
    if (t.hasAttribute('data-inv-decline')) { api.post('/api/planner/invites/' + t.getAttribute('data-inv-decline') + '/decline', {}).then(reload); return; }
    if (t.hasAttribute('data-tpl')) {
      var f = document.getElementById('plan-form');
      var slots = f ? [].slice.call(f.querySelectorAll('[data-slot][aria-pressed=true]')).map(function (x) { return x.getAttribute('data-slot'); }) : [];
      t.disabled = true;
      api.post('/api/planner/templates/' + t.getAttribute('data-tpl') + '/use', { slots: slots }).then(function () { showForm = false; viewActive = false; return reload(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if (t.hasAttribute('data-cmd')) { var inp = document.getElementById('plan-cmd-in'); inp.value = t.getAttribute('data-cmd'); inp.form.requestSubmit(); return; }
    if (a === 'leave-pair') { ui.confirm('Rời học cặp?', 'Kế hoạch của bạn vẫn giữ nguyên, chỉ không còn thấy tiến độ của nhau.', 'Rời').then(function (ok) { if (ok) api.post('/api/planner/' + p.id + '/leave-pair', {}).then(reload); }); return; }
    if (a === 'mic') {
      var SR = window.SpeechRecognition || window.webkitSpeechRecognition;
      if (!SR) { ui.toast('Trình duyệt chưa hỗ trợ nói, hãy gõ câu lệnh', 'error'); return; }
      var rec = new SR(); rec.lang = 'vi-VN'; rec.onresult = function (ev) { var inp2 = document.getElementById('plan-cmd-in'); inp2.value = ev.results[0][0].transcript; inp2.form.requestSubmit(); };
      rec.start(); ui.toast('Đang nghe… nói câu lệnh của bạn'); return;
    }
    if (a === 'cancel-form') { showForm = false; render(); return; }
    if (a === 'new') { showForm = true; prefill = null; render(); return; }
    if (a === 'regen') { showForm = true; prefill = p; render(); return; }
    if (a === 'show-active') { viewActive = true; render(); return; }
    if (a === 'discard') { ui.confirm('Bỏ bản nháp?', 'Kế hoạch nháp này sẽ bị xóa.', 'Bỏ nháp').then(function (ok) { if (ok) api.del('/api/planner/' + p.id).then(reload); }); return; }
    if (a === 'archive') { ui.confirm('Dừng kế hoạch?', 'Kế hoạch được lưu vào "Kế hoạch trước đây", không còn nhắc việc.', 'Dừng').then(function (ok) { if (ok) api.del('/api/planner/' + p.id).then(reload); }); return; }
    if (a === 'start') {
      t.disabled = true;
      api.post('/api/planner/' + p.id + '/start', {}).then(function () { ui.toast('Đã bắt đầu kế hoạch. 19:00 mỗi tối web nhắc việc ngày mai.'); viewActive = false; return reload(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if (a === 'book-all') {
      t.disabled = true;
      api.post('/api/planner/book-all', { planId: p.id }).then(function (r) {
        var rows = r.results.map(function (x) { return '<li class="flex gap-gutter-xs">' + icon(x.ok ? 'check_circle' : x.needManual ? 'open_in_new' : 'error', 'text-[18px] ' + (x.ok ? 'text-light-secondary' : x.needManual ? 'text-light-on-surface-variant' : 'text-light-error')) +
          '<span><b>' + esc(x.title) + '</b><br><span class="text-light-on-surface-variant">' + esc(x.message) + '</span>' + (x.needManual && x.href ? ' <a class="text-light-secondary underline" href="' + esc(link(x.href)) + '">Mở</a>' : '') + '</span></li>'; }).join('');
        ui.modal({ title: 'Đã đặt ' + r.ok + '/' + r.total + ' việc', description: 'Sự kiện đã đăng ký có vé QR ở Tài khoản › Sự kiện. Việc cần chọn giờ hoặc điền biểu mẫu thì mở trang tương ứng.', cancelLabel: 'Đóng', html: '<ul class="flex flex-col gap-gutter-sm font-body text-body-sm">' + rows + '</ul>' });
        reload();
      }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if (a === 'busy') {
      ui.confirm('Tuần này bận?', 'AI dời các việc chưa xong của tuần ' + p.stats.week + ' sang các tuần sau, không dồn quá giờ rảnh. Sự kiện có ngày cố định giữ nguyên.', 'Dời lịch').then(function (ok) {
        if (ok) api.post('/api/planner/busy', { week: p.stats.week }).then(function (r) { ui.toast(r.note); reload(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if (a === 'add') {
      ui.modal({ title: 'Thêm việc của bạn', fields: [{ name: 'title', label: 'Việc cần làm', required: true }, { name: 'week', label: 'Tuần', type: 'number', min: 1, max: p.weeks, value: p.stats.week }, { name: 'hours', label: 'Số giờ', type: 'number', min: 0.5, max: 12, value: 1 }],
        onSubmit: function (v) { return api.post('/api/planner/items', { planId: p.id, title: v.title, week: v.week, hours: v.hours }).then(function () { reload(); }); } });
      return;
    }
    if (a === 'review') {
      t.disabled = true;
      api.post('/api/planner/review', {}).then(reload, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
  });
  app.addEventListener('submit', function (e) {
    if (e.target.id === 'plan-cmd') {
      e.preventDefault();
      var inp = document.getElementById('plan-cmd-in'), v = inp.value.trim(); if (!v) return;
      var btn = e.target.querySelector('button[type=submit]'); btn.disabled = true;
      api.post('/api/planner/command', { text: v }).then(function (r) { ui.toast(r.message, r.ok ? undefined : 'error'); btn.disabled = false; if (r.ok) { inp.value = ''; reload(); } }, function (er) { btn.disabled = false; ui.toast(er.message, 'error'); });
    }
    if (e.target.id === 'plan-invite') {
      e.preventDefault();
      api.post('/api/planner/' + state.active.id + '/invite', { username: e.target.username.value.trim() }).then(function () { ui.toast('Đã gửi lời mời học cặp'); reload(); }, function (er) { ui.toast(er.message, 'error'); });
    }
  });
  app.addEventListener('change', function (e) {
    var tg = e.target.getAttribute('data-toggle');
    if (tg) {
      var body = {}; body[tg] = e.target.checked;
      api.put('/api/planner/' + state.active.id, body).then(function () { state.active[tg] = e.target.checked; ui.toast(e.target.checked ? 'Đã bật' : 'Đã tắt'); }, function (er) { e.target.checked = !e.target.checked; ui.toast(er.message, 'error'); });
      return;
    }
    if (e.target.getAttribute('data-act') !== 'share') return;
    api.put('/api/planner/' + state.active.id, { shareWithLeader: e.target.checked }).then(function () { ui.toast(e.target.checked ? 'Leader nhóm sẽ thấy tiến độ của bạn' : 'Đã tắt chia sẻ'); state.active.shareWithLeader = e.target.checked; });
  });

  ui.load('ke-hoach-app', reload);
})();
