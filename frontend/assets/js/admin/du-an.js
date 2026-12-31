/* Admin › Quản lý dự án: ảnh, lĩnh vực, năm, mô tả, Leader phụ trách, người tham gia & vai trò, ẩn/hiện */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var projects = [], cats = {}, leaders = [], profiles = [], filter = '';

  function load() {
    return Promise.all([api.get('/api/admin/projects'), api.get('/api/public/config', { auth: false }).catch(function () { return {}; })]).then(function (res) {
      projects = res[0].projects;
      cats = res[1].categories || cats;
      if (!document.querySelector('#project-tabs [data-seg]')) {
        A.segmented('project-tabs', [['', 'Tất cả']].concat(Object.keys(cats).map(function (k) { return [k, cats[k]]; })), filter, function (v) { filter = v; render(); });
      }
      render();
    });
  }

  function render() {
    var list = projects.filter(function (p) { return !filter || p.category === filter; });
    ui.renderInto('projects-list', list.length ? list.map(function (p) {
      return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col sm:flex-row gap-gutter-md">' +
        (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="" class="w-full sm:w-40 h-28 rounded object-cover border border-light-outline-variant shrink-0">' : '') +
        '<div class="flex-1 flex flex-col gap-1 min-w-0"><div class="flex flex-wrap items-center justify-between gap-gutter-sm">' +
        '<span class="font-title text-title-md text-light-on-surface">' + esc(p.title) + '</span>' +
        '<span class="flex gap-1">' + A.badge(p.categoryLabel || p.category) + A.badge(p.isPublished ? 'Đang hiện' : 'Đang ẩn', p.isPublished ? 'ok' : 'muted') + (p.reviewStatus === 'PENDING' ? A.badge('Chờ duyệt', 'warn') : p.reviewStatus === 'REJECTED' ? A.badge('Đã trả lại', 'muted') : '') + '</span></div>' +
        '<span class="font-label text-label-sm text-light-on-surface-variant">' + (p.year || '—') + ' • Leader: ' + esc(p.leaderName || 'chưa gắn') + ' • ' + p.members.length + ' người tham gia</span>' +
        (p.description ? '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-2">' + esc(p.description) + '</p>' : '') +
        (p.progress != null ? '<span class="font-label text-label-sm text-light-on-surface-variant">Tiến độ ' + p.progress + '%</span>' : '') +
        '<div class="flex flex-wrap gap-gutter-xs pt-1"><button type="button" data-proj="' + p.id + '" data-act="edit" class="' + A.BTN_SM + '">Sửa</button>' +
        '<button type="button" data-proj="' + p.id + '" data-act="tasks" class="' + A.BTN_SM + '">Bảng việc</button>' +
        '<button type="button" data-proj="' + p.id + '" data-act="joins" class="' + A.BTN_SM + (p.joinPending ? ' border-light-primary text-light-primary' : '') + '">Yêu cầu tham gia' + (p.joinPending ? ' (' + p.joinPending + ')' : '') + '</button>' +
        (p.slug ? '<a href="../du-an/' + encodeURIComponent(p.slug) + '" target="_blank" rel="noopener" class="' + A.BTN_SM + '">Xem trang ↗</a>' : '') +
        '<button type="button" data-proj="' + p.id + '" data-act="toggle" class="' + A.BTN_SM + '">' + (p.isPublished ? 'Ẩn' : 'Hiện') + '</button>' +
        '<button type="button" data-proj="' + p.id + '" data-act="delete" class="' + A.BTN_SM_DANGER + '">Xóa</button></div></div></li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa có dự án nào. Bấm "Thêm dự án" hoặc nhập cả danh sách ở "Nhập dữ liệu nhanh bằng AI".</li>');    // Leader (chỉ có quyền duyệt) không sửa/xóa/ẩn được: bỏ nút để khỏi bấm nhầm
    if (!A.can('CONTENT_MANAGE')) document.querySelectorAll('#projects-list [data-act="edit"],#projects-list [data-act="delete"],#projects-list [data-act="toggle"],#projects-list [data-act="tasks"],#projects-list [data-act="joins"]').forEach(function (b) { b.remove(); });
  }

  function memberRow(m) {
    m = m || {};
    var av = m.ownAvatarUrl || '';
    return '<div data-member-row class="grid grid-cols-[auto_1fr_1fr_auto] gap-gutter-xs items-center">' +
      '<span class="relative inline-flex"><button type="button" data-member-photo title="Tải ảnh cho người này (dùng khi họ không có hồ sơ trong cộng đồng)" aria-label="Tải ảnh người tham gia" ' +
      'class="w-10 h-10 rounded-full overflow-hidden border border-dashed border-light-outline bg-light-surface-container-low inline-flex items-center justify-center hover:border-light-primary">' +
      (av ? '<img src="' + esc(ui.mediaUrl(av)) + '" alt="" class="w-full h-full object-cover object-[50%_18%]">' : '<span class="material-symbols-outlined text-[18px] text-light-on-surface-variant" aria-hidden="true">add_a_photo</span>') + '</button>' +
      '<input type="hidden" data-m="avatarUrl" value="' + esc(av) + '"><input type="file" accept="image/*" data-member-file hidden>' +
      (av ? '<button type="button" data-member-photo-clear aria-label="Bỏ ảnh" class="absolute -top-1 -right-1 w-5 h-5 rounded-full bg-light-surface-container-lowest border border-light-outline-variant inline-flex items-center justify-center"><span class="material-symbols-outlined text-[14px]" aria-hidden="true">close</span></button>' : '') + '</span>' +
      '<input list="mmc-profiles" data-m="memberName" value="' + esc(m.memberName || '') + '" placeholder="Tên người tham gia" class="' + ui.INPUT_CLS + '">' +
      '<input data-m="responsibility" value="' + esc(m.responsibility || '') + '" placeholder="Vai trò, vd: Phân tích dữ liệu" class="' + ui.INPUT_CLS + '">' +
      '<button type="button" data-remove-member aria-label="Bỏ người này" class="w-9 h-9 inline-flex items-center justify-center rounded border border-light-outline-variant hover:bg-light-surface-variant"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button></div>';
  }

  // Bảng việc dự án (kéo thả hoặc bấm mũi tên để chuyển cột); % hoàn thành hiện trên trang công khai
  var COLS = [['TODO', 'Cần làm'], ['DOING', 'Đang làm'], ['DONE', 'Xong']];
  function taskBoard(p) {
    var m = ui.modal({ title: 'Bảng việc: ' + p.title, wide: true, cancelLabel: 'Đóng', description: 'Đánh dấu "Mốc" cho việc quan trọng: mốc hiện trên trang công khai của dự án.', html: '<div id="board" class="min-h-[200px]">Đang tải…</div>' });
    var board = m.el.querySelector('#board'), tasks = [];
    function draw() {
      var done = tasks.filter(function (t) { return t.status === 'DONE'; }).length;
      board.innerHTML = '<p class="font-label text-label-md mb-gutter-sm">Tiến độ: ' + (tasks.length ? Math.round(100 * done / tasks.length) : 0) + '% (' + done + '/' + tasks.length + ' việc)</p>' +
        '<form id="task-add" class="flex flex-wrap gap-gutter-xs mb-gutter-sm"><input name="title" required placeholder="Tên việc mới" class="flex-1 min-w-[12rem] ' + ui.INPUT_CLS + '"><input name="assigneeName" placeholder="Người làm" class="w-40 ' + ui.INPUT_CLS + '">' +
        '<input name="dueDate" type="date" class="' + ui.INPUT_CLS + '"><label class="inline-flex items-center gap-1 font-label text-label-sm"><input name="isMilestone" type="checkbox"> Mốc</label><button class="' + ui.BTN_PRIMARY + '">Thêm</button></form>' +
        '<div class="grid grid-cols-1 md:grid-cols-3 gap-gutter-sm">' + COLS.map(function (c, ci) {
          var items = tasks.filter(function (t) { return t.status === c[0]; });
          return '<div data-col="' + c[0] + '" class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs min-h-[160px]"><h3 class="font-label text-label-lg">' + c[1] + ' (' + items.length + ')</h3>' +
            items.map(function (t) {
              return '<div draggable="true" data-task="' + t.id + '" class="p-gutter-xs rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1 cursor-grab">' +
                '<span class="font-body text-body-sm">' + (t.isMilestone ? '<span class="material-symbols-outlined text-[16px] align-middle text-light-primary" aria-hidden="true">flag</span> ' : '') + esc(t.title) + '</span>' +
                '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc([t.assigneeName, t.dueDate && ui.fmtDate(t.dueDate)].filter(Boolean).join(' · ')) + '</span>' +
                '<span class="flex gap-1">' + (ci > 0 ? '<button type="button" data-move="' + t.id + '" data-to="' + COLS[ci - 1][0] + '" aria-label="Chuyển sang ' + COLS[ci - 1][1] + '" class="w-7 h-7 rounded border border-light-outline-variant">‹</button>' : '') +
                (ci < 2 ? '<button type="button" data-move="' + t.id + '" data-to="' + COLS[ci + 1][0] + '" aria-label="Chuyển sang ' + COLS[ci + 1][1] + '" class="w-7 h-7 rounded border border-light-outline-variant">›</button>' : '') +
                '<button type="button" data-del-task="' + t.id + '" aria-label="Xóa việc" class="ml-auto w-7 h-7 rounded text-light-primary">×</button></span></div>';
            }).join('') + '</div>';
        }).join('') + '</div>';
    }
    function load() { return api.get('/api/admin/projects/' + p.id + '/tasks').then(function (d) { tasks = d.tasks; draw(); }); }
    function move(id, to) { return api.put('/api/admin/project-tasks/' + id, { status: to }).then(load); }
    board.addEventListener('submit', function (e) {
      e.preventDefault(); var f = e.target;
      api.post('/api/admin/projects/' + p.id + '/tasks', { title: f.title.value, assigneeName: f.assigneeName.value, dueDate: f.dueDate.value || null, isMilestone: f.isMilestone.checked }).then(load, function (er) { ui.toast(er.message, 'error'); });
    });
    board.addEventListener('click', function (e) {
      var mv = e.target.closest('[data-move]'); if (mv) move(mv.getAttribute('data-move'), mv.getAttribute('data-to'));
      var dl = e.target.closest('[data-del-task]'); if (dl) api.del('/api/admin/project-tasks/' + dl.getAttribute('data-del-task')).then(load);
    });
    board.addEventListener('dragstart', function (e) { var t = e.target.closest('[data-task]'); if (t) e.dataTransfer.setData('text/plain', t.getAttribute('data-task')); });
    board.addEventListener('dragover', function (e) { if (e.target.closest('[data-col]')) e.preventDefault(); });
    board.addEventListener('drop', function (e) { var c = e.target.closest('[data-col]'); if (!c) return; e.preventDefault(); move(e.dataTransfer.getData('text/plain'), c.getAttribute('data-col')); });
    load();
  }

  function joinRequests(p) {
    api.get('/api/admin/projects/' + p.id + '/join-requests').then(function (d) {
      var m = ui.modal({ title: 'Yêu cầu tham gia: ' + p.title, wide: true, cancelLabel: 'Đóng',
        html: d.requests.length ? '<ul class="flex flex-col gap-gutter-sm max-h-[60vh] overflow-y-auto">' + d.requests.map(function (r) {
          return '<li class="p-gutter-sm rounded border border-light-outline-variant flex flex-col gap-1"><span class="font-title text-title-md" data-no-i18n>' + esc(r.fullName) + ' <span class="font-label text-label-sm text-light-on-surface-variant">' + esc(r.email || '') + ' · ' + esc(A.fmtDateTime(r.createdAt)) + '</span></span>' +
            '<p class="font-body text-body-sm whitespace-pre-line">' + esc(r.message || '') + '</p>' +
            (r.status === 'PENDING' ? '<div class="flex flex-wrap gap-gutter-xs"><input data-resp="' + r.id + '" placeholder="Vai trò trong dự án" class="' + ui.INPUT_CLS + '"><button type="button" data-join="' + r.id + '" data-ok="1" class="' + A.BTN_SM_ACCENT + '">Nhận vào dự án</button><button type="button" data-join="' + r.id + '" class="' + A.BTN_SM + '">Từ chối</button></div>'
              : A.badge(r.status === 'ACCEPTED' ? 'Đã nhận' : 'Đã từ chối', r.status === 'ACCEPTED' ? 'ok' : 'muted')) + '</li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có yêu cầu nào.</p>' });
      m.el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-join]'); if (!b) return;
        var id = b.getAttribute('data-join'), inp = m.el.querySelector('[data-resp="' + id + '"]');
        api.post('/api/admin/join-requests/' + id, { accept: !!b.getAttribute('data-ok'), responsibility: inp ? inp.value : '' }).then(function () { ui.toast('Đã trả lời, người gửi nhận thông báo'); m.close(); load(); joinRequests(p); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }, function (er) { ui.toast(er.message, 'error'); });
  }

  function modal(p) {
    var isNew = !p;
    p = p || { isPublished: true, year: new Date().getFullYear(), members: [], sortOrder: projects.length + 1 };
    var m = ui.modal({
      title: isNew ? 'Thêm dự án' : 'Sửa dự án', submitLabel: isNew ? 'Thêm dự án' : 'Lưu', wide: true,
      fields: [
        { name: 'imageUrl', label: 'Ảnh dự án', type: 'image', value: p.imageUrl, purpose: 'PROJECT' },
        { name: 'title', label: 'Tên dự án', required: true, value: p.title },
        { name: 'category', label: 'Lĩnh vực', type: 'select', value: p.category || Object.keys(cats)[0], options: Object.keys(cats).map(function (k) { return { value: k, label: cats[k] }; }) },
        { name: 'year', label: 'Năm', type: 'number', min: 2000, max: 2100, value: p.year },
        { name: 'leaderUserId', label: 'Leader phụ trách', type: 'select', value: p.leaderUserId || '',
          options: [{ value: '', label: '— Chưa gắn —' }].concat(leaders.map(function (l) { return { value: l.id, label: l.fullName + (l.role === 'ADMIN' ? ' (Admin)' : '') }; })) },
        { name: 'description', label: 'Mô tả ngắn (hiện trên thẻ dự án)', type: 'textarea', rows: 3, value: p.description },
        { name: 'content', label: 'Giới thiệu chi tiết (trang riêng của dự án)', type: 'textarea', rows: 6, value: p.content || '' },
        { name: 'status', label: 'Trạng thái', type: 'select', value: p.status || 'DOING', options: [{ value: 'PLANNING', label: 'Đang lên kế hoạch' }, { value: 'DOING', label: 'Đang thực hiện' }, { value: 'DONE', label: 'Đã hoàn thành' }] },
        { name: 'recruiting', label: 'Đang tìm thêm thành viên (hiện nút "Muốn tham gia")', type: 'checkbox', value: p.recruiting !== false },
        { name: 'linksText', label: 'Liên kết sản phẩm, tài liệu (mỗi dòng: Tên | https://…)', type: 'textarea', rows: 3, value: (p.links || []).map(function (l) { return l.label + ' | ' + l.url; }).join('\n'), placeholder: 'Website | https://tvts.hht.edu.vn\nMã nguồn | https://github.com/…' },
        { name: 'slug', label: 'Đường dẫn trang (để trống = tự tạo từ tên)', value: p.slug || '', placeholder: 'hht-tuyen-sinh' },
        { name: 'sortOrder', label: 'Thứ tự hiển thị', type: 'number', min: 0, value: p.sortOrder },
        { name: 'isPublished', label: 'Hiện trên trang Dự án', type: 'checkbox', value: p.isPublished }
      ],
      html: '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md text-light-on-surface">Người tham gia</span><div id="member-rows" class="flex flex-col gap-gutter-xs">' +
        (p.members.length ? p.members.map(memberRow).join('') : memberRow()) + '</div>' +
        '<button type="button" id="add-member-row" class="self-start ' + A.BTN_SM + '">+ Thêm người</button>' +
        '<datalist id="mmc-profiles">' + profiles.map(function (x) { return '<option value="' + esc(x.fullName) + '">'; }).join('') + '</datalist></div>',
      onSubmit: function (v) {
        v.leaderUserId = v.leaderUserId ? Number(v.leaderUserId) : null;
        v.links = String(v.linksText || '').split('\n').map(function (line) { var i = line.lastIndexOf('|'); var u = (i >= 0 ? line.slice(i + 1) : line).trim(); return u ? { label: i >= 0 ? line.slice(0, i).trim() : '', url: u } : null; }).filter(Boolean);
        delete v.linksText;
        v.imageUrl = v.imageUrl || null;
        v.members = [].map.call(m.el.querySelectorAll('[data-member-row]'), function (row) {
          var name = row.querySelector('[data-m=memberName]').value.trim();
          var prof = profiles.filter(function (x) { return x.fullName === name; })[0];
          return { memberName: name, slug: prof ? prof.slug : '', responsibility: row.querySelector('[data-m=responsibility]').value.trim(), avatarUrl: row.querySelector('[data-m=avatarUrl]').value || null };
        }).filter(function (x) { return x.memberName; });
        var req = isNew ? api.post('/api/admin/projects', v) : api.put('/api/admin/projects/' + p.id, v);
        return req.then(function () { ui.toast(isNew ? 'Đã thêm dự án' : 'Đã lưu dự án'); load(); });
      }
    });
    m.el.addEventListener('click', function (e) {
      if (e.target.closest('#add-member-row')) document.getElementById('member-rows').insertAdjacentHTML('beforeend', memberRow());
      var rm = e.target.closest('[data-remove-member]');
      if (rm) rm.closest('[data-member-row]').remove();
      var ph = e.target.closest('[data-member-photo]');
      if (ph) ph.closest('[data-member-row]').querySelector('[data-member-file]').click();
      var cl = e.target.closest('[data-member-photo-clear]');
      if (cl) { var r0 = cl.closest('[data-member-row]'); r0.outerHTML = memberRow({ memberName: r0.querySelector('[data-m=memberName]').value, responsibility: r0.querySelector('[data-m=responsibility]').value }); }
    });
    m.el.addEventListener('change', function (e) {
      var f = e.target.closest('[data-member-file]');
      if (!f || !f.files[0]) return;
      var row = f.closest('[data-member-row]'), btn = row.querySelector('[data-member-photo]');
      btn.disabled = true; btn.classList.add('opacity-60');
      ui.uploadImage(f.files[0], 'AVATAR').then(function (r) {
        row.outerHTML = memberRow({ memberName: row.querySelector('[data-m=memberName]').value, responsibility: row.querySelector('[data-m=responsibility]').value, ownAvatarUrl: r.url });
        ui.toast('Đã tải ảnh, bấm Lưu để cập nhật dự án');
      }, function (er) { ui.toast(er.message, 'error'); btn.disabled = false; btn.classList.remove('opacity-60'); });
    });
  }

  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-proj]');
    if (!b) return;
    var p = projects.filter(function (x) { return String(x.id) === b.getAttribute('data-proj'); })[0], act = b.getAttribute('data-act');
    if (act === 'edit') modal(p);
    else if (act === 'tasks') taskBoard(p);
    else if (act === 'joins') joinRequests(p);
    else if (act === 'toggle') A.action(b, api.put('/api/admin/projects/' + p.id, { isPublished: !p.isPublished }), p.isPublished ? 'Đã ẩn dự án' : 'Đã hiện dự án').then(load);
    else ui.confirm('Xóa dự án "' + p.title + '"?', 'Khôi phục được ở Sao lưu & lịch sử › Lịch sử thay đổi.', 'Xóa').then(function (ok) {
      if (ok) A.action(b, api.del('/api/admin/projects/' + p.id), 'Đã xóa dự án').then(load);
    });
  });
  var add = document.getElementById('add-project-btn');
  if (add) add.addEventListener('click', function () { modal(null); });

  // ---- Dự án thành viên tự đăng / tự sửa chờ duyệt ----
  var reviewItems = [];
  var FIELD_LABEL = { title: 'Tên', category: 'Lĩnh vực', year: 'Năm', description: 'Mô tả ngắn', content: 'Mô tả chi tiết', imageUrl: 'Ảnh', status: 'Tình trạng', recruiting: 'Đang tuyển', links: 'Liên kết', members: 'Người tham gia' };
  function draftDiff(p) {
    var d = p.draft || {}, out = [];
    Object.keys(FIELD_LABEL).forEach(function (k) {
      if (!(k in d)) return;
      var nv = k === 'members' ? (d.members || []).map(function (m) { return m.memberName + (m.responsibility ? ' (' + m.responsibility + ')' : ''); }).join(', ')
        : k === 'links' ? (d.links || []).map(function (l) { return l.url; }).join(', ') : String(d[k] == null ? '' : d[k]);
      var ov = k === 'members' ? (p.members || []).map(function (m) { return m.memberName + (m.responsibility ? ' (' + m.responsibility + ')' : ''); }).join(', ')
        : k === 'links' ? (p.links || []).map(function (l) { return l.url; }).join(', ') : String(p[k] == null ? '' : p[k]);
      if (nv !== ov) out.push('<li><b>' + FIELD_LABEL[k] + ':</b> <span class="line-through text-light-outline">' + esc(ov.slice(0, 200) || '(trống)') + '</span> → ' + esc(nv.slice(0, 400) || '(trống)') + '</li>');
    });
    return out.length ? '<ul class="flex flex-col gap-1 font-body text-body-sm">' + out.join('') + '</ul>' : '<p class="font-body text-body-sm">Không có thay đổi nội dung.</p>';
  }
  function loadReview() {
    if (!A.can('PROJECT_REVIEW')) return Promise.resolve();
    return api.get('/api/admin/projects/review').then(function (d) {
      reviewItems = d.items;
      var box = document.getElementById('cho-duyet');
      if (!box) return;
      box.innerHTML = d.items.length ? '<section aria-label="Dự án chờ duyệt" class="p-gutter-lg rounded-md border border-light-primary bg-light-surface-container-lowest flex flex-col gap-gutter-md">' +
        '<h2 class="font-title text-title-lg">Thành viên gửi, chờ duyệt (' + d.items.length + ')</h2><ul class="flex flex-col gap-gutter-md">' + d.items.map(function (p) {
          var isEdit = p.isPublished && p.draft;
          return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs">' +
            '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><span class="font-title text-title-md">' + esc(p.title) + '</span>' + A.badge(isEdit ? 'Bản sửa' : 'Dự án mới', isEdit ? 'warn' : 'ok') + '</div>' +
            '<span class="font-label text-label-sm text-light-on-surface-variant">Người đăng: <span data-no-i18n>' + esc(p.ownerName || '') + '</span> @' + esc(p.ownerUsername || '') + (p.ownerSchool ? ' · ' + esc(p.ownerSchool) : '') + ' · gửi ' + esc(A.fmtDateTime(p.submittedAt)) + '</span>' +
            (isEdit ? draftDiff(p) : (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl, 320)) + '" alt="" class="w-48 h-28 rounded object-cover">' : '') +
              '<p class="font-body text-body-sm">' + esc(p.description || '') + '</p>' + (p.content ? '<details><summary class="cursor-pointer font-label text-label-sm">Mô tả chi tiết</summary><p class="font-body text-body-sm whitespace-pre-line pt-1">' + esc(p.content) + '</p></details>' : '') +
              '<span class="font-label text-label-sm text-light-on-surface-variant">' + (p.members || []).map(function (m) { return esc(m.memberName) + (m.responsibility ? ' (' + esc(m.responsibility) + ')' : ''); }).join(', ') + '</span>') +
            '<div class="flex flex-wrap gap-gutter-xs pt-1"><button type="button" data-rv="' + p.id + '" data-rv-act="approve" class="' + A.BTN_SM_ACCENT + '">Duyệt' + (isEdit ? ' bản sửa' : ' & đăng') + '</button>' +
            '<button type="button" data-rv="' + p.id + '" data-rv-act="reject" class="' + A.BTN_SM_DANGER + '">Trả lại kèm góp ý</button></div></li>';
        }).join('') + '</ul></section>' : '';
    });
  }
  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-rv]');
    if (!b) return;
    var id = b.getAttribute('data-rv'), act = b.getAttribute('data-rv-act');
    var reload = function () { loadReview(); if (A.can('CONTENT_MANAGE') || A.can('STAFF_VIEW')) load().catch(function () {}); };
    if (act === 'approve') return A.action(b, api.post('/api/admin/projects/' + id + '/review', { action: 'approve' }), 'Đã duyệt, người đăng được báo').then(reload);
    ui.modal({ title: 'Trả lại dự án', submitLabel: 'Gửi góp ý', fields: [{ name: 'note', label: 'Cần sửa gì?', type: 'textarea', required: true, rows: 3 }],
      onSubmit: function (v) { return api.post('/api/admin/projects/' + id + '/review', { action: 'reject', note: v.note }).then(function () { ui.toast('Đã trả lại, người đăng được báo'); reload(); }); } });
  });

  A.ready.then(function (me) {
    if (A.denied) return;
    loadReview();
    if (!A.can('CONTENT_MANAGE')) { var ab = document.getElementById('add-project-btn'); if (ab) ab.hidden = true; }
    api.get('/api/admin/leaders').then(function (d) { leaders = [me].concat(d.leaders); }).catch(function () {});
    api.get('/api/admin/profiles').then(function (d) { profiles = d.profiles; }).catch(function () {});
    ui.load('projects-list', load);
  });
})();
