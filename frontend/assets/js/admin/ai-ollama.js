/* Admin › AI trên máy chủ (Ollama) – v17: trạng thái, chia việc theo nhóm, model, huấn luyện AI cộng đồng, thống kê, thử nhanh. */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var box = document.getElementById('ai-ollama');
  var CARD = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md';
  var canEdit = false;
  var d = null, stats = null, timer = null;
  var GROUPS = [
    ['chat', 'Trò chuyện', 'Trợ lý trên web, Telegram, trả lời câu hỏi', 'ollama_model_chat', 'ai_route_chat'],
    ['heavy', 'Việc dài', 'AI Planner, nhập dữ liệu, dịch, bản tin, báo cáo', 'ollama_model_heavy', 'ai_route_heavy'],
    ['light', 'Việc nhẹ', 'Kiểm duyệt, gắn thẻ, tóm tắt ngắn, viết giúp', 'ollama_model_light', 'ai_route_light'],
    ['embed', 'Hiểu nghĩa', 'Vector nghĩa cho trợ lý và ô tìm kiếm', 'ollama_model_embed', null]
  ];
  var ROUTE = { auto: 'Ollama, lỗi thì dùng khóa', ollama: 'Chỉ Ollama', cloud: 'Chỉ khóa trên mạng' };
  function icon(n, c) { return '<span class="material-symbols-outlined ' + (c || 'text-[18px]') + '" aria-hidden="true">' + n + '</span>'; }
  function val(k) { var v = d.settings[k]; return v == null ? '' : v; }
  function gb(n) { return n >= 1e9 ? (n / 1e9).toFixed(1) + ' GB' : Math.round(n / 1e6) + ' MB'; }
  function stat(label, value, hint) {
    return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1 min-w-0"><span class="font-label text-label-sm text-light-on-surface-variant">' + label + '</span>' +
      '<span class="font-headline text-headline-sm text-light-on-surface truncate">' + value + '</span>' + (hint ? '<span class="font-label text-label-sm text-light-on-surface-variant">' + hint + '</span>' : '') + '</div>';
  }

  function statusCard() {
    var t = d.today || {};
    var ok = d.healthy && d.enabled;
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-center gap-gutter-sm">' +
      '<span class="w-10 h-10 rounded-full inline-flex items-center justify-center ' + (ok ? 'bg-light-secondary text-light-on-secondary' : 'bg-light-error-container text-light-on-error-container') + '">' + icon(ok ? 'memory' : 'power_off', 'text-[22px]') + '</span>' +
      '<div class="flex-1 min-w-[200px]"><h2 class="font-title text-title-lg">' + (ok ? 'Ollama đang chạy' : d.healthy ? 'Ollama đang tắt trong cài đặt' : 'Chưa kết nối được Ollama') + '</h2>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(d.url) + (d.version ? ' · phiên bản ' + esc(d.version) : '') + ' · chỉ máy chủ gọi được, không mở ra Internet' + (d.ramMb ? ' · RAM máy chủ ' + (d.ramMb / 1024).toFixed(1) + ' GB' : '') + '</p></div>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="refresh" class="' + ui.BTN_SECONDARY + '">' + icon('refresh') + 'Làm mới</button>' +
      (canEdit && d.healthy ? '<button type="button" data-act="warm" class="' + ui.BTN_SECONDARY + '">' + icon('bolt') + 'Nạp sẵn model</button>' : '') + '</div></div>' +
      (!d.healthy ? '<p class="font-body text-body-md p-gutter-md rounded bg-light-surface-container-low">Trên máy chủ Ubuntu chạy <code>sudo bash deploy/ubuntu/install.sh --ollama</code> để cài Ollama và tải model phù hợp RAM. ' +
        (d.cloudKeys ? 'Trong lúc đó trợ lý dùng ' + d.cloudKeys + ' khóa AI trên mạng.' : 'Chưa có khóa AI trên mạng nên trợ lý đang trả lời bằng dữ liệu có sẵn.') + '</p>' : '') +
      '<div class="grid grid-cols-2 lg:grid-cols-4 gap-gutter-sm">' +
      stat('Lượt AI hôm nay', (t.calls || 0), (t.ollama || 0) + ' qua Ollama · ' + (t.cached || 0) + ' trả ngay từ bộ nhớ') +
      stat('Chữ đầu tiên hiện sau', t.avgFirstMs ? (t.avgFirstMs / 1000).toFixed(1) + ' giây' : '–', 'trung bình hôm nay') +
      stat('Tốc độ viết', t.avgTps ? t.avgTps + ' token/giây' : '–', 'càng cao trả lời càng nhanh') +
      stat('Model đang nạp', (d.running || []).length ? esc(d.running.map(function (r) { return r.name; }).join(', ')) : 'chưa', 'nạp sẵn thì không phải chờ') +
      '</div></section>';
  }

  function routeCard() {
    var names = (d.models || []).map(function (m) { return m.name; });
    var rows = GROUPS.map(function (g) {
      var cur = val(g[3]), using = d.using[g[0]];
      var opts = names.filter(function (n) { return g[0] === 'embed' ? true : !/embed|bge|minilm|e5|gte/i.test(n); });
      if (cur && opts.indexOf(cur) < 0 && opts.indexOf(cur + ':latest') < 0) opts.unshift(cur);
      return '<tr class="border-t border-light-outline-variant align-top"><td class="py-3 pr-3"><span class="font-title text-title-sm">' + g[1] + '</span><span class="block font-label text-label-sm text-light-on-surface-variant">' + g[2] + '</span></td>' +
        '<td class="py-3 pr-3"><select data-set="' + g[3] + '" class="' + ui.INPUT_CLS + ' !py-1.5"' + (canEdit ? '' : ' disabled') + '>' + opts.map(function (n) { return '<option' + (n === cur || n === cur + ':latest' ? ' selected' : '') + '>' + esc(n) + '</option>'; }).join('') + '</select>' +
        (using && using !== cur && using !== cur + ':latest' ? '<span class="block pt-1 font-label text-label-sm text-light-tertiary">Chưa có model này, đang dùng ' + esc(using) + '</span>' : !using ? '<span class="block pt-1 font-label text-label-sm text-light-error">Chưa có model phù hợp</span>' : '') + '</td>' +
        '<td class="py-3">' + (g[4] ? '<select data-set="' + g[4] + '" class="' + ui.INPUT_CLS + ' !py-1.5"' + (canEdit ? '' : ' disabled') + '>' + Object.keys(ROUTE).map(function (k) { return '<option value="' + k + '"' + (val(g[4]) === k ? ' selected' : '') + '>' + ROUTE[k] + '</option>'; }).join('') + '</select>' : '<span class="font-body text-body-sm text-light-on-surface-variant">Chỉ Ollama</span>') + '</td></tr>';
    }).join('');
    return '<section class="' + CARD + '"><div><h2 class="font-title text-title-lg">Chia việc cho AI</h2><p class="font-body text-body-sm text-light-on-surface-variant">Mỗi nhóm việc dùng model phù hợp: model nhỏ cho việc nhẹ để trả lời nhanh, model lớn hơn cho trò chuyện và việc dài. Khóa AI trên mạng chỉ dùng khi Ollama lỗi (nếu bạn cho phép).</p></div>' +
      '<div class="overflow-x-auto"><table class="w-full min-w-[640px] text-left font-body text-body-sm"><thead><tr class="font-label text-label-sm text-light-on-surface-variant"><th class="pb-2">Nhóm việc</th><th class="pb-2 w-64">Model</th><th class="pb-2 w-72">Chạy bằng</th></tr></thead><tbody>' + rows + '</tbody></table></div>' +
      '<div class="grid grid-cols-1 md:grid-cols-3 gap-gutter-sm">' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Giữ model trong bộ nhớ</span><input data-set="ollama_keep_alive" value="' + esc(val('ollama_keep_alive')) + '" class="' + ui.INPUT_CLS + '"' + (canEdit ? '' : ' disabled') + '><span class="font-label text-label-sm text-light-on-surface-variant">Ví dụ 30m, 2h; -1 là luôn giữ (nhanh nhất, tốn RAM)</span></label>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Độ dài ngữ cảnh</span><input type="number" min="2048" max="32768" step="1024" data-set="ollama_num_ctx" value="' + esc(val('ollama_num_ctx')) + '" class="' + ui.INPUT_CLS + '"' + (canEdit ? '' : ' disabled') + '><span class="font-label text-label-sm text-light-on-surface-variant">8192 là vừa; lớn hơn thì chậm hơn</span></label>' +
      '<div class="flex flex-col gap-gutter-xs">' + sw('ollama_enabled', 'Dùng Ollama') + sw('ai_answer_cache', 'Nhớ câu trả lời lặp lại 15 phút') + sw('ai_semantic_search', 'Hiểu nghĩa câu hỏi') + '</div></div>' +
      (canEdit ? '<div><button type="button" data-act="save" class="' + ui.BTN_PRIMARY + '">' + icon('save') + 'Lưu cách chia việc</button></div>' : '') + '</section>';
  }
  function sw(k, label) {
    return '<label class="flex items-center gap-gutter-xs font-body text-body-md"><input type="checkbox" data-set="' + k + '"' + (d.settings[k] !== false ? ' checked' : '') + (canEdit ? '' : ' disabled') + ' class="w-4 h-4 accent-[rgb(var(--c-primary))]">' + label + '</label>';
  }

  function modelsCard() {
    var pulls = d.pulls || {};
    var inst = (d.models || []).map(function (m) {
      var run = (d.running || []).some(function (r) { return r.name === m.name; });
      return '<li class="flex flex-wrap items-center gap-gutter-sm py-2 border-t border-light-outline-variant"><span class="flex-1 min-w-[160px]"><span class="font-title text-title-sm" data-no-i18n>' + esc(m.name) + '</span>' +
        '<span class="block font-label text-label-sm text-light-on-surface-variant">' + [m.params, m.quant, gb(m.size), m.embedding ? 'hiểu nghĩa' : ''].filter(Boolean).join(' · ') + '</span></span>' +
        (run ? '<span class="px-2 py-0.5 rounded-full border border-light-secondary text-light-secondary font-label text-label-sm">Đang nạp</span>' : '') +
        (canEdit ? '<button type="button" data-del="' + esc(m.name) + '" class="' + A.BTN_SM_DANGER + '">' + icon('delete', 'text-[16px]') + 'Xóa</button>' : '') + '</li>';
    }).join('');
    var rec = (d.recommended || []).map(function (r) {
      var have = (d.models || []).some(function (m) { return m.name === r.name || m.name === r.name + ':latest'; });
      var p = pulls[r.name];
      return '<li class="flex flex-wrap items-center gap-gutter-sm py-2 border-t border-light-outline-variant"><span class="flex-1 min-w-[200px]"><span class="font-title text-title-sm" data-no-i18n>' + esc(r.name) + '</span> <span class="font-label text-label-sm text-light-on-surface-variant">~' + r.sizeGb + ' GB</span>' +
        '<span class="block font-body text-body-sm text-light-on-surface-variant">' + esc(r.use) + (r.fits ? '' : ' · <b class="text-light-error">máy chủ có thể thiếu RAM</b>') + '</span></span>' +
        (have ? '<span class="font-label text-label-sm text-light-secondary">Đã có</span>' : p && p.status === 'PULLING' ? pullBar(p) : canEdit && d.healthy ? '<button type="button" data-pull="' + esc(r.name) + '" class="' + A.BTN_SM + '">' + icon('download', 'text-[16px]') + 'Tải về</button>' : '') + '</li>';
    }).join('');
    var others = Object.keys(pulls).filter(function (k) { return !(d.recommended || []).some(function (r) { return r.name === k; }) && pulls[k].status !== 'DONE'; }).map(function (k) {
      var p = pulls[k];
      return '<li class="flex flex-wrap items-center gap-gutter-sm py-2 border-t border-light-outline-variant"><span class="flex-1" data-no-i18n>' + esc(k) + '</span>' + (p.status === 'PULLING' ? pullBar(p) : '<span class="font-label text-label-sm text-light-error">' + esc(p.message || 'Lỗi') + '</span>') + '</li>';
    }).join('');
    return '<section class="' + CARD + '"><div><h2 class="font-title text-title-lg">Model trên máy chủ</h2><p class="font-body text-body-sm text-light-on-surface-variant">Model tải một lần, chạy ngay trên máy chủ: miễn phí, dữ liệu không gửi ra ngoài.</p></div>' +
      '<div class="grid grid-cols-1 xl:grid-cols-2 gap-gutter-lg"><div><h3 class="font-title text-title-md pb-1">Đã cài (' + (d.models || []).length + ')</h3><ul>' + (inst || '<li class="py-2 font-body text-body-md text-light-on-surface-variant">Chưa có model nào.</li>') + '</ul></div>' +
      '<div><h3 class="font-title text-title-md pb-1">Gợi ý</h3><ul>' + rec + others + '</ul>' +
      (canEdit && d.healthy ? '<form id="pull-form" class="flex gap-gutter-xs pt-gutter-sm"><label class="sr-only" for="pull-name">Tên model</label><input id="pull-name" name="model" maxlength="100" placeholder="Tên model khác, ví dụ llama3.2:3b" class="' + ui.INPUT_CLS + ' flex-1"><button type="submit" class="' + ui.BTN_SECONDARY + '">' + icon('download') + 'Tải</button></form>' : '') + '</div></div></section>';
  }
  function pullBar(p) {
    return '<span class="flex items-center gap-gutter-xs min-w-[160px]"><span class="flex-1 h-2 rounded-full bg-light-surface-container-high overflow-hidden"><span class="block h-full bg-light-primary" style="width:' + (p.percent || 0) + '%"></span></span><span class="font-label text-label-sm">' + (p.percent || 0) + '%</span></span>';
  }

  function trainCard() {
    var k = d.knowledge || {};
    var kinds = (k.byKind || []).map(function (x) { return '<span class="px-2 py-1 rounded border border-light-outline-variant font-label text-label-sm">' + esc(x.label) + ' <b>' + x.n + '</b></span>'; }).join('');
    return '<section class="' + CARD + '"><div class="flex flex-wrap items-start gap-gutter-sm"><div class="flex-1 min-w-[240px]"><h2 class="font-title text-title-lg">Huấn luyện AI cộng đồng</h2>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">AI học từ dữ liệu thật trên web (thành viên, dự án, sự kiện, bài viết, tài liệu, lộ trình, sổ tay) và từ câu trả lời Admin đã sửa. Tự cập nhật phần mới mỗi 10 phút.</p></div>' +
      (canEdit ? '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-act="learn" class="' + ui.BTN_PRIMARY + '"' + (k.enabled ? '' : ' disabled') + '>' + icon('school') + 'Cập nhật kiến thức</button>' +
        '<button type="button" data-act="relearn" class="' + ui.BTN_SECONDARY + '"' + (k.enabled ? '' : ' disabled') + '>Học lại toàn bộ</button></div>' : '') + '</div>' +
      '<div class="grid grid-cols-2 lg:grid-cols-4 gap-gutter-sm">' +
      stat('Mục kiến thức', k.total || 0, k.enabled ? 'model ' + esc(k.model || '') : 'cần model hiểu nghĩa') +
      stat('Câu hỏi thường gặp', k.faq || 0, (k.fixedFromFeedback || 0) + ' mục trong 90 ngày') +
      stat('Câu bị chê (30 ngày)', k.negativeOpen || 0, '<a class="underline" href="cau-hinh-ai.html">Sửa thành câu trả lời chuẩn</a>') +
      stat('Cập nhật lần cuối', k.lastBuildAt ? ui.fmtDateTime ? ui.fmtDateTime(k.lastBuildAt) : String(k.lastBuildAt).slice(11, 16) : '–', k.building ? 'đang cập nhật…' : k.lastError ? '<span class="text-light-error">' + esc(k.lastError) + '</span>' : '') + '</div>' +
      (kinds ? '<div class="flex flex-wrap gap-gutter-xs">' + kinds + '</div>' : '') +
      '<form id="sem-form" class="flex flex-wrap gap-gutter-xs"><label class="sr-only" for="sem-q">Thử câu hỏi</label><input id="sem-q" name="q" maxlength="300" placeholder="Thử: AI hiểu câu hỏi này gần với mục nào?" class="' + ui.INPUT_CLS + ' flex-1 min-w-[220px]"><button type="submit" class="' + ui.BTN_SECONDARY + '"' + (k.enabled ? '' : ' disabled') + '>' + icon('search') + 'Thử tìm theo nghĩa</button></form><div id="sem-out"></div>' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Tính cách & hướng dẫn riêng cho trợ lý</span><textarea data-set="ai_extra_instructions" rows="4" maxlength="2000" class="' + ui.INPUT_CLS + '" placeholder="Ví dụ: Xưng mình – bạn. Luôn nhắc thành viên mới tham gia buổi định hướng tối thứ Sáu."' + (canEdit ? '' : ' disabled') + '>' + esc(val('ai_extra_instructions')) + '</textarea>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">Gửi kèm mọi câu hỏi. Không thay được quy tắc chống bịa và bảo vệ dữ liệu.</span></label>' +
      (canEdit ? '<div><button type="button" data-act="save" class="' + ui.BTN_PRIMARY + '">' + icon('save') + 'Lưu</button></div>' : '') + '</section>';
  }

  function statsCard() {
    if (!stats) return '<section class="' + CARD + '"><h2 class="font-title text-title-lg">Thống kê AI 14 ngày</h2><div class="mmc-skel"><i></i><i></i><i></i></div></section>';
    var s = stats.summary || {}, max = 1;
    stats.daily.forEach(function (x) { max = Math.max(max, x.calls); });
    var bars = stats.daily.map(function (x) {
      var seg = function (n, cls) { return n ? '<span class="block ' + cls + '" style="height:' + (n / max * 100) + '%"></span>' : ''; };
      return '<div class="flex-1 min-w-[10px] max-w-[48px] h-full flex flex-col justify-end items-stretch" title="' + x.day + ': ' + x.calls + ' lượt (Ollama ' + x.ollama + ', trên mạng ' + x.cloud + ', quy tắc ' + x.rules + ')">' +
        seg(x.rules, 'bg-light-outline-variant') + seg(x.cloud, 'bg-light-tertiary') + seg(x.ollama, 'bg-light-primary rounded-t-sm') + '</div>';
    }).join('');
    var fb = stats.feedback || {};
    var feat = (stats.byFeature || []).slice(0, 10).map(function (f) {
      return '<tr class="border-t border-light-outline-variant"><td class="py-1.5 pr-2" data-no-i18n>' + esc(f.feature) + '</td><td class="py-1.5 pr-2">' + ({ chat: 'Trò chuyện', heavy: 'Việc dài', light: 'Việc nhẹ' }[f.grp] || '–') + '</td><td class="py-1.5 pr-2 text-right">' + f.calls + '</td><td class="py-1.5 pr-2 text-right">' + f.avgMs + ' ms</td><td class="py-1.5 text-right">' + f.okRate + '%</td></tr>';
    }).join('');
    return '<section class="' + CARD + '"><h2 class="font-title text-title-lg">Thống kê AI 14 ngày</h2>' +
      '<div class="grid grid-cols-2 lg:grid-cols-4 gap-gutter-sm">' + stat('Lượt dùng', s.calls || 0, (s.users || 0) + ' người dùng') + stat('Thành công', (s.okRate || 0) + '%', '') +
      stat('Thời gian trả lời', s.avgMs ? (s.avgMs / 1000).toFixed(1) + ' giây' : '–', s.avgFirstMs ? 'chữ đầu sau ' + (s.avgFirstMs / 1000).toFixed(1) + ' giây' : '') +
      stat('Người dùng đánh giá', (fb.up || 0) + ' 👍 · ' + (fb.down || 0) + ' 👎', '') + '</div>' +
      (stats.daily.length ? '<div><div class="flex items-end gap-1 h-36 border-b border-light-outline-variant" role="img" aria-label="Lượt AI theo ngày">' + bars + '</div>' +
        '<div class="flex flex-wrap gap-gutter-md pt-2 font-label text-label-sm text-light-on-surface-variant"><span class="inline-flex items-center gap-1"><i class="w-3 h-3 rounded-sm bg-light-primary"></i>Ollama</span><span class="inline-flex items-center gap-1"><i class="w-3 h-3 rounded-sm bg-light-tertiary"></i>Khóa trên mạng</span><span class="inline-flex items-center gap-1"><i class="w-3 h-3 rounded-sm bg-light-outline-variant"></i>Quy tắc / bộ nhớ</span></div></div>' : '') +
      (feat ? '<div class="overflow-x-auto"><table class="w-full min-w-[520px] text-left font-body text-body-sm"><thead><tr class="font-label text-label-sm text-light-on-surface-variant"><th class="pb-1">Tính năng</th><th class="pb-1">Nhóm</th><th class="pb-1 text-right">Lượt</th><th class="pb-1 text-right">Trung bình</th><th class="pb-1 text-right">Thành công</th></tr></thead><tbody>' + feat + '</tbody></table></div>' : '') + '</section>';
  }

  function testCard() {
    return '<section class="' + CARD + '"><h2 class="font-title text-title-lg">Thử nhanh</h2><form id="test-form" class="grid grid-cols-1 md:grid-cols-6 gap-gutter-sm items-end">' +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Nhóm việc</span><select name="group" class="' + ui.INPUT_CLS + '"><option value="chat">Trò chuyện</option><option value="heavy">Việc dài</option><option value="light">Việc nhẹ</option></select></label>' +
      '<label class="md:col-span-4 flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Câu hỏi</span><input name="question" maxlength="500" value="Giới thiệu ngắn về cộng đồng Meta-mind-crew trong 2 câu." class="' + ui.INPUT_CLS + '"></label>' +
      '<button type="submit" class="' + ui.BTN_PRIMARY + '"' + (canEdit ? '' : ' disabled') + '>' + icon('play_arrow') + 'Chạy</button></form><div id="test-out"></div></section>';
  }

  function paint() {
    box.innerHTML = statusCard() + '<div class="grid grid-cols-1 2xl:grid-cols-2 gap-gutter-lg">' + routeCard() + modelsCard() + '</div>' + trainCard() + statsCard() + testCard();
  }
  function load(quiet) {
    return api.get('/api/admin/ai/ollama').then(function (r) {
      d = r; paint();
      var pulling = Object.keys(d.pulls || {}).some(function (k) { return d.pulls[k].status === 'PULLING'; });
      clearTimeout(timer);
      if (pulling || (d.knowledge && d.knowledge.building)) timer = setTimeout(function () { load(true); }, 2000);
    }, function (e) { if (!quiet) box.innerHTML = '<p class="font-body text-body-md text-light-error">' + esc(e.message) + '</p>'; });
  }
  function collect() {
    var out = {};
    box.querySelectorAll('[data-set]').forEach(function (el) {
      var k = el.getAttribute('data-set');
      var v = el.type === 'checkbox' ? el.checked : el.type === 'number' ? +el.value : el.value;
      var cur = d.settings[k];
      if (el.type === 'checkbox' ? v !== (cur !== false) : String(v) !== String(cur == null ? '' : cur)) out[k] = v;
    });
    return out;
  }

  box.addEventListener('click', function (e) {
    var b = e.target.closest('[data-act]');
    if (b) {
      var act = b.getAttribute('data-act');
      if (act === 'refresh') { b.disabled = true; api.post('/api/admin/ai/ollama/refresh', {}).then(function (r) { d = r; paint(); }).catch(function (er) { ui.toast(er.message, 'error'); b.disabled = false; }); }
      if (act === 'warm') api.post('/api/admin/ai/ollama/warmup', {}).then(function (r) { ui.toast(r.message); setTimeout(load, 4000); }).catch(function (er) { ui.toast(er.message, 'error'); });
      if (act === 'save') {
        var ch = collect();
        if (!Object.keys(ch).length) return ui.toast('Chưa có thay đổi');
        b.disabled = true;
        api.put('/api/admin/settings', ch).then(function () { ui.toast('Đã lưu'); return api.post('/api/admin/ai/ollama/refresh', {}); }).then(function (r) { d = r; paint(); }).catch(function (er) { ui.toast(er.message, 'error'); b.disabled = false; });
      }
      if (act === 'learn' || act === 'relearn') {
        b.disabled = true; b.innerHTML = icon('hourglass_top') + 'Đang học…';
        api.post('/api/admin/ai/knowledge/rebuild', { force: act === 'relearn' }).then(function (r) {
          ui.toast(r.ok ? 'Đã cập nhật ' + r.updated + ' mục, tổng ' + r.total + ' mục kiến thức' : r.message, r.ok ? undefined : 'error'); load();
        }).catch(function (er) { ui.toast(er.message, 'error'); load(); });
      }
      return;
    }
    var p = e.target.closest('[data-pull]');
    if (p) { api.post('/api/admin/ai/ollama/pull', { model: p.getAttribute('data-pull') }).then(function (r) { ui.toast(r.message); load(); }).catch(function (er) { ui.toast(er.message, 'error'); }); return; }
    var del = e.target.closest('[data-del]');
    if (del) {
      var n = del.getAttribute('data-del');
      ui.confirm('Xóa model ' + n + '?', 'Model bị xóa khỏi máy chủ. Nhóm việc đang dùng model này sẽ chuyển sang model khác đã cài. Có thể tải lại sau.', 'Xóa model').then(function (ok) {
        if (!ok) return;
        api.del('/api/admin/ai/ollama/models?name=' + encodeURIComponent(n)).then(function () { ui.toast('Đã xóa ' + n); return api.post('/api/admin/ai/ollama/refresh', {}); }).then(function (r) { d = r; paint(); }).catch(function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });
  box.addEventListener('submit', function (e) {
    e.preventDefault();
    var f = e.target;
    if (f.id === 'pull-form') {
      var m = f.model.value.trim().toLowerCase();
      if (!m) return;
      api.post('/api/admin/ai/ollama/pull', { model: m }).then(function (r) { ui.toast(r.message); load(); }).catch(function (er) { ui.toast(er.message, 'error'); });
    }
    if (f.id === 'sem-form') {
      var out = document.getElementById('sem-out');
      out.innerHTML = '<div class="mmc-skel"><i></i><i></i></div>';
      api.get('/api/admin/ai/knowledge/search?q=' + encodeURIComponent(f.q.value)).then(function (r) {
        out.innerHTML = r.results.length ? '<ol class="flex flex-col gap-1 font-body text-body-sm">' + r.results.map(function (x) {
          return '<li class="flex gap-gutter-xs items-baseline"><span class="w-12 shrink-0 font-label text-label-sm text-light-secondary">' + Math.round(x.similarity * 100) + '%</span><span class="px-1.5 rounded bg-light-surface-container-low font-label text-label-sm shrink-0">' + esc(x.label) + '</span><span class="min-w-0">' + esc(x.title) + '</span></li>';
        }).join('') + '</ol>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Không mục nào đủ gần nghĩa. Có thể web chưa có thông tin này.</p>';
      }, function (er) { out.innerHTML = '<p class="text-light-error">' + esc(er.message) + '</p>'; });
    }
    if (f.id === 'test-form') {
      var o = document.getElementById('test-out'), btn = f.querySelector('button[type=submit]');
      btn.disabled = true; o.innerHTML = '<div class="mmc-skel"><i></i><i></i></div>';
      api.post('/api/admin/ai/ollama/test', { group: f.group.value, question: f.question.value }).then(function (r) {
        o.innerHTML = r.ok ? '<div class="p-gutter-md rounded bg-light-surface-container-low flex flex-col gap-gutter-xs"><div class="font-body text-body-md">' + ui.md(r.text) + '</div>' +
          '<p class="font-label text-label-sm text-light-on-surface-variant">' + (r.provider === 'OLLAMA' ? 'Ollama' : esc(r.provider)) + ' · ' + esc(r.model) + ' · ' + (r.ms / 1000).toFixed(1) + ' giây' +
          (r.tokensPerSec ? ' · ' + r.tokensPerSec + ' token/giây' : '') + (r.firstTokenMs ? ' · chữ đầu sau ' + (r.firstTokenMs / 1000).toFixed(1) + ' giây' : '') + '</p></div>'
          : '<p class="font-body text-body-md text-light-error">' + esc(r.message) + '</p>';
      }, function (er) { o.innerHTML = '<p class="text-light-error">' + esc(er.message) + '</p>'; }).then(function () { btn.disabled = false; });
    }
  });

  A.ready.then(function () {
    if (A.denied) return;
    canEdit = A.can('AI_CONFIG');
    load();
    api.get('/api/admin/ai/stats?days=14').then(function (r) { stats = r; if (d) paint(); }).catch(function () { stats = { summary: {}, daily: [], byFeature: [] }; if (d) paint(); });
  });
})();
