/* Thư viện tài liệu: lọc chuyên mục, tìm, tải về, chia sẻ tệp hoặc đường dẫn (AI điền chuyên mục, thẻ, mô tả) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var state = { cat: '', q: '', page: 1, pages: 1, docs: [], cats: {}, maxMb: 5 };
  var ICON = { pdf: 'picture_as_pdf', docx: 'description', doc: 'description', pptx: 'slideshow', ppt: 'slideshow', xlsx: 'table_chart', xls: 'table_chart', zip: 'folder_zip', png: 'image', jpg: 'image', jpeg: 'image', txt: 'article', md: 'article' };
  var CHIP_ON = 'border-light-primary bg-light-primary text-light-on-primary', CHIP_OFF = 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container';

  function size(b) { return b > 1048576 ? (b / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(b / 1024)) + ' KB'; }
  function ext(n) { var i = (n || '').lastIndexOf('.'); return i < 0 ? '' : n.slice(i + 1).toLowerCase(); }

  function renderCats() {
    document.getElementById('doc-cats').innerHTML = [['', 'Tất cả']].concat(Object.keys(state.cats).map(function (k) { return [k, state.cats[k]]; })).map(function (c) {
      var on = state.cat === c[0];
      return '<button type="button" data-cat="' + c[0] + '" aria-pressed="' + on + '" class="px-gutter-md py-2 rounded border font-label text-label-md ' + (on ? CHIP_ON : CHIP_OFF) + '">' + esc(c[1]) + '</button>';
    }).join('');
  }

  function card(d) {
    var e = d.url ? 'link' : ext(d.fileName);
    return '<li class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex gap-gutter-md">' +
      '<span class="w-12 h-12 shrink-0 rounded bg-light-surface-container-low border border-light-outline-variant inline-flex items-center justify-center text-light-primary"><span class="material-symbols-outlined" aria-hidden="true">' + (d.url ? 'link' : ICON[e] || 'draft') + '</span></span>' +
      '<div class="flex-1 min-w-0 flex flex-col gap-1">' +
      '<span class="font-label text-label-sm text-light-primary">' + esc(d.categoryLabel) + '</span>' +
      '<h2 class="font-title text-title-md text-light-on-surface break-words">' + esc(d.title) + '</h2>' +
      (d.description ? '<p class="font-body text-body-sm text-light-on-surface-variant break-words">' + esc(d.description) + '</p>' : '') +
      (d.tags ? '<span class="font-label text-label-sm text-light-secondary">' + d.tags.split(',').map(function (t) { return '#' + esc(t.trim()); }).join(' ') + '</span>' : '') +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + (d.uploaderUsername ? '<a href="ho-so.html?u=' + esc(d.uploaderUsername) + '" class="hover:underline">' + esc(d.uploaderName) + '</a>' : 'Thành viên') +
      ' · ' + esc(ui.fmtDate(d.createdAt)) + (d.url ? ' · Đường dẫn' : ' · ' + e.toUpperCase() + ' · ' + size(d.sizeBytes)) + ' · ' + d.downloads + ' lượt tải</span>' +
      '<div class="flex flex-wrap gap-gutter-xs pt-gutter-xs">' +
      '<button type="button" data-get="' + d.id + '" class="inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded bg-light-primary text-light-on-primary font-label text-label-md hover:bg-light-primary-container"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + (d.url ? 'open_in_new' : 'download') + '</span>' + (d.url ? 'Mở' : 'Tải về') + '</button>' +
      (d.canManage ? '<button type="button" data-del="' + d.id + '" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">Xóa</button>' : '') +
      (Auth.isStaff() && !d.mine ? '<button type="button" data-hide="' + d.id + '" class="px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">Ẩn</button>' : '') +
      '</div></div></li>';
  }

  function load(append) {
    var qs = '?page=' + state.page + (state.cat ? '&category=' + state.cat : '') + (state.q ? '&q=' + encodeURIComponent(state.q) : '');
    return api.get('/api/documents' + qs).then(function (d) {
      state.cats = d.categories; state.maxMb = d.maxMb; state.pages = d.pages;
      state.docs = append ? state.docs.concat(d.documents) : d.documents;
      renderCats();
      document.getElementById('doc-usage').textContent = d.total + ' tài liệu · đã dùng ' + d.usedMb + '/' + d.quotaMb + ' MB';
      document.getElementById('doc-list').innerHTML = state.docs.length ? state.docs.map(card).join('') :
        '<li class="col-span-full">' + ui.emptyBox(state.q || state.cat ? 'Không có tài liệu phù hợp.' : 'Thư viện chưa có tài liệu. Hãy chia sẻ tài liệu đầu tiên!') + '</li>';
      document.getElementById('doc-more').innerHTML = state.page < state.pages ? '<button type="button" data-more class="' + ui.BTN_SECONDARY + '">Xem thêm</button>' : '';
    });
  }
  function reload() { state.page = 1; return ui.load('doc-list', function () { return load(false); }); }

  function readFile(f) {
    return new Promise(function (res, rej) {
      var r = new FileReader();
      r.onload = function () { res(String(r.result).replace(/^data:[^,]*,/, '')); };
      r.onerror = function () { rej(new Error('Không đọc được tệp')); };
      r.readAsDataURL(f);
    });
  }

  function uploadModal() {
    if (!Auth.token()) { location.href = 'dang-nhap.html?next=%2Fthu-vien.html'; return; }
    var file = null;
    ui.modal({
      title: 'Chia sẻ tài liệu', submitLabel: 'Chia sẻ',
      description: 'Chọn tệp (PDF, Word, PowerPoint, Excel, ZIP, ảnh, TXT, tối đa ' + state.maxMb + ' MB) hoặc dán đường dẫn (Google Drive…). Để trống chuyên mục, thẻ, mô tả thì AI điền giúp.',
      html: '<div class="flex flex-col gap-gutter-xs"><label for="doc-file" class="font-label text-label-md text-light-on-surface">Tệp</label>' +
        '<input id="doc-file" type="file" accept=".pdf,.doc,.docx,.ppt,.pptx,.xls,.xlsx,.zip,.png,.jpg,.jpeg,.txt,.md" class="font-body text-body-sm"></div>',
      fields: [
        { name: 'url', label: 'Hoặc đường dẫn (https://…)', placeholder: 'https://drive.google.com/…' },
        { name: 'title', label: 'Tên tài liệu', required: true },
        { name: 'category', label: 'Chuyên mục', type: 'select', options: [{ value: '', label: '— Để AI chọn —' }].concat(Object.keys(state.cats).map(function (k) { return { value: k, label: state.cats[k] }; })) },
        { name: 'tags', label: 'Thẻ (cách nhau dấu phẩy)', placeholder: 'sql, đề thi, năm 2' },
        { name: 'description', label: 'Mô tả ngắn', type: 'textarea', rows: 2 }
      ],
      onSubmit: function (v) {
        var f = document.getElementById('doc-file').files[0];
        if (!f && !v.url) return Promise.reject(new Error('Chọn tệp hoặc dán đường dẫn'));
        if (f && f.size > state.maxMb * 1048576) return Promise.reject(new Error('Tệp lớn hơn ' + state.maxMb + ' MB. Bạn tải lên Google Drive rồi dán đường dẫn nhé.'));
        var go = function (b64) {
          var body = { title: v.title, category: v.category, tags: v.tags, description: v.description };
          if (f) { body.fileName = f.name; body.dataBase64 = b64; } else body.url = v.url;
          return api.post('/api/documents', body).then(function (r) { ui.toast(r.message); reload(); });
        };
        return f ? readFile(f).then(go) : go(null);
      }
    });
    var fi = document.getElementById('doc-file');
    if (fi) fi.addEventListener('change', function () {
      file = fi.files[0];
      var t = document.querySelector('.mmc-dialog [name=title]');
      if (file && t && !t.value) t.value = file.name.replace(/\.[^.]+$/, '').replace(/[-_]+/g, ' ');
    });
  }

  document.addEventListener('click', function (e) {
    var t;
    if ((t = e.target.closest('[data-cat]'))) { state.cat = t.getAttribute('data-cat'); reload(); return; }
    if (e.target.closest('[data-more]')) { state.page++; load(true); return; }
    if (e.target.closest('#doc-upload')) { uploadModal(); return; }
    if ((t = e.target.closest('[data-get]'))) {
      var d = state.docs.filter(function (x) { return String(x.id) === t.getAttribute('data-get'); })[0];
      if (d.url) { api.get('/api/documents/' + d.id + '/download').then(function (r) { window.open(r.url, '_blank', 'noopener'); }); }
      else api.download('/api/documents/' + d.id + '/download', undefined, d.fileName).catch(function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-del]'))) {
      var id = t.getAttribute('data-del');
      ui.confirm('Xóa tài liệu này?', 'Tệp sẽ bị xóa khỏi thư viện, không khôi phục được.', 'Xóa').then(function (ok) {
        if (ok) api.del('/api/documents/' + id).then(function () { ui.toast('Đã xóa'); reload(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if ((t = e.target.closest('[data-hide]'))) {
      api.post('/api/documents/' + t.getAttribute('data-hide') + '/hide', {}).then(function () { ui.toast('Đã ẩn tài liệu'); reload(); }, function (er) { ui.toast(er.message, 'error'); });
    }
  });
  document.getElementById('doc-search').addEventListener('submit', function (e) { e.preventDefault(); state.q = document.getElementById('doc-q').value.trim(); reload(); });

  reload();
})();
