/* Admin › Quản lý AI: trạng thái trợ lý, khóa API (Gemini / Groq / OpenAI, mã hóa trong CSDL, thứ tự ưu tiên), lượt dùng 14 ngày */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var keys = [], providers = {}, defaults = {};

  function loadStatus() {
    return api.get('/api/admin/ai/status').then(function (d) {
      ui.renderInto('ai-assistants', d.assistants.map(function (a) {
        return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md">' +
          '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(a.name) + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(a.detail) + '</span></div>' +
          '<span class="px-2.5 py-0.5 rounded-sm border border-light-outline-variant bg-light-surface-container-lowest ' + (a.healthy ? 'text-light-secondary' : 'text-light-primary') + ' font-label text-label-sm whitespace-nowrap">' + esc(a.status) + '</span></div>';
      }).join('') + '<p class="font-body text-body-sm text-light-on-surface-variant">' +
        (d.configured ? 'Mô hình <b>' + esc(d.model) + '</b>' + (d.fallbackModel ? ' (dự phòng ' + esc(d.fallbackModel) + ')' : '') + ' • ' + d.keys + ' khóa đang bật' +
          (d.keysWithError ? ' • <span class="text-light-primary">' + d.keysWithError + ' khóa vừa lỗi</span>' : '') + (d.enabled ? '' : ' • <span class="text-light-primary">Công tắc "AI soạn câu trả lời" đang tắt</span>')
          : 'Chưa có khóa AI nào: trợ lý và nhập liệu đang dùng bộ quy tắc. Bấm "Thêm khóa API" để bật AI.') +
        (d.lastCheck ? ' • Kiểm tra trợ lý gần nhất: <a class="text-light-primary hover:underline" href="kiem-tra-ai.html">' + d.lastCheck.passed + '/' + d.lastCheck.total + ' câu đúng</a>' : '') + '</p>');
      var byDay = {};
      d.usage.forEach(function (u) {
        var r = byDay[u.day] || (byDay[u.day] = { day: u.day, QA: 0, IMPORT: 0, errors: 0, ms: [] });
        r[u.assistant] = (r[u.assistant] || 0) + u.calls;
        r.errors += u.errors;
        r.ms.push(u.avgMs);
      });
      var days = Object.keys(byDay).sort().reverse();
      ui.renderInto('ai-usage', (days.length ? '<div class="overflow-x-auto"><table class="w-full text-left border-collapse"><thead><tr class="border-b border-light-outline-variant text-light-on-surface-variant">' +
        '<th class="py-2 pr-gutter-md font-label text-label-sm">Ngày</th><th class="py-2 px-gutter-md font-label text-label-sm text-right">Hỏi đáp</th><th class="py-2 px-gutter-md font-label text-label-sm text-right">Nhập liệu</th>' +
        '<th class="py-2 px-gutter-md font-label text-label-sm text-right">Lỗi</th><th class="py-2 pl-gutter-md font-label text-label-sm text-right">Độ trễ TB</th></tr></thead><tbody class="divide-y divide-light-outline-variant">' +
        days.map(function (k) {
          var r = byDay[k], ms = Math.round(r.ms.reduce(function (a, b) { return a + b; }, 0) / r.ms.length);
          return '<tr class="font-body text-body-sm"><td class="py-2 pr-gutter-md">' + ui.fmtDate(k) + '</td><td class="py-2 px-gutter-md text-right tabular-nums">' + r.QA + '</td><td class="py-2 px-gutter-md text-right tabular-nums">' + r.IMPORT +
            '</td><td class="py-2 px-gutter-md text-right tabular-nums ' + (r.errors ? 'text-light-primary' : '') + '">' + r.errors + '</td><td class="py-2 pl-gutter-md text-right tabular-nums">' + ms + 'ms</td></tr>';
        }).join('') + '</tbody></table></div>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có lượt gọi AI nào trong 14 ngày.</p>') +
        (d.byModel.length ? '<h3 class="mt-gutter-md font-title text-title-md text-light-on-surface">Theo mô hình</h3>' + A.bars(d.byModel.map(function (m) { return { label: m.provider + ' • ' + m.model, calls: m.calls }; }), 'label', 'calls') : ''));
    });
  }

  function loadKeys() {
    return api.get('/api/admin/ai/keys').then(function (d) {
      keys = d.keys; providers = d.providers; defaults = d.defaults;
      ui.renderInto('ai-keys', keys.length ? keys.map(function (k) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1">' +
          '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(k.label || k.providerLabel) +
          ' <span class="font-mono text-mono-sm text-light-on-surface-variant">' + esc(k.keyHint) + '</span></span>' +
          A.badge((k.enabled ? 'Đang bật' : 'Đang tắt') + ' • ưu tiên ' + k.priority, k.enabled ? (k.lastError ? 'warn' : 'ok') : 'muted') + '</div>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(k.providerLabel) + ' • mô hình ' + esc(k.model || defaults[k.provider] || 'mặc định') +
          (k.lastUsedAt ? ' • dùng ' + esc(ui.fmtRelative(k.lastUsedAt)) : ' • chưa dùng') + (k.readable ? '' : ' • <b class="text-light-primary">không giải mã được (APP_SECRET đã đổi?) – hãy nhập lại</b>') + '</span>' +
          (k.lastError ? '<span class="font-body text-body-sm text-light-primary">Lỗi gần nhất (' + esc(ui.fmtRelative(k.lastErrorAt)) + '): ' + esc(k.lastError) + '</span>' : '') +
          '<div class="flex flex-wrap gap-1 pt-1"><button type="button" data-key-act="test" data-key="' + k.id + '" class="' + A.BTN_SM + '">Thử khóa</button>' +
          '<button type="button" data-key-act="models" data-key="' + k.id + '" class="' + A.BTN_SM + '">Chọn mô hình</button>' +
          '<button type="button" data-key-act="toggle" data-key="' + k.id + '" class="' + A.BTN_SM + '">' + (k.enabled ? 'Tắt' : 'Bật') + '</button>' +
          '<button type="button" data-key-act="edit" data-key="' + k.id + '" class="' + A.BTN_SM + '">Sửa</button>' +
          '<button type="button" data-key-act="delete" data-key="' + k.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></li>';
      }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có khóa nào trong hệ thống. Khóa Gemini miễn phí lấy tại aistudio.google.com/apikey.</li>');
    });
  }

  function addKey() {
    var opts = Object.keys(providers).map(function (k) { return { value: k, label: providers[k] }; });
    ui.modal({
      title: 'Thêm khóa API', submitLabel: 'Thêm & thử khóa',
      description: 'Khóa được mã hóa trước khi lưu. Tự nhận ra Gemini (AIza…), Groq (gsk_…), Claude (sk-ant-…), OpenRouter (sk-or-…), xAI (xai-…), OpenAI (sk-…). Khóa DeepSeek, Mistral hãy chọn đúng nhà cung cấp. Để trống mô hình: máy chủ dùng mô hình mặc định và tự chuyển sang mô hình còn hoạt động nếu nhà cung cấp ngừng mô hình cũ.',
      fields: [
        { name: 'apiKey', label: 'Khóa API', type: 'password', required: true },
        { name: 'provider', label: 'Nhà cung cấp', type: 'select', options: [{ value: 'AUTO', label: 'Tự nhận ra' }].concat(opts), value: 'AUTO' },
        { name: 'label', label: 'Tên gợi nhớ', placeholder: 'vd: Gemini tài khoản nhóm' },
        { name: 'model', label: 'Mô hình (để trống = mặc định)', placeholder: 'vd: gemini-3.8-flash' },
        { name: 'baseUrl', label: 'Địa chỉ API (chỉ cho "Dịch vụ khác")', placeholder: 'https://…/v1' },
        { name: 'priority', label: 'Thứ tự ưu tiên (số nhỏ dùng trước)', type: 'number', min: 0, max: 999, value: 10 }
      ],
      onSubmit: function (v) {
        return api.post('/api/admin/ai/keys', v).then(function (r) {
          var t = r.test || {};
          ui.toast(t.ok ? 'Đã thêm khóa. ' + t.message : 'Đã thêm khóa nhưng thử lỗi: ' + (t.message || ''), t.ok ? undefined : 'error');
          loadKeys(); loadStatus();
        });
      }
    });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-key-act]');
    if (!b) return;
    var id = b.getAttribute('data-key'), act = b.getAttribute('data-key-act');
    var k = keys.filter(function (x) { return String(x.id) === id; })[0];
    var reload = function () { loadKeys(); loadStatus(); };
    if (act === 'models') return A.action(b, api.get('/api/admin/ai/keys/' + id + '/models')).then(function (r) {
      ui.modal({
        title: 'Chọn mô hình cho ' + (k.label || k.providerLabel), submitLabel: 'Dùng mô hình này',
        description: 'Danh sách lấy trực tiếp từ nhà cung cấp, xếp theo mức phù hợp (nhanh, rẻ, dùng cho văn bản). Gợi ý: ' + r.suggested + '. Chọn "Tự động" để máy chủ tự chọn và tự chuyển khi mô hình bị ngừng.',
        fields: [{ name: 'model', label: 'Mô hình', type: 'select', value: k.model || '',
          options: [{ value: '', label: 'Tự động (khuyên dùng)' }].concat(r.models.map(function (m) { return { value: m, label: m }; })) }],
        onSubmit: function (v) { return api.put('/api/admin/ai/keys/' + id, { model: v.model || '' }).then(function () { ui.toast('Đã đổi mô hình. Bấm "Thử khóa" để kiểm tra.'); reload(); }); }
      });
    });
    if (act === 'test') A.action(b, api.post('/api/admin/ai/keys/' + id + '/test')).then(function (r) { ui.toast(r.message, r.ok ? undefined : 'error'); reload(); });
    else if (act === 'toggle') A.action(b, api.put('/api/admin/ai/keys/' + id, { enabled: !k.enabled }), k.enabled ? 'Đã tắt khóa' : 'Đã bật khóa').then(reload);
    else if (act === 'delete') ui.confirm('Xóa khóa ' + k.keyHint + '?', 'Khóa bị xóa khỏi hệ thống, không khôi phục được.', 'Xóa khóa').then(function (ok) { if (ok) A.action(b, api.del('/api/admin/ai/keys/' + id), 'Đã xóa khóa').then(reload); });
    else ui.modal({
      title: 'Sửa khóa ' + k.keyHint, submitLabel: 'Lưu',
      fields: [{ name: 'label', label: 'Tên gợi nhớ', value: k.label }, { name: 'model', label: 'Mô hình', value: k.model, placeholder: defaults[k.provider] },
        { name: 'priority', label: 'Thứ tự ưu tiên', type: 'number', min: 0, max: 999, value: k.priority }],
      onSubmit: function (v) { return api.put('/api/admin/ai/keys/' + id, v).then(function () { ui.toast('Đã lưu'); reload(); }); }
    });
  });

  var addBtn = document.getElementById('add-key-btn');
  if (addBtn) addBtn.addEventListener('click', addKey);
  var testBtn = document.getElementById('ai-test-btn');
  if (testBtn) testBtn.addEventListener('click', function () {
    var box = document.getElementById('ai-test-result');
    A.action(testBtn, api.post('/api/admin/ai/test')).then(function (r) {
      box.hidden = false;
      box.innerHTML = r.results.map(function (x) { return '<div>' + (x.ok ? '✓ ' : '✗ ') + '<b>' + esc(x.label) + '</b>: ' + esc(x.message) + '</div>'; }).join('');
      loadKeys(); loadStatus();
    });
  });

  A.ready.then(function () {
    if (A.denied) return;
    ui.load('ai-assistants', loadStatus);
    ui.load('ai-keys', loadKeys);
  });
})();
