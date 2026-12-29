/* Liên hệ: đồng bộ email, số điện thoại, kênh mạng xã hội từ cấu hình hệ thống */
(function () {
  var ui = MMC.ui;

  function setAll(sel, fn) {
    document.querySelectorAll('[data-contact="' + sel + '"]').forEach(fn);
  }

  // Nút sao chép số điện thoại
  document.querySelectorAll('[data-copy-text]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      var text = btn.getAttribute('data-copy-text');
      if (navigator.clipboard && text) navigator.clipboard.writeText(text).catch(function () {});
      var label = btn.querySelector('.copy-label') || btn.querySelector('span:last-child');
      if (label) {
        var original = label.textContent;
        label.textContent = 'Đã sao chép';
        setTimeout(function () { label.textContent = original; }, 1800);
      }
    });
  });

  MMC.api.get('/api/public/contact').then(function (d) {
    var c = d.contact || {};
    if (c.email) {
      setAll('email', function (el) { el.textContent = c.email; });
      setAll('email-link', function (el) { el.href = 'mailto:' + c.email; if (!el.children.length) el.textContent = c.email; });
    }
    if (c.phone) {
      var digits = c.phone.replace(/[^\d+]/g, '');
      setAll('phone', function (el) { el.textContent = c.phone; });
      setAll('tel-link', function (el) { el.href = 'tel:' + digits; });
      setAll('copy', function (el) { el.setAttribute('data-copy-text', digits); });
    }
    if (c.phoneOwner) setAll('phoneOwner', function (el) { el.textContent = c.phoneOwner; });
    if (c.hours) setAll('hours', function (el) { el.textContent = c.hours; });
    ['facebook', 'zalo', 'telegram', 'tiktok'].forEach(function (k) {
      if (c[k]) setAll(k, function (el) { el.href = ui.safeUrl(c[k]); });
    });
  }).catch(function () { /* giữ thông tin mặc định của thiết kế */ });
})();
