/* Bấm liên kết xác thực trong email */
(function () {
  var ui = MMC.ui, box = document.getElementById('verify-app');
  if (!box) return;
  var m = /[?&]token=([0-9a-f]{48})/.exec(location.search);
  try { history.replaceState(null, '', location.pathname); } catch (e) { /* không để mã trên thanh địa chỉ */ }
  if (!m) { box.textContent = 'Liên kết thiếu mã xác thực. Đăng nhập rồi chọn menu tài khoản › Xác thực email để nhận mã mới.'; return; }
  MMC.api.post('/api/auth/verify-email', { token: m[1] }, { auth: false }).then(function (r) {
    box.innerHTML = '<p class="flex items-center gap-gutter-sm"><span class="material-symbols-outlined text-light-secondary" aria-hidden="true">check_circle</span>' + ui.esc(r.message) + '</p>';
    var u = MMC.Auth.user();
    if (u) MMC.api.get('/api/auth/me').then(function (d) { MMC.Auth.updateUser(d.user); var b = document.getElementById('mmc-verify-bar'); if (b) b.remove(); }).catch(function () {});
  }, function (e) {
    box.innerHTML = '<p class="text-light-primary">' + ui.esc(e.message) + '</p>' + (MMC.Auth.user() ? '<button type="button" class="mt-gutter-sm underline text-light-secondary" data-resend>Gửi mã mới</button>' : '');
    var b = box.querySelector('[data-resend]'); if (b) b.addEventListener('click', ui.verifyEmailModal);
  });
})();
