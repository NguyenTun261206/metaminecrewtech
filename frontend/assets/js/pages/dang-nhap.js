/* Đăng nhập hệ thống */
(function () {
  var ui = MMC.ui;
  var form = document.getElementById('login-form');
  var feedback = document.getElementById('login-feedback');
  if (!form) return;

  var ERR = ['border-light-error', 'bg-light-error-container', 'text-light-on-error-container'];
  var OK = ['border-light-outline-variant', 'bg-light-surface-container-low', 'text-light-on-surface'];

  function show(msg, isError) {
    feedback.hidden = false;
    (isError ? OK : ERR).forEach(function (c) { feedback.classList.remove(c); });
    (isError ? ERR : OK).forEach(function (c) { feedback.classList.add(c); });
    feedback.innerHTML = '<span data-design-text-token="body-sm">' + ui.esc(msg) + '</span>';
  }

  function destination(user) {
    var next = new URLSearchParams(location.search).get('next');
    if (next && /^\/[\w\-\/.]*(#[\w-]*)?$/.test(next) && next.indexOf('//') < 0) {
      if (next.indexOf('/admin/') >= 0 && !(user.role === 'ADMIN' || user.role === 'LEADER')) return 'index.html';
      return next;
    }
    return user.role === 'ADMIN' ? 'admin/index.html' : user.role === 'LEADER' ? 'admin/khong-gian-leader.html' : 'tai-khoan.html';
  }

  var current = MMC.Auth.user();
  if (current) show('Bạn đang đăng nhập với tài khoản @' + current.username + '.', false);

  // Passkey: vân tay / Face ID / Windows Hello, không cần gõ mật khẩu
  if (ui.passkey && ui.passkey.supported()) {
    var sub = form.querySelector('button[type=submit]');
    var pk = document.createElement('button');
    pk.type = 'button'; pk.id = 'passkey-login';
    pk.className = 'w-full inline-flex items-center justify-center gap-gutter-sm px-gutter-lg py-3 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-lg hover:bg-light-surface-container-low';
    pk.innerHTML = '<span class="material-symbols-outlined text-[20px]" aria-hidden="true">fingerprint</span>Đăng nhập bằng passkey';
    sub.insertAdjacentElement('afterend', pk);
    var hint = document.createElement('p');
    hint.className = 'font-body text-body-sm text-light-on-surface-variant text-center -mt-gutter-xs';
    hint.textContent = 'Dùng vân tay, Face ID hoặc mã PIN máy. Thêm passkey ở Tài khoản › Bảo mật.';
    pk.insertAdjacentElement('afterend', hint);
    pk.addEventListener('click', function () {
      var agree = document.getElementById('login-terms');
      if (agree && !agree.checked) return show('Bạn cần đồng ý với Điều khoản sử dụng trước khi đăng nhập.', true);
      pk.disabled = true;
      ui.passkey.login().then(function (session) {
        MMC.Auth.save(session, true);
        show('Đăng nhập thành công. Đang chuyển trang…', false);
        setTimeout(function () { location.href = destination(session.user); }, 600);
      }, function (err) { show(err.message, true); pk.disabled = false; });
    });
  }

  form.addEventListener('submit', function (e) {
    e.preventDefault();
    var username = form.elements['username'].value.trim();
    var password = form.elements['password'].value;
    var agree = document.getElementById('login-terms');
    if (!username || !password) return show('Vui lòng nhập tên đăng nhập và mật khẩu.', true);
    if (agree && !agree.checked) return show('Bạn cần đồng ý với Điều khoản sử dụng trước khi đăng nhập.', true);
    var btn = form.querySelector('button[type=submit]');
    btn.disabled = true;
    MMC.api.post('/api/auth/login', { username: username, password: password }, { auth: false }).then(function (r) { return r.need2fa ? ask2fa(r.ticket) : r; }).then(function (session) {
      MMC.Auth.save(session, true);
      show('Đăng nhập thành công. Đang chuyển bạn vào không gian làm việc cộng đồng.', false);
      var go = function () { location.href = destination(session.user); };
      if (session.user.mustChangePw) {
        setTimeout(function () { changePassword(password, go); }, 300);
      } else {
        setTimeout(go, 800);
      }
    }, function (err) {
      show(err.message, true);
      btn.disabled = false;
    });
  });

  // Đăng nhập bằng Google (hiện khi Admin đặt GOOGLE_CLIENT_ID)
  document.addEventListener('mmc:config', function (ev) {
    var cfg = ev.detail || {};
    window.MMC_PUBLIC = cfg;
    if (!cfg.googleClientId) return;
    var s = document.createElement('script');
    s.src = 'https://accounts.google.com/gsi/client';
    s.async = true;
    s.onload = function () {
      document.getElementById('google-login').hidden = false;
      google.accounts.id.initialize({
        client_id: cfg.googleClientId,
        callback: function (resp) {
          var needsProfile = false;
          MMC.api.post('/api/auth/google', { credential: resp.credential }, { auth: false }).then(function (r) { needsProfile = !!r.needsProfile; return r.need2fa ? ask2fa(r.ticket) : r; }).then(function (session) {
            MMC.Auth.save(session, true);
            show('Đăng nhập Google thành công. Đang chuyển trang…', false);
            var to = destination(session.user);
            if (needsProfile && session.user.role === 'MEMBER') to = 'tai-khoan.html?hoan-thien=1';
            setTimeout(function () { location.href = to; }, 600);
          }, function (err) { show(err.message, true); });
        }
      });
      google.accounts.id.renderButton(document.getElementById('google-btn'), { theme: 'outline', size: 'large', text: 'signin_with', locale: 'vi', width: 300 });
    };
    document.head.appendChild(s);
  });

  /** Xác thực 2 lớp: nhập mã 6 số từ ứng dụng (hoặc mã dự phòng). Trả Promise phiên đăng nhập. */
  function ask2fa(ticket) {
    return new Promise(function (resolve, reject) {
      var done = false;
      var m = MMC.ui.modal({
        title: 'Xác thực 2 lớp', submitLabel: 'Xác nhận',
        description: 'Mở ứng dụng Google Authenticator (hoặc ứng dụng xác thực bạn đã cài) và nhập mã 6 số của Meta-mind-crew. Mất điện thoại? Dùng một mã dự phòng.',
        fields: [{ name: 'code', label: 'Mã xác thực', required: true, placeholder: '123456' }],
        onSubmit: function (v) {
          return MMC.api.post('/api/auth/2fa/verify', { ticket: ticket, code: v.code }, { auth: false }).then(function (s) { done = true; resolve(s); });
        }
      });
      var inp = m.el.querySelector('input'); if (inp) { inp.setAttribute('inputmode', 'numeric'); inp.setAttribute('autocomplete', 'one-time-code'); }
      var obs = new MutationObserver(function () { if (!document.body.contains(m.el)) { obs.disconnect(); if (!done) reject(new Error('Bạn chưa nhập mã xác thực 2 lớp')); } });
      obs.observe(document.body, { childList: true });
    });
  }

  /** Bắt buộc đổi mật khẩu tạm do Admin cấp. */
  function changePassword(current, finish) {
    var called = false;
    var done = function () { if (!called) { called = true; finish(); } };
    ui.modal({
      title: 'Đổi mật khẩu tạm thời',
      description: 'Tài khoản của bạn đang dùng mật khẩu do Admin cấp. Vui lòng đặt mật khẩu mới.',
      cancelLabel: 'Để sau',
      submitLabel: 'Đổi mật khẩu',
      fields: [
        { name: 'newPassword', label: 'Mật khẩu mới', type: 'password', required: true, hint: 'Tối thiểu 8 ký tự, gồm chữ và số' },
        { name: 'confirm', label: 'Nhập lại mật khẩu mới', type: 'password', required: true }
      ],
      onSubmit: function (v) {
        if (v.newPassword !== v.confirm) return Promise.reject(new Error('Mật khẩu nhập lại không khớp'));
        return MMC.api.post('/api/auth/change-password', { currentPassword: current, newPassword: v.newPassword }).then(function () {
          ui.toast('Đã đổi mật khẩu');
          setTimeout(done, 600);
        });
      }
    });
    var obs = new MutationObserver(function () {
      if (!document.querySelector('.mmc-overlay')) { obs.disconnect(); setTimeout(done, 200); }
    });
    obs.observe(document.body, { childList: true });
  }

  // Quên mật khẩu
  Array.prototype.forEach.call(form.querySelectorAll('a'), function (a) {
    if (/Quên mật khẩu/.test(a.textContent)) {
      a.addEventListener('click', function (e) {
        if (window.MMC_PUBLIC && window.MMC_PUBLIC.mailEnabled) return;   // đã bật gửi email: sang trang quen-mat-khau.html
        e.preventDefault();
        ui.modal({
          title: 'Quên mật khẩu?', cancelLabel: 'Đóng',
          html: '<p class="font-body text-body-md text-light-on-surface-variant">Vì lý do bảo mật, mật khẩu mới do Admin cấp lại. ' +
            'Hãy gửi email từ địa chỉ đã đăng ký tới <a class="text-light-secondary hover:underline" href="mailto:lienhe@metamindcrew.vn">lienhe@metamindcrew.vn</a> ' +
            'hoặc liên hệ qua <a class="text-light-secondary hover:underline" href="lien-he.html">trang Liên hệ</a>, kèm tên đăng nhập của bạn.</p>'
        });
      });
    }
    if (/Điều khoản/.test(a.textContent)) {
      a.addEventListener('click', function (e) {
        e.preventDefault();
        ui.modal({
          title: 'Điều khoản sử dụng', cancelLabel: 'Đã hiểu',
          html: '<ul class="list-disc pl-gutter-lg flex flex-col gap-gutter-sm font-body text-body-sm text-light-on-surface-variant">' +
            '<li>Không chia sẻ tài khoản hoặc mật khẩu cho người khác.</li>' +
            '<li>Đăng xuất khi dùng máy tính công cộng.</li>' +
            '<li>Mọi thao tác quản trị được ghi lại trong nhật ký hệ thống.</li></ul>'
        });
      });
    }
  });
})();
