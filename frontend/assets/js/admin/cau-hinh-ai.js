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
  A.ready.then(function () {
    if (A.denied) return;
    loadSettings().catch(function (e) { ui.toast(e.message, 'error'); });
  });
})();
