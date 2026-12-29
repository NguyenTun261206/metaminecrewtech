/* Admin: Hệ thống, AI & Nhật ký (theo Quản lý AI, Kiểm tra trợ lý, Điều khiển, Lịch sử thay đổi, Nhật ký của HHT Tuyển sinh) */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INPUT = 'w-full px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-body text-body-sm focus:border-light-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-light-primary';
  var items = {}, settings = {};

  function fmtDateTime(iso) {
    return iso ? ui.fmtDate(new Date(iso).toLocaleDateString('sv-SE')) + ' • ' + ui.fmtTime(iso) : '';
  }
  function sectionOf(id) { var el = document.getElementById(id); return el && el.closest('section'); }
  function denySection(id, text) {
    var sec = sectionOf(id);
    if (sec) sec.innerHTML = '<p class="font-body text-body-md text-light-on-surface-variant">' + esc(text || 'Mục này chỉ dành cho Admin.') + '</p>';
  }

  // ===================== Quản lý & Kiểm tra trợ lý AI =====================
  function loadAi() {
    return Promise.all([api.get('/api/admin/ai/status'), api.get('/api/admin/ai/check')]).then(function (res) {
      var d = res[0], ck = res[1];
      var html = d.assistants.map(function (a) {
        return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(a.name) + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(a.detail) + '</span></div>' +
          '<span data-design-text-token="label-sm" class="px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-lowest ' + (a.healthy ? 'text-light-secondary' : 'text-light-primary') + ' font-label text-label-sm whitespace-nowrap">' + esc(a.status) + '</span></div>';
      }).join('');
      html += '<p class="font-body text-body-sm text-light-on-surface-variant">' +
        (d.configured ? 'Mô hình <b>' + esc(d.model) + '</b>' + (d.fallbackModel ? ' (dự phòng ' + esc(d.fallbackModel) + ')' : '') + ' • ' + d.keys + ' khóa đang bật' +
          (d.keysWithError ? ' • <span class="text-light-primary">' + d.keysWithError + ' khóa vừa lỗi</span>' : '')
          : 'Chưa có khóa AI nào: trợ lý và nhập liệu đang dùng bộ quy tắc. ' + (A.can('AI_CONFIG') ? 'Thêm khóa ở "Khóa API & mô hình".' : 'Báo Admin thêm khóa.')) + '</p>';
      html += checkSummary(ck);
      ui.renderInto('ai-assistants', html);
      if (A.can('AI_CONFIG') && !document.getElementById('ai-tools')) {
        var tools = document.createElement('div');
        tools.id = 'ai-tools';
        tools.className = 'grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm';
        tools.innerHTML = '<button type="button" id="ai-keys-btn" class="' + A.BTN_MD_SECONDARY + '">Khóa API &amp; mô hình</button>' +
          '<button type="button" id="ai-questions-btn" class="' + A.BTN_MD_SECONDARY + '">Bộ câu hỏi chuẩn (' + ck.questions.length + ')</button>';
        document.getElementById('ai-test-btn').insertAdjacentElement('beforebegin', tools);
      }
      lastCheck = ck;
    });
  }

  var lastCheck = null;
  function checkSummary(ck) {
    if (!ck.run) return '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa chạy kiểm tra trợ lý lần nào. Bấm nút bên dưới để hỏi lại bộ câu hỏi chuẩn.</p>';
    var fails = ck.results.filter(function (r) { return r.status !== 'PASS'; });
    var newFail = fails.filter(function (r) { return r.isNewFail; }).length;
    return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
      '<div class="flex items-center justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">Kiểm tra gần nhất: ' + ck.run.passed + '/' + ck.run.total + ' câu đúng</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + (ck.run.trigger === 'NIGHTLY' ? 'Tự chạy đêm' : 'Chạy tay') + ' • ' + esc(ui.fmtRelative(ck.run.finishedAt || ck.run.startedAt)) + '</span></div>' +
      (fails.length ? '<ul class="flex flex-col gap-1">' + fails.slice(0, 4).map(function (r) {
        return '<li class="font-body text-body-sm text-light-on-surface"><span class="font-label text-label-sm text-light-primary">' + (r.status === 'ERROR' ? 'Lỗi' : 'Sai') + (r.isNewFail ? ' • mới sai' : '') + '</span> ' + esc(r.question) + '</li>';
      }).join('') + '</ul>' : '<span class="font-body text-body-sm text-light-secondary">Tất cả câu hỏi chuẩn đều trả lời đúng.</span>') +
      (fails.length ? '<button type="button" id="ai-check-detail" class="self-start font-label text-label-sm text-light-primary hover:underline">Xem chi tiết câu trả lời' + (newFail ? ' (' + newFail + ' câu mới sai)' : '') + '</button>' : '') + '</div>';
  }

  function checkDetailModal(ck) {
    ui.modal({
      title: 'Kết quả kiểm tra trợ lý AI', cancelLabel: 'Đóng', wide: true,
      description: 'Câu sai xếp trên cùng kèm câu trả lời thật để biết cần sửa dữ liệu hay hướng dẫn gì. "Ý bắt buộc" viết a|b nghĩa là có a hoặc b.',
      html: '<div class="flex flex-col gap-gutter-sm max-h-[60vh] overflow-y-auto">' + ck.results.map(function (r) {
        return '<div class="p-gutter-sm rounded border border-light-outline-variant ' + (r.status === 'PASS' ? 'bg-light-surface-container-lowest' : 'bg-light-surface-container-low') + '">' +
          '<div class="flex items-start justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(r.question) + '</span>' +
          '<span class="font-label text-label-sm whitespace-nowrap ' + (r.status === 'PASS' ? 'text-light-secondary' : 'text-light-primary') + '">' + (r.status === 'PASS' ? 'Đúng' : r.status === 'ERROR' ? 'Lỗi' : 'Sai') + (r.isNewFail ? ' • mới sai' : '') + '</span></div>' +
          (r.missing && r.missing.length ? '<p class="font-body text-body-sm text-light-primary">Thiếu ý: ' + esc(r.missing.join(', ')) + '</p>' : '') +
          (r.forbidden && r.forbidden.length ? '<p class="font-body text-body-sm text-light-primary">Có ý cấm: ' + esc(r.forbidden.join(', ')) + '</p>' : '') +
          (r.error ? '<p class="font-body text-body-sm text-light-primary">' + esc(r.error) + '</p>' : '') +
          '<p class="mt-1 font-body text-body-sm text-light-on-surface-variant whitespace-pre-line">' + esc(r.answer || '') + '</p>' +
          '<p class="font-label text-label-sm text-light-outline">' + esc(r.engine === 'ai' ? 'AI' : 'Bộ quy tắc') + ' • ' + r.latencyMs + 'ms</p></div>';
      }).join('') + '</div>'
    });
  }

  function keysModal() {
    api.get('/api/admin/ai/keys').then(function (d) {
      var providers = Object.keys(d.providers).map(function (k) { return { value: k, label: d.providers[k] }; });
      var list = d.keys.length ? d.keys.map(function (k) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1">' +
          '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(k.label || k.providerLabel) +
          ' <span class="font-mono text-mono-sm text-light-on-surface-variant">' + esc(k.keyHint) + '</span></span>' +
          '<span class="font-label text-label-sm ' + (k.enabled ? 'text-light-secondary' : 'text-light-outline') + '">' + (k.enabled ? 'Đang bật' : 'Đang tắt') + ' • ưu tiên ' + k.priority + '</span></div>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(k.providerLabel) + ' • mô hình ' + esc(k.model || d.defaults[k.provider] || 'mặc định') +
          (k.lastUsedAt ? ' • dùng ' + esc(ui.fmtRelative(k.lastUsedAt)) : '') + (k.readable ? '' : ' • <b class="text-light-primary">không giải mã được (APP_SECRET đã đổi?) – hãy nhập lại</b>') + '</span>' +
          (k.lastError ? '<span class="font-body text-body-sm text-light-primary">Lỗi gần nhất: ' + esc(k.lastError) + '</span>' : '') +
          '<div class="flex flex-wrap gap-1 pt-1"><button type="button" data-key-act="test" data-key="' + k.id + '" class="' + A.BTN_SM + '">Thử</button>' +
          '<button type="button" data-key-act="toggle" data-key="' + k.id + '" data-on="' + k.enabled + '" class="' + A.BTN_SM + '">' + (k.enabled ? 'Tắt' : 'Bật') + '</button>' +
          '<button type="button" data-key-act="edit" data-key="' + k.id + '" class="' + A.BTN_SM + '">Sửa</button>' +
          '<button type="button" data-key-act="delete" data-key="' + k.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có khóa nào trong hệ thống.</li>';
      var m = ui.modal({
        title: 'Khóa API & mô hình AI', wide: true, submitLabel: 'Thêm khóa',
        description: 'Khóa được mã hóa trong cơ sở dữ liệu, chỉ hiện 4 ký tự đầu/cuối. Nhiều khóa: hệ thống dùng theo thứ tự ưu tiên (số nhỏ trước) và tự chuyển sang khóa khác khi lỗi.',
        html: '<ul class="flex flex-col gap-gutter-sm max-h-72 overflow-y-auto">' + list + '</ul><h3 class="font-title text-title-md text-light-on-surface pt-gutter-sm border-t border-light-outline-variant">Thêm khóa mới</h3>',
        fields: [
          { name: 'apiKey', label: 'Khóa API', type: 'password', required: true, hint: 'Gemini (AIza…), Groq (gsk_…), OpenAI (sk-…) được nhận ra tự động' },
          { name: 'provider', label: 'Nhà cung cấp', type: 'select', options: [{ value: 'AUTO', label: 'Tự nhận ra' }].concat(providers), value: 'AUTO' },
          { name: 'label', label: 'Tên gợi nhớ', placeholder: 'vd: Gemini tài khoản nhóm' },
          { name: 'model', label: 'Mô hình (để trống = mặc định)', placeholder: 'vd: gemini-2.5-flash' },
          { name: 'baseUrl', label: 'Địa chỉ API (chỉ cho "Dịch vụ khác")', placeholder: 'https://…/v1' },
          { name: 'priority', label: 'Thứ tự ưu tiên', type: 'number', min: 0, max: 999, value: 10 }
        ],
        onSubmit: function (v) {
          return api.post('/api/admin/ai/keys', v).then(function (r) {
            var t = r.test || {};
            ui.toast(t.ok ? 'Đã thêm khóa. ' + t.message : 'Đã thêm khóa nhưng thử lỗi: ' + (t.message || ''), t.ok ? undefined : 'error');
            loadAi();
            setTimeout(keysModal, 50);
          });
        }
      });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-key-act]');
        if (!b) return;
        var id = b.getAttribute('data-key'), act = b.getAttribute('data-key-act');
        var k = d.keys.filter(function (x) { return String(x.id) === id; })[0];
        if (act === 'test') A.action(b, api.post('/api/admin/ai/keys/' + id + '/test')).then(function (r) { ui.toast(r.message, r.ok ? undefined : 'error'); m.close(); keysModal(); loadAi(); });
        else if (act === 'toggle') A.action(b, api.put('/api/admin/ai/keys/' + id, { enabled: b.getAttribute('data-on') !== 'true' }), 'Đã cập nhật').then(function () { m.close(); keysModal(); loadAi(); });
        else if (act === 'delete') { m.close(); ui.confirm('Xóa khóa ' + k.keyHint + '?', 'Khóa bị xóa khỏi hệ thống, không khôi phục được.', 'Xóa khóa').then(function (ok) { if (ok) A.action(null, api.del('/api/admin/ai/keys/' + id), 'Đã xóa khóa').then(function () { loadAi(); keysModal(); }); }); }
        else if (act === 'edit') {
          m.close();
          ui.modal({
            title: 'Sửa khóa ' + k.keyHint, submitLabel: 'Lưu',
            fields: [{ name: 'label', label: 'Tên gợi nhớ', value: k.label }, { name: 'model', label: 'Mô hình', value: k.model, placeholder: d.defaults[k.provider] },
              { name: 'priority', label: 'Thứ tự ưu tiên', type: 'number', min: 0, max: 999, value: k.priority }],
            onSubmit: function (v) { return api.put('/api/admin/ai/keys/' + id, v).then(function () { ui.toast('Đã lưu'); keysModal(); }); }
          });
        }
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  function questionsModal() {
    api.get('/api/admin/ai/check').then(function (ck) {
      var list = ck.questions.map(function (q) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex items-start justify-between gap-gutter-sm">' +
          '<div class="flex flex-col"><span class="font-body text-body-md text-light-on-surface' + (q.enabled ? '' : ' line-through text-light-outline') + '">' + esc(q.question) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">Phải có: ' + esc((q.mustInclude || []).join(', ') || '—') + ' • Không được có: ' + esc((q.mustNot || []).join(', ') || '—') + '</span></div>' +
          '<div class="flex gap-1 shrink-0"><button type="button" data-q-edit="' + q.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-q-del="' + q.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></li>';
      }).join('');
      var m = ui.modal({
        title: 'Bộ câu hỏi chuẩn', wide: true, cancelLabel: 'Đóng', submitLabel: 'Thêm câu hỏi',
        description: 'Trợ lý được hỏi lại các câu này khi bấm kiểm tra và tự động mỗi đêm. Mỗi dòng một ý; "a|b" nghĩa là có a hoặc b.',
        html: '<ul class="flex flex-col gap-gutter-sm max-h-72 overflow-y-auto">' + list + '</ul>',
        fields: [
          { name: 'question', label: 'Câu hỏi mới', required: true },
          { name: 'mustInclude', label: 'Ý bắt buộc (mỗi dòng một ý)', type: 'textarea', rows: 2 },
          { name: 'mustNot', label: 'Ý cấm (mỗi dòng một ý)', type: 'textarea', rows: 2 }
        ],
        onSubmit: function (v) { return api.post('/api/admin/ai/check/questions', v).then(function () { ui.toast('Đã thêm câu hỏi'); questionsModal(); }); }
      });
      m.el.addEventListener('click', function (e) {
        var ed = e.target.closest('[data-q-edit]'), del = e.target.closest('[data-q-del]');
        if (!ed && !del) return;
        var qid = ed ? ed.getAttribute('data-q-edit') : del.getAttribute('data-q-del');
        var q = ck.questions.filter(function (x) { return String(x.id) === qid; })[0];
        if (!q) return;
        m.close();
        if (del) {
          ui.confirm('Xóa câu hỏi chuẩn?', q.question, 'Xóa').then(function (ok) { if (ok) A.action(null, api.del('/api/admin/ai/check/questions/' + q.id), 'Đã xóa').then(questionsModal); else questionsModal(); });
          return;
        }
        ui.modal({
          title: 'Sửa câu hỏi chuẩn', submitLabel: 'Lưu',
          fields: [{ name: 'question', label: 'Câu hỏi', required: true, value: q.question },
            { name: 'mustInclude', label: 'Ý bắt buộc', type: 'textarea', rows: 2, value: (q.mustInclude || []).join('\n') },
            { name: 'mustNot', label: 'Ý cấm', type: 'textarea', rows: 2, value: (q.mustNot || []).join('\n') },
            { name: 'enabled', label: 'Đang dùng', type: 'checkbox', value: q.enabled }],
          onSubmit: function (v) { return api.put('/api/admin/ai/check/questions/' + q.id, v).then(function () { ui.toast('Đã lưu'); questionsModal(); }); }
        });
      });
    });
  }

  var testBtn = document.getElementById('ai-test-btn');
  if (testBtn) testBtn.addEventListener('click', function () {
    var box = document.getElementById('ai-test-result');
    box.hidden = false;
    box.textContent = 'Đang hỏi lại bộ câu hỏi chuẩn…';
    A.action(testBtn, api.post('/api/admin/ai/check/run')).then(function (r) {
      box.textContent = 'Kiểm tra xong: ' + r.run.passed + '/' + r.run.total + ' câu trả lời đúng.';
      loadAi();
      if (r.run.passed < r.run.total) checkDetailModal(r);
    }, function () { box.hidden = true; });
  });

  // ===================== Cấu hình AI =====================
  function aiConfigExtras() {
    var form = document.getElementById('ai-config-form');
    if (!form || document.getElementById('cfg-llm_model')) return;
    var save = document.getElementById('save-ai-config');
    var wrap = document.createElement('div');
    wrap.className = 'flex flex-col gap-gutter-md';
    wrap.innerHTML = ['llm_model', 'llm_fallback_model', 'ai_max_words', 'ai_extra_instructions'].filter(function (k) { return items[k]; }).map(function (k) {
      var it = items[k];
      var input = k === 'ai_extra_instructions'
        ? '<textarea id="cfg-' + k + '" rows="2" class="' + INPUT + '" maxlength="2000">' + esc(it.value || '') + '</textarea>'
        : '<input id="cfg-' + k + '" ' + (it.type === 'INT' ? 'type="number" min="' + it.min + '" max="' + it.max + '"' : 'type="text"') + ' value="' + esc(it.value == null ? '' : it.value) + '" class="' + INPUT + '">';
      return '<div class="flex flex-col gap-gutter-xs"><label for="cfg-' + k + '" class="font-label text-label-md text-light-on-surface">' + esc(it.label) + '</label>' + input +
        '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.help) + '</span></div>';
    }).join('');
    form.insertBefore(wrap, save);
  }

  function fillAiConfig() {
    var tone = document.getElementById('ai-tone');
    if (tone && settings.ai_style) {
      (items.ai_style && items.ai_style.options || []).concat([settings.ai_style]).forEach(function (o) {
        if (![].some.call(tone.options, function (x) { return x.value === o; })) tone.add(new Option(o, o));
      });
      tone.value = settings.ai_style;
    }
    var limit = document.getElementById('ai-limit');
    if (limit && settings.ai_daily_limit != null) { limit.value = settings.ai_daily_limit; limit.min = 1; limit.max = 1000; }
    aiConfigExtras();
  }

  var saveAi = document.getElementById('save-ai-config');
  if (saveAi) saveAi.addEventListener('click', function () {
    var body = { ai_style: document.getElementById('ai-tone').value, ai_daily_limit: parseInt(document.getElementById('ai-limit').value, 10) };
    ['llm_model', 'llm_fallback_model', 'ai_extra_instructions'].forEach(function (k) { var el = document.getElementById('cfg-' + k); if (el) body[k] = el.value.trim(); });
    var mw = document.getElementById('cfg-ai_max_words');
    if (mw) body.ai_max_words = parseInt(mw.value, 10);
    A.action(saveAi, api.put('/api/admin/settings', body), function (r) { return r.changed.length ? 'Đã lưu cấu hình AI' : 'Không có thay đổi'; }).then(loadSettings);
  });

  // ===================== Điều khiển hệ thống =====================
  function switchesHtml() {
    var sw = Object.keys(items).filter(function (k) { return items[k].group === 'SWITCH'; });
    return sw.map(function (k) {
      var it = items[k];
      var lc = it.lastChange ? 'Đổi bởi ' + it.lastChange.by + ' ' + ui.fmtRelative(it.lastChange.at) : '';
      return '<label class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md cursor-pointer">' +
        '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(it.label) + '</span>' +
        '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.help) + '</span>' +
        (lc ? '<span class="font-label text-label-sm text-light-outline">' + esc(lc) + '</span>' : '') + '</div>' +
        '<input type="checkbox" data-setting="' + k + '"' + (it.value ? ' checked' : '') + ' class="w-5 h-5 rounded-sm border-light-outline text-light-primary focus:ring-light-primary"></label>';
    }).join('');
  }

  function bannerHtml() {
    if (!items.site_banner_enabled) return '';
    var v = function (k) { return items[k] ? items[k].value : ''; };
    return '<details class="rounded border border-light-outline-variant bg-light-surface-container-low"' + (v('site_banner_enabled') ? ' open' : '') + '>' +
      '<summary class="cursor-pointer px-gutter-md py-gutter-sm font-title text-title-md text-light-on-surface">Thông báo đầu trang ' +
      '<span class="font-label text-label-sm ' + (v('site_banner_enabled') ? 'text-light-primary' : 'text-light-outline') + '">' + (v('site_banner_enabled') ? '• Đang hiện' : '• Đang tắt') + '</span></summary>' +
      '<div class="px-gutter-md pb-gutter-md flex flex-col gap-gutter-sm">' +
      '<label class="flex items-center gap-gutter-sm font-body text-body-sm"><input id="bn-enabled" type="checkbox"' + (v('site_banner_enabled') ? ' checked' : '') + ' class="w-4 h-4 rounded-sm border-light-outline text-light-primary"> Hiện thanh thông báo trên mọi trang công khai</label>' +
      '<textarea id="bn-text" rows="2" maxlength="300" class="' + INPUT + '" placeholder="vd: Website bảo trì 22:00–23:00 tối nay">' + esc(v('site_banner_text')) + '</textarea>' +
      '<div class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-sm">' +
      '<select id="bn-level" class="' + INPUT + '" aria-label="Mức thông báo">' + [['INFO', 'Tin thường'], ['WARN', 'Thay đổi lịch / lưu ý'], ['URGENT', 'Khẩn']].map(function (o) {
        return '<option value="' + o[0] + '"' + (v('site_banner_level') === o[0] ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('') + '</select>' +
      '<input id="bn-link" class="' + INPUT + '" placeholder="Liên kết (không bắt buộc)" value="' + esc(v('site_banner_link')) + '">' +
      '<input id="bn-until" type="date" class="' + INPUT + '" aria-label="Tự ẩn sau ngày" value="' + esc(v('site_banner_until')) + '"></div>' +
      '<div class="flex justify-end"><button type="button" id="bn-save" class="' + A.BTN_MD_PRIMARY + '">Lưu thông báo</button></div></div></details>';
  }

  function securityHtml() {
    var keys = Object.keys(items).filter(function (k) { return items[k].group === 'SECURITY'; });
    if (!keys.length) return '';
    return '<details class="rounded border border-light-outline-variant bg-light-surface-container-low"><summary class="cursor-pointer px-gutter-md py-gutter-sm font-title text-title-md text-light-on-surface">Bảo mật đăng nhập</summary>' +
      '<div class="px-gutter-md pb-gutter-md grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + keys.map(function (k) {
        var it = items[k];
        return '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface">' + esc(it.label) +
          '<input data-sec="' + k + '" type="number" min="' + it.min + '" max="' + it.max + '" value="' + esc(it.value) + '" class="' + INPUT + '">' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.help) + ' (' + it.min + '–' + it.max + ')</span></label>';
      }).join('') + '<div class="sm:col-span-2 flex justify-end"><button type="button" id="sec-save" class="' + A.BTN_MD_PRIMARY + '">Lưu tham số bảo mật</button></div></div></details>';
  }

  function renderControls() {
    var first = document.querySelector('[data-setting]');
    var box = first ? first.closest('.flex.flex-col.gap-gutter-sm') : document.getElementById('control-box');
    if (!box) return;
    box.id = 'control-box';
    box.innerHTML = (A.can('CONFIG') ? switchesHtml() : '') + bannerHtml() + (A.can('CONFIG') ? securityHtml() : '');
  }

  function loadSettings() {
    return api.get('/api/admin/settings').then(function (d) {
      items = {};
      d.items.forEach(function (it) { items[it.key] = it; });
      settings = d.settings;
      if (A.can('AI_CONFIG')) fillAiConfig();
      renderControls();
    });
  }

  function putSettings(btn, body, msg) {
    return A.action(btn, api.put('/api/admin/settings', body), function (r) { return r.changed.length ? msg : 'Không có thay đổi'; }).then(loadSettings);
  }

  document.addEventListener('change', function (e) {
    var cb = e.target.closest('[data-setting]');
    if (!cb) return;
    var key = cb.getAttribute('data-setting'), value = cb.checked;
    var go = function () {
      var body = {};
      body[key] = value;
      api.put('/api/admin/settings', body).then(function () { ui.toast((value ? 'Đã bật: ' : 'Đã tắt: ') + items[key].label); loadSettings(); },
        function (er) { cb.checked = !value; ui.toast(er.message, 'error'); });
    };
    var risky = { maintenance_mode: value, registration_open: !value, ai_enabled: !value };
    if (risky[key]) {
      var desc = key === 'maintenance_mode' ? 'Khách và thành viên sẽ không xem được nội dung công khai cho tới khi tắt. Admin và Leader vẫn đăng nhập được.'
        : key === 'registration_open' ? 'Sinh viên sẽ không tự đăng ký tài khoản được nữa.' : 'Trợ lý và nhập liệu sẽ chỉ dùng bộ quy tắc, không gọi AI.';
      ui.confirm((value ? 'Bật ' : 'Tắt ') + items[key].label.toLowerCase() + '?', desc, 'Đồng ý').then(function (ok) { if (ok) go(); else cb.checked = !value; });
    } else go();
  });

  // ===================== Sao lưu & Lịch sử thay đổi =====================
  function fmtSize(b) {
    if (b > 1048576) return (b / 1048576).toFixed(1).replace('.', ',') + ' MB';
    return Math.max(1, Math.round(b / 1024)) + ' KB';
  }

  var histTab = 'backups', revTable = '';
  function histTabs() {
    var list = document.getElementById('backups-list');
    if (!list || document.getElementById('hist-tabs') || !A.can('REVISION_RESTORE')) return;
    var t = document.createElement('div');
    t.id = 'hist-tabs';
    t.className = 'flex flex-wrap gap-gutter-xs';
    list.parentNode.insertBefore(t, list);
    renderHistTabs();
  }
  function renderHistTabs() {
    var t = document.getElementById('hist-tabs');
    if (!t) return;
    t.innerHTML = [['backups', 'Bản sao lưu'], ['revisions', 'Lịch sử thay đổi']].map(function (x) {
      var on = histTab === x[0];
      return '<button type="button" data-hist="' + x[0] + '" aria-pressed="' + on + '" class="px-3 py-1.5 rounded border font-label text-label-sm ' +
        (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant') + '">' + x[1] + '</button>';
    }).join('') + (histTab === 'revisions' ? '<select id="rev-table" aria-label="Lọc bảng" class="px-2 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm"><option value="">Mọi loại</option>' +
      [['members', 'Hồ sơ công khai'], ['projects', 'Dự án'], ['articles', 'Bài báo'], ['events', 'Sự kiện'], ['candidates', 'Thí sinh tiềm năng'], ['settings', 'Cấu hình']].map(function (o) {
        return '<option value="' + o[0] + '"' + (revTable === o[0] ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('') + '</select>' : '');
  }

  function loadBackups() {
    return api.get('/api/admin/backups').then(function (d) {
      ui.renderInto('backups-list', d.backups.length ? d.backups.slice(0, 8).map(function (b) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs min-w-0"><span data-design-text-token="mono-sm" class="font-mono text-mono-sm text-light-on-surface tabular-nums truncate">' + esc(b.fileName) + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + fmtDateTime(b.createdAt) + ' • ' + fmtSize(b.sizeBytes) + ' • ' + (b.kind === 'AUTO' ? 'Tự động' : 'Thủ công' + (b.createdByName ? ' (' + esc(b.createdByName) + ')' : '')) + '</span></div>' +
          '<div class="flex items-center gap-gutter-xs shrink-0">' +
          '<button type="button" data-backup-dl="' + b.id + '" aria-label="Tải xuống ' + esc(b.fileName) + '" title="Tải xuống" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">download</span></button>' +
          '<button type="button" data-backup-restore="' + b.id + '" data-name="' + esc(b.fileName) + '" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-secondary hover:bg-light-surface-container">Khôi phục</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có bản sao lưu nào. Bấm "Sao lưu ngay".</li>');
    });
  }

  var revisions = [];
  function loadRevisions() {
    return api.get('/api/admin/revisions?limit=30' + (revTable ? '&table=' + revTable : '')).then(function (d) {
      revisions = d.revisions;
      ui.renderInto('backups-list', revisions.length ? revisions.map(function (r) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex items-start justify-between gap-gutter-md">' +
          '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface truncate">' + esc(r.title) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(r.tableLabel) + ' #' + esc(r.rowKey) + ' • ' + (r.op === 'DELETE' ? '<b class="text-light-primary">đã xóa</b>' : 'đã sửa ' + esc((r.changed || []).join(', '))) + '</span>' +
          '<span class="font-label text-label-sm text-light-outline">Bản trước ' + esc(fmtDateTime(r.createdAt)) + '</span></div>' +
          '<div class="flex gap-1 shrink-0"><button type="button" data-rev-view="' + r.id + '" class="' + A.BTN_SM + '">Xem</button>' +
          '<button type="button" data-rev-restore="' + r.id + '" class="' + A.BTN_SM_ACCENT + '">' + (r.op === 'DELETE' && !r.exists ? 'Thêm lại' : 'Về bản này') + '</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có thay đổi nào được lưu vết.</li>');
    });
  }

  function loadHistory() { return histTab === 'revisions' ? loadRevisions() : loadBackups(); }

  var backupBtn = document.getElementById('backup-now-btn');
  if (backupBtn) backupBtn.addEventListener('click', function () {
    A.action(backupBtn, api.post('/api/admin/backups')).then(function (r) {
      var t = document.getElementById('backup-toast');
      document.getElementById('backup-toast-text').textContent = 'Đã tạo bản sao lưu thủ công ' + r.backup.fileName + ' lúc ' + fmtDateTime(r.backup.createdAt).split(' • ').reverse().join(' — ') + ' thành công.';
      t.hidden = false;
      setTimeout(function () { t.hidden = true; }, 6000);
      histTab = 'backups'; renderHistTabs();
      loadBackups();
      loadLogs(true);
    });
  });

  // ===================== Nhật ký =====================
  var logState = { type: '', action: '', actor: '', from: '', to: '', q: '', offset: 0, limit: 30, logs: [], total: 0 };
  var ACTIONS = {};

  function logQuery(extra) {
    var p = [];
    ['type', 'action', 'actor', 'from', 'to', 'q'].forEach(function (k) { if (logState[k]) p.push(k + '=' + encodeURIComponent(logState[k])); });
    return p.concat(extra || []).join('&');
  }

  function loadLogs(reset) {
    if (reset) { logState.offset = 0; logState.logs = []; }
    return api.get('/api/admin/logs?' + logQuery(['limit=' + logState.limit, 'offset=' + logState.offset])).then(function (d) {
      ACTIONS = d.actions;
      fillActionFilter();
      logState.total = d.total;
      logState.logs = logState.offset ? logState.logs.concat(d.logs) : d.logs;
      var today = new Date().toDateString();
      document.getElementById('logs-date').textContent = (d.scope === 'SELF' ? 'Thao tác của bạn • ' : '') + d.total + ' dòng';
      var rows = logState.logs.map(function (l, i) {
        var dt = new Date(l.createdAt);
        var when = dt.toDateString() === today ? ui.fmtTime(l.createdAt) : String(dt.getDate()).padStart(2, '0') + '/' + String(dt.getMonth() + 1).padStart(2, '0') + ' ' + ui.fmtTime(l.createdAt);
        var sys = l.logType === 'SYSTEM';
        return '<tr data-log="' + i + '" class="cursor-pointer hover:bg-light-surface-container-low"><td class="py-3 pr-gutter-md font-mono text-mono-sm text-light-on-surface-variant tabular-nums whitespace-nowrap">' + when + '</td>' +
          '<td class="py-3 px-gutter-md font-title text-title-md text-light-on-surface">' + esc(l.actorName) + '</td>' +
          '<td class="py-3 px-gutter-md"><span class="px-2 py-0.5 rounded-sm bg-light-surface-container-low border border-light-outline-variant font-label text-label-sm whitespace-nowrap ' + (sys ? 'text-light-on-surface-variant' : 'text-light-primary') + '">' + (sys ? 'Nhật ký hệ thống' : 'Nhật ký thao tác') + '</span>' +
          (l.actionLabel ? '<span class="block mt-1 font-label text-label-sm text-light-outline whitespace-nowrap">' + esc(l.actionLabel) + '</span>' : '') + '</td>' +
          '<td class="py-3 pl-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(l.detail) + (l.payload ? ' <span class="text-light-primary" aria-hidden="true">›</span>' : '') + '</td></tr>';
      }).join('');
      if (logState.logs.length < d.total) rows += '<tr><td colspan="4" class="py-3 text-center"><button type="button" id="logs-more" class="' + A.BTN_SM + '">Xem thêm (' + (d.total - logState.logs.length) + ')</button></td></tr>';
      document.getElementById('logs-tbody').innerHTML = rows || '<tr><td colspan="4" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Không có nhật ký phù hợp.</td></tr>';
    });
  }

  function fillActionFilter() {
    var sel = document.getElementById('log-action');
    if (!sel || sel.options.length > 1) return;
    Object.keys(ACTIONS).forEach(function (k) { sel.add(new Option(ACTIONS[k], k)); });
  }

  function logDetailModal(l) {
    var payload = l.payload ? Object.keys(l.payload).map(function (k) {
      var v = l.payload[k];
      var val = v && typeof v === 'object' && 'from' in v ? '<s class="text-light-outline">' + esc(String(v.from)) + '</s> → <b>' + esc(String(v.to)) + '</b>' : esc(typeof v === 'object' ? JSON.stringify(v) : String(v));
      return '<tr class="border-t border-light-outline-variant"><td class="py-1 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + esc(k) + '</td><td class="py-1 font-body text-body-sm text-light-on-surface break-all">' + val + '</td></tr>';
    }).join('') : '';
    ui.modal({
      title: l.actionLabel || 'Nhật ký', cancelLabel: 'Đóng',
      html: '<p class="font-body text-body-md text-light-on-surface">' + esc(l.detail) + '</p>' +
        '<p class="font-label text-label-sm text-light-on-surface-variant">' + esc(fmtDateTime(l.createdAt)) + ' • ' + esc(l.actorName) + (l.ip ? ' • IP ' + esc(l.ip) : '') +
        (l.targetType ? ' • ' + esc(l.targetType) + (l.targetId ? ' #' + esc(l.targetId) : '') : '') + '</p>' +
        (payload ? '<table class="w-full text-left">' + payload + '</table>' : '')
    });
  }

  function addLogFilters() {
    var dateEl = document.getElementById('logs-date');
    if (!dateEl || document.getElementById('log-filters')) return;
    var head = dateEl.parentNode;
    var tabs = document.createElement('div');
    tabs.className = 'flex flex-wrap items-center gap-gutter-xs';
    tabs.setAttribute('role', 'group');
    tabs.setAttribute('aria-label', 'Lọc loại nhật ký');
    tabs.innerHTML = [['', 'Tất cả'], ['ACTION', 'Nhật ký thao tác'], ['SYSTEM', 'Nhật ký hệ thống']].map(function (t, i) {
      return '<button type="button" data-log-tab="' + t[0] + '" aria-pressed="' + (i === 0) + '" class="px-3 py-1.5 rounded border font-label text-label-sm ' +
        (i === 0 ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant hover:text-light-on-surface') + '">' + t[1] + '</button>';
    }).join('');
    head.insertBefore(tabs, dateEl);
    var f = document.createElement('div');
    f.id = 'log-filters';
    f.className = 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-gutter-sm';
    f.innerHTML = '<select id="log-action" aria-label="Lọc theo thao tác" class="' + INPUT + ' lg:col-span-2"><option value="">Mọi thao tác</option></select>' +
      '<input id="log-actor" type="search" placeholder="Người thực hiện" aria-label="Người thực hiện" class="' + INPUT + '">' +
      '<input id="log-from" type="date" aria-label="Từ ngày" class="' + INPUT + '">' +
      '<input id="log-to" type="date" aria-label="Đến ngày" class="' + INPUT + '">' +
      '<div class="flex gap-gutter-xs"><input id="log-q" type="search" placeholder="Tìm nội dung, IP" aria-label="Tìm trong nhật ký" class="' + INPUT + '">' +
      '<button type="button" id="log-export" title="Xuất CSV theo bộ lọc" aria-label="Xuất CSV" class="' + A.BTN_SM + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">download</span></button></div>';
    head.parentNode.insertBefore(f, head.nextSibling);
    var t;
    ['log-action', 'log-actor', 'log-from', 'log-to', 'log-q'].forEach(function (id) {
      var el = document.getElementById(id);
      el.addEventListener(el.tagName === 'SELECT' || el.type === 'date' ? 'change' : 'input', function () {
        clearTimeout(t);
        t = setTimeout(function () {
          logState.action = document.getElementById('log-action').value;
          logState.actor = document.getElementById('log-actor').value.trim();
          logState.from = document.getElementById('log-from').value;
          logState.to = document.getElementById('log-to').value;
          logState.q = document.getElementById('log-q').value.trim();
          loadLogs(true).catch(function (e) { ui.toast(e.message, 'error'); });
        }, 300);
      });
    });
    document.getElementById('log-export').addEventListener('click', function (e) {
      A.download(e.currentTarget, '/api/admin/logs/export?' + logQuery());
    });
  }

  // ===================== Sự kiện chung =====================
  document.addEventListener('click', function (e) {
    var t = e.target, x;
    if (t.closest('#ai-keys-btn')) { keysModal(); return; }
    if (t.closest('#ai-questions-btn')) { questionsModal(); return; }
    if (t.closest('#ai-check-detail') && lastCheck) { checkDetailModal(lastCheck); return; }
    if ((x = t.closest('#bn-save'))) {
      putSettings(x, {
        site_banner_enabled: document.getElementById('bn-enabled').checked, site_banner_text: document.getElementById('bn-text').value.trim(),
        site_banner_level: document.getElementById('bn-level').value, site_banner_link: document.getElementById('bn-link').value.trim(),
        site_banner_until: document.getElementById('bn-until').value
      }, 'Đã lưu thông báo đầu trang');
      return;
    }
    if ((x = t.closest('#sec-save'))) {
      var body = {};
      document.querySelectorAll('[data-sec]').forEach(function (i) { body[i.getAttribute('data-sec')] = parseInt(i.value, 10); });
      putSettings(x, body, 'Đã lưu tham số bảo mật');
      return;
    }
    if ((x = t.closest('[data-hist]'))) { histTab = x.getAttribute('data-hist'); renderHistTabs(); ui.load('backups-list', loadHistory); return; }
    if ((x = t.closest('[data-backup-dl]'))) { A.download(x, '/api/admin/backups/' + x.getAttribute('data-backup-dl') + '/download'); return; }
    if ((x = t.closest('[data-backup-restore]'))) {
      var name = x.getAttribute('data-name'), bid = x.getAttribute('data-backup-restore');
      ui.confirm('Khôi phục ' + name + '?',
        'Toàn bộ tài khoản, hồ sơ, dự án, bài báo, sự kiện, thí sinh và cấu hình hiện tại sẽ được thay bằng dữ liệu trong bản sao lưu. Hệ thống tự sao lưu trạng thái hiện tại trước khi khôi phục. Mọi người (kể cả bạn) sẽ phải đăng nhập lại.',
        'Khôi phục dữ liệu').then(function (ok) {
        if (ok) A.action(x, api.post('/api/admin/backups/' + bid + '/restore', { confirm: true }), function (r) { return r.message; }).then(function () {
          setTimeout(function () { MMC.Auth.clear(); location.href = '../dang-nhap.html?next=' + encodeURIComponent(location.pathname); }, 1800);
        });
      });
      return;
    }
    if ((x = t.closest('[data-rev-view]'))) {
      var r = revisions.filter(function (y) { return String(y.id) === x.getAttribute('data-rev-view'); })[0];
      if (r) ui.modal({
        title: r.tableLabel + ' #' + r.rowKey + ' — bản trước ' + fmtDateTime(r.createdAt), cancelLabel: 'Đóng', wide: true,
        html: '<table class="w-full text-left">' + Object.keys(r.oldData).map(function (k) {
          var ch = (r.changed || []).indexOf(k) >= 0;
          var v = r.oldData[k];
          return '<tr class="border-t border-light-outline-variant"><td class="py-1 pr-gutter-sm font-label text-label-sm ' + (ch ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(k) + (ch ? ' (đã đổi)' : '') + '</td>' +
            '<td class="py-1 font-body text-body-sm text-light-on-surface break-all">' + esc(v == null ? '' : typeof v === 'object' ? JSON.stringify(v) : String(v)) + '</td></tr>';
        }).join('') + '</table>'
      });
      return;
    }
    if ((x = t.closest('[data-rev-restore]'))) {
      var rv = revisions.filter(function (y) { return String(y.id) === x.getAttribute('data-rev-restore'); })[0];
      ui.confirm('Khôi phục ' + rv.tableLabel.toLowerCase() + ' "' + rv.title + '"?', rv.op === 'DELETE' && !rv.exists ? 'Dòng đã xóa sẽ được thêm lại.' : 'Dữ liệu hiện tại được đưa về bản trước ' + fmtDateTime(rv.createdAt) + '. Bản hiện tại vẫn được lưu vết để hoàn tác.', 'Khôi phục').then(function (ok) {
        if (ok) A.action(x, api.post('/api/admin/revisions/' + rv.id + '/restore'), function (res) { return res.message; }).then(function () { loadRevisions(); loadLogs(true); });
      });
      return;
    }
    if ((x = t.closest('[data-log-tab]'))) {
      logState.type = x.getAttribute('data-log-tab');
      document.querySelectorAll('[data-log-tab]').forEach(function (b) {
        var on = b === x;
        b.setAttribute('aria-pressed', on ? 'true' : 'false');
        b.className = 'px-3 py-1.5 rounded border font-label text-label-sm ' + (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant hover:text-light-on-surface');
      });
      A.action(x, loadLogs(true));
      return;
    }
    if (t.id === 'logs-more') { logState.offset = logState.logs.length; A.action(t, loadLogs()); return; }
    if ((x = t.closest('[data-log]'))) { logDetailModal(logState.logs[Number(x.getAttribute('data-log'))]); }
  });
  document.addEventListener('change', function (e) {
    if (e.target.id === 'rev-table') { revTable = e.target.value; ui.load('backups-list', loadRevisions); }
  });

  A.ready.then(function () {
    // Quản lý & kiểm tra AI
    if (A.can('AI_CHECK')) ui.load('ai-assistants', loadAi); else denySection('ai-assistants');
    if (!A.can('AI_CONFIG')) denySection('ai-config-form', 'Cấu hình AI chỉ dành cho Admin.');
    // Điều khiển hệ thống (Leader chỉ sửa được thông báo đầu trang)
    if (A.can('CONFIG') || A.can('SITE_BANNER') || A.can('AI_CONFIG')) loadSettings().catch(function (e) { ui.toast(e.message, 'error'); });
    if (!A.can('CONFIG')) {
      var sw = document.querySelector('[data-setting]');
      var sec = sw ? sw.closest('section') : sectionOf('control-box');
      if (sec) { var p = sec.querySelector('p'); if (p) p.textContent = 'Leader chỉnh được thông báo đầu trang; công tắc hệ thống do Admin điều khiển.'; }
      if (!A.can('SITE_BANNER') && sw) sw.closest('.flex.flex-col.gap-gutter-sm').innerHTML = '';
    }
    // Sao lưu & lịch sử
    if (A.can('BACKUP')) { histTabs(); ui.load('backups-list', loadBackups); }
    else { denySection('backups-list', 'Sao lưu và khôi phục chỉ dành cho Admin.'); if (backupBtn) backupBtn.hidden = true; }
    // Nhật ký
    if (A.can('AUDIT_VIEW')) { addLogFilters(); ui.load('logs-tbody', function () { return loadLogs(true); }); }
    else denySection('logs-tbody');
  });
})();
