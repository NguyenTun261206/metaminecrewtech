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
      school: form.elements['school'] ? form.elements['school'].value.trim() : '',
      major: form.elements['major'] ? form.elements['major'].value.trim() : '',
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
      var cfg = MMC.siteConfig || {};
      show('Đăng ký thành công! Chào mừng ' + session.user.fullName + ' đến với Meta-mind-crew.' +
        (cfg.mailEnabled ? ' Mã xác thực đã được gửi tới ' + v.email + ' (xem cả Thư rác).' : '') + ' Đang chuyển tới trang tài khoản của bạn…', false);
      setTimeout(function () { location.href = 'tai-khoan.html'; }, 1500);
    }, function (err) {
      show(err.message, true);
      btn.disabled = false;
    });
  });

  // Đăng ký nhanh bằng Google (hiện khi Admin đặt GOOGLE_CLIENT_ID): tài khoản mới có email đã xác thực sẵn
  document.addEventListener('mmc:config', function (ev) {
    var cfg = ev.detail || {}, off = document.getElementById('google-off'), wrap = document.getElementById('google-register');
    if (!cfg.googleClientId) { if (wrap && wrap.parentElement) wrap.parentElement.style.display = "none"; return; }   // chưa bật thì ẩn cả mục "Hoặc đăng ký nhanh bằng"
    ui.loadGis().then(function () {
      google.accounts.id.initialize({
        client_id: cfg.googleClientId,
        callback: function (resp) {
          if (!document.getElementById('reg-terms').checked) return show('Bạn cần đánh dấu đồng ý với Điều khoản tham gia trước khi đăng ký bằng Google.', true);
          MMC.api.post('/api/auth/google', { credential: resp.credential }, { auth: false }).then(function (r) {
            if (r.need2fa) { location.href = 'dang-nhap.html'; return; }
            MMC.Auth.save(r, true);
            show(r.isNew ? 'Đã tạo tài khoản bằng Google. Bổ sung trường và ngành của bạn nhé…' : 'Email này đã có tài khoản, đang đăng nhập…', false);
            setTimeout(function () { location.href = r.needsProfile && r.user.role === 'MEMBER' ? 'tai-khoan.html?hoan-thien=1' : 'tai-khoan.html'; }, 900);
          }, function (err) { show(err.message, true); });
        }
      });
      google.accounts.id.renderButton(document.getElementById('google-btn'), { theme: 'outline', size: 'large', text: 'signup_with', locale: 'vi', width: Math.min(320, (wrap && wrap.clientWidth) || 300) });
    }, function (e) { if (off) { off.textContent = e.message; off.hidden = false; } });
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
