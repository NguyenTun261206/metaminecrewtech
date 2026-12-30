/* Giấy chứng nhận tham gia: xem, kiểm tra mã, in / lưu PDF (màu cố định để in đẹp cả khi đang bật chế độ tối) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var params = new URLSearchParams(location.search);
  var input = document.getElementById('cert-code');
  function fmt(iso) { var d = new Date(iso); return isNaN(d) ? '' : 'ngày ' + d.getDate() + ' tháng ' + (d.getMonth() + 1) + ' năm ' + d.getFullYear(); }
  function show(code) {
    code = (code || '').trim().toUpperCase();
    if (!code) return;
    input.value = code;
    var app = document.getElementById('cert-app');
    app.innerHTML = '<p class="font-body text-body-md text-light-on-surface-variant">Đang kiểm tra…</p>';
    api.get('/api/public/certificates/' + encodeURIComponent(code), { redirectOn401: false }).then(function (d) {
      var c = d.certificate;
      history.replaceState(null, '', '?code=' + encodeURIComponent(c.code));
      document.getElementById('cert-print').hidden = !c.valid;
      var verifyUrl = location.origin + location.pathname + '?code=' + encodeURIComponent(c.code);
      app.innerHTML = (c.valid ? '' : '<p class="mb-gutter-md px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-md" data-no-print>Giấy chứng nhận này đã bị thu hồi, không còn giá trị.</p>') +
        '<article class="mmc-cert relative mx-auto w-full max-w-[960px] aspect-[1.414/1] rounded-md overflow-hidden" style="background:#fffdf9;color:#1f1b17;box-shadow:0 10px 40px rgba(31,27,23,.15)">' +
        '<div class="absolute inset-3 md:inset-5 rounded" style="border:2px solid #760009"></div><div class="absolute inset-5 md:inset-8 rounded" style="border:1px solid #e1bfbb"></div>' +
        '<div class="relative h-full flex flex-col items-center justify-center text-center gap-2 md:gap-4 px-8 md:px-20 py-8">' +
        '<span class="inline-flex items-center justify-center w-12 h-12 md:w-16 md:h-16 rounded border-2 border-dashed font-mono text-xl md:text-2xl" style="border-color:#760009;color:#760009">M</span>' +
        '<p class="font-label tracking-[0.3em] uppercase text-[11px] md:text-sm" style="color:#59413e">Cộng đồng sinh viên Meta-mind-crew</p>' +
        '<h2 class="font-headline text-2xl md:text-5xl" style="color:#760009">GIẤY CHỨNG NHẬN</h2>' +
        '<p class="font-body text-sm md:text-lg" style="color:#59413e">Chứng nhận bạn</p>' +
        '<p class="font-headline text-2xl md:text-4xl" style="color:#1f1b17">' + esc(c.fullName) + '</p>' +
        '<p class="font-body text-sm md:text-xl max-w-[42rem]" style="color:#1f1b17">' + esc(c.title.replace(/^Chứng nhận tham gia:\s*/, 'đã tham gia ')) + '</p>' +
        (c.detail ? '<p class="font-body text-xs md:text-base" style="color:#59413e">' + esc(c.detail) + '</p>' : '') +
        '<div class="mt-2 md:mt-6 w-full flex items-end justify-between gap-4 text-left">' +
        '<div class="font-body text-[10px] md:text-sm" style="color:#59413e">Mã kiểm tra: <b style="color:#1f1b17">' + esc(c.code) + '</b><br>Kiểm tra tại: <span class="break-all">' + esc(verifyUrl) + '</span></div>' +
        '<div class="text-center font-body text-[10px] md:text-sm" style="color:#59413e">Cấp ' + esc(fmt(c.issuedAt)) + '<br><b style="color:#760009">Ban điều phối Meta-mind-crew</b></div></div>' +
        '</div></article>';
    }, function (e) {
      document.getElementById('cert-print').hidden = true;
      app.innerHTML = '<p class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-md">' +
        (e.status === 404 ? 'Không tìm thấy giấy chứng nhận với mã này. Kiểm tra lại mã (dạng MMC-XXXX-XXXX).' : esc(e.message)) + '</p>';
    });
  }
  document.getElementById('cert-form').addEventListener('submit', function (e) { e.preventDefault(); show(input.value); });
  document.getElementById('cert-print').addEventListener('click', function () { window.print(); });
  if (params.get('code')) show(params.get('code'));
})();
