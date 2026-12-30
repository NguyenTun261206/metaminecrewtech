/* Admin › Bảng tin nội bộ: biên bản họp (AI tóm tắt từ ghi chép thô), việc cần làm, phòng họp Jitsi, kênh #ban-dieu-phoi */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var d = null;
  function itemsHtml(m) {
    var items = m.actionItems || [];
    if (!items.length) return '';
    return '<div class="flex flex-col gap-1"><span class="font-label text-label-md">Việc cần làm</span><ul class="flex flex-col gap-1">' + items.map(function (a, i) {
      return '<li class="flex items-start gap-gutter-xs font-body text-body-sm"><input type="checkbox" data-done="' + m.id + ':' + i + '"' + (a.done ? ' checked' : '') + ' aria-label="Đã xong: ' + esc(a.task) + '" class="mt-1">' +
        '<span class="' + (a.done ? 'line-through text-light-outline' : '') + '">' + esc(a.task) + (a.owner ? ' – <b>' + esc(a.owner) + '</b>' : '') + (a.due ? ' <span class="text-light-on-surface-variant">(hạn ' + esc(ui.fmtDate(a.due)) + ')</span>' : '') + '</span></li>';
    }).join('') + '</ul></div>';
  }
  function render() {
    var box = document.getElementById('noi-bo-app');
    box.innerHTML = '<div class="flex flex-wrap items-center gap-gutter-sm p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-low">' +
      '<span class="material-symbols-outlined text-[24px] text-light-secondary" aria-hidden="true">shield_person</span><span class="flex-1 min-w-[200px] font-body text-body-sm">Kênh chat <b>#ban-dieu-phoi</b> chỉ Admin và Leader thấy. Trao đổi nhanh ở đó, chốt lại bằng biên bản ở đây.</span>' +
      '<a href="chat.html#ban-dieu-phoi" class="' + A.BTN_MD_SECONDARY + '">Mở kênh nội bộ</a><button type="button" id="quick-room" class="' + A.BTN_MD_SECONDARY + '">Tạo phòng họp ngay</button></div>' +
      (d.meetings.length ? '<ul class="flex flex-col gap-gutter-md">' + d.meetings.map(function (m) {
        return '<li class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
          '<div class="flex flex-wrap items-start justify-between gap-gutter-sm"><div class="flex flex-col"><span class="font-title text-title-lg">' + esc(m.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(ui.fmtDate(m.meetingDate)) + ' · ghi bởi <span data-no-i18n>' + esc(m.createdName || '') + '</span></span></div>' +
          '<div class="flex flex-wrap gap-gutter-xs">' + (m.meetLink ? '<a href="' + esc(m.meetLink) + '" target="_blank" rel="noopener" class="' + A.BTN_SM_ACCENT + '">Vào phòng họp</a>' : '') +
          '<button type="button" data-ai="' + m.id + '" class="' + A.BTN_SM_ACCENT + '">AI viết biên bản</button><button type="button" data-share="' + m.id + '" class="' + A.BTN_SM + '">Đăng vào kênh nội bộ</button>' +
          '<button type="button" data-edit="' + m.id + '" class="' + A.BTN_SM + '">Sửa</button><button type="button" data-del="' + m.id + '" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div>' +
          (m.summary ? '<p class="font-body text-body-md whitespace-pre-line">' + esc(m.summary) + '</p>' : m.rawNotes ? '<p class="font-body text-body-sm text-light-on-surface-variant">Có ghi chép thô, bấm "AI viết biên bản" để tóm tắt.</p>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có nội dung. Bấm Sửa để dán ghi chép cuộc họp.</p>') +
          (m.decisions ? '<div class="flex flex-col gap-1"><span class="font-label text-label-md">Quyết định</span><p class="font-body text-body-sm whitespace-pre-line">' + esc(m.decisions) + '</p></div>' : '') +
          itemsHtml(m) + '</li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có biên bản nào. Bấm "Tạo biên bản họp".</p>');
  }
  function load() { return api.get('/api/admin/meetings').then(function (r) { d = r; render(); }); }
  function find(id) { return d.meetings.filter(function (x) { return String(x.id) === String(id); })[0]; }
  function save(m, v) {
    var body = Object.assign({ actionItems: m ? m.actionItems : [], summary: m ? m.summary : '', decisions: m ? m.decisions : '' }, v);
    return m ? api.put('/api/admin/meetings/' + m.id, body) : api.post('/api/admin/meetings', body);
  }
  function form(m) {
    ui.modal({ title: m ? 'Sửa biên bản' : 'Tạo biên bản họp', wide: true, submitLabel: 'Lưu',
      description: 'Dán ghi chép thô (gạch đầu dòng, câu ngắn cũng được). Sau khi lưu, bấm "AI viết biên bản" để có tóm tắt, quyết định và việc cần làm.',
      fields: [{ name: 'title', label: 'Cuộc họp', required: true, value: m ? m.title : 'Họp ban điều phối' },
        { name: 'meetingDate', label: 'Ngày họp', type: 'date', value: m ? m.meetingDate : new Date().toLocaleDateString('sv-SE') },
        { name: 'rawNotes', label: 'Ghi chép', type: 'textarea', rows: 10, value: m ? m.rawNotes || '' : '' },
        { name: 'summary', label: 'Tóm tắt (AI có thể viết)', type: 'textarea', rows: 3, value: m ? m.summary || '' : '' },
        { name: 'decisions', label: 'Quyết định', type: 'textarea', rows: 3, value: m ? m.decisions || '' : '' },
        { name: 'meetLink', label: 'Link phòng họp', value: m ? m.meetLink || '' : '', placeholder: 'Để trống, hoặc tích ô dưới để tạo phòng Jitsi' },
        { name: 'newRoom', label: 'Tạo phòng họp Jitsi mới', type: 'checkbox', value: !m }],
      onSubmit: function (v) { return save(m, v).then(function () { ui.toast('Đã lưu'); load(); }); } });
  }
  document.addEventListener('click', function (e) {
    if (e.target.closest('#meeting-new')) { form(null); return; }
    if (e.target.closest('#quick-room')) {
      api.post('/api/meet/link', { name: 'Ban dieu phoi' }).then(function (r) { window.open(r.url, '_blank', 'noopener'); ui.toast('Đã mở phòng họp. Gửi link vào kênh nội bộ để mọi người vào.'); }); return;
    }
    var ed = e.target.closest('[data-edit]');
    if (ed) { form(find(ed.getAttribute('data-edit'))); return; }
    var ai = e.target.closest('[data-ai]');
    if (ai) {
      ai.disabled = true; ai.textContent = 'AI đang viết…';
      api.post('/api/admin/meetings/' + ai.getAttribute('data-ai') + '/ai', {}).then(function () { ui.toast('AI đã viết biên bản, bạn xem lại'); load(); }, function (er) { ui.toast(er.message, 'error'); ai.disabled = false; ai.textContent = 'AI viết biên bản'; });
      return;
    }
    var sh = e.target.closest('[data-share]');
    if (sh) { A.action(sh, api.post('/api/admin/meetings/' + sh.getAttribute('data-share') + '/share', {}), function (r) { return r.message; }); return; }
    var dl = e.target.closest('[data-del]');
    if (dl) ui.confirm('Xóa biên bản?', 'Không khôi phục được.', 'Xóa').then(function (ok) { if (ok) api.del('/api/admin/meetings/' + dl.getAttribute('data-del')).then(function () { ui.toast('Đã xóa'); load(); }); });
  });
  document.addEventListener('change', function (e) {
    var c = e.target.closest('[data-done]');
    if (!c) return;
    var p = c.getAttribute('data-done').split(':'), m = find(p[0]);
    m.actionItems[+p[1]].done = c.checked;
    save(m, { title: m.title, meetingDate: m.meetingDate, rawNotes: m.rawNotes, meetLink: m.meetLink }).then(function () { render(); }, function (er) { ui.toast(er.message, 'error'); });
  });
  A.ready.then(function () { if (!A.denied) ui.load('noi-bo-app', load); });
})();
