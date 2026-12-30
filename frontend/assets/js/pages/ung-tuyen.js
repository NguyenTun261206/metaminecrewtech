/* Đơn ứng tuyển vào cộng đồng: 3 bước, lưu nháp trong trình duyệt */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var STEPS = [
    ['Thông tin', [['fullName', 'Họ và tên', 'text', true], ['email', 'Email (nhận kết quả)', 'email', true], ['phone', 'Số điện thoại', 'tel', false], ['school', 'Trường', 'text', true], ['major', 'Ngành học', 'text', false], ['yearLabel', 'Năm học (vd: Năm 2, K66)', 'text', false]]],
    ['Kỹ năng', [['skills', 'Kỹ năng hiện có (cách nhau dấu phẩy)', 'text', true], ['interests', 'Lĩnh vực muốn tham gia (dữ liệu, thiết kế, AI, sự kiện…)', 'text', false], ['portfolio', 'Link portfolio, GitHub, Behance… (nếu có)', 'url', false]]],
    ['Động lực', [['motivation', 'Vì sao bạn muốn tham gia Meta-mind-crew? Bạn mong học được gì, đóng góp được gì?', 'textarea', true]]]
  ];
  var step = 0, data = {};
  try { data = JSON.parse(localStorage.getItem('mmc_apply_draft') || '{}') || {}; } catch (e) {}
  var form = document.getElementById('apply-form');

  function save() { try { localStorage.setItem('mmc_apply_draft', JSON.stringify(data)); } catch (e) {} }
  function collect() { form.querySelectorAll('[name]').forEach(function (el) { if (el.name !== 'website') data[el.name] = el.type === 'checkbox' ? el.checked : el.value.trim(); }); save(); }
  function render() {
    document.getElementById('apply-steps').innerHTML = STEPS.map(function (s, i) {
      return '<li class="flex flex-col gap-1"><span class="h-1.5 rounded-full ' + (i <= step ? 'bg-light-primary' : 'bg-light-outline-variant') + '"></span><span class="font-label text-label-sm ' + (i === step ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + (i + 1) + '. ' + s[0] + '</span></li>';
    }).join('');
    var fields = STEPS[step][1].map(function (f) {
      var id = 'ap-' + f[0], v = data[f[0]] || '';
      var input = f[2] === 'textarea' ? '<textarea id="' + id + '" name="' + f[0] + '" rows="7" class="' + ui.INPUT_CLS + '">' + esc(v) + '</textarea><span class="font-label text-label-sm text-light-on-surface-variant" data-count></span>'
        : '<input id="' + id + '" name="' + f[0] + '" type="' + f[2] + '" value="' + esc(v) + '" class="' + ui.INPUT_CLS + '">';
      return '<div class="flex flex-col gap-gutter-xs"><label for="' + id + '" class="font-label text-label-md text-light-on-surface">' + esc(f[1]) + (f[3] ? ' <span class="text-light-primary">*</span>' : '') + '</label>' + input + '</div>';
    }).join('');
    var last = step === STEPS.length - 1;
    form.innerHTML = fields +
      '<div class="hidden" aria-hidden="true"><label>Website<input name="website" tabindex="-1" autocomplete="off"></label></div>' +
      (last ? '<label class="flex items-start gap-gutter-sm font-body text-body-sm"><input type="checkbox" name="agree" class="mt-1 w-4 h-4 rounded-sm"' + (data.agree ? ' checked' : '') + '> Tôi đồng ý để ban điều phối Meta-mind-crew liên hệ qua email và số điện thoại đã cung cấp.</label>' : '') +
      '<p data-error hidden class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm"></p>' +
      '<div class="flex flex-wrap justify-between gap-gutter-sm pt-gutter-sm border-t border-light-outline-variant">' +
      (step > 0 ? '<button type="button" data-back class="' + ui.BTN_SECONDARY + '">← Quay lại</button>' : '<span></span>') +
      '<button type="submit" class="' + ui.BTN_PRIMARY + '">' + (last ? 'Gửi đơn ứng tuyển' : 'Tiếp tục →') + '</button></div>';
    var ta = form.querySelector('textarea');
    if (ta) { var upd = function () { form.querySelector('[data-count]').textContent = ta.value.trim().length + ' ký tự (ít nhất 30)'; }; ta.addEventListener('input', upd); upd(); }
    var first = form.querySelector('input,textarea'); if (first) first.focus();
  }
  function err(msg) { var e = form.querySelector('[data-error]'); e.textContent = msg; e.hidden = false; }
  form.addEventListener('click', function (e) { if (e.target.closest('[data-back]')) { collect(); step--; render(); } });
  form.addEventListener('submit', function (e) {
    e.preventDefault();
    collect();
    var miss = STEPS[step][1].filter(function (f) { return f[3] && !data[f[0]]; });
    if (miss.length) return err('Vui lòng nhập: ' + miss.map(function (f) { return f[1].split(' (')[0]; }).join(', '));
    if (step === 0 && !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(data.email)) return err('Email chưa đúng định dạng');
    if (step < STEPS.length - 1) { step++; render(); return; }
    if ((data.motivation || '').length < 30) return err('Hãy viết lý do tham gia ít nhất 30 ký tự');
    if (!data.agree) return err('Vui lòng đánh dấu đồng ý để ban điều phối liên hệ');
    var btn = form.querySelector('button[type=submit]'); btn.disabled = true;
    var body = Object.assign({}, data, { website: form.querySelector('[name=website]').value });
    api.post('/api/public/apply', body, { redirectOn401: false }).then(function (r) {
      try { localStorage.removeItem('mmc_apply_draft'); } catch (x) {}
      document.getElementById('apply-steps').innerHTML = '';
      form.innerHTML = '<div class="flex flex-col items-center text-center gap-gutter-sm py-gutter-lg"><span class="material-symbols-outlined text-[56px] text-light-primary" aria-hidden="true">mark_email_read</span>' +
        '<h2 class="font-title text-title-lg">Đã gửi đơn thành công</h2><p class="font-body text-body-md text-light-on-surface-variant max-w-md">' + esc(r.message) + '</p>' +
        '<a href="su-kien.html" class="' + ui.BTN_SECONDARY + '">Xem sự kiện mở của cộng đồng</a></div>';
    }, function (x) { btn.disabled = false; err(x.message); });
  });
  render();
})();
