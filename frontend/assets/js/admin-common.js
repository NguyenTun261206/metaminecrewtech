/* Dùng chung cho các trang quản trị: kiểm tra quyền, thông tin người dùng ở sidebar */
(function () {
  var MMC = window.MMC, ui = MMC.ui;
  var shell = document.getElementById('admin-shell');

  function goLogin() {
    location.replace('../dang-nhap.html?next=' + encodeURIComponent(location.pathname));
  }

  // Ẩn toàn bộ trang quản trị cho tới khi máy chủ xác nhận phiên và quyền (không lộ nội dung khi phiên đã hết)
  if (shell) shell.style.visibility = 'hidden';
  if (!MMC.Auth.token()) {
    goLogin();
    return;
  }
  // Trang mở lại từ bộ nhớ đệm khi bấm "Quay lại" sau khi đăng xuất: kiểm tra lại phiên với máy chủ
  window.addEventListener('pageshow', function (e) {
    if (!e.persisted) return;
    if (!MMC.Auth.token()) { if (shell) shell.style.visibility = 'hidden'; goLogin(); return; }
    MMC.api.get('/api/auth/me', { redirectOn401: false }).then(function (d) {
      if (d.user.role !== 'ADMIN' && d.user.role !== 'LEADER') { MMC.Auth.clear(); goLogin(); }
    }, function () { if (shell) shell.style.visibility = 'hidden'; MMC.Auth.clear(); goLogin(); });
  });

  var ROLE_LABEL = { ADMIN: 'Quản trị viên hệ thống', LEADER: 'Leader điều phối', MEMBER: 'Thành viên' };

  MMC.admin = {
    ready: MMC.api.get('/api/auth/me').then(function (d) {
      var u = d.user;
      if (u.role !== 'ADMIN' && u.role !== 'LEADER') {
        // Thành viên thường: không cho thấy trang quản trị, chuyển về trang tài khoản của họ
        location.replace('../tai-khoan.html');
        return new Promise(function () {});   // dừng mọi xử lý tiếp theo, không báo lỗi
      }
      MMC.Auth.updateUser(u);
      if (shell) shell.style.visibility = '';
      ui.mountAccountMenu(u);
      document.querySelectorAll('[data-me="name"]').forEach(function (el) { el.textContent = u.fullName; });
      document.querySelectorAll('[data-me="role"]').forEach(function (el) { el.textContent = u.title || ROLE_LABEL[u.role]; });
      document.querySelectorAll('[data-me="avatar"]').forEach(function (el) {
        el.onerror = function () { el.onerror = null; el.src = '../assets/img/avatar.svg'; };
        if (u.avatarUrl) { el.referrerPolicy = 'no-referrer'; el.src = ui.mediaUrl(u.avatarUrl); }
        el.alt = u.fullName;
      });
      // Badge "Admin" cạnh logo
      document.querySelectorAll('aside [data-design-text-token="label-sm"]').forEach(function (el) {
        if (el.textContent.trim() === 'Admin' && u.role === 'LEADER') el.textContent = 'Leader';
      });
      // Nút "Đổi mật khẩu" cạnh "Đăng xuất" ở sidebar
      document.querySelectorAll('aside [data-logout]').forEach(function (lo) {
        if (lo.parentNode.querySelector('[data-change-pw]')) return;
        var b = document.createElement('button');
        b.type = 'button';
        b.setAttribute('data-change-pw', '');
        b.className = lo.className;
        b.innerHTML = '<span class="material-symbols-outlined text-[16px]" aria-hidden="true">key</span><span data-design-text-token="label-sm">Đổi mật khẩu</span>';
        b.addEventListener('click', function () { MMC.admin.changePassword(false); });
        lo.parentNode.insertBefore(b, lo);
      });
      var perms = d.permissions || [];
      MMC.admin.user = u;
      MMC.admin.isAdmin = u.role === 'ADMIN';
      MMC.admin.permissions = perms;
      // Ẩn chức năng theo nhóm quyền máy chủ trả về (data-perm="A B" = cần ít nhất một quyền).
      document.querySelectorAll('[data-perm]').forEach(function (el) {
        var need = el.getAttribute('data-perm').split(/\s+/).filter(Boolean);
        if (need.length && !need.some(function (p) { return perms.indexOf(p) >= 0; })) { el.hidden = true; el.style.display = 'none'; }
      });
      // Số thông báo chưa đọc cạnh mục "Thông báo" ở menu trái
      document.addEventListener('mmc:noti-count', function (e) {
        document.querySelectorAll('aside a[href="thong-bao.html"], nav a[href="thong-bao.html"]').forEach(function (a) {
          var b = a.querySelector('[data-nav-badge]');
          if (!b) { b = document.createElement('span'); b.setAttribute('data-nav-badge', ''); b.className = 'ml-auto min-w-[22px] h-[22px] px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm inline-flex items-center justify-center'; a.appendChild(b); }
          b.hidden = !e.detail; b.textContent = e.detail > 99 ? '99+' : e.detail;
        });
      });
      // Nhóm menu không còn mục nào thì ẩn luôn tiêu đề nhóm
      document.querySelectorAll('[data-nav-group]').forEach(function (g) {
        if (!g.querySelector('a:not([hidden])')) g.hidden = true;
      });
      // Mở thẳng trang không có quyền -> báo thay vì để trống
      var cur = document.querySelector('aside [aria-current="page"][data-perm]');
      if (cur && cur.hidden) {
        var main = document.querySelector('main');
        if (main) main.innerHTML = '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest">' +
          '<h2 class="font-title text-title-lg text-light-on-surface">Bạn không có quyền xem trang này</h2>' +
          '<p class="mt-2 font-body text-body-md text-light-on-surface-variant">Chức năng này dành cho Admin. Hãy chọn mục khác ở menu bên trái.</p></section>';
        MMC.admin.denied = true;
      }
      if (u.role !== 'ADMIN') {
        document.querySelectorAll('[data-admin-only]').forEach(function (el) { el.hidden = true; el.style.display = 'none'; });
      }
      // Bắt buộc đổi mật khẩu tạm trước khi làm việc
      if (u.mustChangePw) {
        ui.toast('Bạn đang dùng mật khẩu tạm. Hãy đổi mật khẩu trước khi tiếp tục.', 'error');
        setTimeout(function () { MMC.admin.changePassword(true); }, 400);
      }
      return u;
    }, function (err) {
      if (err.status === 401 || err.status === 403) { MMC.Auth.clear(); goLogin(); }
      else {
        // Máy chủ chưa phản hồi (bản miễn phí đang khởi động): vẫn ẩn trang, cho thử lại
        var box = document.createElement('div');
        box.setAttribute('role', 'alert');
        box.className = 'fixed inset-0 z-50 flex items-center justify-center p-gutter-lg bg-light-surface';
        box.innerHTML = '<div class="max-w-md p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md">' +
          '<p class="font-body text-body-md text-light-on-surface">' + ui.esc(err.message || 'Không kết nối được máy chủ.') + '</p>' +
          '<button type="button" class="' + ui.BTN_PRIMARY + '" onclick="location.reload()">Thử lại</button></div>';
        document.body.appendChild(box);
      }
      throw err;
    }),

    /** Gọi API cho một nút: khóa nút trong lúc chờ, báo kết quả. */
    action: function (btn, promise, okMessage) {
      if (btn) btn.disabled = true;
      return promise.then(function (r) {
        if (okMessage) ui.toast(typeof okMessage === 'function' ? okMessage(r) : okMessage);
        return r;
      }, function (e) {
        ui.toast(e.message, 'error');
        throw e;
      }).finally(function () { if (btn) btn.disabled = false; });
    },

    can: function (perm) { return (MMC.admin.permissions || []).indexOf(perm) >= 0; },

    /** Đổi mật khẩu của chính mình (bắt buộc khi đang dùng mật khẩu tạm). */
    changePassword: function (forced) {
      return ui.modal({
        title: forced ? 'Đổi mật khẩu tạm' : 'Đổi mật khẩu',
        description: 'Ít nhất 8 ký tự, có cả chữ và số. Các thiết bị khác đang đăng nhập sẽ bị đăng xuất.',
        submitLabel: 'Đổi mật khẩu',
        fields: [
          { name: 'currentPassword', label: 'Mật khẩu hiện tại', type: 'password', required: true },
          { name: 'newPassword', label: 'Mật khẩu mới', type: 'password', required: true },
          { name: 'confirm', label: 'Nhập lại mật khẩu mới', type: 'password', required: true }
        ],
        onSubmit: function (v) {
          if (v.newPassword !== v.confirm) return Promise.reject(new Error('Mật khẩu nhập lại không khớp'));
          return MMC.api.post('/api/auth/change-password', { currentPassword: v.currentPassword, newPassword: v.newPassword }).then(function (r) {
            if (r && r.user) MMC.Auth.updateUser(r.user);
            ui.toast('Đã đổi mật khẩu');
          });
        }
      });
    },

    /** Tải tệp và báo kết quả. */
    download: function (btn, path, body, name) {
      return MMC.admin.action(btn, MMC.api.download(path, body, name), function (n) { return 'Đã tải ' + n; });
    },

    adminOnly: function () {
      if (!MMC.admin.isAdmin) {
        ui.toast('Chỉ Admin mới thực hiện được thao tác này', 'error');
        return false;
      }
      return true;
    },

    ROLE_LABEL: ROLE_LABEL,

    fmtDateTime: function (iso) {
      return iso ? ui.fmtDate(new Date(iso).toLocaleDateString('sv-SE')) + ' • ' + ui.fmtTime(iso) : '';
    },

    /** Nhãn nhỏ: tone = ok | warn | bad | muted */
    badge: function (text, tone) {
      var cls = tone === 'bad' ? 'bg-light-surface-variant text-light-primary' : tone === 'warn' ? 'bg-light-surface-container-high text-light-on-surface'
        : tone === 'muted' ? 'bg-light-surface-container-lowest text-light-outline' : 'bg-light-surface-container-low text-light-secondary';
      return '<span class="inline-flex px-2 py-0.5 rounded-sm border border-light-outline-variant font-label text-label-sm whitespace-nowrap ' + cls + '">' + ui.esc(text) + '</span>';
    },

    /** Nhóm nút chọn (tab nhỏ). options: [[value, label]], onChange(value) */
    segmented: function (container, options, current, onChange) {
      var el = typeof container === 'string' ? document.getElementById(container) : container;
      if (!el) return;
      function render() {
        el.innerHTML = options.map(function (o) {
          var on = String(o[0]) === String(current);
          return '<button type="button" data-seg="' + ui.esc(o[0]) + '" aria-pressed="' + on + '" class="px-3 py-1.5 rounded border font-label text-label-sm ' +
            (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant hover:text-light-on-surface') + '">' + ui.esc(o[1]) + '</button>';
        }).join('');
      }
      el.addEventListener('click', function (e) {
        var b = e.target.closest('[data-seg]');
        if (!b) return;
        current = b.getAttribute('data-seg');
        render();
        onChange(current);
      });
      render();
    },

    /** Thanh ngang tỉ lệ (dùng cho thống kê). */
    bars: function (rows, labelKey, valueKey) {
      if (!rows.length) return '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có dữ liệu.</p>';
      var max = Math.max.apply(null, rows.map(function (r) { return r[valueKey]; }).concat([1]));
      return '<ul class="flex flex-col gap-gutter-xs">' + rows.map(function (r) {
        return '<li class="grid grid-cols-[minmax(0,9rem)_1fr_auto] items-center gap-gutter-sm font-body text-body-sm"><span class="truncate text-light-on-surface">' + ui.esc(r[labelKey]) + '</span>' +
          '<span class="h-2 rounded-sm bg-light-surface-container-high overflow-hidden"><span class="block h-full bg-light-primary" style="width:' + Math.max(2, Math.round(r[valueKey] / max * 100)) + '%"></span></span>' +
          '<span class="font-mono text-mono-sm tabular-nums text-light-on-surface-variant">' + ui.fmtNumber(r[valueKey]) + '</span></li>';
      }).join('') + '</ul>';
    },

    /** Nhãn bước duyệt (duyệt 2 bước Leader → Admin). */
    stepChip: function (item, flow) {
      if (!flow || !flow.twoStep || !item.leaderOkName) return '';
      return MMC.admin.badge('Bước 1 xong: ' + item.leaderOkName + ' đã duyệt · chờ Admin', 'warn');
    },
    historyBtn: function (type, id) {
      return '<button type="button" data-approval-history="' + type + ':' + id + '" class="px-2.5 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface-variant hover:bg-light-surface-container-low">Lịch sử duyệt</button>';
    },

    BTN_SM: 'px-2.5 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface hover:bg-light-surface-container-low disabled:opacity-50',
    BTN_SM_DANGER: 'px-2.5 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-primary hover:bg-light-surface-variant disabled:opacity-50',
    BTN_SM_ACCENT: 'px-2.5 py-1 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-secondary hover:bg-light-surface-container-low disabled:opacity-50',
    BTN_MD_PRIMARY: 'px-gutter-md py-1.5 rounded bg-light-primary text-light-on-primary font-label text-label-sm hover:bg-light-primary-container disabled:opacity-50',
    BTN_MD_SECONDARY: 'px-gutter-md py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-sm hover:bg-light-surface-container disabled:opacity-50'
  };

  // Lỗi tải ban đầu không làm hỏng trang
  MMC.admin.ready.catch(function () {});

  // ---------------- Thanh thao tác nhanh dưới cùng trên điện thoại (Leader dùng tại sự kiện) ----------------
  MMC.admin.ready.then(function () {
    var A = MMC.admin;
    if (A.denied === undefined && !A.permissions) return;
    var page = location.pathname.split('/').pop() || 'index.html';
    var isLeader = (MMC.Auth.user() || {}).role === 'LEADER';
    var items = [
      { href: isLeader ? 'khong-gian-leader.html' : 'index.html', icon: isLeader ? 'groups' : 'dashboard', label: isLeader ? 'Nhóm' : 'Tổng quan' },
      A.can('COMMUNITY_MODERATE') || A.can('ARTICLE_REVIEW') ? { href: isLeader ? 'khong-gian-leader.html#hang-cho' : 'duyet-bai-bao.html', icon: 'fact_check', label: 'Duyệt' } : null,
      A.can('EVENT_MANAGE') ? { href: 'quet-ve.html', icon: 'qr_code_scanner', label: 'Quét vé' } : null,
      { href: 'chat.html', icon: 'chat', label: 'Tin nhắn' },
      { href: 'thong-bao.html', icon: 'notifications', label: 'Thông báo', badge: true },
      { menu: true, icon: 'menu', label: 'Menu' }
    ].filter(Boolean);
    var nav = document.createElement('nav');
    nav.id = 'admin-tabbar';
    nav.setAttribute('aria-label', 'Thao tác nhanh');
    nav.className = 'lg:hidden fixed bottom-0 inset-x-0 z-40 border-t border-light-outline-variant bg-light-surface-container-lowest/95 backdrop-blur';
    nav.style.paddingBottom = 'env(safe-area-inset-bottom)';
    nav.innerHTML = '<ul class="grid" style="grid-template-columns:repeat(' + items.length + ',minmax(0,1fr))">' + items.map(function (it) {
      var on = it.href && it.href.split('#')[0] === page;
      var inner = '<span class="relative inline-flex"><span class="material-symbols-outlined text-[24px]" aria-hidden="true">' + it.icon + '</span>' +
        (it.badge ? '<span data-tab-badge hidden class="absolute -top-1 -right-2.5 min-w-[16px] h-4 px-1 rounded-full bg-light-primary text-light-on-primary font-label text-[10px] leading-4 text-center"></span>' : '') + '</span>' +
        '<span class="font-label text-[11px] leading-tight">' + it.label + '</span>';
      var cls = 'flex flex-col items-center justify-center gap-0.5 h-14 w-full ' + (on ? 'text-light-primary' : 'text-light-on-surface-variant');
      return '<li>' + (it.menu ? '<button type="button" data-tab-menu class="' + cls + '">' + inner + '</button>' : '<a href="' + it.href + '"' + (on ? ' aria-current="page"' : '') + ' class="' + cls + '">' + inner + '</a>') + '</li>';
    }).join('') + '</ul>';
    document.body.appendChild(nav);
    document.body.classList.add('pb-16', 'lg:pb-0');
    nav.addEventListener('click', function (e) {
      if (e.target.closest('[data-tab-menu]')) { var t = document.getElementById('mobile-menu-toggle'); if (t) t.click(); }
    });
    function badge() {
      MMC.api.get('/api/notifications/count', { redirectOn401: false }).then(function (d) {
        var b = nav.querySelector('[data-tab-badge]'); if (!b) return;
        var n = d.unread || d.count || 0; b.hidden = !n; b.textContent = n > 99 ? '99+' : n;
      }, function () {});
    }
    badge();
    document.addEventListener('mmc:live-noti', badge);
    setInterval(function () { if (!(MMC.live && MMC.live.connected)) badge(); }, 60000);
  }, function () {});

  // Lịch sử duyệt nhiều bước (bài báo, hồ sơ, tin việc làm)
  var ACT_LABEL = { SUBMIT: 'Gửi duyệt', LEADER_OK: 'Leader duyệt bước 1', APPROVED: 'Duyệt cuối, đã đăng', REVISION: 'Yêu cầu sửa', REJECTED: 'Từ chối / trả lại' };
  document.addEventListener('click', function (e) {
    var b = e.target.closest('[data-approval-history]');
    if (!b) return;
    var p = b.getAttribute('data-approval-history').split(':');
    MMC.api.get('/api/admin/approvals?type=' + p[0] + '&id=' + p[1]).then(function (d) {
      ui.modal({ title: 'Lịch sử duyệt', cancelLabel: 'Đóng',
        html: d.history.length ? '<ol class="flex flex-col gap-gutter-sm border-l-2 border-light-outline-variant pl-gutter-md">' + d.history.map(function (h) {
          return '<li class="flex flex-col"><span class="font-label text-label-md">' + ui.esc(ACT_LABEL[h.action] || h.action) + '</span>' +
            '<span class="font-body text-body-sm text-light-on-surface-variant">' + ui.esc(h.byName || 'Hệ thống') + ' · ' + ui.esc(MMC.admin.fmtDateTime(h.createdAt)) + '</span>' +
            (h.note ? '<span class="font-body text-body-sm">' + ui.esc(h.note) + '</span>' : '') + '</li>';
        }).join('') + '</ol>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có lịch sử (mục tạo trước khi bật duyệt nhiều bước).</p>' });
    }, function (er) { ui.toast(er.message, 'error'); });
  });
})();
