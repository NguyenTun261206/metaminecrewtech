/* Admin › Kiểm tra trợ năng, SEO, tốc độ: mở từng trang công khai trong khung ẩn, chấm điểm và liệt kê lỗi cần sửa */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, A = MMC.admin;
  var PAGES = [['index.html', 'Trang chủ'], ['gioi-thieu.html', 'Giới thiệu'], ['du-an.html', 'Dự án'], ['bai-bao.html', 'Bài báo'], ['su-kien.html', 'Sự kiện'],
    ['lien-he.html', 'Liên hệ'], ['ung-tuyen.html', 'Ứng tuyển'], ['dang-nhap.html', 'Đăng nhập'], ['dang-ky.html', 'Đăng ký'], ['chung-nhan.html', 'Kiểm tra chứng nhận']];
  var app = document.getElementById('kiem-tra-app');
  var running = false;

  function name(el) {
    return ((el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('title') || '') + ' ' + (el.textContent || '').replace(/\s+/g, ' ')).trim() ||
      [].map.call(el.querySelectorAll('img[alt]'), function (i) { return i.alt; }).join(' ').trim();
  }
  /** Chấm 1 trang: trả {seo, a11y, perf, issues[]} */
  function audit(doc, win, ms) {
    var issues = [], seo = 100, a11y = 100, perf = 100;
    function bad(kind, pts, text) { issues.push({ kind: kind, text: text }); if (kind === 'SEO') seo -= pts; else if (kind === 'Trợ năng') a11y -= pts; else perf -= pts; }
    var title = (doc.title || '').trim(), desc = (doc.querySelector('meta[name="description"]') || {}).content || '';
    if (!title) bad('SEO', 25, 'Thiếu tiêu đề trang (<title>)'); else if (title.length > 70) bad('SEO', 5, 'Tiêu đề dài ' + title.length + ' ký tự (nên ≤ 70)');
    if (!desc) bad('SEO', 20, 'Thiếu mô tả (meta description)'); else if (desc.length < 50 || desc.length > 170) bad('SEO', 5, 'Mô tả dài ' + desc.length + ' ký tự (nên 50–170)');
    var h1 = doc.querySelectorAll('h1');
    if (!h1.length) bad('SEO', 15, 'Không có tiêu đề chính <h1>'); else if (h1.length > 1) bad('SEO', 5, 'Có ' + h1.length + ' thẻ <h1> (nên 1)');
    if (!doc.querySelector('meta[name="viewport"]')) bad('SEO', 15, 'Thiếu meta viewport (hiển thị điện thoại)');
    if (!doc.querySelector('meta[property="og:title"]')) bad('SEO', 5, 'Thiếu thẻ chia sẻ mạng xã hội (og:title)');
    if (!doc.documentElement.lang) bad('Trợ năng', 10, 'Thẻ <html> thiếu thuộc tính lang');
    var noAlt = [].filter.call(doc.images, function (i) { return !i.hasAttribute('alt'); });
    if (noAlt.length) bad('Trợ năng', Math.min(20, noAlt.length * 4), noAlt.length + ' ảnh thiếu mô tả alt');
    var btn = [].filter.call(doc.querySelectorAll('button, [role="button"]'), function (b) { return b.offsetParent !== null && !name(b); });
    if (btn.length) bad('Trợ năng', Math.min(20, btn.length * 4), btn.length + ' nút không có tên đọc được (cần aria-label)');
    var links = [].filter.call(doc.querySelectorAll('a[href]'), function (a) { return a.offsetParent !== null && !name(a); });
    if (links.length) bad('Trợ năng', Math.min(15, links.length * 3), links.length + ' liên kết không có chữ/nhãn');
    var inputs = [].filter.call(doc.querySelectorAll('input:not([type=hidden]):not([type=submit]):not([type=button]), select, textarea'), function (i) {
      if (i.offsetParent === null) return false;
      return !(i.id && doc.querySelector('label[for="' + i.id + '"]')) && !i.closest('label') && !i.getAttribute('aria-label') && !i.getAttribute('aria-labelledby');
    });
    if (inputs.length) bad('Trợ năng', Math.min(20, inputs.length * 5), inputs.length + ' ô nhập không có nhãn');
    var hs = [].map.call(doc.querySelectorAll('h1,h2,h3,h4,h5,h6'), function (h) { return +h.tagName[1]; }), skip = 0;
    for (var i = 1; i < hs.length; i++) if (hs[i] - hs[i - 1] > 1) skip++;
    if (skip) bad('Trợ năng', Math.min(10, skip * 2), skip + ' chỗ nhảy cấp tiêu đề (vd h2 → h4)');
    var ids = {}, dup = 0;
    doc.querySelectorAll('[id]').forEach(function (e) { if (ids[e.id]) dup++; ids[e.id] = 1; });
    if (dup) bad('Trợ năng', Math.min(10, dup * 2), dup + ' mã id bị trùng');
    var icons = [].filter.call(doc.querySelectorAll('.material-symbols-outlined'), function (s) { return s.getAttribute('aria-hidden') !== 'true' && !s.getAttribute('aria-label') && !s.closest('[aria-label]'); });
    if (icons.length > 3) bad('Trợ năng', 5, icons.length + ' biểu tượng chưa ẩn với trình đọc màn hình (aria-hidden)');
    var res = win.performance.getEntriesByType('resource'), bytes = res.reduce(function (a, r) { return a + (r.transferSize || r.encodedBodySize || 0); }, 0);
    var nav = win.performance.getEntriesByType('navigation')[0];
    var load = nav ? Math.round(nav.loadEventEnd || nav.domContentLoadedEventEnd || ms) : ms;
    if (load > 3000) bad('Tốc độ', 25, 'Tải mất ' + (load / 1000).toFixed(1) + ' giây (nên < 3 giây)'); else if (load > 1800) bad('Tốc độ', 10, 'Tải mất ' + (load / 1000).toFixed(1) + ' giây');
    if (bytes > 1500 * 1024) bad('Tốc độ', 20, 'Trang nặng ' + Math.round(bytes / 1024) + ' KB (nên < 1,5 MB)');
    if (res.length > 60) bad('Tốc độ', 10, res.length + ' yêu cầu tải (nên < 60)');
    var big = [].filter.call(doc.images, function (im) { return im.naturalWidth > 1600 && im.getBoundingClientRect().width < 800; });
    if (big.length) bad('Tốc độ', Math.min(15, big.length * 5), big.length + ' ảnh lớn hơn nhiều so với khung hiển thị');
    var noSize = [].filter.call(doc.images, function (im) { return !im.getAttribute('width') && !im.getAttribute('height') && !/\b(w|h|aspect)-/.test(im.className); });
    if (noSize.length) bad('Tốc độ', Math.min(10, noSize.length * 2), noSize.length + ' ảnh chưa đặt kích thước (trang bị nhảy khi tải)');
    return { seo: Math.max(0, seo), a11y: Math.max(0, a11y), perf: Math.max(0, perf), issues: issues, load: load, kb: Math.round(bytes / 1024), req: res.length };
  }
  A.auditDoc = audit;   // để kiểm thử
  function check(path) {
    return new Promise(function (resolve) {
      var f = document.createElement('iframe'), t0 = performance.now(), done = false;
      f.setAttribute('aria-hidden', 'true'); f.tabIndex = -1;
      f.style.cssText = 'position:fixed;left:-10000px;top:0;width:1280px;height:900px;border:0;visibility:hidden';
      function finish() {
        if (done) return; done = true;
        var r;
        try { r = audit(f.contentDocument, f.contentWindow, Math.round(performance.now() - t0)); } catch (e) { r = { seo: 0, a11y: 0, perf: 0, issues: [{ kind: 'Lỗi', text: 'Không mở được trang: ' + e.message }], load: 0, kb: 0, req: 0 }; }
        f.remove(); resolve(r);
      }
      f.onload = function () { setTimeout(finish, 2500); };
      setTimeout(finish, 15000);
      f.src = '../' + path;
      document.body.appendChild(f);
    });
  }
  function color(n) { return n >= 90 ? 'text-light-secondary' : n >= 70 ? 'text-light-on-surface' : 'text-light-primary'; }
  function run(btn) {
    if (running) return;
    running = true; btn.disabled = true;
    var rows = [], i = 0;
    var out = document.getElementById('kt-result');
    (function next() {
      if (i >= PAGES.length) {
        running = false; btn.disabled = false; btn.textContent = 'Kiểm tra lại';
        var avg = function (k) { return Math.round(rows.reduce(function (a, r) { return a + r.r[k]; }, 0) / rows.length); };
        document.getElementById('kt-summary').innerHTML = [['SEO', avg('seo')], ['Trợ năng', avg('a11y')], ['Tốc độ', avg('perf')]].map(function (s) {
          return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col"><span class="font-label text-label-sm text-light-on-surface-variant">' + s[0] + ' trung bình</span><span class="font-headline text-headline-lg tabular-nums ' + color(s[1]) + '">' + s[1] + '</span></div>';
        }).join('');
        return;
      }
      btn.textContent = 'Đang kiểm tra ' + (i + 1) + '/' + PAGES.length + '…';
      var p = PAGES[i++];
      check(p[0]).then(function (r) {
        rows.push({ p: p, r: r });
        out.insertAdjacentHTML('beforeend', '<li class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-xs">' +
          '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><a href="../' + p[0] + '" target="_blank" rel="noopener" class="font-title text-title-md hover:underline">' + esc(p[1]) + '</a>' +
          '<span class="flex flex-wrap gap-gutter-md font-label text-label-md"><span>SEO <b class="' + color(r.seo) + '">' + r.seo + '</b></span><span>Trợ năng <b class="' + color(r.a11y) + '">' + r.a11y + '</b></span><span>Tốc độ <b class="' + color(r.perf) + '">' + r.perf + '</b></span>' +
          '<span class="text-light-on-surface-variant">' + (r.load / 1000).toFixed(1) + 's · ' + r.kb + ' KB · ' + r.req + ' yêu cầu</span></span></div>' +
          (r.issues.length ? '<ul class="flex flex-col gap-0.5 font-body text-body-sm">' + r.issues.map(function (x) { return '<li><span class="font-label text-label-sm text-light-on-surface-variant">' + esc(x.kind) + ':</span> ' + esc(x.text) + '</li>'; }).join('') + '</ul>'
            : '<p class="font-body text-body-sm text-light-secondary">Không phát hiện vấn đề.</p>') + '</li>');
        next();
      });
    })();
  }
  A.ready.then(function () {
    if (A.denied) return;
    app.innerHTML = '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Mở lần lượt ' + PAGES.length + ' trang công khai ngay trên trình duyệt này và chấm điểm theo tiêu chí giống Lighthouse: SEO (tiêu đề, mô tả, h1, thẻ chia sẻ), trợ năng (ảnh có alt, nút và ô nhập có nhãn, thứ tự tiêu đề) và tốc độ (thời gian tải, dung lượng, số yêu cầu, ảnh quá lớn). Mất khoảng 30 giây.</p>' +
      '<button type="button" id="kt-run" class="' + ui.BTN_PRIMARY + ' self-start"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">speed</span>Bắt đầu kiểm tra</button>' +
      '<div id="kt-summary" class="grid grid-cols-3 gap-gutter-md"></div><ul id="kt-result" class="flex flex-col gap-gutter-sm"></ul>';
    document.getElementById('kt-run').addEventListener('click', function () { document.getElementById('kt-result').innerHTML = ''; document.getElementById('kt-summary').innerHTML = ''; run(this); });
  });
})();
