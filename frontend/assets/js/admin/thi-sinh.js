/* Admin › Thí sinh tiềm năng: giai đoạn chăm sóc, ghi chú, mời vào nhóm, xuất Excel */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var candidates = [], stages = {}, candStage = '';
  // ---------------- Thí sinh tiềm năng (giai đoạn chăm sóc) ----------------
  var STAGE_TONE = { NEW: 'text-light-on-surface-variant', CONTACTED: 'text-light-secondary', INTERESTED: 'text-light-secondary', REGISTERED: 'text-light-primary', ENROLLED: 'text-light-primary', LOST: 'text-light-outline' };

  function loadCandidates() {
    return api.get('/api/admin/candidates' + (candStage ? '?stage=' + candStage : '')).then(function (d) {
      candidates = d.candidates;
      stages = d.stages;
      var active = Object.keys(d.counts).filter(function (k) { return k !== 'ENROLLED' && k !== 'LOST'; }).reduce(function (s, k) { return s + d.counts[k]; }, 0);
      document.getElementById('candidates-count').textContent = active + ' đang theo dõi';
      var sel = document.getElementById('cand-stage');
      if (sel && sel.options.length <= 1) {
        Object.keys(stages).forEach(function (k) { sel.insertAdjacentHTML('beforeend', '<option value="' + k + '">' + esc(stages[k]) + ' (' + d.counts[k] + ')</option>'); });
      } else if (sel) {
        Object.keys(stages).forEach(function (k, i) { if (sel.options[i + 2]) sel.options[i + 2].textContent = stages[k] + ' (' + d.counts[k] + ')'; });
      }
      document.getElementById('candidates-tbody').innerHTML = candidates.length ? candidates.map(function (c) {
        var contact = [c.email, c.phone].filter(Boolean).join(' • ');
        return '<tr><td class="py-3 pr-gutter-md"><div class="flex flex-col"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(c.fullName) + '</span>' +
          '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc([c.school, c.yearLabel].filter(Boolean).join(' • ')) + '</span>' +
          '<span class="font-label text-label-sm ' + (STAGE_TONE[c.stage] || '') + '">' + esc(c.stageLabel) + (c.lastContactAt ? ' • liên hệ ' + esc(ui.fmtRelative(c.lastContactAt)) : '') + '</span>' +
          (contact ? '' : '<span class="font-label text-label-sm text-light-primary">Chưa có email/điện thoại</span>') + '</div></td>' +
          '<td class="py-3 px-gutter-md font-body text-body-sm text-light-on-surface-variant">' + esc(c.strength || '—') + (c.note ? '<span class="block font-label text-label-sm text-light-outline truncate max-w-[16rem]" title="' + esc(c.note) + '">' + esc(c.note) + '</span>' : '') + '</td>' +
          '<td class="py-3 px-gutter-md font-mono text-mono-sm text-light-primary tabular-nums">' + (c.score == null ? '—' : c.score + '/100') + '</td>' +
          '<td class="py-3 pl-gutter-md"><div class="flex flex-wrap justify-end gap-gutter-xs">' +
          (c.status === 'INVITED' || c.stage === 'ENROLLED'
            ? '<span class="self-center font-label text-label-sm text-light-secondary">Đã gửi lời mời</span>'
            : '<button type="button" data-cand="' + c.id + '" data-act="invite" class="' + A.BTN_MD_PRIMARY + '">Mời vào nhóm</button>') +
          '<button type="button" data-cand="' + c.id + '" data-act="edit" class="' + A.BTN_SM + '">Chăm sóc</button></div></td></tr>';
      }).join('') : '<tr><td colspan="4" class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Không có thí sinh ở giai đoạn này.</td></tr>';
    });
  }

  function candidateModal(c) {
    var isNew = !c;
    c = c || {};
    var opts = Object.keys(stages).map(function (k) { return { value: k, label: stages[k] }; });
    var m = ui.modal({
      title: isNew ? 'Thêm thí sinh tiềm năng' : c.fullName, submitLabel: isNew ? 'Thêm thí sinh' : 'Lưu',
      fields: [
        { name: 'fullName', label: 'Họ và tên', required: true, value: c.fullName },
        { name: 'stage', label: 'Giai đoạn', type: 'select', options: opts, value: c.stage || 'NEW' },
        { name: 'school', label: 'Trường', value: c.school },
        { name: 'yearLabel', label: 'Năm học', placeholder: 'vd: Năm 2', value: c.yearLabel },
        { name: 'strength', label: 'Lĩnh vực thế mạnh', value: c.strength },
        { name: 'score', label: 'Điểm đánh giá (0–100)', type: 'number', min: 0, max: 100, value: c.score },
        { name: 'email', label: 'Email', type: 'email', value: c.email },
        { name: 'phone', label: 'Điện thoại', type: 'tel', value: c.phone },
        { name: 'source', label: 'Nguồn', placeholder: 'vd: Cuộc thi Ý tưởng 2026', value: c.source },
        { name: 'note', label: 'Ghi chú chăm sóc', type: 'textarea', value: c.note }
      ].concat(isNew ? [] : [{ name: 'contacted', label: 'Vừa liên hệ hôm nay', type: 'checkbox', value: false }]),
      html: isNew ? '' : '<button type="button" data-delete-cand class="self-start font-label text-label-md text-light-primary hover:underline">Xóa thí sinh này</button>',
      onSubmit: function (v) {
        Object.keys(v).forEach(function (k) { if (v[k] === '') v[k] = null; });
        var p = isNew ? api.post('/api/admin/candidates', v) : api.put('/api/admin/candidates/' + c.id, v);
        return p.then(function () { ui.toast(isNew ? 'Đã thêm thí sinh' : 'Đã lưu'); loadCandidates(); });
      }
    });
    var del = m.el.querySelector('[data-delete-cand]');
    if (del) del.addEventListener('click', function () {
      m.close();
      ui.confirm('Xóa thí sinh ' + c.fullName + '?', 'Có thể khôi phục lại ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa').then(function (ok) {
        if (ok) A.action(null, api.del('/api/admin/candidates/' + c.id), 'Đã xóa thí sinh').then(loadCandidates);
      });
    });
  }

  function candidateToolbar() {
    var head = document.getElementById('candidates-count');
    if (!head || document.getElementById('cand-stage')) return;
    var wrap = document.createElement('div');
    wrap.className = 'flex flex-wrap items-center gap-gutter-sm';
    head.parentNode.insertBefore(wrap, head);
    wrap.innerHTML = '<select id="cand-stage" aria-label="Lọc theo giai đoạn" class="px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm">' +
      '<option value="">Đang theo dõi</option><option value="ALL">Tất cả giai đoạn</option></select>' +
      '<button type="button" id="cand-export" class="' + A.BTN_SM + '"><span class="material-symbols-outlined text-[14px] align-middle" aria-hidden="true">download</span> Excel</button>' +
      '<button type="button" id="cand-add" class="' + A.BTN_MD_SECONDARY + ' inline-flex items-center gap-gutter-xs"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">add</span>Thêm</button>';
    wrap.appendChild(head);
    document.getElementById('cand-stage').addEventListener('change', function (e) { candStage = e.target.value; loadCandidates(); });
    document.getElementById('cand-add').addEventListener('click', function () { candidateModal(null); });
    document.getElementById('cand-export').addEventListener('click', function (e) { A.download(e.currentTarget, '/api/admin/candidates/export'); });
  }

  document.addEventListener('click', function (e) {
    var cb = e.target.closest('[data-cand]');
    if (!cb) return;
    var c = candidates.filter(function (x) { return String(x.id) === cb.getAttribute('data-cand'); })[0];
    if (cb.getAttribute('data-act') === 'edit') { if (c) candidateModal(c); return; }
    A.action(cb, api.post('/api/admin/candidates/' + cb.getAttribute('data-cand') + '/invite'), function (r) { return r.message; }).then(loadCandidates);
  });
  A.ready.then(function () {
    if (A.denied) return;
    candidateToolbar();
    ui.load('candidates-tbody', loadCandidates);
  });
})();
