/* Quên mật khẩu: gửi email đặt lại (khi Admin đã bật gửi email) hoặc đặt mật khẩu mới từ đường dẫn trong email */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var app = document.getElementById('reset-app');
  var token = new URLSearchParams(location.search).get('token');

  function msg(text, ok) {
    return '<p role="status" class="p-gutter-sm rounded border font-body text-body-sm ' + (ok ? 'border-light-outline-variant bg-light-surface-container-low text-light-on-surface' : 'border-light-primary text-light-primary') + '">' + esc(text) + '</p>';
  }

  if (token) {
    document.getElementById('reset-intro').textContent = 'Đặt mật khẩu mới cho tài khoản của bạn. Sau khi đổi, mọi thiết bị đang đăng nhập sẽ bị đăng xuất.';
    app.innerHTML = '<form id="reset-form" class="flex flex-col gap-gutter-md">' +
      '<div class="flex flex-col gap-gutter-xs"><label for="pw1" class="font-label text-label-md text-light-on-surface">Mật khẩu mới</label>' +
      '<input id="pw1" type="password" autocomplete="new-password" required minlength="8" class="' + ui.INPUT_CLS + '"><span class="font-label text-label-sm text-light-on-surface-variant">Ít nhất 8 ký tự, có cả chữ và số.</span></div>' +
      '<div class="flex flex-col gap-gutter-xs"><label for="pw2" class="font-label text-label-md text-light-on-surface">Nhập lại mật khẩu mới</label>' +
      '<input id="pw2" type="password" autocomplete="new-password" required class="' + ui.INPUT_CLS + '"></div>' +
      '<div id="reset-msg"></div><button type="submit" class="' + ui.BTN_PRIMARY + '">Đặt mật khẩu mới</button></form>';
    document.getElementById('reset-form').addEventListener('submit', function (e) {
      e.preventDefault();
      var a = document.getElementById('pw1').value, b = document.getElementById('pw2').value, box = document.getElementById('reset-msg');
      if (a !== b) { box.innerHTML = msg('Hai mật khẩu chưa khớp.'); return; }
      var btn = e.target.querySelector('button'); btn.disabled = true;
      api.post('/api/auth/reset', { token: token, password: a }, { auth: false }).then(function (r) {
        MMC.Auth.clear();
        app.innerHTML = msg(r.message, true) + '<a href="dang-nhap.html" class="mt-gutter-md ' + ui.BTN_PRIMARY + '">Đăng nhập</a>';
      }, function (er) { box.innerHTML = msg(er.message); btn.disabled = false; });
    });
    return;
  }

  app.innerHTML = '<form id="forgot-form" class="flex flex-col gap-gutter-md">' +
    '<div class="flex flex-col gap-gutter-xs"><label for="fg-email" class="font-label text-label-md text-light-on-surface">Email hoặc tên đăng nhập</label>' +
    '<input id="fg-email" type="text" autocomplete="email" required class="' + ui.INPUT_CLS + '" placeholder="ban@truong.edu.vn"></div>' +
    '<div id="forgot-msg"></div><button type="submit" class="' + ui.BTN_PRIMARY + '">Gửi đường dẫn đặt lại</button></form>';
  document.getElementById('forgot-form').addEventListener('submit', function (e) {
    e.preventDefault();
    var v = document.getElementById('fg-email').value.trim(), box = document.getElementById('forgot-msg');
    if (!v) return;
    var btn = e.target.querySelector('button'); btn.disabled = true;
    api.post('/api/auth/forgot', { email: v }, { auth: false }).then(function (r) {
      box.innerHTML = msg(r.message, true);
    }, function (er) {
      box.innerHTML = msg(er.message) + (er.status === 503 ? '<a href="lien-he.html" class="font-label text-label-md text-light-secondary hover:underline">Liên hệ ban điều phối</a>' : '');
      btn.disabled = false;
    });
  });
})();
