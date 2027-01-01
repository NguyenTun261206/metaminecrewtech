/* Admin › AI Planner cho nhóm: AI chia việc theo kỹ năng rồi giao vào bảng việc nhóm, theo dõi tiến độ kế hoạch thành viên, mục tiêu chưa có lộ trình */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var box = document.getElementById('plan-lead');
  var CARD = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md';
  var STATE = { ON_TRACK: ['Đúng tiến độ', 'text-light-secondary border-light-secondary'], BEHIND: ['Chậm', 'text-light-tertiary border-light-tertiary'], STUCK: ['Đang kẹt', 'text-light-error border-light-error'], DROPPED: ['Có thể bỏ dở', 'text-light-primary border-light-primary'] };
  var split = null, groups = [];
  function icon(n, c) { return '<span class="material-symbols-outlined ' + (c || 'text-[18px]') + '" aria-hidden="true">' + n + '</span>'; }

  function splitCard() {
    var opts = groups.map(function (g) { return '<option value="' + g.id + '">' + esc(g.name) + '</option>'; }).join('');
    var rows = split ? split.tasks.map(function (t, i) {
      return '<tr class="border-t border-light-outline-variant"><td class="py-2 pr-2"><input data-t="' + i + '" data-f="title" value="' + esc(t.title) + '" class="' + ui.INPUT_CLS + ' !py-1.5"></td>' +
        '<td class="py-2 pr-2"><select data-t="' + i + '" data-f="assigneeId" class="' + ui.INPUT_CLS + ' !py-1.5"><option value="">Chưa giao</option>' + split.members.map(function (m) { return '<option value="' + m.id + '"' + (m.id === t.assigneeId ? ' selected' : '') + '>' + esc(m.name) + '</option>'; }).join('') + '</select>' +
        (t.reason ? '<span class="block pt-1 font-label text-label-sm text-light-on-surface-variant">' + esc(t.reason) + '</span>' : '') + '</td>' +
        '<td class="py-2 pr-2"><input type="date" data-t="' + i + '" data-f="dueDate" value="' + esc(t.dueDate || '') + '" class="' + ui.INPUT_CLS + ' !py-1.5"></td>' +
        '<td class="py-2"><button type="button" data-rm="' + i + '" aria-label="Bỏ việc này" class="' + A.BTN_SM_DANGER + '">' + icon('close', 'text-[16px]') + '</button></td></tr>';
    }).join('') : '';
    return '<section class="' + CARD + '"><div class="flex items-center gap-gutter-sm"><span class="w-10 h-10 rounded-full bg-light-primary text-light-on-primary inline-flex items-center justify-center">' + icon('auto_awesome', 'text-[22px]') + '</span>' +
      '<div><h2 class="font-title text-title-lg">Chia việc cho nhóm</h2><p class="font-body text-body-sm text-light-on-surface-variant">AI đọc ngành và kỹ năng từng người rồi chia việc cân bằng. Bạn sửa lại trước khi giao.</p></div></div>' +
      (groups.length ? '<form id="split-form" class="grid grid-cols-1 md:grid-cols-6 gap-gutter-sm items-end">' +
        '<label class="md:col-span-2 flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Nhóm</span><select name="groupId" class="' + ui.INPUT_CLS + '">' + opts + '</select></label>' +
        '<label class="md:col-span-3 flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Mục tiêu chung</span><input name="goal" maxlength="300" required class="' + ui.INPUT_CLS + '" placeholder="Ví dụ: Cả nhóm làm xong app điểm danh QR"></label>' +
        '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Số tuần</span><input name="weeks" type="number" min="1" max="26" value="6" class="' + ui.INPUT_CLS + '"></label>' +
        '<div class="md:col-span-6"><button type="submit" class="' + ui.BTN_PRIMARY + '">' + icon('auto_awesome') + 'AI chia việc</button></div></form>'
        : '<p class="font-body text-body-md text-light-on-surface-variant">Bạn chưa phụ trách nhóm nào. Admin lập nhóm ở Không gian Leader & nhóm.</p>') +
      (split ? '<div class="flex flex-col gap-gutter-sm"><p class="font-body text-body-sm text-light-on-surface-variant">' + (split.engine === 'ai' ? 'AI đã chia ' : 'Chia theo quy tắc (chưa bật AI): ') + split.tasks.length + ' việc cho nhóm <b>' + esc(split.group.name) + '</b>.</p>' +
        '<div class="overflow-x-auto"><table class="w-full min-w-[640px] text-left font-body text-body-sm"><thead><tr class="font-label text-label-sm text-light-on-surface-variant"><th class="pb-2">Việc</th><th class="pb-2 w-56">Giao cho</th><th class="pb-2 w-44">Hạn</th><th class="w-10"></th></tr></thead><tbody>' + rows + '</tbody></table></div>' +
        '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="apply" class="' + ui.BTN_PRIMARY + '">' + icon('assignment_turned_in') + 'Giao vào bảng việc nhóm</button>' +
        '<button type="button" data-act="add-row" class="' + ui.BTN_SECONDARY + '">' + icon('add') + 'Thêm việc</button><button type="button" data-act="clear" class="' + ui.BTN_SECONDARY + '">Hủy</button></div></div>' : '') +
      '</section>';
  }

  function progressCard(d) {
    var rows = d.members.map(function (m) {
      var s = STATE[m.state] || STATE.ON_TRACK;
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center gap-gutter-md">' +
        '<span class="flex items-center gap-gutter-sm min-w-[200px] flex-1">' + ui.avatar(m.avatar, m.name, 'w-10 h-10 rounded-full') +
        '<span class="flex flex-col min-w-0"><span class="font-title text-title-md" data-no-i18n>' + esc(m.name) + '</span><span class="font-label text-label-sm text-light-on-surface-variant truncate">' + esc(m.goal) + (m.groups ? ' · ' + esc(m.groups) : '') + '</span>' +
        (m.stuckItem ? '<span class="font-label text-label-sm text-light-error">Kẹt ở: ' + esc(m.stuckItem) + '</span>' : '') + '</span></span>' +
        '<span class="flex flex-col gap-1 w-48"><span class="flex justify-between font-label text-label-sm"><span>Tuần ' + m.week + '/' + m.weeks + '</span><span class="tabular-nums">' + m.percent + '% / cần ' + m.expected + '%</span></span>' +
        '<span class="relative h-2 rounded-full bg-light-surface-container-high overflow-hidden"><span class="absolute inset-y-0 left-0 bg-light-primary" style="width:' + m.percent + '%"></span><span class="absolute inset-y-0 w-0.5 bg-light-on-surface" style="left:' + m.expected + '%" title="Mức cần đạt"></span></span></span>' +
        '<span class="px-2 py-0.5 rounded-full border font-label text-label-sm ' + s[1] + '">' + s[0] + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant w-28">' + (m.lastDone ? 'Tick ' + esc(ui.fmtRelative(m.lastDone)) : 'Chưa tick việc nào') + '</span>' +
        '<a href="chat.html?dm=' + encodeURIComponent(m.username) + '" class="' + A.BTN_SM_ACCENT + '">' + (m.state === 'STUCK' ? 'Hỗ trợ' : m.state === 'ON_TRACK' ? 'Nhắn tin' : 'Hỏi thăm') + '</a></li>';
    }).join('');
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-lg">Tiến độ kế hoạch thành viên</h2>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + d.members.length + ' người chia sẻ' + (d.privateCount ? ' · ' + d.privateCount + ' người để riêng tư' : '') + '</span></div>' +
      (rows ? '<ul class="flex flex-col gap-gutter-xs">' + rows + '</ul>' : '<p class="font-body text-body-md text-light-on-surface-variant">Chưa có thành viên nào chia sẻ kế hoạch. Thành viên bật "Chia sẻ tiến độ với Leader nhóm" ở trang Kế hoạch của tôi.</p>') + '</section>';
  }

  function gapsCard(d) {
    var rows = d.gaps.map(function (g) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
        '<span class="flex flex-wrap items-center justify-between gap-gutter-xs"><span class="font-title text-title-md">' + esc(g.goal) + '</span><span class="font-label text-label-sm text-light-primary">' + g.people + ' người đặt mục tiêu này</span></span>' +
        (g.examples.length > 1 ? '<span class="font-body text-body-sm text-light-on-surface-variant">Cũng hỏi: ' + g.examples.slice(1).map(esc).join(' · ') + '</span>' : '') +
        '<span><button type="button" data-draft="' + esc(g.goal) + '" class="' + A.BTN_SM_ACCENT + '">' + icon('auto_awesome', 'text-[14px] align-[-2px]') + ' AI soạn nháp lộ trình</button></span></li>';
    }).join('');
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-lg">Mục tiêu chưa có lộ trình</h2><span class="font-label text-label-sm text-light-on-surface-variant">Web đang có ' + d.paths + ' lộ trình</span></div>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">Thành viên đặt những mục tiêu này trong AI Planner nhưng chưa lộ trình nào khớp, nên kế hoạch thiếu tài liệu. Bản nháp AI soạn chưa đăng, bạn sửa ở Lộ trình học rồi mới đăng.</p>' +
      (rows ? '<ul class="flex flex-col gap-gutter-xs">' + rows + '</ul>' : '<p class="font-body text-body-md text-light-on-surface-variant">Mọi mục tiêu gần đây đều đã có lộ trình phù hợp.</p>') + '</section>';
  }

  function statsCard(s) {
    var c = s.counts;
    function k(label, v, sub) { return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span><span class="font-headline text-headline-md tabular-nums">' + v + '</span>' + (sub ? '<span class="font-label text-label-sm text-light-on-surface-variant">' + sub + '</span>' : '') + '</div>'; }
    var maxW = Math.max.apply(null, s.weekly.map(function (w) { return w.n; }).concat([1]));
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-lg">AI Planner trong số liệu</h2>' +
      (A.can('CONFIG') ? '<button type="button" data-act="run-jobs" class="' + A.BTN_SM + '">' + icon('play_arrow', 'text-[14px] align-[-2px]') + ' Chạy ngay việc tự động</button>' : '') + '</div>' +
      '<div class="grid grid-cols-2 md:grid-cols-4 gap-gutter-sm">' + k('Đang chạy', c.active, c.autopilot + ' tự lái · ' + c.paired + ' học cặp') + k('Hoàn thành', c.done, s.completionRate == null ? 'chưa đủ dữ liệu' : 'tỉ lệ ' + s.completionRate + '%') +
      k('Tiến độ trung bình', s.avgProgress + '%', 'kế hoạch đang chạy') + k('Cách lập', c.byAi + ' AI', c.byTemplate + ' theo mẫu') + '</div>' +
      '<div class="grid grid-cols-1 md:grid-cols-3 gap-gutter-md">' +
      '<div class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg">Mục tiêu phổ biến (90 ngày)</h3><ul class="flex flex-col gap-1 font-body text-body-sm">' + (s.topGoals.map(function (g) { return '<li class="flex justify-between gap-gutter-xs"><span>' + esc(g.key) + '</span><span class="tabular-nums text-light-on-surface-variant">' + g.n + '</span></li>'; }).join('') || '<li class="text-light-on-surface-variant">Chưa có</li>') + '</ul></div>' +
      '<div class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg">Tài nguyên được dùng nhiều</h3><ul class="flex flex-col gap-1 font-body text-body-sm">' + (s.topResources.map(function (r) { return '<li class="flex justify-between gap-gutter-xs"><span class="truncate">' + esc(r.title) + '</span><span class="tabular-nums text-light-on-surface-variant shrink-0">' + r.done + '/' + r.n + ' xong</span></li>'; }).join('') || '<li class="text-light-on-surface-variant">Chưa có</li>') + '</ul></div>' +
      '<div class="flex flex-col gap-gutter-xs"><h3 class="font-label text-label-lg">Kế hoạch mới 8 tuần</h3><div class="flex items-end gap-1 h-24" role="img" aria-label="Số kế hoạch mới theo tuần">' + s.weekly.map(function (w) { return '<span title="Tuần ' + esc(w.week) + ': ' + w.n + '" class="flex-1 bg-light-primary rounded-t" style="height:' + Math.max(6, Math.round(w.n * 100 / maxW)) + '%"></span>'; }).join('') + '</div>' +
      (s.stuckItems.length ? '<p class="font-body text-body-sm text-light-on-surface-variant">Hay kẹt nhất: ' + s.stuckItems.slice(0, 3).map(function (x) { return esc(x.title); }).join('; ') + '</p>' : '') + '</div></div></section>';
  }
  function templatesCard(d) {
    var rows = d.templates.map(function (t) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="flex flex-col min-w-0 flex-1"><span class="font-title text-title-md">' + esc(t.title) + (t.source === 'AI' ? ' <span class="font-label text-label-sm text-light-secondary">AI đề xuất</span>' : '') + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + t.weeks + ' tuần · ~' + t.hoursPerWeek + ' giờ/tuần · ' + t.items.length + ' việc · ' + t.uses + ' lượt dùng · ' + (t.isPublished ? '<b class="text-light-secondary">Đã đăng</b>' : 'Chưa đăng') + '</span>' +
        (t.description ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(t.description) + '</span>' : '') + '</span>' +
        '<span class="flex flex-wrap gap-gutter-xs"><button type="button" data-tpl-pub="' + t.id + '" data-on="' + (t.isPublished ? 0 : 1) + '" class="' + A.BTN_SM_ACCENT + '">' + (t.isPublished ? 'Ẩn' : 'Đăng') + '</button>' +
        '<button type="button" data-tpl-edit="' + t.id + '" class="' + A.BTN_SM + '">Sửa tên</button><button type="button" data-tpl-del="' + t.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></span></li>';
    }).join('');
    TPL = d.templates;
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><h2 class="font-title text-title-lg">Mẫu kế hoạch</h2>' +
      '<span class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="tpl-ai" class="' + A.BTN_SM_ACCENT + '">' + icon('auto_awesome', 'text-[14px] align-[-2px]') + ' AI lập mẫu từ mục tiêu</button>' +
      (d.donePlans.length ? '<button type="button" data-act="tpl-plan" class="' + A.BTN_SM + '">Từ kế hoạch đã hoàn thành</button>' : '') + '</span></div>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">Thành viên bấm "Dùng mẫu này" ở trang Kế hoạch của tôi. Thứ Hai AI tự đề xuất mẫu từ các kế hoạch hoàn thành tốt (chưa đăng, chờ bạn duyệt).</p>' +
      (rows ? '<ul class="flex flex-col gap-gutter-xs">' + rows + '</ul>' : '<p class="font-body text-body-md text-light-on-surface-variant">Chưa có mẫu nào.</p>') + '</section>';
  }
  var TPL = [], DONE = [];
  function load() {
    var jobs = [api.get('/api/admin/planner/groups'), api.get('/api/admin/planner/progress'), A.can('PATH_MANAGE') ? api.get('/api/admin/planner/gaps') : Promise.resolve(null),
      api.get('/api/admin/planner/stats'), A.can('PATH_MANAGE') ? api.get('/api/admin/planner/templates') : Promise.resolve(null)];
    return Promise.all(jobs).then(function (r) {
      groups = r[0].groups;
      if (r[4]) DONE = r[4].donePlans;
      box.innerHTML = statsCard(r[3]) + '<div id="split-box">' + splitCard() + '</div>' + progressCard(r[1]) + (r[4] ? templatesCard(r[4]) : '') + (r[2] ? gapsCard(r[2]) : '');
    });
  }
  function redrawSplit() { document.getElementById('split-box').innerHTML = splitCard(); }

  box.addEventListener('submit', function (e) {
    if (e.target.id !== 'split-form') return;
    e.preventDefault();
    var f = e.target, btn = f.querySelector('button[type=submit]');
    if (f.goal.value.trim().length < 5) { ui.toast('Nhập mục tiêu chung của nhóm', 'error'); return; }
    A.action(btn, api.post('/api/admin/planner/group-split', { groupId: Number(f.groupId.value), goal: f.goal.value.trim(), weeks: Number(f.weeks.value) || 6 })).then(function (r) {
      split = r; redrawSplit();
      var sel = document.querySelector('#split-form [name=groupId]'); if (sel) sel.value = r.group.id;
      var g = document.querySelector('#split-form [name=goal]'); if (g) g.value = r.goal;
    });
  });
  box.addEventListener('input', function (e) {
    var i = e.target.getAttribute('data-t'); if (i == null || !split) return;
    var f = e.target.getAttribute('data-f'), v = e.target.value;
    split.tasks[Number(i)][f] = f === 'assigneeId' ? (v ? Number(v) : null) : v;
  });
  box.addEventListener('click', function (e) {
    var b = e.target.closest('button'); if (!b) return;
    if (b.hasAttribute('data-rm')) { split.tasks.splice(Number(b.getAttribute('data-rm')), 1); redrawSplit(); return; }
    var a = b.getAttribute('data-act');
    if (a === 'run-jobs') { A.action(b, api.post('/api/admin/planner/run-jobs', {})).then(function (r) { ui.toast('Đã chạy: dời lịch ' + r.replanned + ' việc, gửi nhắc và email tuần, tự lái, đề xuất mẫu'); ui.load('plan-lead', load); }); return; }
    if (a === 'tpl-ai') {
      ui.modal({ title: 'AI lập mẫu kế hoạch', description: 'AI chọn bước lộ trình, khóa học, tài liệu, thử thách có trên web. Mẫu lưu ở trạng thái chưa đăng.', submitLabel: 'Lập mẫu',
        fields: [{ name: 'goal', label: 'Mục tiêu', required: true, placeholder: 'Ví dụ: Làm web frontend với React' }, { name: 'weeks', label: 'Số tuần', type: 'number', min: 2, max: 26, value: 8 }, { name: 'hoursPerWeek', label: 'Giờ mỗi tuần', type: 'number', min: 1, max: 40, value: 6 }],
        onSubmit: function (v) { return api.post('/api/admin/planner/templates/generate', v).then(function () { ui.toast('Đã lập mẫu, xem lại rồi bấm Đăng'); ui.load('plan-lead', load); }); } });
      return;
    }
    if (a === 'tpl-plan') {
      ui.modal({ title: 'Mẫu từ kế hoạch đã hoàn thành', description: 'Không kèm tên người, bỏ việc rủ bạn học; sự kiện cũ đổi thành "tham gia một sự kiện".', submitLabel: 'Tạo mẫu',
        fields: [{ name: 'plan', label: 'Kế hoạch', type: 'select', options: DONE.map(function (x) { return { value: x.id, label: x.goal + ' (' + x.weeks + ' tuần)' }; }) }],
        onSubmit: function (v) { return api.post('/api/admin/planner/templates/from-plan/' + v.plan, {}).then(function () { ui.toast('Đã tạo mẫu'); ui.load('plan-lead', load); }); } });
      return;
    }
    if (b.hasAttribute('data-tpl-pub')) { A.action(b, api.put('/api/admin/planner/templates/' + b.getAttribute('data-tpl-pub'), { isPublished: b.getAttribute('data-on') === '1' })).then(function () { ui.load('plan-lead', load); }); return; }
    if (b.hasAttribute('data-tpl-del')) { ui.confirm('Xóa mẫu?', 'Kế hoạch đã dùng mẫu này vẫn giữ nguyên.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/planner/templates/' + b.getAttribute('data-tpl-del')).then(function () { ui.load('plan-lead', load); }); }); return; }
    if (b.hasAttribute('data-tpl-edit')) {
      var t = TPL.filter(function (x) { return String(x.id) === b.getAttribute('data-tpl-edit'); })[0];
      ui.modal({ title: 'Sửa mẫu', fields: [{ name: 'title', label: 'Tên mẫu', required: true, value: t.title }, { name: 'description', label: 'Mô tả', type: 'textarea', rows: 3, value: t.description || '' }],
        onSubmit: function (v) { return api.put('/api/admin/planner/templates/' + t.id, v).then(function () { ui.load('plan-lead', load); }); } });
      return;
    }
    if (a === 'clear') { split = null; redrawSplit(); return; }
    if (a === 'add-row') { split.tasks.push({ title: '', assigneeId: null, dueDate: '' }); redrawSplit(); return; }
    if (a === 'apply') {
      box.querySelectorAll('[data-t]').forEach(function (el) { var t = split.tasks[Number(el.getAttribute('data-t'))], f = el.getAttribute('data-f'); t[f] = f === 'assigneeId' ? (el.value ? Number(el.value) : null) : el.value; });
      A.action(b, api.post('/api/admin/planner/group-apply', { groupId: split.group.id, tasks: split.tasks.filter(function (t) { return (t.title || '').trim(); }) })).then(function (r) {
        ui.toast('Đã giao ' + r.created + ' việc. Thành viên nhận thông báo và thấy ở Tài khoản › Việc được giao.');
        split = null; redrawSplit();
      });
      return;
    }
    if (b.hasAttribute('data-draft')) {
      A.action(b, api.post('/api/admin/planner/gaps/draft', { goal: b.getAttribute('data-draft') })).then(function (r) {
        ui.modal({ title: 'Đã soạn nháp lộ trình', description: '"' + r.title + '" – ' + r.steps + ' bước, chưa đăng. Mở Lộ trình học để bổ sung khóa học, tài liệu rồi bấm đăng.', cancelLabel: 'Để sau', submitLabel: 'Mở Lộ trình học',
          onSubmit: function () { location.href = 'lo-trinh.html'; } });
      });
    }
  });
  A.ready.then(function () { if (!A.denied) ui.load('plan-lead', load); });
})();
