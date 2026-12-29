/* Đăng ký thành viên mới */
(function () {
  var ui = MMC.ui;
  var form = document.getElementById('register-form');
  var feedback = document.getElementById('register-feedback');
  if (!form) return;

  var ERR = ['border-light-error', 'bg-light-error-container', 'text-light-on-error-container'];
  var OK = ['border-light-outline-variant', 'bg-light-surface-container-low', 'text-light-on-surface'];

  function show(msg, isError) {
    feedback.hidden = false;
    (isError ? OK : ERR).forEach(function (c) { feedback.classList.remove(c); });
    (isError ? ERR : OK).forEach(function (c) { feedback.classList.add(c); });
    feedback.innerHTML = '<span data-design-text-token="body-sm">' + ui.esc(msg) + '</span>';
  }

  if (MMC.Auth.user()) {
    show('Bạn đang đăng nhập với tài khoản @' + MMC.Auth.user().username + '. Đăng xuất nếu muốn tạo tài khoản khác.', false);
  }

  document.addEventListener('mmc:config', function (e) {
    if (!e.detail.registrationOpen) {
      show('Cổng đăng ký thành viên mới đang tạm đóng. Vui lòng quay lại sau hoặc liên hệ ban điều phối.', true);
      form.querySelectorAll('input,button[type=submit]').forEach(function (el) { el.disabled = true; });
    }
  });

  form.addEventListener('submit', function (e) {
    e.preventDefault();
    var v = {
      fullName: form.elements['fullname'].value.trim(),
      username: form.elements['username'].value.trim().toLowerCase(),
      email: form.elements['email'].value.trim(),
      password: form.elements['password'].value,
      confirmPassword: form.elements['confirm_password'].value,
      agree: document.getElementById('reg-terms').checked
    };
    if (!v.fullName || !v.username || !v.email || !v.password) return show('Vui lòng điền đầy đủ họ tên, tên đăng nhập, email và mật khẩu.', true);
    if (!/^[a-z0-9_.]{4,30}$/.test(v.username)) return show('Tên đăng nhập 4–30 ký tự, chỉ gồm chữ thường không dấu, số, dấu _ hoặc .', true);
    if (v.password.length < 8 || !/\d/.test(v.password) || !/[A-Za-zÀ-ỹ]/.test(v.password)) return show('Mật khẩu tối thiểu 8 ký tự, gồm cả chữ và số.', true);
    if (v.password !== v.confirmPassword) return show('Mật khẩu nhập lại không khớp.', true);
    if (!v.agree) return show('Bạn cần đồng ý với Điều khoản tham gia.', true);

    var btn = form.querySelector('button[type=submit]');
    btn.disabled = true;
    MMC.api.post('/api/auth/register', v, { auth: false }).then(function (session) {
      MMC.Auth.save(session, true);
      show('Đăng ký thành công! Chào mừng ' + session.user.fullName + ' đến với Meta-mind-crew. Đang chuyển tới trang tài khoản của bạn…', false);
      setTimeout(function () { location.href = 'tai-khoan.html'; }, 1500);
    }, function (err) {
      show(err.message, true);
      btn.disabled = false;
    });
  });

  // Đăng ký nhanh bằng Google / GitHub: chưa kích hoạt
  form.parentElement.querySelectorAll('button[type=button][data-component-variant="secondary"]').forEach(function (b) {
    if (b.hasAttribute('data-toggle-password')) return;
    b.addEventListener('click', function () {
      ui.toast('Đăng ký nhanh bằng Google/GitHub sẽ được mở trong phiên bản tiếp theo.');
    });
  });

  document.querySelectorAll('[data-terms]').forEach(function (a) {
    a.addEventListener('click', function (e) {
      e.preventDefault();
      ui.modal({
        title: 'Điều khoản tham gia Meta-mind-crew', cancelLabel: 'Đã hiểu',
        html: '<ol class="list-decimal pl-gutter-lg flex flex-col gap-gutter-sm font-body text-body-sm text-light-on-surface-variant">' +
          '<li>Tôn trọng, hỗ trợ lẫn nhau; không đăng nội dung xúc phạm, sai sự thật hoặc vi phạm pháp luật.</li>' +
          '<li>Thông tin cá nhân (họ tên, email, trường) chỉ dùng cho hoạt động của cộng đồng và không chia sẻ cho bên thứ ba.</li>' +
          '<li>Mỗi sinh viên dùng một tài khoản, tự bảo mật mật khẩu của mình.</li>' +
          '<li>Sản phẩm, bài viết của thành viên được ghi nhận đúng tác giả khi công bố.</li>' +
          '<li>Ban điều phối có quyền khóa tài khoản vi phạm quy tắc sinh hoạt.</li></ol>'
      });
    });
  });
})();
