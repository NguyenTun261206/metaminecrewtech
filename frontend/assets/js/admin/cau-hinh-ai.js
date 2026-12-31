/* Admin › Cấu hình AI: phong cách, giới hạn lượt gọi, mô hình chính/dự phòng, số từ, hướng dẫn bổ sung */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INPUT = 'w-full px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-body text-body-sm focus:border-light-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-light-primary';
  var fmtDateTime = A.fmtDateTime;
  var items = {}, settings = {};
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

  function loadSettings() {
    return api.get('/api/admin/settings').then(function (d) {
      items = {};
      d.items.forEach(function (it) { items[it.key] = it; });
      settings = d.settings;
      fillAiConfig();
    });
  }

  // ---- Câu hỏi thường gặp + phản hồi 👍/👎 của trợ lý ----
  var faqs = [], fbs = [];
  function loadFaq() {
    return api.get('/api/admin/assistant/faq').then(function (d) {
      faqs = d.items;
      ui.renderInto('faq-list', faqs.length ? faqs.map(function (f) {
        return '<li class="py-gutter-sm border-b border-light-outline-variant flex flex-col gap-1"><div class="flex flex-wrap items-center justify-between gap-gutter-xs"><span class="font-title text-title-md">' + esc(f.question) + '</span>' +
          '<span class="flex gap-1">' + A.badge(f.enabled ? 'Đang dùng' : 'Tắt', f.enabled ? 'ok' : 'muted') + A.badge('Dùng ' + f.hits + ' lần') + '</span></div>' +
          '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(f.answer) + '</p>' +
          '<span class="flex gap-gutter-xs"><button type="button" data-faq="' + f.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-faq-del="' + f.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></span></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có. Ví dụ: "Tham gia có mất phí không?", "Sinh hoạt ở đâu?", "Cần kỹ năng gì để vào nhóm?"</li>');
    });
  }
  function loadFb() {
    if (!A.can('AI_CHECK')) { ui.renderInto('fb-list', ''); return Promise.resolve(); }
    return api.get('/api/admin/assistant/feedback').then(function (d) {
      fbs = d.items.filter(function (x) { return !x.helpful; });
      var st = d.stats || {};
      ui.renderInto('fb-list', '<li class="font-label text-label-sm text-light-on-surface-variant pb-gutter-xs">30 ngày: 👍 ' + (st.up || 0) + ' · 👎 ' + (st.down || 0) + '</li>' + (fbs.length ? fbs.map(function (f) {
        return '<li class="py-gutter-sm border-b border-light-outline-variant flex flex-col gap-1"><span class="font-label text-label-md">' + esc(f.question) + '</span>' +
          (f.answer ? '<details><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Trợ lý đã trả lời</summary><p class="font-body text-body-sm whitespace-pre-line pt-1">' + esc(f.answer) + '</p></details>' : '') +
          '<span class="font-label text-label-sm text-light-outline">' + esc(f.userName || 'Khách') + ' · ' + esc(A.fmtDateTime(f.createdAt)) + (f.engine === 'rules' ? ' · trả lời không dùng AI' : '') + '</span>' +
          '<span class="flex gap-gutter-xs"><button type="button" data-fb-faq="' + f.id + '" class="' + A.BTN_SM_ACCENT + '">Soạn câu trả lời đúng</button><button type="button" data-fb-ok="' + f.id + '" class="' + A.BTN_SM + '">Bỏ qua</button></span></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Không có phản hồi chưa tốt nào cần xử lý.</li>'));
    });
  }
  function faqForm(f, fromFb) {
    f = f || {};
    ui.modal({ title: f.id ? 'Sửa câu hỏi thường gặp' : 'Thêm câu hỏi thường gặp', submitLabel: 'Lưu',
      description: 'Trợ lý dùng câu trả lời này khi câu hỏi khớp với câu hỏi hoặc từ khóa. Viết đường dẫn trang dạng [tên trang](su-kien.html).',
      fields: [{ name: 'question', label: 'Câu hỏi', required: true, value: f.question || '' }, { name: 'answer', label: 'Câu trả lời', type: 'textarea', rows: 5, required: true, value: f.answer || '' },
        { name: 'keywords', label: 'Từ khóa (cách nhau dấu phẩy, để khớp nhiều cách hỏi)', value: f.keywords || '', placeholder: 'phí, học phí, mất tiền' },
        { name: 'link', label: 'Trang liên quan (không bắt buộc)', value: f.link || '', placeholder: 'su-kien.html' }, { name: 'enabled', label: 'Đang dùng', type: 'checkbox', value: f.enabled !== false }],
      onSubmit: function (v) { if (fromFb) v.fromFeedback = fromFb; return (f.id ? api.put('/api/admin/assistant/faq/' + f.id, v) : api.post('/api/admin/assistant/faq', v)).then(function () { ui.toast('Đã lưu'); loadFaq(); loadFb(); }); } });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#faq-new')) return faqForm(null);
    var b = e.target.closest('[data-faq]');
    if (b) return faqForm(faqs.filter(function (x) { return String(x.id) === b.getAttribute('data-faq'); })[0]);
    var d = e.target.closest('[data-faq-del]');
    if (d) return ui.confirm('Xóa câu hỏi thường gặp này?', '', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/assistant/faq/' + d.getAttribute('data-faq-del')).then(loadFaq); });
    var ff = e.target.closest('[data-fb-faq]');
    if (ff) { var x = fbs.filter(function (y) { return String(y.id) === ff.getAttribute('data-fb-faq'); })[0]; return faqForm({ question: x.question }, x.id); }
    var ok = e.target.closest('[data-fb-ok]');
    if (ok) api.post('/api/admin/assistant/feedback/' + ok.getAttribute('data-fb-ok') + '/handled', {}).then(loadFb);
  });
  A.ready.then(function () {
    if (A.denied) return;
    ui.load('faq-list', loadFaq);
    loadFb().catch(function () {});
    loadSettings().catch(function (e) { ui.toast(e.message, 'error'); });
  });
})();
