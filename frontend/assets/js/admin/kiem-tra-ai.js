/* Admin › Kiểm tra trợ lý AI: hỏi lại bộ câu hỏi chuẩn (ý bắt buộc / ý cấm), câu sai lên đầu, đánh dấu "mới sai", tự chạy mỗi đêm */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var data = null;

  function status(d) {
    var el = document.getElementById('ai-check-status');
    if (d.running) { el.textContent = 'Đang có lượt kiểm tra chạy…'; return; }
    if (!d.run) { el.textContent = 'Chưa chạy kiểm tra lần nào. Bấm "Kiểm tra phản hồi trợ lý AI ngay" để hỏi lại toàn bộ câu hỏi chuẩn.'; return; }
    var fails = d.results.filter(function (r) { return r.status !== 'PASS'; }).length;
    var newFail = d.results.filter(function (r) { return r.isNewFail; }).length;
    el.innerHTML = '<b>' + d.run.passed + '/' + d.run.total + ' câu trả lời đúng</b> • ' + (d.run.trigger === 'NIGHTLY' ? 'tự chạy ban đêm' : 'chạy tay') + ' ' + esc(ui.fmtRelative(d.run.finishedAt || d.run.startedAt)) +
      (fails ? ' • <span class="text-light-primary">' + fails + ' câu cần xem' + (newFail ? ', ' + newFail + ' câu mới sai so với lần trước' : '') + '</span>' : '');
  }

  function results(d) {
    ui.renderInto('ai-check-results', d.results.length ? d.results.map(function (r) {
      var ok = r.status === 'PASS';
      return '<div class="p-gutter-md rounded border border-light-outline-variant ' + (ok ? 'bg-light-surface-container-lowest' : 'bg-light-surface-container-low') + ' flex flex-col gap-1">' +
        '<div class="flex items-start justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(r.question) + '</span>' +
        A.badge((ok ? 'Đúng' : r.status === 'ERROR' ? 'Lỗi' : 'Sai') + (r.isNewFail ? ' • mới sai' : ''), ok ? 'ok' : 'bad') + '</div>' +
        (r.missing && r.missing.length ? '<p class="font-body text-body-sm text-light-primary">Thiếu ý: ' + esc(r.missing.join(', ')) + '</p>' : '') +
        (r.forbidden && r.forbidden.length ? '<p class="font-body text-body-sm text-light-primary">Có ý cấm: ' + esc(r.forbidden.join(', ')) + '</p>' : '') +
        (r.error ? '<p class="font-body text-body-sm text-light-primary">' + esc(r.error) + '</p>' : '') +
        '<details' + (ok ? '' : ' open') + '><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Câu trả lời của trợ lý</summary>' +
        '<p class="mt-1 font-body text-body-sm text-light-on-surface-variant whitespace-pre-line">' + esc(r.answer || '') + '</p>' +
        (r.prevAnswer ? '<p class="mt-1 font-body text-body-sm text-light-outline whitespace-pre-line">Lần trước: ' + esc(r.prevAnswer) + '</p>' : '') + '</details>' +
        '<span class="font-label text-label-sm text-light-outline">' + (r.engine === 'ai' ? 'AI' : 'Bộ quy tắc') + ' • ' + r.latencyMs + 'ms</span></div>';
    }).join('') : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có kết quả.</p>');
  }

  function questions(d) {
    var canEdit = A.can('AI_CONFIG');
    ui.renderInto('ai-questions', d.questions.length ? d.questions.map(function (q) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-start justify-between gap-gutter-sm">' +
        '<div class="flex flex-col"><span class="font-body text-body-md ' + (q.enabled ? 'text-light-on-surface' : 'line-through text-light-outline') + '">' + esc(q.question) + '</span>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">Phải có: ' + esc((q.mustInclude || []).join(', ') || '—') + ' • Không được có: ' + esc((q.mustNot || []).join(', ') || '—') + '</span></div>' +
        (canEdit ? '<div class="flex gap-1 shrink-0"><button type="button" data-q-edit="' + q.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-q-del="' + q.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div>' : '') + '</li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có câu hỏi chuẩn nào.</li>');
  }

  function history(d) {
    ui.renderInto('ai-check-history', d.history.length ? d.history.map(function (h) {
      return '<li class="flex items-center justify-between gap-gutter-sm py-1.5 border-b border-light-outline-variant font-body text-body-sm"><span>' + esc(A.fmtDateTime(h.startedAt)) + ' • ' + (h.trigger === 'NIGHTLY' ? 'Tự chạy ban đêm' : 'Chạy tay') + '</span>' +
        A.badge(h.finishedAt ? h.passed + '/' + h.total + ' đúng' : 'Đang chạy', h.finishedAt && h.passed === h.total ? 'ok' : 'warn') + '</li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có lượt kiểm tra nào.</li>');
  }

  function load() {
    return api.get('/api/admin/ai/check').then(function (d) { data = d; status(d); results(d); questions(d); history(d); });
  }

  function questionModal(q) {
    var isNew = !q;
    q = q || { enabled: true };
    ui.modal({
      title: isNew ? 'Thêm câu hỏi chuẩn' : 'Sửa câu hỏi chuẩn', submitLabel: 'Lưu',
      description: 'Mỗi dòng một ý. Viết "a|b" nghĩa là câu trả lời có a hoặc b là đạt.',
      fields: [{ name: 'question', label: 'Câu hỏi', required: true, value: q.question },
        { name: 'mustInclude', label: 'Ý bắt buộc phải có', type: 'textarea', rows: 2, value: (q.mustInclude || []).join('\n') },
        { name: 'mustNot', label: 'Ý không được có', type: 'textarea', rows: 2, value: (q.mustNot || []).join('\n') },
        { name: 'enabled', label: 'Đang dùng', type: 'checkbox', value: q.enabled }],
      onSubmit: function (v) {
        var p = isNew ? api.post('/api/admin/ai/check/questions', v) : api.put('/api/admin/ai/check/questions/' + q.id, v);
        return p.then(function () { ui.toast('Đã lưu câu hỏi'); load(); });
      }
    });
  }

  document.addEventListener('click', function (e) {
    var ed = e.target.closest('[data-q-edit]'), del = e.target.closest('[data-q-del]');
    if (!ed && !del) return;
    var id = ed ? ed.getAttribute('data-q-edit') : del.getAttribute('data-q-del');
    var q = data.questions.filter(function (x) { return String(x.id) === id; })[0];
    if (ed) { questionModal(q); return; }
    ui.confirm('Xóa câu hỏi chuẩn?', q.question, 'Xóa').then(function (ok) { if (ok) A.action(del, api.del('/api/admin/ai/check/questions/' + id), 'Đã xóa').then(load); });
  });

  var runBtn = document.getElementById('ai-check-run');
  if (runBtn) runBtn.addEventListener('click', function () {
    document.getElementById('ai-check-status').textContent = 'Đang hỏi lại bộ câu hỏi chuẩn, vui lòng chờ…';
    A.action(runBtn, api.post('/api/admin/ai/check/run'), function (r) { return 'Kiểm tra xong: ' + r.run.passed + '/' + r.run.total + ' câu đúng'; }).then(load, load);
  });
  var addQ = document.getElementById('add-question-btn');
  if (addQ) addQ.addEventListener('click', function () { questionModal(null); });

  A.ready.then(function () {
    if (A.denied) return;
    ui.load('ai-check-results', load);
  });
})();
