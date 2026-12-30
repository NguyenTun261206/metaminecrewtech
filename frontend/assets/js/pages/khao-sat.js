/* Khảo sát sau sự kiện: chấm sao + 3 câu nhanh + góp ý */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var eid = new URLSearchParams(location.search).get('e');
  if (!MMC.Auth.token()) { location.replace('dang-nhap.html?next=' + encodeURIComponent(location.pathname + location.search)); return; }
  var app = document.getElementById('khao-sat-app');
  if (!eid) { app.innerHTML = ui.emptyBox('Thiếu sự kiện. Hãy mở phiếu từ thông báo trong chuông.'); return; }
  var LBL = ['', 'Rất tệ', 'Chưa tốt', 'Bình thường', 'Tốt', 'Rất tốt'];
  function stars(name, val, big) {
    return '<div role="radiogroup" aria-label="' + esc(name) + '" class="flex gap-1">' + [1, 2, 3, 4, 5].map(function (n) {
      return '<button type="button" role="radio" aria-checked="' + (val === n) + '" aria-label="' + n + ' sao – ' + LBL[n] + '" data-star="' + name + '" data-n="' + n + '" class="' + (big ? 'w-12 h-12' : 'w-10 h-10') + ' inline-flex items-center justify-center rounded ' + (val >= n ? 'text-light-primary' : 'text-light-outline') + ' hover:bg-light-surface-container-low">' +
        '<span class="material-symbols-outlined ' + (big ? 'text-[36px]' : 'text-[28px]') + '" aria-hidden="true" style="font-variation-settings:\'FILL\' ' + (val >= n ? 1 : 0) + '">star</span></button>';
    }).join('') + '</div>';
  }
  var d, ans = { rating: 0, answers: {} };
  function render() {
    var e = d.event;
    if (!d.registered) { app.innerHTML = ui.emptyBox('Phiếu này dành cho người đã đăng ký sự kiện "' + e.title + '".'); return; }
    if (!d.open) { app.innerHTML = ui.emptyBox('Phiếu đánh giá sự kiện "' + e.title + '" chưa mở hoặc đã đóng.'); return; }
    app.innerHTML = '<form id="sv-form" class="max-w-2xl w-full mx-auto p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-lg">' +
      '<div class="flex flex-col gap-1"><h2 class="font-headline text-headline-md">' + esc(e.title) + '</h2><span class="font-body text-body-sm text-light-on-surface-variant">Ngày ' + esc(ui.fmtDate(e.eventDate)) + (d.answered ? ' · Bạn đã đánh giá, có thể sửa lại' : '') + '</span></div>' +
      '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-lg">Nhìn chung bạn thấy sự kiện thế nào? <span class="text-light-primary">*</span></span>' + stars('rating', ans.rating, true) +
      '<span class="font-body text-body-sm text-light-on-surface-variant">' + (ans.rating ? LBL[ans.rating] : 'Chọn số sao') + '</span></div>' +
      d.questions.map(function (q) { return '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">' + esc(q.label) + '</span>' + stars(q.key, ans.answers[q.key] || 0) + '</div>'; }).join('') +
      '<label class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md">Góp ý để lần sau tốt hơn</span><textarea id="sv-comment" rows="4" class="' + ui.INPUT_CLS + '" placeholder="Điều bạn thích, điều chưa ổn…">' + esc(ans.comment || '') + '</textarea></label>' +
      '<button class="' + ui.BTN_PRIMARY + ' self-start">' + (d.answered ? 'Cập nhật đánh giá' : 'Gửi đánh giá') + '</button></form>';
  }
  app.addEventListener('click', function (e) {
    var s = e.target.closest('[data-star]');
    if (!s) return;
    var k = s.getAttribute('data-star'), n = +s.getAttribute('data-n');
    ans.comment = (document.getElementById('sv-comment') || {}).value || ans.comment;
    if (k === 'rating') ans.rating = n; else ans.answers[k] = n;
    render();
  });
  app.addEventListener('submit', function (e) {
    e.preventDefault();
    if (!ans.rating) { ui.toast('Hãy chọn số sao cho câu đầu tiên', 'error'); return; }
    ans.comment = document.getElementById('sv-comment').value.trim();
    api.post('/api/surveys/' + eid, ans).then(function (r) {
      app.innerHTML = '<div class="max-w-2xl w-full mx-auto p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col items-center gap-gutter-sm text-center">' +
        '<span class="material-symbols-outlined text-[48px] text-light-primary" aria-hidden="true">volunteer_activism</span><h2 class="font-headline text-headline-md">' + esc(r.message) + '</h2>' +
        '<a href="su-kien.html" class="' + ui.BTN_SECONDARY + '">Xem sự kiện sắp tới</a></div>';
    }, function (er) { ui.toast(er.message, 'error'); });
  });
  ui.load('khao-sat-app', function () {
    return api.get('/api/surveys/' + encodeURIComponent(eid)).then(function (r) {
      d = r;
      if (r.answered) { ans.rating = r.answered.rating; ans.answers = r.answered.answers || {}; ans.comment = r.answered.comment || ''; }
      render();
    });
  });
})();
