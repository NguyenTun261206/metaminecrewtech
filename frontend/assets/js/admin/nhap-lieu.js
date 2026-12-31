/* Admin › Nhập dữ liệu nhanh bằng AI: dán bảng / tải file / yêu cầu bằng lời -> xem trước -> chọn dòng -> Nạp */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var mode = 'PASTE', batch = null, aiAvailable = false;
  var MODES = {
    PASTE: { tab: 'Dán bảng', btn: 'Phân tích bảng', ph: 'Chép bảng từ Excel/Google Sheets rồi dán vào đây (dòng đầu là tiêu đề cột).\nVí dụ:\nHọ và tên\tTrường\tNgành\tEmail\nNguyễn Văn Bình\tĐH Bách Khoa\tTự động hóa\tbinh@sv.edu.vn' },
    FILE: { tab: 'Tải file', btn: 'Đọc file', ph: '' },
    COMMAND: { tab: 'Yêu cầu bằng lời', btn: 'Gửi yêu cầu cho AI', ph: 'Ví dụ: Thêm sự kiện "Hackathon Mùa Xuân" ngày 20/3/2027 tại ĐH Bách Khoa; đổi địa điểm Talkshow Hướng nghiệp sang Hội trường B.' }
  };
  var ACTION = {
    CREATE: ['Thêm mới', 'bg-light-surface-container-low text-light-secondary'],
    UPDATE: ['Cập nhật', 'bg-light-surface-container-high text-light-on-surface'],
    SAME: ['Không đổi', 'bg-light-surface-container-lowest text-light-outline'],
    ERROR: ['Lỗi', 'bg-light-surface-variant text-light-primary'],
    APPLIED: ['Đã nạp', 'bg-light-surface-container-low text-light-on-surface-variant']
  };

  function importSection() {
    var sec = document.getElementById('import-batch');
    if (sec) return sec;
    var anchor = document.getElementById('ai-import-input').closest('section');
    sec = document.createElement('section');
    sec.id = 'import-batch';
    sec.setAttribute('aria-label', 'Lô nhập liệu');
    sec.className = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md';
    anchor.parentNode.insertBefore(sec, anchor.nextSibling);
    return sec;
  }

  function setupImportInputs() {
    var ta = document.getElementById('ai-import-input');
    if (!ta || document.getElementById('import-tabs')) return;
    var tabs = document.createElement('div');
    tabs.id = 'import-tabs';
    tabs.setAttribute('role', 'tablist');
    tabs.className = 'flex flex-wrap gap-gutter-xs';
    tabs.innerHTML = Object.keys(MODES).map(function (k) {
      return '<button type="button" role="tab" data-mode="' + k + '" class="px-3 py-1.5 rounded border font-label text-label-sm">' + MODES[k].tab + '</button>';
    }).join('');
    ta.parentNode.insertBefore(tabs, ta);
    var file = document.createElement('label');
    file.id = 'import-file-box';
    file.hidden = true;
    file.className = 'flex flex-col items-center justify-center gap-gutter-xs p-gutter-lg rounded border border-dashed border-light-outline bg-light-surface-container-low text-center cursor-pointer hover:border-light-primary';
    file.innerHTML = '<span class="material-symbols-outlined text-[28px] text-light-primary" aria-hidden="true">upload_file</span>' +
      '<span class="font-label text-label-md text-light-on-surface" id="import-file-name">Chọn file Excel (.xlsx), CSV hoặc Word (.docx)</span>' +
      '<span class="font-body text-body-sm text-light-on-surface-variant">Tối đa 6MB. Mỗi trang tính là một bảng; máy tự nhận ra bảng gì, dòng tiêu đề và cột nào là trường nào.</span>' +
      '<input id="import-file" type="file" accept=".xlsx,.csv,.tsv,.txt,.docx" class="sr-only">';
    ta.parentNode.insertBefore(file, ta.nextSibling);
    document.getElementById('import-file').addEventListener('change', function (e) {
      var f = e.target.files[0];
      document.getElementById('import-file-name').textContent = f ? f.name + ' (' + Math.ceil(f.size / 1024) + ' KB)' : 'Chọn file';
    });
    // Lấy dữ liệu từ Google Sheets (bảng chia sẻ "Bất kỳ ai có đường liên kết")
    var gs = document.createElement('form');
    gs.id = 'import-sheets';
    gs.className = 'flex flex-wrap items-center gap-gutter-xs p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low';
    gs.innerHTML = '<span class="material-symbols-outlined text-[20px] text-light-secondary" aria-hidden="true">table_chart</span>' +
      '<label for="import-sheets-url" class="font-label text-label-sm">Google Sheets</label>' +
      '<input id="import-sheets-url" type="url" placeholder="Dán link docs.google.com/spreadsheets/d/… (bật chia sẻ Bất kỳ ai có đường liên kết)" class="flex-1 min-w-[220px] h-9 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm">' +
      '<button class="px-3 h-9 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm hover:bg-light-surface-container">Lấy dữ liệu</button>';
    tabs.parentNode.insertBefore(gs, tabs.nextSibling);
    gs.addEventListener('submit', function (e) {
      e.preventDefault();
      var btn = gs.querySelector('button'), url = document.getElementById('import-sheets-url').value.trim();
      if (!url) return;
      btn.disabled = true; btn.textContent = 'Đang lấy…';
      api.post('/api/admin/import/sheets', { url: url }).then(function (r) {
        setMode('PASTE');
        document.getElementById('ai-import-input').value = r.csv;
        ui.toast(r.message + '. Bấm nút bên dưới để máy nhận diện cột và xem trước.');
      }, function (er) { ui.toast(er.message, 'error'); }).then(function () { btn.disabled = false; btn.textContent = 'Lấy dữ liệu'; });
    });
    tabs.addEventListener('click', function (e) {
      var b = e.target.closest('[data-mode]');
      if (b) setMode(b.getAttribute('data-mode'));
    });
    var hint = document.querySelector('#ai-parse-btn').parentElement.querySelector('[data-design-text-token="label-sm"]');
    if (hint) hint.id = 'import-hint';
    setMode('PASTE');
  }

  function setMode(m) {
    mode = m;
    document.querySelectorAll('#import-tabs [data-mode]').forEach(function (b) {
      var on = b.getAttribute('data-mode') === m;
      b.setAttribute('aria-selected', on);
      b.className = 'px-3 py-1.5 rounded border font-label text-label-sm ' + (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low');
    });
    var ta = document.getElementById('ai-import-input');
    ta.hidden = m === 'FILE';
    ta.placeholder = MODES[m].ph;
    ta.rows = m === 'COMMAND' ? 3 : 5;
    document.getElementById('import-file-box').hidden = m !== 'FILE';
    document.querySelector('#ai-parse-btn [data-design-text-token]').textContent = MODES[m].btn;
    var hint = document.getElementById('import-hint');
    if (hint) hint.textContent = m === 'COMMAND' ? (aiAvailable ? 'AI đổi yêu cầu thành các dòng thay đổi để bạn duyệt' : 'Cần khóa AI (Quản lý AI)')
      : m === 'FILE' ? 'Không có gì được ghi trước khi bạn bấm Nạp' : 'Hỗ trợ bảng chép từ Excel, CSV' + (aiAvailable ? ' hoặc ghi chú tự nhiên' : '');
  }

  function readFile(f) {
    return new Promise(function (resolve, reject) {
      if (f.size > 6 * 1024 * 1024) return reject(new Error('File tối đa 6MB'));
      var r = new FileReader();
      r.onload = function () { resolve(String(r.result).replace(/^data:[^,]*,/, '')); };
      r.onerror = function () { reject(new Error('Không đọc được file')); };
      r.readAsDataURL(f);
    });
  }

  function showFeedback(msg) {
    document.getElementById('ai-import-message').textContent = msg;
    document.getElementById('ai-import-feedback').hidden = !msg;
  }

  function startImport(btn) {
    var p;
    if (mode === 'FILE') {
      var f = document.getElementById('import-file').files[0];
      if (!f) { ui.toast('Hãy chọn file cần nhập', 'error'); return; }
      p = readFile(f).then(function (b64) { return api.post('/api/admin/import/file', { fileName: f.name, dataBase64: b64 }); });
    } else {
      var text = document.getElementById('ai-import-input').value.trim();
      if (!text) { ui.toast(mode === 'COMMAND' ? 'Hãy nhập yêu cầu' : 'Hãy dán bảng cần nhập', 'error'); return; }
      p = api.post(mode === 'COMMAND' ? '/api/admin/import/command' : '/api/admin/import/paste', { text: text });
    }
    A.action(btn, p).then(function (d) {
      showFeedback('Đã tạo lô xem trước #' + d.batch.id + '. Kiểm tra từng dòng bên dưới rồi bấm Nạp.');
      document.getElementById('ai-import-input').value = '';
      renderBatch(d);
      importSection().scrollIntoView({ behavior: 'smooth', block: 'start' });
      loadBatchList();
    });
  }

  function chip(label, n, cls) {
    return '<span class="inline-flex items-center gap-1 px-2 py-0.5 rounded-sm border border-light-outline-variant font-label text-label-sm ' + cls + '">' + esc(label) + ' <b class="tabular-nums">' + n + '</b></span>';
  }

  function tableEditor(t, ti, kinds) {
    var kind = kinds[t.kind] || { fields: {} };
    var header = (t.grid[t.headerRow] || []);
    var cols = Math.max.apply(null, [header.length].concat(t.grid.slice(0, 10).map(function (r) { return r.length; })));
    var fieldOpts = function (sel) {
      return '<option value="">— Bỏ qua cột —</option>' + Object.keys(kind.fields).map(function (f) {
        return '<option value="' + f + '"' + (sel === f ? ' selected' : '') + '>' + esc(kind.fields[f]) + (kind.required.indexOf(f) >= 0 ? ' *' : '') + '</option>';
      }).join('');
    };
    var colRows = '';
    for (var c = 0; c < Math.min(cols, 40); c++) {
      var sample = t.grid.slice(t.headerRow + 1, t.headerRow + 3).map(function (r) { return r[c] || ''; }).filter(Boolean).join(' | ');
      colRows += '<tr><td class="py-1 pr-gutter-sm font-body text-body-sm text-light-on-surface whitespace-nowrap">' + esc(header[c] || 'Cột ' + (c + 1)) +
        '<span class="block font-label text-label-sm text-light-outline truncate max-w-[14rem]">' + esc(sample) + '</span></td>' +
        '<td class="py-1"><select data-map-col="' + c + '" class="w-full px-2 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm">' + fieldOpts(t.mapping[String(c)]) + '</select></td></tr>';
    }
    var headerOpts = '';
    for (var r = 0; r < Math.min(t.grid.length, 10); r++) {
      headerOpts += '<option value="' + r + '"' + (r === t.headerRow ? ' selected' : '') + '>Dòng ' + (r + 1) + ': ' + esc((t.grid[r] || []).filter(Boolean).slice(0, 3).join(' | ').slice(0, 50)) + '</option>';
    }
    var globals = Object.keys(kind.fields).map(function (f) {
      return '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface-variant">' + esc(kind.fields[f]) +
        '<input data-global="' + f + '" value="' + esc((t.globals || {})[f] || '') + '" class="px-2 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm"></label>';
    }).join('');
    return '<details data-table="' + ti + '" class="rounded border border-light-outline-variant bg-light-surface-container-low"' + (t.confidence < 0.6 && !t.skip ? ' open' : '') + '>' +
      '<summary class="cursor-pointer px-gutter-md py-gutter-sm flex flex-wrap items-center gap-gutter-sm font-label text-label-md text-light-on-surface">' +
      '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">table_chart</span>' + esc(t.sheet) + ' → ' + (t.skip ? 'Bỏ qua' : esc(kind.label || t.kind)) +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + t.rowCount + ' dòng • ' + (t.mapper === 'AI' ? 'AI ghép cột' : t.mapper === 'MANUAL' ? 'bạn đã chỉnh' : 'ghép theo tên cột') +
      (t.confidence < 0.6 && !t.skip ? ' • nên kiểm tra cách ghép' : '') + '</span></summary>' +
      '<div class="px-gutter-md pb-gutter-md flex flex-col gap-gutter-sm">' +
      '<div class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' +
      '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface-variant">Bảng này là<select data-kind class="px-2 py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm">' +
      Object.keys(kinds).map(function (k) { return '<option value="' + k + '"' + (k === t.kind && !t.skip ? ' selected' : '') + '>' + esc(kinds[k].label) + '</option>'; }).join('') +
      '<option value="SKIP"' + (t.skip ? ' selected' : '') + '>Bỏ qua bảng này</option></select></label>' +
      '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface-variant">Dòng tiêu đề<select data-header class="px-2 py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm">' + headerOpts + '</select></label></div>' +
      (t.skip ? '' : '<div class="overflow-x-auto"><table class="w-full text-left"><thead><tr><th class="py-1 font-label text-label-sm text-light-on-surface-variant">Cột trong file</th><th class="py-1 font-label text-label-sm text-light-on-surface-variant">Là trường</th></tr></thead><tbody>' + colRows + '</tbody></table></div>' +
        '<details><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Giá trị chung cho mọi dòng (điền khi file thiếu cột)</summary><div class="mt-2 grid grid-cols-1 sm:grid-cols-3 gap-gutter-sm">' + globals + '</div></details>') +
      '<div class="flex justify-end"><button type="button" data-save-table="' + ti + '" class="' + A.BTN_MD_SECONDARY + '">Áp dụng cách ghép</button></div></div></details>';
  }

  function rowHtml(r) {
    var a = ACTION[r.action] || ACTION.SAME;
    var selectable = !r.applied && (r.plannedAction === 'CREATE' || r.plannedAction === 'UPDATE');
    var fields = (r.fields || []).map(function (f) {
      var changed = f.old !== undefined;
      return '<span class="inline-block mr-gutter-sm"><span class="text-light-on-surface-variant">' + esc(f.label) + ':</span> ' +
        (changed && f.old ? '<s class="text-light-outline">' + esc(f.old) + '</s> → ' : '') +
        '<span class="' + (changed ? 'font-semibold text-light-on-surface' : 'text-light-on-surface') + '">' + esc(f.value) + '</span>' +
        (f.guess ? ' <span class="text-light-primary" title="Máy đoán, hãy kiểm tra">(đoán)</span>' : '') + '</span>';
    }).join('');
    return '<tr data-row="' + esc(r.key) + '" class="align-top">' +
      '<td class="py-2 pr-gutter-sm">' + (selectable ? '<input type="checkbox" data-row-select="' + esc(r.key) + '"' + (r.selected ? ' checked' : '') + ' aria-label="Chọn dòng ' + r.rowNo + '" class="w-4 h-4 rounded-sm border-light-outline text-light-primary focus:ring-light-primary">' : '') + '</td>' +
      '<td class="py-2 pr-gutter-sm"><span class="inline-flex px-2 py-0.5 rounded-sm border border-light-outline-variant font-label text-label-sm whitespace-nowrap ' + a[1] + '">' + a[0] + '</span>' +
      (r.review ? '<span class="block mt-1 font-label text-label-sm text-light-primary">Cần xem lại</span>' : '') + '</td>' +
      '<td class="py-2 pr-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(r.title) + '</span>' +
      '<span class="block font-label text-label-sm text-light-outline">' + esc(r.kindLabel) + ' • ' + esc(r.sheet) + ' dòng ' + r.rowNo + (r.edited ? ' • đã sửa tay' : '') + '</span>' +
      '<div class="mt-1 font-body text-body-sm leading-relaxed">' + fields + '</div>' +
      (r.errors.length ? '<p class="mt-1 font-body text-body-sm text-light-primary">' + esc(r.errors.join('; ')) + '</p>' : '') +
      (r.notes.length ? '<p class="mt-1 font-body text-body-sm text-light-on-surface-variant">' + esc(r.notes.join('; ')) + '</p>' : '') +
      (r.appliedResult ? '<p class="mt-1 font-body text-body-sm text-light-secondary">' + esc(r.appliedResult) + '</p>' : '') +
      (r.applyError ? '<p class="mt-1 font-body text-body-sm text-light-primary">Lỗi khi nạp: ' + esc(r.applyError) + '</p>' : '') + '</td>' +
      '<td class="py-2 text-right">' + (r.applied ? '' : '<button type="button" data-row-edit="' + esc(r.key) + '" class="' + A.BTN_SM + '">Sửa</button>') + '</td></tr>';
  }

  var rowFilter = 'ALL';
  function renderBatch(d) {
    batch = d;
    var sec = importSection();
    var b = d.batch, s = d.summary;
    var rows = d.rows.filter(function (r) {
      return rowFilter === 'ALL' || (rowFilter === 'REVIEW' ? r.review && !r.applied : r.action === rowFilter);
    });
    var filterBtn = function (k, label, n) {
      return '<button type="button" data-row-filter="' + k + '" class="px-2.5 py-1 rounded border font-label text-label-sm ' +
        (rowFilter === k ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface') + '">' + label + ' (' + n + ')</button>';
    };
    sec.innerHTML =
      '<div class="flex flex-wrap items-start justify-between gap-gutter-md pb-gutter-md border-b border-light-outline-variant">' +
      '<div class="flex flex-col gap-gutter-xs"><h2 class="font-title text-title-lg text-light-on-surface">Lô nhập liệu #' + b.id + ': ' + esc(b.title) + '</h2>' +
      '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(b.createdByName || '') + ' • ' + esc(ui.fmtRelative(b.createdAt)) +
      ' • Chưa có gì được ghi vào dữ liệu thật cho tới khi bạn bấm Nạp.</p>' +
      '<div class="flex flex-wrap gap-1 mt-1">' + chip('Thêm mới', s.CREATE, ACTION.CREATE[1]) + chip('Cập nhật', s.UPDATE, ACTION.UPDATE[1]) +
      chip('Không đổi', s.SAME, ACTION.SAME[1]) + chip('Lỗi', s.ERROR, ACTION.ERROR[1]) + (s.APPLIED ? chip('Đã nạp', s.APPLIED, ACTION.APPLIED[1]) : '') +
      (s.REVIEW ? chip('Cần xem lại', s.REVIEW, 'text-light-primary') : '') + '</div></div>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-batch-close class="' + A.BTN_MD_SECONDARY + '">Đóng</button>' +
      (b.status !== 'APPLIED' ? '<button type="button" data-batch-discard class="' + A.BTN_MD_SECONDARY + '">Xóa lô</button>' : '') +
      '<button type="button" data-batch-apply ' + (s.selected ? '' : 'disabled') + ' class="' + A.BTN_MD_PRIMARY + '">Nạp ' + s.selected + ' dòng đã chọn</button></div></div>' +
      ((b.warnings || []).length ? '<ul class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm text-light-on-surface list-disc pl-8">' +
        b.warnings.map(function (w) { return '<li>' + esc(w) + '</li>'; }).join('') + '</ul>' : '') +
      '<div class="flex flex-col gap-gutter-sm">' + b.tables.map(function (t, i) { return tableEditor(t, i, d.kinds); }).join('') + '</div>' +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm">' +
      '<div class="flex flex-wrap gap-1">' + filterBtn('ALL', 'Tất cả', s.total) + filterBtn('CREATE', 'Thêm mới', s.CREATE) + filterBtn('UPDATE', 'Cập nhật', s.UPDATE) +
      filterBtn('ERROR', 'Lỗi', s.ERROR) + filterBtn('REVIEW', 'Cần xem lại', s.REVIEW) + filterBtn('SAME', 'Không đổi', s.SAME) + '</div>' +
      '<div class="flex gap-1"><button type="button" data-select-all="1" class="' + A.BTN_SM + '">Chọn hết dòng hợp lệ</button><button type="button" data-select-all="0" class="' + A.BTN_SM + '">Bỏ chọn</button></div></div>' +
      '<div class="overflow-x-auto"><table class="w-full text-left border-collapse"><tbody class="divide-y divide-light-outline-variant">' +
      (rows.length ? rows.map(rowHtml).join('') : '<tr><td class="py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">Không có dòng nào.</td></tr>') +
      '</tbody></table></div>';
  }

  function rowEditModal(r) {
    var kind = batch.kinds[r.kind];
    ui.modal({
      title: 'Sửa dòng ' + r.rowNo + ' (' + r.kindLabel + ')', submitLabel: 'Lưu & tính lại',
      description: 'Chỉ sửa trong lô nhập liệu; dữ liệu thật chỉ đổi khi bạn bấm Nạp.',
      fields: Object.keys(kind.fields).map(function (f) {
        return { name: f, label: kind.fields[f], required: kind.required.indexOf(f) >= 0, value: r.raw[f] || '', type: /note|bio|description|summary|experiences|achievements/.test(f) ? 'textarea' : 'text' };
      }),
      onSubmit: function (v) {
        return api.put('/api/admin/import/' + batch.batch.id + '/rows', { key: r.key, edits: v }).then(renderBatch);
      }
    });
  }

  function accountsModal(list) {
    var text = list.map(function (c) { return c.fullName + '\t' + c.username + '\t' + c.tempPassword; }).join('\n');
    var m = ui.modal({
      title: 'Tài khoản vừa tạo (' + list.length + ')', cancelLabel: 'Đóng',
      description: 'Mật khẩu tạm chỉ hiển thị một lần. Hãy sao chép và gửi riêng cho từng người; họ phải đổi mật khẩu khi đăng nhập lần đầu. Muốn tệp Excel: vào Thành viên, chọn các tài khoản rồi bấm "Cấp mật khẩu tạm & xuất Excel".',
      wide: true,
      html: '<div class="overflow-x-auto rounded border border-light-outline-variant max-h-80"><table class="w-full text-left"><thead><tr class="bg-light-surface-container-low"><th class="py-2 px-gutter-sm font-label text-label-sm">Họ tên</th><th class="py-2 px-gutter-sm font-label text-label-sm">Tên đăng nhập</th><th class="py-2 px-gutter-sm font-label text-label-sm">Mật khẩu tạm</th></tr></thead><tbody>' +
        list.map(function (c) { return '<tr class="border-t border-light-outline-variant"><td class="py-1.5 px-gutter-sm font-body text-body-sm">' + esc(c.fullName) + '</td><td class="py-1.5 px-gutter-sm font-mono text-mono-sm">' + esc(c.username) + '</td><td class="py-1.5 px-gutter-sm font-mono text-mono-sm select-all">' + esc(c.tempPassword) + '</td></tr>'; }).join('') +
        '</tbody></table></div><button type="button" data-copy-accounts class="self-start ' + A.BTN_MD_SECONDARY + '">Sao chép cả bảng</button>'
    });
    m.el.querySelector('[data-copy-accounts]').addEventListener('click', function (e) {
      if (navigator.clipboard) navigator.clipboard.writeText(text).catch(function () {});
      e.currentTarget.textContent = 'Đã sao chép';
    });
  }

  function loadBatchList() {
    return api.get('/api/admin/import').then(function (d) {
      aiAvailable = d.aiAvailable;
      setMode(mode);
      var box = document.getElementById('import-recent');
      if (!box) {
        box = document.createElement('div');
        box.id = 'import-recent';
        document.getElementById('ai-import-feedback').insertAdjacentElement('afterend', box);
      }
      var open = d.batches.filter(function (b) { return b.status === 'DRAFT' || b.status === 'PARTIAL'; });
      box.innerHTML = open.length ? '<details><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Lô chưa nạp xong (' + open.length + ')</summary><ul class="mt-1 flex flex-col gap-1">' +
        open.map(function (b) {
          return '<li><button type="button" data-open-batch="' + b.id + '" class="text-left font-body text-body-sm text-light-primary hover:underline">#' + b.id + ' ' + esc(b.title) + '</button> <span class="font-label text-label-sm text-light-outline">' + b.rowCount + ' dòng • ' + esc(ui.fmtRelative(b.createdAt)) + (b.status === 'PARTIAL' ? ' • nạp dở' : '') + '</span></li>';
        }).join('') + '</ul></details>' : '';
    });
  }

  function onImportClick(t) {
    var x;
    if ((x = t.closest('[data-open-batch]'))) {
      A.action(x, api.get('/api/admin/import/' + x.getAttribute('data-open-batch'))).then(function (d) { rowFilter = 'ALL'; renderBatch(d); importSection().scrollIntoView({ behavior: 'smooth' }); });
      return true;
    }
    if (!batch) return false;
    var id = batch.batch.id;
    if ((x = t.closest('[data-row-filter]'))) { rowFilter = x.getAttribute('data-row-filter'); renderBatch(batch); return true; }
    if ((x = t.closest('[data-row-edit]'))) {
      var r = batch.rows.filter(function (y) { return y.key === x.getAttribute('data-row-edit'); })[0];
      if (r) rowEditModal(r);
      return true;
    }
    if ((x = t.closest('[data-select-all]'))) {
      var keys = batch.rows.filter(function (y) { return !y.applied && (y.plannedAction === 'CREATE' || y.plannedAction === 'UPDATE'); }).map(function (y) { return y.key; });
      A.action(x, api.put('/api/admin/import/' + id + '/rows', { keys: keys, selected: x.getAttribute('data-select-all') === '1' })).then(renderBatch);
      return true;
    }
    if ((x = t.closest('[data-save-table]'))) {
      var box = x.closest('[data-table]');
      var body = { kind: box.querySelector('[data-kind]').value, headerRow: Number(box.querySelector('[data-header]').value) };
      var cur = batch.batch.tables[Number(x.getAttribute('data-save-table'))];
      if (body.kind === cur.kind && !cur.skip) {
        body.mapping = {};
        box.querySelectorAll('[data-map-col]').forEach(function (s) { if (s.value) body.mapping[s.getAttribute('data-map-col')] = s.value; });
        body.globals = {};
        box.querySelectorAll('[data-global]').forEach(function (g) { if (g.value.trim()) body.globals[g.getAttribute('data-global')] = g.value.trim(); });
      }
      A.action(x, api.put('/api/admin/import/' + id + '/tables/' + x.getAttribute('data-save-table'), body), 'Đã áp dụng, các dòng đã được tính lại').then(renderBatch);
      return true;
    }
    if (t.closest('[data-batch-close]')) { batch = null; importSection().remove(); showFeedback(''); return true; }
    if ((x = t.closest('[data-batch-discard]'))) {
      ui.confirm('Xóa lô #' + id + '?', 'Chỉ xóa bản xem trước; dữ liệu đã nạp (nếu có) vẫn giữ nguyên.', 'Xóa lô').then(function (ok) {
        if (ok) A.action(x, api.del('/api/admin/import/' + id), 'Đã xóa lô').then(function () { batch = null; importSection().remove(); loadBatchList(); });
      });
      return true;
    }
    if ((x = t.closest('[data-batch-apply]'))) {
      var s = batch.summary;
      ui.confirm('Nạp ' + s.selected + ' dòng vào hệ thống?', 'Dòng "Thêm mới" sẽ được tạo, dòng "Cập nhật" sẽ ghi đè giá trị cũ (vẫn khôi phục được ở Sao lưu & lịch sử › Lịch sử thay đổi). Tài khoản mới được cấp mật khẩu tạm.', 'Nạp dữ liệu').then(function (ok) {
        if (!ok) return;
        A.action(x, api.post('/api/admin/import/' + id + '/apply')).then(function (d) {
          renderBatch(d);
          showFeedback('Đã nạp ' + d.ok + ' dòng' + (d.failed ? ', ' + d.failed + ' dòng lỗi (xem chi tiết từng dòng)' : '') + '.');
          ui.toast('Đã nạp ' + d.ok + ' dòng', d.failed ? 'error' : undefined);
          if (d.createdAccounts && d.createdAccounts.length) accountsModal(d.createdAccounts);
          loadBatchList();
        });
      });
      return true;
    }
    return false;
  }

  document.addEventListener('change', function (e) {
    var c = e.target.closest('[data-row-select]');
    if (c && batch) {
      api.put('/api/admin/import/' + batch.batch.id + '/rows', { keys: [c.getAttribute('data-row-select')], selected: c.checked }).then(renderBatch, function (er) { ui.toast(er.message, 'error'); });
    }
  });

  document.addEventListener('click', function (e) { onImportClick(e.target); });
  var parseBtn = document.getElementById('ai-parse-btn');
  if (parseBtn) parseBtn.addEventListener('click', function () { startImport(parseBtn); });

  A.ready.then(function () {
    if (A.denied) return;
    var p = document.querySelector('#ai-import-input').closest('section').querySelector('p');
    if (p) p.textContent = 'Nhập thành viên, hồ sơ công khai, dự án, bài báo, sự kiện hoặc thí sinh tiềm năng: dán bảng từ Excel, tải file Excel/CSV/Word hoặc gõ yêu cầu bằng lời. Máy tự nhận ra bảng và so với dữ liệu hiện có.';
    setupImportInputs();
    loadBatchList().catch(function (e) { ui.toast(e.message, 'error'); });
    var id = new URLSearchParams(location.search).get('lo');
    if (id) api.get('/api/admin/import/' + encodeURIComponent(id)).then(renderBatch, function () {});
  });
})();
