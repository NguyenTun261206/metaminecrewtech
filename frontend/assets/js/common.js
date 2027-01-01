/* Tiện ích dùng chung cho mọi trang: menu di động, trạng thái đăng nhập, thông báo, hộp thoại */
(function () {
  var MMC = window.MMC;
  var api = MMC.api, Auth = MMC.Auth;

  // ---------------- Cài lên điện thoại / máy tính như ứng dụng (PWA) ----------------
  var installEvt = null;
  function isStandalone() { return (window.matchMedia && matchMedia('(display-mode: standalone)').matches) || navigator.standalone === true; }
  if ('serviceWorker' in navigator && /^https:|^http:\/\/localhost/.test(location.origin)) {
    window.addEventListener('load', function () { navigator.serviceWorker.register('/sw.js').catch(function () { /* không hỗ trợ: bỏ qua */ }); });
  }
  window.addEventListener('beforeinstallprompt', function (e) { e.preventDefault(); installEvt = e; });
  function installApp() {
    if (installEvt) { installEvt.prompt(); installEvt.userChoice.then(function (c) { if (c.outcome === 'accepted') MMC.ui.toast('Đang cài Meta-mind-crew lên máy'); installEvt = null; }); return; }
    var ios = /iphone|ipad|ipod/i.test(navigator.userAgent);
    MMC.ui.modal({ title: 'Cài Meta-mind-crew lên máy', cancelLabel: 'Đóng',
      html: '<ol class="list-decimal pl-5 flex flex-col gap-gutter-xs font-body text-body-md">' + (ios
        ? '<li>Mở trang này bằng <b>Safari</b>.</li><li>Bấm nút <b>Chia sẻ</b> (hình vuông có mũi tên lên).</li><li>Chọn <b>Thêm vào Màn hình chính</b> rồi bấm <b>Thêm</b>.</li>'
        : '<li>Mở trang này bằng <b>Chrome</b> hoặc <b>Edge</b>.</li><li>Bấm menu <b>⋮</b> góc trên bên phải.</li><li>Chọn <b>Cài đặt ứng dụng</b> / <b>Thêm vào màn hình chính</b>.</li>') +
        '</ol><p class="font-body text-body-sm text-light-on-surface-variant">Ứng dụng mở toàn màn hình, có biểu tượng riêng và xem được các trang đã mở khi mất mạng.</p>' });
  }
  document.addEventListener('click', function (e) { if (e.target.closest('[data-install-app]')) { e.preventDefault(); installApp(); } });

  // ---------------- Kết nối thời gian thực (Server-Sent Events): tin chat, thông báo hiện ngay ----------------
  var live = { connected: false, es: null, fails: 0 };
  function startLive() {
    if (live.es || !Auth.token() || !window.EventSource) return;
    api.post('/api/live/ticket', {}, { redirectOn401: false }).then(function (d) {
      var es = new EventSource(window.MMC_CONFIG.API_BASE + '/api/live?t=' + encodeURIComponent(d.ticket));
      live.es = es;
      es.addEventListener('hello', function () { live.connected = true; live.fails = 0; document.dispatchEvent(new CustomEvent('mmc:live', { detail: true })); });
      es.addEventListener('chat', function (e) { try { document.dispatchEvent(new CustomEvent('mmc:live-chat', { detail: JSON.parse(e.data) })); } catch (x) { /* bỏ qua */ } });
      es.addEventListener('noti', function (e) { try { document.dispatchEvent(new CustomEvent('mmc:live-noti', { detail: JSON.parse(e.data) })); } catch (x) { /* bỏ qua */ } });
      es.addEventListener('resync', function () { document.dispatchEvent(new CustomEvent('mmc:live', { detail: true })); });
      es.onerror = function () {
        // Vé chỉ dùng 1 lần: đóng và xin vé mới (máy chủ đóng sau 10 phút, hoặc mạng chập chờn)
        es.close(); live.es = null;
        if (live.connected) document.dispatchEvent(new CustomEvent('mmc:live', { detail: false }));
        live.connected = false; live.fails++;
        if (live.fails <= 8) setTimeout(startLive, Math.min(60000, 1500 * live.fails));
      };
    }, function () { live.fails++; if (live.fails <= 8) setTimeout(startLive, Math.min(60000, 3000 * live.fails)); });
  }
  MMC.live = live;

  // ---------------- Tải trước trang khi rê chuột / chạm vào liên kết (mở trang gần như tức thì) ----------------
  (function () {
    var done = {};
    if (!('relList' in document.createElement('link')) || (navigator.connection && (navigator.connection.saveData || /2g/.test(navigator.connection.effectiveType || '')))) return;
    function pre(e) {
      var a = e.target.closest && e.target.closest('a[href]');
      if (!a || a.target === '_blank' || a.hasAttribute('download')) return;
      var u;
      try { u = new URL(a.href, location.href); } catch (er) { return; }
      if (u.origin !== location.origin || u.pathname === location.pathname || done[u.pathname] || !/(\.html|\/)$|\/(du-an|thanh-vien)\//.test(u.pathname)) return;
      done[u.pathname] = 1;
      var l = document.createElement('link'); l.rel = 'prefetch'; l.href = u.pathname; document.head.appendChild(l);
    }
    document.addEventListener('mouseover', pre, { passive: true });
    document.addEventListener('touchstart', pre, { passive: true });
  })();

  // ---------------- Ghi lỗi giao diện về máy chủ (Admin xem ở Sức khỏe hệ thống) ----------------
  (function () {
    var sent = {}, count = 0;
    function report(msg, src, stack) {
      try {
        msg = String(msg || '').slice(0, 500);
        if (!msg || count >= 8 || sent[msg]) return;
        if (/ResizeObserver loop|Script error\.?$|extension:\/\/|chrome-extension|moz-extension/i.test(msg + ' ' + (src || ''))) return;
        // Lỗi do trình duyệt trong app (Zalo, Facebook, WeChat…) tự chèn mã: không phải lỗi của web
        if (/zaloJSV2|ZaloJavaScriptInterface|WeixinJSBridge|__gCrWeb|webkit\.messageHandlers|instantSearchSDKJSBridge|FB_IAB|ToutiaoJSBridge|\bM_ID\b/i.test(msg + ' ' + (stack || ''))) return;
        // Chuyển trang mượt (View Transition) bị trình duyệt hủy khi bấm chuyển trang liên tiếp: vô hại, không phải lỗi
        if (/Transition was aborted|ViewTransition|view transition/i.test(msg)) return;
        // Chỉ ghi lỗi phát sinh từ mã của web (assets/js); mã lạ chèn vào trang thì bỏ qua
        if (!/\/assets\/js\//.test((src || '') + ' ' + (stack || ''))) return;
        sent[msg] = 1; count++;
        var t = Auth.token && Auth.token();
        fetch(window.MMC_CONFIG.API_BASE + '/api/client-errors', { method: 'POST', keepalive: true,
          headers: Object.assign({ 'Content-Type': 'application/json' }, t ? { Authorization: 'Bearer ' + t } : {}),
          body: JSON.stringify({ message: msg, source: String(src || '').slice(0, 300), page: location.pathname, stack: String(stack || '').slice(0, 2000) }) }).catch(function () {});
      } catch (e) { /* bỏ qua */ }
    }
    window.addEventListener('error', function (e) { if (e && e.message) report(e.message, e.filename + ':' + e.lineno, e.error && e.error.stack); });
    window.addEventListener('unhandledrejection', function (e) {
      var r = e && e.reason;
      if (!r || (typeof r === 'object' && 'status' in r)) return;   // lỗi API đã có thông báo riêng cho người dùng
      report('Promise: ' + (r.message || r), '', r.stack);
    });
  })();

  // ---------------- tiện ích ----------------
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function safeUrl(u) {
    u = String(u || '');
    return /^(https?:|mailto:|tel:)/i.test(u) ? u : '#';
  }
  function fmtDate(iso) {
    if (!iso) return '';
    var d = String(iso).slice(0, 10).split('-');
    return d.length === 3 ? d[2] + '/' + d[1] + '/' + d[0] : iso;
  }
  function fmtTime(iso) {
    var d = new Date(iso);
    if (isNaN(d)) return '';
    return String(d.getHours()).padStart(2, '0') + ':' + String(d.getMinutes()).padStart(2, '0');
  }
  function fmtNumber(n) {
    return Number(n || 0).toLocaleString('vi-VN');
  }
  /** "09:40" nếu hôm nay, "Hôm qua", hoặc "27/12" */
  function fmtRelative(iso) {
    var d = new Date(iso);
    if (isNaN(d)) return '';
    var now = new Date();
    var start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    var diff = Math.floor((start - new Date(d.getFullYear(), d.getMonth(), d.getDate())) / 86400000);
    if (diff <= 0) return fmtTime(iso);
    if (diff === 1) return 'Hôm qua';
    return String(d.getDate()).padStart(2, '0') + '/' + String(d.getMonth() + 1).padStart(2, '0');
  }
  function initials(name) {
    var p = String(name || '?').trim().split(/\s+/);
    return ((p.length > 1 ? p[p.length - 2][0] : '') + p[p.length - 1][0]).toUpperCase();
  }
  /** Ảnh lưu dạng "assets/img/..." là tương đối với thư mục frontend. */
  function mediaUrl(u, w) {
    // ảnh tải lên nằm ở backend (?v=2: bản đã tự căn; &w=: bản thu nhỏ cho ảnh đại diện, tải nhanh hơn)
    if (u && /^\/api\/media\/\d+$/.test(u)) return window.MMC_CONFIG.API_BASE + u + '?v=2' + (w ? '&w=' + w : '');
    if (!u || /^(https?:|data:|\/)/i.test(u)) return u;
    return (/\/admin\//.test(location.pathname) ? '../' : '') + u;
  }
  function avatar(url, name, cls) {
    url = mediaUrl(url, /(^|\s)(w-6|w-7|w-8|w-9|w-10|w-11|w-12|w-14)(\s|$)/.test(cls || '') ? 128 : 256);
    // Ảnh chân dung: căn khung lệch lên trên (giữ trọn đầu, tóc) thay vì cắt chính giữa
    if (url && /object-cover/.test(cls || '') && !/object-\[|object-top|object-center/.test(cls)) cls += ' object-[50%_18%]';
    if (url) return '<img src="' + esc(url) + '" alt="' + esc(name) + '" class="' + cls + '" loading="lazy" decoding="async" referrerpolicy="no-referrer" onerror="this.replaceWith(MMC.ui.initialsEl(this.alt, this.className))">';
    return MMC.ui.initialsHtml(name, cls);
  }

  // ---------------- thông báo nổi ----------------
  function toast(message, type) {
    var wrap = document.getElementById('mmc-toasts');
    if (!wrap) {
      wrap = document.createElement('div');
      wrap.id = 'mmc-toasts';
      wrap.className = 'mmc-toasts';
      wrap.setAttribute('aria-live', 'polite');
      document.body.appendChild(wrap);
    }
    var el = document.createElement('div');
    el.className = 'mmc-toast px-gutter-md py-gutter-sm rounded border font-body text-body-sm ' +
      (type === 'error' ? 'border-light-error bg-light-error-container text-light-on-error-container'
        : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface');
    el.setAttribute('role', type === 'error' ? 'alert' : 'status');
    el.textContent = message;
    wrap.appendChild(el);
    setTimeout(function () { el.classList.add('mmc-toast-out'); }, 4200);
    setTimeout(function () { el.remove(); }, 4600);
  }

  // ---------------- hộp thoại (modal) ----------------
  var INPUT_CLS = 'w-full px-gutter-md py-2.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface placeholder:text-light-outline font-body text-body-md focus:border-light-primary focus:ring-1 focus:ring-light-primary focus:outline-none';
  var BTN_PRIMARY = 'inline-flex items-center justify-center gap-gutter-sm px-gutter-lg py-2.5 rounded bg-light-primary text-light-on-primary font-label text-label-lg transition-colors duration-state-change hover:bg-light-primary-container disabled:opacity-50 disabled:cursor-not-allowed';
  var BTN_SECONDARY = 'inline-flex items-center justify-center gap-gutter-sm px-gutter-lg py-2.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-lg hover:bg-light-surface-container-low';

  function field(f) {
    var id = 'mf-' + f.name;
    var label = '<label for="' + id + '" class="font-label text-label-md text-light-on-surface">' + esc(f.label) + (f.required ? ' <span class="text-light-primary">*</span>' : '') + '</label>';
    var val = f.value == null ? '' : f.value;
    var input;
    if (f.type === 'textarea') {
      input = '<textarea id="' + id + '" name="' + f.name + '" rows="' + (f.rows || 3) + '" class="' + INPUT_CLS + '" placeholder="' + esc(f.placeholder || '') + '">' + esc(val) + '</textarea>';
    } else if (f.type === 'select') {
      input = '<select id="' + id + '" name="' + f.name + '" class="' + INPUT_CLS + '">' + (f.options || []).map(function (o) {
        var v = typeof o === 'object' ? o.value : o, t = typeof o === 'object' ? o.label : o;
        return '<option value="' + esc(v) + '"' + (String(v) === String(val) ? ' selected' : '') + '>' + esc(t) + '</option>';
      }).join('') + '</select>';
    } else if (f.type === 'image') {
      return imageField(f.name, f.label, f.value, f.purpose);
    } else if (f.type === 'school') {
      input = '<input id="' + id + '" name="' + f.name + '" type="text" autocomplete="off" data-school-picker value="' + esc(val) + '" class="' + INPUT_CLS + '" placeholder="' + esc(f.placeholder || 'Gõ tên, mã hoặc viết tắt: NEU, Bách khoa…') + '">';
    } else if (f.type === 'checkbox') {
      return '<label class="flex items-center gap-gutter-sm font-body text-body-sm text-light-on-surface"><input id="' + id + '" name="' + f.name + '" type="checkbox" class="w-4 h-4 rounded-sm border-light-outline text-light-primary focus:ring-light-primary"' + (val ? ' checked' : '') + '> ' + esc(f.label) + '</label>';
    } else {
      input = '<input id="' + id + '" name="' + f.name + '" type="' + (f.type || 'text') + '" value="' + esc(val) + '" class="' + INPUT_CLS + '" placeholder="' + esc(f.placeholder || '') + '"' + (f.min != null ? ' min="' + f.min + '"' : '') + (f.max != null ? ' max="' + f.max + '"' : '') + '>';
    }
    return '<div class="flex flex-col gap-gutter-xs">' + label + input + (f.hint ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(f.hint) + '</span>' : '') + '</div>';
  }

  /**
   * Mở hộp thoại. opts: {title, description, fields[], html, submitLabel, onSubmit(values) → Promise, cancelLabel, danger}
   */
  /** Xem trước thư trong khung cách ly (không chạy script), chuyển cỡ Máy tính / Điện thoại. */
  function emailPreview(title, page, description) {
    var ov = modal({ title: title, description: description || 'Đúng như người nhận thấy trong hộp thư. Lời chào dùng tên từng người.', wide: true, cancelLabel: 'Đóng',
      html: '<div role="group" aria-label="Cỡ màn hình" class="flex gap-gutter-xs">' +
        '<button type="button" data-w="600" aria-pressed="true" class="mmc-pv-btn inline-flex items-center gap-1 h-9 px-3 rounded border border-light-outline-variant font-label text-label-sm"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">computer</span>Máy tính</button>' +
        '<button type="button" data-w="375" aria-pressed="false" class="mmc-pv-btn inline-flex items-center gap-1 h-9 px-3 rounded border border-light-outline-variant font-label text-label-sm"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">smartphone</span>Điện thoại</button></div>' +
        '<div class="rounded border border-light-outline-variant bg-light-surface-container-low p-2 overflow-auto flex justify-center"><iframe title="Xem trước email" sandbox="allow-popups" ' +
        'style="width:600px;max-width:100%;height:60vh;border:0;background:#fff;border-radius:6px"></iframe></div>' });
    var dlg = ov.el, fr = dlg.querySelector('iframe');
    fr.srcdoc = page;
    dlg.querySelectorAll('[data-w]').forEach(function (b) {
      b.addEventListener('click', function () {
        dlg.querySelectorAll('[data-w]').forEach(function (x) { x.setAttribute('aria-pressed', String(x === b)); x.classList.toggle('bg-light-secondary-container', x === b); });
        fr.style.width = b.getAttribute('data-w') + 'px';
      });
    });
    dlg.querySelector('[data-w="600"]').classList.add('bg-light-secondary-container');
    return ov;
  }

  // ---------------- Passkey (WebAuthn) ----------------
  function b64uToBuf(s) { s = s.replace(/-/g, '+').replace(/_/g, '/'); while (s.length % 4) s += '='; var b = atob(s), u = new Uint8Array(b.length); for (var i = 0; i < b.length; i++) u[i] = b.charCodeAt(i); return u.buffer; }
  function bufToB64u(buf) { var u = new Uint8Array(buf), s = ''; for (var i = 0; i < u.length; i++) s += String.fromCharCode(u[i]); return btoa(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); }
  function pkError(e) {
    if (e && e.name === 'NotAllowedError') return new Error('Đã hủy hoặc hết thời gian xác nhận trên thiết bị.');
    if (e && e.name === 'InvalidStateError') return new Error('Thiết bị này đã có passkey cho tài khoản của bạn.');
    if (e && e.name === 'SecurityError') return new Error('Trình duyệt chặn passkey trên địa chỉ này (cần HTTPS).');
    return e instanceof Error ? e : new Error('Không dùng được passkey trên thiết bị này.');
  }
  var passkey = {
    supported: function () { return !!(window.PublicKeyCredential && navigator.credentials && navigator.credentials.create); },
    register: function (name) {
      return api.post('/api/auth/passkey/register/options', {}).then(function (o) {
        return navigator.credentials.create({ publicKey: {
          challenge: b64uToBuf(o.challenge), rp: o.rp, user: { id: b64uToBuf(o.user.id), name: o.user.name, displayName: o.user.displayName },
          pubKeyCredParams: o.pubKeyCredParams, timeout: o.timeout, attestation: o.attestation, authenticatorSelection: o.authenticatorSelection,
          excludeCredentials: (o.excludeCredentials || []).map(function (c) { return { type: 'public-key', id: b64uToBuf(c.id) }; }) } })
          .catch(function (e) { throw pkError(e); });
      }).then(function (cred) {
        return api.post('/api/auth/passkey/register', { clientDataJSON: bufToB64u(cred.response.clientDataJSON), attestationObject: bufToB64u(cred.response.attestationObject), name: name || '' });
      });
    },
    login: function () {
      return api.post('/api/auth/passkey/login/options', {}, { auth: false }).then(function (o) {
        return navigator.credentials.get({ publicKey: { challenge: b64uToBuf(o.challenge), timeout: o.timeout, userVerification: o.userVerification, allowCredentials: [] } })
          .catch(function (e) { throw pkError(e); });
      }).then(function (c) {
        return api.post('/api/auth/passkey/login', { id: c.id, clientDataJSON: bufToB64u(c.response.clientDataJSON), authenticatorData: bufToB64u(c.response.authenticatorData),
          signature: bufToB64u(c.response.signature), userHandle: c.response.userHandle ? bufToB64u(c.response.userHandle) : null }, { auth: false });
      });
    }
  };

  function modal(opts) {
    var overlay = document.createElement('div');
    overlay.className = 'mmc-overlay';
    overlay.innerHTML =
      '<div role="dialog" aria-modal="true" aria-labelledby="mmc-modal-title" class="mmc-dialog w-full ' + (opts.wide ? 'max-w-4xl' : 'max-w-lg') + ' rounded-md border border-light-outline-variant bg-light-surface-container-lowest p-gutter-lg flex flex-col gap-gutter-md">' +
      '<div class="flex items-start justify-between gap-gutter-md pb-gutter-md border-b border-light-outline-variant">' +
      '<div class="flex flex-col gap-gutter-xs"><h2 id="mmc-modal-title" class="font-title text-title-lg text-light-on-surface">' + esc(opts.title) + '</h2>' +
      (opts.description ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(opts.description) + '</p>' : '') + '</div>' +
      '<button type="button" data-close aria-label="Đóng" class="inline-flex items-center justify-center w-9 h-9 rounded border border-light-outline-variant hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">close</span></button></div>' +
      '<form novalidate class="flex flex-col gap-gutter-md">' + (opts.fields || []).map(field).join('') + (opts.html || '') +
      '<p data-error hidden class="px-gutter-md py-gutter-sm rounded border border-light-error bg-light-error-container text-light-on-error-container font-body text-body-sm"></p>' +
      '<div class="flex flex-wrap justify-end gap-gutter-sm pt-gutter-sm">' +
      (opts.cancelLabel === false ? '' : '<button type="button" data-close class="' + BTN_SECONDARY + '">' + esc(opts.cancelLabel || 'Hủy') + '</button>') +
      (opts.onSubmit ? '<button type="submit" class="' + BTN_PRIMARY + '">' + esc(opts.submitLabel || 'Lưu') + '</button>' : '') +
      '</div></form></div>';
    document.body.appendChild(overlay);
    document.body.classList.add('mmc-no-scroll');
    bindImageFields(overlay);
    var form = overlay.querySelector('form');
    var err = overlay.querySelector('[data-error]');
    function close() {
      overlay.remove();
      document.body.classList.remove('mmc-no-scroll');
      document.removeEventListener('keydown', onKey);
    }
    function onKey(e) { if (e.key === 'Escape') close(); }
    document.addEventListener('keydown', onKey);
    overlay.addEventListener('click', function (e) { if (e.target === overlay) close(); });
    overlay.querySelectorAll('[data-close]').forEach(function (b) { b.addEventListener('click', close); });
    form.addEventListener('submit', function (e) {
      e.preventDefault();
      if (!opts.onSubmit) return close();
      var values = {};
      (opts.fields || []).forEach(function (f) {
        var el = form.elements[f.name];
        if (!el) return;
        values[f.name] = f.type === 'checkbox' ? el.checked : (f.type === 'number' ? (el.value === '' ? null : Number(el.value)) : el.value.trim());
      });
      var missing = (opts.fields || []).filter(function (f) { return f.required && !values[f.name] && values[f.name] !== 0; });
      if (missing.length) {
        err.textContent = 'Vui lòng nhập: ' + missing.map(function (f) { return f.label; }).join(', ');
        err.hidden = false;
        return;
      }
      var btn = form.querySelector('button[type=submit]');
      btn.disabled = true;
      err.hidden = true;
      Promise.resolve(opts.onSubmit(values, form)).then(function (keepOpen) {
        if (keepOpen !== true) close();
        else btn.disabled = false;
      }, function (ex) {
        err.textContent = ex && ex.message ? ex.message : 'Có lỗi xảy ra';
        err.hidden = false;
        btn.disabled = false;
      });
    });
    var first = form.querySelector('input,textarea,select');
    if (first) setTimeout(function () { first.focus(); }, 30);
    return { close: close, el: overlay };
  }

  function confirmDialog(title, description, okLabel) {
    return new Promise(function (resolve) {
      var done = false;
      var m = modal({
        title: title, description: description, submitLabel: okLabel || 'Đồng ý',
        onSubmit: function () { done = true; resolve(true); }
      });
      var obs = new MutationObserver(function () {
        if (!document.body.contains(m.el)) { obs.disconnect(); if (!done) resolve(false); }
      });
      obs.observe(document.body, { childList: true });
    });
  }

  /** Hiển thị mật khẩu tạm để Admin gửi cho người dùng. */
  function showSecret(title, label, secret, note) {
    var m = modal({
      title: title, cancelLabel: 'Đóng',
      html: '<div class="flex flex-col gap-gutter-xs"><span class="font-label text-label-md text-light-on-surface">' + esc(label) + '</span>' +
        '<div class="flex items-center gap-gutter-sm"><code class="flex-1 px-gutter-md py-2.5 rounded border border-light-outline-variant bg-light-surface-container-low font-mono text-mono-sm text-light-on-surface select-all">' + esc(secret) + '</code>' +
        '<button type="button" data-copy class="' + BTN_SECONDARY + '">Sao chép</button></div>' +
        '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(note || 'Mật khẩu chỉ hiển thị một lần. Hãy gửi riêng cho người dùng và yêu cầu đổi sau khi đăng nhập.') + '</span></div>'
    });
    m.el.querySelector('[data-copy]').addEventListener('click', function (e) {
      if (navigator.clipboard) navigator.clipboard.writeText(secret).catch(function () {});
      e.currentTarget.textContent = 'Đã sao chép';
    });
  }

  // ---------------- khởi tạo trang ----------------
  function initMobileMenu() {
    var toggle = document.getElementById('mobile-menu-toggle');
    var drawer = document.getElementById('mobile-nav-drawer');
    if (!toggle || !drawer) return;
    toggle.addEventListener('click', function () {
      var open = !drawer.hasAttribute('hidden');
      if (open) drawer.setAttribute('hidden', '');
      else drawer.removeAttribute('hidden');
      toggle.setAttribute('aria-expanded', open ? 'false' : 'true');
    });
  }

  function initPasswordToggles() {
    document.querySelectorAll('[data-toggle-password]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        var input = document.getElementById(btn.getAttribute('data-toggle-password'));
        var icon = btn.querySelector('.material-symbols-outlined');
        if (!input) return;
        var show = input.type === 'password';
        input.type = show ? 'text' : 'password';
        if (icon) icon.textContent = show ? 'visibility_off' : 'visibility';
      });
    });
  }

  /** Đăng xuất: hủy phiên trên máy chủ rồi xóa phiên ở trình duyệt. */
  function logout(redirect) {
    var go = function () {
      Auth.clear();
      // replace(): không để trang đang đăng nhập lại trong lịch sử, bấm "Quay lại" không vào lại được
      location.replace(redirect || (/\/admin\//.test(location.pathname) ? '../dang-nhap.html' : 'dang-nhap.html'));
    };
    if (!Auth.token()) return go();
    api.post('/api/auth/logout', {}, { redirectOn401: false }).then(go, go);
  }

  function renderAuthSlots() {
    var user = Auth.user();
    if (!user) return;
    var prefix = /\/admin\//.test(location.pathname) ? '../' : '';
    var desk = document.querySelector('[data-auth-slot="desktop"]');
    var mob = document.querySelector('[data-auth-slot="mobile"]');
    var staff = user.role === 'ADMIN' || user.role === 'LEADER';
    var dashHref = staff ? prefix + 'admin/index.html' : prefix + 'dang-nhap.html';
    var acc = '<a href="' + prefix + 'tai-khoan.html" class="inline-flex items-center justify-center gap-gutter-xs px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-md hover:bg-light-surface-container-low whitespace-nowrap">' +
      '<img src="' + esc(mediaUrl(user.avatarUrl) || prefix + 'assets/img/avatar.svg') + '" alt="" class="w-6 h-6 rounded-full object-cover object-[50%_18%] border border-light-outline-variant" onerror="this.src=\'' + prefix + 'assets/img/avatar.svg\'">' +
      '<span class="max-w-[10rem] truncate">' + esc(user.fullName) + '</span></a>';
    if (desk) desk.innerHTML = bellHtml('desk') + accountMenuHtml(user, 'public');
    if (mob) {
      mob.innerHTML =
        '<a href="' + prefix + 'tai-khoan.html" class="inline-flex items-center justify-center px-gutter-md py-2.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-lg">Tài khoản của tôi</a>' +
        (staff ? '<a href="' + dashHref + '" class="inline-flex items-center justify-center px-gutter-md py-2.5 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-label text-label-lg">Bảng quản trị</a>' : '') +
        '<button type="button" data-logout class="inline-flex items-center justify-center px-gutter-md py-2.5 rounded bg-light-primary text-light-on-primary font-label text-label-lg">Đăng xuất (' + esc(user.username) + ')</button>';
    }
  }

  // ---------------- Ô tài khoản: ảnh, tên, quyền + menu thả xuống ----------------
  var ROLE_NAME = { ADMIN: 'Quản trị viên', LEADER: 'Leader', MEMBER: 'Thành viên' };
  function accountMenuHtml(u, where) {
    var admin = where === 'admin', prefix = /\/admin\//.test(location.pathname) ? '../' : '';
    var staff = u.role === 'ADMIN' || u.role === 'LEADER';
    var item = function (attrs, icon, label, extra) {
      return '<li role="none"><' + (attrs.indexOf('href=') === 0 ? 'a ' : 'button type="button" ') + attrs + ' role="menuitem" class="w-full flex items-center gap-gutter-sm px-gutter-md py-2.5 text-left font-label text-label-md text-light-on-surface hover:bg-light-surface-container-low">' +
        '<span class="material-symbols-outlined text-[20px] text-light-on-surface-variant" aria-hidden="true">' + icon + '</span><span class="flex-1">' + label + '</span>' + (extra || '') +
        '</' + (attrs.indexOf('href=') === 0 ? 'a' : 'button') + '></li>';
    };
    var items = (u.emailVerified === false ? item('data-acc="verify"', 'mark_email_unread', 'Xác thực email', '<span class="w-2 h-2 rounded-full bg-light-primary" aria-label="chưa xác thực"></span>') : '') +
      item('data-acc="profile"', 'manage_accounts', 'Thông tin tài khoản') + item('data-acc="password"', 'key', u.passwordRandom ? 'Đặt mật khẩu' : 'Đổi mật khẩu') + item('data-acc="2fa"', 'shield_lock', 'Xác thực 2 lớp') +
      item('data-acc="google"', 'account_circle', u.googleLinked ? 'Tài khoản Google (đã gắn)' : 'Gắn tài khoản Google') +
      (staff ? item('data-acc="intro"', 'badge', 'Hồ sơ trên trang Giới thiệu') : '') +
      item('href="' + (admin ? '' : prefix) + 'thong-bao.html"', 'notifications', 'Thông báo') + item('href="' + (admin ? '' : prefix) + 'lich.html"', 'calendar_month', 'Lịch chung') + item('href="' + (admin ? '' : prefix) + 'thong-bao.html#cai-dat"', 'tune', 'Cài đặt thông báo');
    items += item('href="' + (admin ? '' : prefix) + 'ke-hoach.html"', 'event_note', 'Kế hoạch của tôi (AI Planner)');
    items += item('href="' + (admin ? '' : prefix) + 'thong-ke.html"', 'monitoring', 'Thống kê của tôi') + item('href="' + (admin ? '' : prefix) + 'diem-thuong.html"', 'redeem', 'Điểm thưởng & đổi quà');
    if (!isStandalone()) items += item('data-install-app', 'install_mobile', 'Cài ứng dụng lên máy');
    if (!admin) items += item('href="' + prefix + 'tai-khoan.html"', 'person', 'Tài khoản của tôi');
    if (!admin && staff) items += item('href="' + prefix + 'admin/index.html"', 'dashboard', 'Trang quản trị');
    if (admin) items += item('href="../index.html" target="_blank" rel="noopener"', 'public', 'Xem trang công khai', '<span class="material-symbols-outlined text-[16px] text-light-outline" aria-hidden="true">open_in_new</span>');
    items += '<li role="none" class="border-t border-light-outline-variant">' + '</li>' + item('data-logout', 'logout', 'Đăng xuất');
    return '<div class="relative" data-acc-wrap><button type="button" data-acc-toggle aria-haspopup="menu" aria-expanded="false" ' +
      'class="flex items-center gap-gutter-sm pl-1 pr-gutter-sm py-1 rounded-md border border-light-outline-variant bg-light-surface-container-lowest hover:bg-light-surface-container-low max-w-[16rem]">' +
      avatar(u.avatarUrl, u.fullName, 'w-9 h-9 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<span class="hidden sm:flex flex-col items-start min-w-0 leading-tight"><span data-acc-name data-no-i18n class="font-label text-label-md text-light-on-surface truncate max-w-[9rem]">' + esc(u.fullName) + '</span>' +
      '<span class="font-label text-label-sm text-light-primary">' + (ROLE_NAME[u.role] || '') + '</span></span>' +
      '<span class="material-symbols-outlined text-[20px] text-light-on-surface-variant" aria-hidden="true">expand_more</span></button>' +
      '<div data-acc-panel hidden class="absolute right-0 top-full mt-2 z-50 w-72 max-w-[calc(100vw-2rem)] rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg overflow-hidden">' +
      '<div class="px-gutter-md py-gutter-md border-b border-light-outline-variant flex items-center gap-gutter-sm">' + avatar(u.avatarUrl, u.fullName, 'w-11 h-11 rounded-full object-cover border border-light-outline-variant shrink-0') +
      '<div class="flex flex-col min-w-0"><span data-no-i18n class="font-title text-title-md text-light-on-surface truncate">' + esc(u.fullName) + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant truncate">@' + esc(u.username) + ' · ' + (ROLE_NAME[u.role] || '') + '</span></div></div>' +
      '<ul role="menu" class="py-1">' + items + '</ul></div></div>';
  }

  function profileModal() {
    return api.get('/api/auth/me').then(function (d) {
      var u = d.user;
      modal({
        title: 'Thông tin tài khoản', submitLabel: 'Lưu thay đổi',
        description: 'Tên đăng nhập: @' + u.username + ' (không đổi được). Thông tin này hiện ở thanh tài khoản, bình luận, chat.' + (u.emailVerified === false ? ' Email chưa xác thực.' : '') + ' Đổi email thì cần xác thực lại.',
        fields: [
          { name: 'avatarUrl', label: 'Ảnh đại diện', type: 'image', value: u.avatarUrl || '', purpose: 'AVATAR' },
          { name: 'fullName', label: 'Họ và tên', value: u.fullName, required: true },
          { name: 'email', label: 'Email', type: 'email', value: u.email || '' },
          { name: 'school', label: 'Trường', type: 'school', value: u.school || '' },
          { name: 'major', label: 'Ngành học', value: u.major || '' }
        ],
        onSubmit: function (v) {
          if (!v.fullName || v.fullName.trim().length < 2) return Promise.reject(new Error('Họ và tên cần ít nhất 2 ký tự'));
          return api.put('/api/auth/me', v).then(function (r) {
            Auth.updateUser(r.user);
            toast('Đã lưu thông tin tài khoản');
            refreshAccountUi(r.user);
          });
        }
      });
    }, function (e) { toast(e.message, 'error'); });
  }

  function passwordModal() {
    var first = !!(Auth.user() && Auth.user().passwordRandom);
    modal({
      title: first ? 'Đặt mật khẩu' : 'Đổi mật khẩu', submitLabel: first ? 'Đặt mật khẩu' : 'Đổi mật khẩu',
      description: (first ? 'Tài khoản của bạn tạo bằng Google. Đặt mật khẩu để đăng nhập được cả bằng tên đăng nhập @' + Auth.user().username + '. ' : '') +
        'Ít nhất 8 ký tự, có cả chữ và số. Các thiết bị khác đang đăng nhập sẽ bị đăng xuất.',
      fields: (first ? [] : [{ name: 'currentPassword', label: 'Mật khẩu hiện tại', type: 'password', required: true }]).concat([
        { name: 'newPassword', label: 'Mật khẩu mới', type: 'password', required: true },
        { name: 'confirm', label: 'Nhập lại mật khẩu mới', type: 'password', required: true }
      ]),
      onSubmit: function (v) {
        if (v.newPassword !== v.confirm) return Promise.reject(new Error('Hai mật khẩu mới chưa khớp'));
        return api.post('/api/auth/change-password', { currentPassword: v.currentPassword || '', newPassword: v.newPassword }).then(function () {
          toast(first ? 'Đã đặt mật khẩu' : 'Đã đổi mật khẩu');
          if (first) api.get('/api/auth/me').then(function (d) { Auth.updateUser(d.user); });
        });
      }
    });
  }

  /** Xác thực 2 lớp: xem trạng thái, bật (quét mã QR), tắt. */
  function loadQrLib() {
    if (window.QRCode) return Promise.resolve();
    return new Promise(function (res, rej) {
      var s = document.createElement('script');
      s.src = 'https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js';
      s.onload = res; s.onerror = function () { rej(new Error('Không tải được mã QR, hãy nhập mã thủ công')); };
      document.head.appendChild(s);
    });
  }
  function twoFactorModal() {
    return api.get('/api/auth/2fa').then(function (st) {
      if (st.enabled) {
        return modal({ title: 'Xác thực 2 lớp đang bật', submitLabel: 'Tắt xác thực 2 lớp',
          description: 'Còn ' + st.backupLeft + ' mã dự phòng. Muốn đổi điện thoại: tắt rồi bật lại. Cần mật khẩu và mã hiện tại để tắt.',
          fields: [{ name: 'password', label: 'Mật khẩu', type: 'password', required: true }, { name: 'code', label: 'Mã 6 số hoặc mã dự phòng', required: true }],
          onSubmit: function (v) { return api.post('/api/auth/2fa/disable', v).then(function () { toast('Đã tắt xác thực 2 lớp'); }); } });
      }
      return api.post('/api/auth/2fa/setup', {}).then(function (s) {
        var m = modal({ title: 'Bật xác thực 2 lớp', submitLabel: 'Bật',
          description: 'Bước 1: cài Google Authenticator (hoặc Microsoft Authenticator). Bước 2: quét mã QR. Bước 3: nhập mã 6 số ứng dụng hiện ra.',
          html: '<div class="flex flex-col sm:flex-row items-center gap-gutter-md"><div id="qr-box" class="p-2 rounded bg-white border border-light-outline-variant" style="width:176px;height:176px" aria-label="Mã QR để quét"></div>' +
            '<div class="flex flex-col gap-1 min-w-0"><span class="font-label text-label-sm text-light-on-surface-variant">Không quét được? Nhập mã này vào ứng dụng:</span><code data-no-i18n class="font-mono text-mono-sm break-all select-all">' + esc(s.secret.replace(/(.{4})/g, '$1 ').trim()) + '</code></div></div>',
          fields: [{ name: 'code', label: 'Mã 6 số trong ứng dụng', required: true }],
          onSubmit: function (v) {
            return api.post('/api/auth/2fa/enable', v).then(function (r) {
              showSecret('Đã bật xác thực 2 lớp', 'Lưu 8 mã dự phòng này ở nơi an toàn. Mỗi mã dùng được 1 lần khi mất điện thoại:', r.backupCodes.join('\n'), 'Mã sẽ không hiện lại.');
            });
          } });
        loadQrLib().then(function () {
          var box = m.el.querySelector('#qr-box'); if (box) new QRCode(box, { text: s.otpauth, width: 160, height: 160, correctLevel: QRCode.CorrectLevel.M });
        }, function (e) { var box = m.el.querySelector('#qr-box'); if (box) box.outerHTML = '<p class="font-body text-body-sm text-light-primary">' + esc(e.message) + '</p>'; });
        var inp = m.el.querySelector('input[name=code]'); if (inp) { inp.setAttribute('inputmode', 'numeric'); inp.setAttribute('autocomplete', 'one-time-code'); }
      });
    }, function (e) { toast(e.message, 'error'); });
  }

  /** Cập nhật mọi chỗ hiện tên/ảnh sau khi đổi thông tin. */
  function refreshAccountUi(u) {
    document.querySelectorAll('[data-acc-wrap]').forEach(function (w) {
      var where = w.closest('[data-account-menu]') ? 'admin' : 'public';
      w.outerHTML = accountMenuHtml(u, where);
    });
    document.querySelectorAll('[data-me="name"]').forEach(function (el) { el.textContent = u.fullName; });
  }

  function mountAccountMenu(u) {
    document.querySelectorAll('[data-account-menu]').forEach(function (slot) {
      slot.className = 'shrink-0 flex items-center gap-gutter-sm';
      slot.innerHTML = '<span class="hidden md:flex">' + toolsHtml() + '</span><span class="hidden lg:block">' + bellHtml('admin') + '</span>' + accountMenuHtml(u, slot.getAttribute('data-account-menu'));
    });
  }

  document.addEventListener('click', function (e) {
    var t = e.target.closest('[data-acc-toggle]');
    if (t) {
      var panel = t.parentNode.querySelector('[data-acc-panel]'), open = panel.hidden;
      document.querySelectorAll('[data-acc-panel]').forEach(function (p) { p.hidden = true; });
      document.querySelectorAll('[data-acc-toggle]').forEach(function (b) { b.setAttribute('aria-expanded', 'false'); });
      panel.hidden = !open; t.setAttribute('aria-expanded', String(open));
      return;
    }
    var a = e.target.closest('[data-acc]');
    if (a) {
      document.querySelectorAll('[data-acc-panel]').forEach(function (p) { p.hidden = true; });
      var k = a.getAttribute('data-acc'); if (k === 'profile') profileModal(); else if (k === '2fa') twoFactorModal(); else if (k === 'verify') verifyEmailModal(); else if (k === 'google') googleModal(); else if (k === 'intro') introProfileModal(); else passwordModal();
      return;
    }
    if (!e.target.closest('[data-acc-panel]')) document.querySelectorAll('[data-acc-panel]').forEach(function (p) { p.hidden = true; });
  });
  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') document.querySelectorAll('[data-acc-panel]').forEach(function (p) { p.hidden = true; }); });

  // Đăng xuất ở thẻ khác -> thẻ này cũng thoát; trang lấy lại từ bộ nhớ đệm (nút Quay lại) phải kiểm tra lại phiên
  window.addEventListener('storage', function (e) {
    if (e.key && /token/i.test(e.key) && !Auth.token()) {
      if (/\/admin\/|tai-khoan\.html|chat\.html/.test(location.pathname)) location.replace((/\/admin\//.test(location.pathname) ? '../' : '') + 'dang-nhap.html');
      else location.reload();
    }
  });
  window.addEventListener('pageshow', function (e) {
    if (e.persisted && /\/admin\/|tai-khoan\.html|chat\.html/.test(location.pathname) && !Auth.token()) {
      location.replace((/\/admin\//.test(location.pathname) ? '../' : '') + 'dang-nhap.html');
    }
  });

  // ---------------- Chuông thông báo ----------------
  var NOTI_ICON = { MENTION: 'alternate_email', COMMENT: 'chat_bubble', LIKE: 'thumb_up', REPLY: 'reply', DM: 'mail', SOLVED: 'verified', TASK: 'task_alt',
    TASK_DUE: 'alarm', ANNOUNCE: 'campaign', GROUP: 'groups', ATTENDANCE: 'how_to_reg', POLL: 'ballot', AI_ANSWER: 'smart_toy', AI_DIGEST: 'smart_toy',
    POST_APPROVED: 'check_circle', POST_REVISION: 'edit_note', POST_HIDDEN: 'visibility_off', PROFILE: 'badge', MESSAGE: 'forum', REPORT: 'summarize',
    DOC: 'description', MOD: 'gavel', EVENT: 'event', SYSTEM: 'settings', SECURITY: 'shield_lock' };
  var NOTI_CAT_LABEL = { MENTION: 'Nhắc tên', COMMENT: 'Bình luận', FOLLOW: 'Theo dõi', MOD: 'Kiểm duyệt', REVIEW: 'Kết quả duyệt', TASK: 'Việc', MSG: 'Tin nhắn',
    EVENT: 'Sự kiện', JOB: 'Việc làm', REPORT: 'Báo cáo', AI: 'AI', SYSTEM: 'Hệ thống', SECURITY: 'Bảo mật' };
  var inAdminPage = /\/admin\//.test(location.pathname);
  // Trong trang quản trị: liên kết quản trị/cộng đồng mở ngay trong quản trị, trang công khai mở ở thẻ mới
  function notiHref(link) {
    if (!link) return '';
    if (!inAdminPage) return link;
    if (/^admin\//.test(link)) return link.slice(6);
    if (/^(cong-dong|chat|thu-vien|ho-so|thong-bao|lich|mentor|thu-thach|khoa-hoc|y-tuong|nhom-hoc|viec-lam)\.html/.test(link)) return link;
    return '../' + link;
  }
  function notiTarget(link) { return inAdminPage && link && !/^admin\/|^(cong-dong|chat|thu-vien|ho-so|thong-bao|lich|mentor|thu-thach|khoa-hoc|y-tuong|nhom-hoc|viec-lam)\.html/.test(link) ? ' target="_blank" rel="noopener"' : ''; }
  function notiPage() { return 'thong-bao.html'; }
  function notiItemHtml(n, compact) {
    var href = notiHref(n.link);
    var unread = !n.readAt;
    var tag = href ? 'a href="' + esc(href) + '"' + notiTarget(n.link) : 'div';
    return '<li class="flex items-start gap-gutter-sm px-gutter-md py-gutter-sm border-b border-light-outline-variant ' + (unread ? 'bg-light-surface-container-low' : '') + '" data-noti-row="' + n.id + '">' +
      '<span class="material-symbols-outlined text-[20px] text-light-primary shrink-0 mt-0.5" aria-hidden="true">' + (NOTI_ICON[n.type] || 'notifications') + '</span>' +
      '<' + tag + ' data-noti="' + n.id + '" class="flex flex-col min-w-0 flex-1 ' + (href ? 'hover:underline-offset-2 group' : '') + '">' +
      '<span class="font-label text-label-md text-light-on-surface group-hover:underline">' + esc(n.title) + '</span>' +
      (n.body ? '<span class="font-body text-body-sm text-light-on-surface-variant ' + (compact ? 'line-clamp-2 ' : '') + 'break-words">' + esc(n.body) + '</span>' : '') +
      '<span class="font-label text-label-sm text-light-outline">' + esc(fmtRelative(n.createdAt)) + ' · ' + esc(NOTI_CAT_LABEL[n.category] || 'Khác') + '</span>' +
      '</' + (href ? 'a' : 'div') + '>' +
      (unread ? '<button type="button" data-noti-mark="' + n.id + '" title="Đánh dấu đã đọc" aria-label="Đánh dấu đã đọc: ' + esc(n.title) + '" class="shrink-0 w-8 h-8 inline-flex items-center justify-center rounded hover:bg-light-surface-container"><span class="w-2.5 h-2.5 rounded-full bg-light-primary" aria-hidden="true"></span></button>' : '') +
      '</li>';
  }
  function bellHtml(where) {
    var tab = function (k, l) { return '<button type="button" data-bell-tab="' + k + '" aria-pressed="' + (k === 'all') + '" class="h-8 px-3 rounded-full border font-label text-label-sm ' +
      (k === 'all' ? 'bg-light-primary text-light-on-primary border-light-primary' : 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low') + '">' + l + '</button>'; };
    return '<div class="relative" data-bell-wrap="' + where + '"><button type="button" data-bell aria-haspopup="true" aria-expanded="false" aria-label="Thông báo" ' +
      'class="relative inline-flex items-center justify-center w-11 h-11 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low">' +
      '<span class="material-symbols-outlined text-[22px]" aria-hidden="true">notifications</span>' +
      '<span data-bell-count hidden class="absolute -top-1.5 -right-1.5 min-w-[20px] h-5 px-1 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm inline-flex items-center justify-center"></span></button>' +
      '<div data-bell-panel hidden role="dialog" aria-label="Thông báo" class="absolute right-0 top-full mt-2 z-50 w-[26rem] max-w-[calc(100vw-2rem)] rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg flex flex-col">' +
      '<div class="flex items-center justify-between gap-gutter-sm px-gutter-md py-gutter-sm border-b border-light-outline-variant"><span class="font-title text-title-md text-light-on-surface">Thông báo</span>' +
      '<span class="flex items-center gap-2"><button type="button" data-bell-readall class="font-label text-label-sm text-light-secondary hover:underline">Đánh dấu tất cả đã đọc</button>' +
      '<a href="' + notiPage() + '#cai-dat" title="Cài đặt thông báo" aria-label="Cài đặt thông báo" class="w-8 h-8 inline-flex items-center justify-center rounded hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">settings</span></a></span></div>' +
      '<div class="flex gap-2 px-gutter-md py-2" role="group" aria-label="Lọc nhanh">' + tab('all', 'Tất cả') + tab('unread', 'Chưa đọc') + tab('mention', 'Nhắc tên') + '</div>' +
      '<ul data-bell-list class="max-h-[60vh] overflow-y-auto border-t border-light-outline-variant"></ul>' +
      '<a href="' + notiPage() + '" class="block text-center px-gutter-md py-gutter-sm font-label text-label-md text-light-primary hover:bg-light-surface-container-low">Xem tất cả thông báo</a></div></div>';
  }
  var baseTitle = document.title, lastNotiId = null, notiPrefs = null, unreadNow = 0;
  function setBellCount(n) {
    unreadNow = n;
    document.querySelectorAll('[data-bell-count]').forEach(function (el) { el.hidden = !n; el.textContent = n > 99 ? '99+' : n; });
    document.querySelectorAll('[data-bell]').forEach(function (b) { b.setAttribute('aria-label', n ? 'Thông báo, ' + n + ' chưa đọc' : 'Thông báo'); });
    document.title = (n ? '(' + (n > 99 ? '99+' : n) + ') ' : '') + baseTitle;
    document.dispatchEvent(new CustomEvent('mmc:noti-count', { detail: n }));
  }
  function ding() {
    try {
      var AC = window.AudioContext || window.webkitAudioContext; if (!AC) return;
      var ctx = ding.ctx || (ding.ctx = new AC()), t = ctx.currentTime;
      [880, 1320].forEach(function (f, i) {
        var o = ctx.createOscillator(), g = ctx.createGain();
        o.type = 'sine'; o.frequency.value = f; o.connect(g); g.connect(ctx.destination);
        g.gain.setValueAtTime(0.0001, t + i * 0.12); g.gain.exponentialRampToValueAtTime(0.12, t + i * 0.12 + 0.02); g.gain.exponentialRampToValueAtTime(0.0001, t + i * 0.12 + 0.25);
        o.start(t + i * 0.12); o.stop(t + i * 0.12 + 0.3);
      });
    } catch (e) { /* trình duyệt chặn âm thanh khi chưa có thao tác */ }
  }
  function soundOn(cat) {
    if (!notiPrefs) return cat === 'SECURITY';
    var a = notiPrefs.prefs && notiPrefs.prefs[cat];
    if (cat === 'SECURITY') return true;
    if (!a || !a[2]) return false;
    var f = notiPrefs.quietFrom, t = notiPrefs.quietTo;
    if (f && t) {
      var d = new Date(), m = d.getHours() * 60 + d.getMinutes(), fm = +f.slice(0, 2) * 60 + +f.slice(3), tm = +t.slice(0, 2) * 60 + +t.slice(3);
      if (fm < tm ? m >= fm && m < tm : m >= fm || m < tm) return false;
    }
    return true;
  }
  function pollBell() {
    if (!Auth.token() || document.hidden) return;
    api.get('/api/notifications/count', { redirectOn401: false }).then(function (d) {
      setBellCount(d.unread);
      var l = d.latest;
      if (l && lastNotiId !== null && l.id > lastNotiId && soundOn(l.category)) ding();
      if (l && (lastNotiId === null || l.id > lastNotiId)) {
        if (lastNotiId !== null) document.dispatchEvent(new CustomEvent('mmc:noti-new', { detail: l }));
        lastNotiId = l.id;
      } else if (lastNotiId === null) lastNotiId = 0;
    }, function () {});
  }
  function loadNotiPrefs() {
    api.cached('/api/notifications/prefs', 300000, { redirectOn401: false }).then(function (d) { notiPrefs = d.settings; }, function () {});
  }
  function fillBell(wrap) {
    var list = wrap.querySelector('[data-bell-list]');
    var f = wrap.getAttribute('data-filter') || 'all';
    list.innerHTML = '<li class="px-gutter-md py-gutter-md font-body text-body-sm text-light-on-surface-variant">Đang tải…</li>';
    api.get('/api/notifications?limit=12&filter=' + f).then(function (d) {
      setBellCount(d.unread);
      list.innerHTML = d.notifications.length ? d.notifications.map(function (n) { return notiItemHtml(n, true); }).join('')
        : '<li class="px-gutter-md py-gutter-lg font-body text-body-sm text-light-on-surface-variant text-center">' + (f === 'unread' ? 'Bạn đã đọc hết thông báo.' : f === 'mention' ? 'Chưa ai nhắc đến bạn.' : 'Chưa có thông báo nào.') + '</li>';
    }, function (e) { list.innerHTML = '<li class="px-gutter-md py-gutter-md font-body text-body-sm text-light-primary">' + esc(e.message) + '</li>'; });
  }
  function openBell(btn) {
    var wrap = btn.closest('[data-bell-wrap]'), panel = wrap.querySelector('[data-bell-panel]');
    var open = panel.hidden;
    document.querySelectorAll('[data-bell-panel]').forEach(function (p) { p.hidden = true; });
    document.querySelectorAll('[data-bell]').forEach(function (b) { b.setAttribute('aria-expanded', 'false'); });
    if (!open) return;
    panel.hidden = false; btn.setAttribute('aria-expanded', 'true');
    fillBell(wrap);
  }
  function markRead(id) {
    return api.post('/api/notifications/read', id ? { id: id } : {}).then(function (d) {
      setBellCount(d.unread);
      document.querySelectorAll(id ? '[data-noti-row="' + id + '"]' : '[data-noti-row]').forEach(function (row) {
        row.classList.remove('bg-light-surface-container-low');
        var m = row.querySelector('[data-noti-mark]'); if (m) m.remove();
      });
      document.dispatchEvent(new CustomEvent('mmc:noti-read', { detail: id || 'all' }));
      return d;
    });
  }
  function initBell() {
    if (!Auth.token()) return;
    // Điện thoại: thêm chuông cạnh nút mở menu
    var toggle = document.getElementById('mobile-menu-toggle');
    if (toggle && !document.querySelector('[data-bell-wrap="mob"]')) {
      var w = document.createElement('div');
      w.className = 'lg:hidden ml-auto';
      w.innerHTML = bellHtml('mob');
      toggle.parentNode.insertBefore(w, toggle);
      var pnl = w.querySelector('[data-bell-panel]'); if (pnl) pnl.classList.add('fixed', 'left-4', 'right-4', 'top-16', 'w-auto');
    }
    loadNotiPrefs();
    pollBell();
    setInterval(function () { if (!live.connected) pollBell(); }, 30000);
    document.addEventListener('mmc:live-noti', pollBell);
    startLive();
    document.addEventListener('visibilitychange', pollBell);
    document.addEventListener('mmc:noti-prefs', function (e) { notiPrefs = e.detail; });
    document.addEventListener('click', function (e) {
      var b = e.target.closest('[data-bell]');
      if (b) { e.preventDefault(); openBell(b); return; }
      var tb = e.target.closest('[data-bell-tab]');
      if (tb) {
        var wrap = tb.closest('[data-bell-wrap]');
        wrap.setAttribute('data-filter', tb.getAttribute('data-bell-tab'));
        wrap.querySelectorAll('[data-bell-tab]').forEach(function (x) {
          var on = x === tb; x.setAttribute('aria-pressed', on);
          x.className = 'h-8 px-3 rounded-full border font-label text-label-sm ' + (on ? 'bg-light-primary text-light-on-primary border-light-primary' : 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low');
        });
        fillBell(wrap);
        return;
      }
      if (e.target.closest('[data-bell-readall]')) { markRead(null); return; }
      var mk = e.target.closest('[data-noti-mark]');
      if (mk) { e.preventDefault(); markRead(Number(mk.getAttribute('data-noti-mark'))); return; }
      var n = e.target.closest('[data-noti]');
      if (n) { if (n.closest('[data-noti-row]').querySelector('[data-noti-mark]')) markRead(Number(n.getAttribute('data-noti'))); return; }
      if (!e.target.closest('[data-bell-panel]')) document.querySelectorAll('[data-bell-panel]').forEach(function (p) { p.hidden = true; });
    });
    document.addEventListener('keydown', function (e) { if (e.key === 'Escape') document.querySelectorAll('[data-bell-panel]').forEach(function (p) { p.hidden = true; }); });
  }

  // ---------------- Công cụ trên thanh đầu trang: Tìm nhanh (Ctrl+K), Ngôn ngữ, Chế độ tối ----------------
  var ICON_BTN = 'inline-flex items-center justify-center w-11 h-11 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low';
  var LANG_LIST = [['vi', 'Tiếng Việt'], ['en', 'English'], ['zh', '中文'], ['ja', '日本語'], ['ko', '한국어'], ['fr', 'Français']];
  function curLang() { try { return localStorage.getItem('mmc_lang') || 'vi'; } catch (e) { return 'vi'; } }
  function isDark() { return document.documentElement.classList.contains('dark'); }
  function toolsHtml() {
    var cl = curLang();
    return '<div data-tools class="flex items-center gap-1.5">' +
      '<button type="button" data-search-open class="' + ICON_BTN + '" title="Tìm nhanh (Ctrl+K)" aria-label="Tìm nhanh"><span class="material-symbols-outlined text-[22px]" aria-hidden="true">search</span></button>' +
      '<div class="relative" data-lang-wrap><button type="button" data-lang-toggle aria-haspopup="menu" aria-expanded="false" aria-label="Ngôn ngữ" title="Ngôn ngữ" class="' + ICON_BTN + ' w-auto px-2 gap-1">' +
      '<span class="material-symbols-outlined text-[20px]" aria-hidden="true">translate</span><span data-no-i18n class="font-label text-label-sm uppercase">' + esc(cl) + '</span></button>' +
      '<ul data-lang-panel hidden role="menu" class="absolute right-0 top-full mt-2 z-50 w-44 rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg py-1" data-no-i18n>' +
      LANG_LIST.map(function (l) {
        return '<li role="none"><button type="button" role="menuitemradio" aria-checked="' + (l[0] === cl) + '" data-lang="' + l[0] + '" class="w-full flex items-center justify-between px-gutter-md py-2 text-left font-label text-label-md text-light-on-surface hover:bg-light-surface-container-low">' +
          esc(l[1]) + (l[0] === cl ? '<span class="material-symbols-outlined text-[18px] text-light-primary" aria-hidden="true">check</span>' : '') + '</button></li>';
      }).join('') + '</ul></div>' +
      '<button type="button" data-theme-toggle class="' + ICON_BTN + '" aria-pressed="' + isDark() + '" title="' + (isDark() ? 'Chế độ sáng' : 'Chế độ tối') + '" aria-label="' + (isDark() ? 'Chế độ sáng' : 'Chế độ tối') + '">' +
      '<span class="material-symbols-outlined text-[22px]" aria-hidden="true">' + (isDark() ? 'light_mode' : 'dark_mode') + '</span></button></div>';
  }
  function mountTools() {
    var desk = document.querySelector('[data-auth-slot="desktop"]');
    if (desk && !document.querySelector('[data-tools="desk"]')) {
      var w = document.createElement('div');
      w.className = 'hidden lg:flex items-center';
      w.innerHTML = toolsHtml(); w.firstChild.setAttribute('data-tools', 'desk');
      desk.parentNode.insertBefore(w, desk);
    }
    var mob = document.querySelector('[data-auth-slot="mobile"]');
    if (mob && !document.querySelector('[data-tools="mob"]')) {
      var m = document.createElement('div');
      m.className = 'flex items-center gap-2 pb-gutter-sm';
      m.innerHTML = toolsHtml(); m.firstChild.setAttribute('data-tools', 'mob');
      mob.parentNode.insertBefore(m, mob);
    }
  }
  function setTheme(dark) {
    document.documentElement.classList.toggle('dark', dark);
    try { localStorage.setItem('mmc_theme', dark ? 'dark' : 'light'); } catch (e) {}
    document.querySelectorAll('[data-theme-toggle]').forEach(function (b) {
      b.setAttribute('aria-pressed', dark);
      var l = dark ? 'Chế độ sáng' : 'Chế độ tối';
      b.setAttribute('title', l); b.setAttribute('aria-label', l);
      b.querySelector('.material-symbols-outlined').textContent = dark ? 'light_mode' : 'dark_mode';
    });
  }
  function setLang(code) {
    if (window.MMC && MMC.i18n) MMC.i18n.set(code); else { try { localStorage.setItem('mmc_lang', code); } catch (e) {} location.reload(); return; }
    document.querySelectorAll('[data-lang-wrap]').forEach(function (w) {
      var tmp = document.createElement('div'); tmp.innerHTML = toolsHtml();
      w.outerHTML = tmp.querySelector('[data-lang-wrap]').outerHTML;
    });
  }

  // Tìm nhanh
  var searchBox = null, searchItems = [], searchSel = 0, searchTimer = null, searchSeq = 0;
  function searchLink(link) { return notiHref(link) || '#'; }
  function localPages(q) {
    var seen = {}, out = [];
    document.querySelectorAll('aside nav a[href$=".html"], header nav a[href$=".html"], [data-nav-group] a[href$=".html"]').forEach(function (a) {
      if (a.hidden || a.closest('[hidden]')) return;
      var t = (a.textContent || '').replace(/\s+/g, ' ').trim(), h = a.getAttribute('href');
      if (!t || seen[h]) return;
      if (norm(t).indexOf(norm(q)) >= 0) { seen[h] = 1; out.push({ group: 'Trang', title: t, sub: '', href: h, kind: 'PAGE' }); }
    });
    [['Lịch chung', 'lich.html'], ['Thông báo', 'thong-bao.html'], ['Bảng tin cộng đồng', 'cong-dong.html'], ['Chat tổng', 'chat.html'], ['Thư viện tài liệu', 'thu-vien.html'],
      ['Mentor 1-1', 'mentor.html'], ['Thử thách', 'thu-thach.html'], ['Khóa học mini', 'khoa-hoc.html'], ['Ứng tuyển vào cộng đồng', 'ung-tuyen.html']].forEach(function (p) {
      if (!seen[p[1]] && norm(p[0]).indexOf(norm(q)) >= 0 && Auth.token()) { seen[p[1]] = 1; out.push({ group: 'Trang', title: p[0], sub: '', href: p[1], kind: 'PAGE' }); }
    });
    return out.slice(0, 8);
  }
  function norm(s) { return String(s || '').toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd'); }
  var KIND_ICON = { PAGE: 'web', MEMBER: 'badge', PROJECT: 'workspaces', EVENT: 'event', ARTICLE: 'article', POST: 'dynamic_feed', DOC: 'description', USER: 'person', CANDIDATE: 'school', JOB: 'work', STUDY: 'groups', IDEA: 'lightbulb' };
  var searchHint = '';
  function renderSearch() {
    var list = searchBox.querySelector('[data-search-list]');
    if (!searchItems.length) {
      var q = searchBox.querySelector('input').value.trim();
      list.innerHTML = '<li class="px-gutter-md py-gutter-lg text-center font-body text-body-sm text-light-on-surface-variant">' + (q.length < 2 ? 'Gõ ít nhất 2 ký tự: tên thành viên, dự án, sự kiện, bài viết, tài liệu, trang quản trị…' : 'Không tìm thấy kết quả cho “' + esc(q) + '”.') + '</li>';
      return;
    }
    var last = null;
    list.innerHTML = (searchHint ? '<li role="presentation" class="px-gutter-md py-2 font-body text-body-sm text-light-secondary flex items-center gap-1"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">auto_awesome</span>' + esc(searchHint) + '</li>' : '') + searchItems.map(function (it, i) {
      var head = it.group !== last ? '<li role="presentation" class="px-gutter-md pt-gutter-sm pb-1 font-label text-label-sm uppercase tracking-wider text-light-on-surface-variant">' + esc(it.group) + '</li>' : '';
      last = it.group;
      return head + '<li role="option" id="srch-' + i + '" aria-selected="' + (i === searchSel) + '"><a href="' + esc(it.href) + '"' + (it.blank ? ' target="_blank" rel="noopener"' : '') + ' data-search-idx="' + i + '" class="flex items-center gap-gutter-sm px-gutter-md py-2 ' + (i === searchSel ? 'bg-light-surface-container' : 'hover:bg-light-surface-container-low') + '">' +
        '<span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">' + (KIND_ICON[it.kind] || 'search') + '</span>' +
        '<span class="flex flex-col min-w-0"><span class="font-label text-label-md text-light-on-surface truncate">' + esc(it.title) + '</span>' +
        (it.sub ? '<span class="font-body text-body-sm text-light-on-surface-variant truncate">' + esc(it.sub) + '</span>' : '') + '</span></a></li>';
    }).join('');
    searchBox.querySelector('input').setAttribute('aria-activedescendant', 'srch-' + searchSel);
    var cur = list.querySelector('[aria-selected="true"]'); if (cur && cur.scrollIntoView) cur.scrollIntoView({ block: 'nearest' });
  }
  // Tìm không dấu, sai dấu; câu hỏi dài (≥ 5 từ hoặc có "?") thì sau khi ngừng gõ ~1 giây nhờ AI hiểu ý (vd "dự án nào về AI năm 2026")
  var aiTimer = null;
  function isQuestion(q) { return /\?/.test(q) || q.split(/\s+/).length >= 5; }
  function runSearch(q, ai) {
    var seq = ++searchSeq;
    var local = q.length >= 1 ? localPages(q) : [];
    if (!ai) { searchItems = local; searchSel = 0; searchHint = ''; renderSearch(); }
    if (q.length < 2) return;
    api.get('/api/search?q=' + encodeURIComponent(q) + '&ai=' + (ai ? 1 : 0), { redirectOn401: false }).then(function (d) {
      if (seq !== searchSeq) return;
      searchItems = local.concat(d.results.map(function (r) { return { group: r.group, title: r.title, sub: r.sub, href: searchLink(r.link), kind: r.kind, blank: !!notiTarget(r.link) }; }));
      searchHint = d.understood || (d.relaxed ? 'Không có kết quả khớp hết các từ, đang hiện kết quả gần đúng' : '');
      searchSel = 0; renderSearch();
    }, function () {});
    clearTimeout(aiTimer);
    if (!ai && Auth.token() && isQuestion(q)) aiTimer = setTimeout(function () { if (searchBox.querySelector('input').value.trim() === q) runSearch(q, true); }, 1100);
  }
  function openSearch() {
    if (!searchBox) {
      searchBox = document.createElement('div');
      searchBox.className = 'mmc-overlay';
      searchBox.hidden = true;
      searchBox.innerHTML = '<div role="dialog" aria-modal="true" aria-label="Tìm nhanh" class="mmc-dialog w-full max-w-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg overflow-hidden">' +
        '<div class="flex items-center gap-gutter-sm px-gutter-md border-b border-light-outline-variant"><span class="material-symbols-outlined text-[22px] text-light-on-surface-variant" aria-hidden="true">search</span>' +
        '<label for="mmc-search-q" class="sr-only">Tìm nhanh</label><input id="mmc-search-q" type="search" role="combobox" aria-expanded="true" aria-controls="mmc-search-list" autocomplete="off" placeholder="Tìm thành viên, dự án, sự kiện, bài viết, tài liệu, trang…" class="flex-1 h-14 border-0 bg-transparent font-body text-body-lg text-light-on-surface focus:ring-0">' +
        '<kbd class="hidden sm:inline font-label text-label-sm text-light-on-surface-variant border border-light-outline-variant rounded px-1.5">Esc</kbd></div>' +
        '<ul id="mmc-search-list" role="listbox" data-search-list class="max-h-[60vh] overflow-y-auto py-1"></ul>' +
        '<div class="px-gutter-md py-2 border-t border-light-outline-variant font-label text-label-sm text-light-on-surface-variant">↑ ↓ để chọn · Enter để mở · Ctrl+K mở lại bất cứ lúc nào</div></div>';
      document.body.appendChild(searchBox);
      var inp = searchBox.querySelector('input');
      inp.addEventListener('input', function () { clearTimeout(searchTimer); var q = inp.value.trim(); searchTimer = setTimeout(function () { runSearch(q); }, 200); });
      inp.addEventListener('keydown', function (e) {
        if (e.key === 'ArrowDown') { e.preventDefault(); if (searchItems.length) { searchSel = (searchSel + 1) % searchItems.length; renderSearch(); } }
        else if (e.key === 'ArrowUp') { e.preventDefault(); if (searchItems.length) { searchSel = (searchSel - 1 + searchItems.length) % searchItems.length; renderSearch(); } }
        else if (e.key === 'Enter') { e.preventDefault(); var it = searchItems[searchSel]; if (it) { if (it.blank) window.open(it.href, '_blank', 'noopener'); else location.href = it.href; } }
      });
      searchBox.addEventListener('mousedown', function (e) { if (e.target === searchBox) closeSearch(); });
    }
    searchBox.hidden = false;
    document.body.style.overflow = 'hidden';
    var i = searchBox.querySelector('input'); i.value = ''; searchItems = []; renderSearch(); setTimeout(function () { i.focus(); }, 10);
  }
  function closeSearch() { if (searchBox) { searchBox.hidden = true; document.body.style.overflow = ''; } }

  document.addEventListener('keydown', function (e) {
    if ((e.ctrlKey || e.metaKey) && (e.key === 'k' || e.key === 'K')) { e.preventDefault(); openSearch(); return; }
    if (e.key === 'Escape') { closeSearch(); document.querySelectorAll('[data-lang-panel]').forEach(function (p) { p.hidden = true; }); }
  });
  document.addEventListener('click', function (e) {
    if (e.target.closest('[data-search-open]')) { openSearch(); return; }
    if (e.target.closest('[data-theme-toggle]')) { setTheme(!isDark()); return; }
    var lt = e.target.closest('[data-lang-toggle]');
    if (lt) {
      var p = lt.parentNode.querySelector('[data-lang-panel]'), open = p.hidden;
      document.querySelectorAll('[data-lang-panel]').forEach(function (x) { x.hidden = true; });
      p.hidden = !open; lt.setAttribute('aria-expanded', open);
      return;
    }
    var lb = e.target.closest('[data-lang]');
    if (lb) { setLang(lb.getAttribute('data-lang')); return; }
    if (!e.target.closest('[data-lang-wrap]')) document.querySelectorAll('[data-lang-panel]').forEach(function (x) { x.hidden = true; });
  });

  // ---------------- Nút chia sẻ (Facebook, Zalo qua sao chép, chia sẻ của điện thoại) ----------------
  function shareHtml(kind, slug) {
    var base = ((window.MMC_CONFIG && MMC_CONFIG.API_BASE) || location.origin);
    var shareUrl = base + '/share/' + kind + '/' + encodeURIComponent(slug);
    return '<div class="flex flex-wrap gap-gutter-xs" data-share="' + esc(shareUrl) + '">' +
      '<button type="button" data-share-native class="inline-flex items-center gap-1.5 h-10 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">share</span>Chia sẻ</button>' +
      '<a target="_blank" rel="noopener" href="https://www.facebook.com/sharer/sharer.php?u=' + encodeURIComponent(shareUrl) + '" class="inline-flex items-center gap-1.5 h-10 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">Facebook</a>' +
      '<button type="button" data-share-copy class="inline-flex items-center gap-1.5 h-10 px-gutter-sm rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">link</span>Sao chép liên kết (dán vào Zalo)</button></div>';
  }
  window.MMC = window.MMC || {}; MMC.shareHtml = shareHtml;
  document.addEventListener('click', function (e) {
    var w = e.target.closest('[data-share]'); if (!w) return;
    var url = w.getAttribute('data-share');
    if (e.target.closest('[data-share-copy]')) {
      (navigator.clipboard ? navigator.clipboard.writeText(url) : Promise.reject()).then(function () { toast('Đã sao chép liên kết, dán vào Zalo hoặc Messenger để chia sẻ'); }, function () { prompt('Sao chép liên kết:', url); });
    } else if (e.target.closest('[data-share-native]')) {
      if (navigator.share) navigator.share({ title: document.title, url: url }).catch(function () {});
      else (navigator.clipboard ? navigator.clipboard.writeText(url) : Promise.reject()).then(function () { toast('Đã sao chép liên kết'); }, function () {});
    }
  });


  // ---------------- Văn bản có @nhắc tên và đường dẫn ----------------
  function richText(text) {
    var prefix = '';   // trang quản trị có bản ho-so.html riêng nên giữ đường dẫn tương đối
    return esc(text)
      .replace(/(https?:\/\/[^\s<]+[^\s<.,;:!?)\]])/g, '<a href="$1" target="_blank" rel="noopener noreferrer nofollow" class="underline break-all">$1</a>')
      .replace(/(^|[^\w@\/])@([a-z0-9_.]{4,30})/gi, function (m, pre, u) {
        if (/^(tro-ly|troly)$/i.test(u)) return m;
        return pre + '<a href="' + prefix + 'ho-so.html?u=' + encodeURIComponent(u.toLowerCase()) + '" class="font-label text-light-secondary hover:underline">@' + u + '</a>';
      });
  }

  /** Markdown gọn cho câu trả lời của trợ lý: **đậm**, [chữ](liên kết), gạch đầu dòng, xuống dòng. Liên kết nội bộ tính từ gốc web. */
  function siteRoot() {
    var s = document.querySelector('script[src*="assets/js/common.js"]');
    return s ? s.src.replace(/assets\/js\/common\.js.*$/, '') : location.origin + '/';
  }
  function md(text) {
    var root = siteRoot();
    var link = function (label, url) {
      url = String(url).trim();
      if (/^javascript:/i.test(url)) return esc(label);
      var ext = /^https?:\/\//i.test(url);
      var href = ext ? url : /^mailto:/i.test(url) ? url : root + url.replace(/^\/+/, '');
      return '<a href="' + esc(href) + '"' + (ext ? ' target="_blank" rel="noopener noreferrer nofollow"' : '') + ' class="underline font-medium">' + label + '</a>';
    };
    var lines = String(text || '').replace(/\r/g, '').split('\n'), out = '', inList = false;
    lines.forEach(function (raw) {
      var line = esc(raw)
        .replace(/\[([^\]]{1,160})\]\(([^)\s]{1,400})\)/g, function (m, l, u) { return link(l, u.replace(/&amp;/g, '&')); })
        .replace(/(^|[\s(])(https?:\/\/[^\s<)]+[^\s<.,;:!?)])/g, function (m, pre, u) { return pre + link(u, u.replace(/&amp;/g, '&')); })
        .replace(/\*\*([^*]{1,200})\*\*/g, '<b>$1</b>');
      var li = /^\s*(?:[-*•]|\d+[.)])\s+(.*)$/.exec(line);
      if (li) { if (!inList) { out += '<ul class="list-disc pl-5 flex flex-col gap-0.5 my-1">'; inList = true; } out += '<li>' + li[1] + '</li>'; return; }
      if (inList) { out += '</ul>'; inList = false; }
      out += line.trim() === '' ? '<div class="h-2"></div>' : '<p>' + line + '</p>';
    });
    if (inList) out += '</ul>';
    return out;
  }

  /** Gợi ý tên khi gõ @ trong ô nhập (textarea/input). */
  function attachMention(input) {
    if (!input || input._mention || !Auth.token()) return;
    input._mention = true;
    var box = document.createElement('ul');
    box.className = 'absolute z-50 left-0 bottom-full mb-1 w-72 max-w-full rounded border border-light-outline-variant bg-light-surface-container-lowest shadow-lg';
    box.hidden = true;
    box.setAttribute('role', 'listbox');
    var host = input.parentNode;
    if (getComputedStyle(host).position === 'static') host.style.position = 'relative';
    host.appendChild(box);
    var timer = null, items = [], active = 0;
    function word() {
      var v = input.value.slice(0, input.selectionStart);
      var m = /(^|\s)@([a-z0-9_.]{1,30})$/i.exec(v);
      return m ? m[2] : null;
    }
    function render() {
      box.innerHTML = items.map(function (u, i) {
        return '<li role="option" aria-selected="' + (i === active) + '"><button type="button" data-pick="' + i + '" class="w-full flex items-center gap-gutter-sm px-gutter-sm py-1.5 text-left ' + (i === active ? 'bg-light-surface-container' : 'hover:bg-light-surface-container-low') + '">' +
          avatar(u.avatar, u.fullName, 'w-6 h-6 rounded-full object-cover') + '<span class="font-label text-label-md text-light-on-surface truncate">' + esc(u.fullName) + '</span><span class="font-label text-label-sm text-light-on-surface-variant">@' + esc(u.username) + '</span></button></li>';
      }).join('');
      box.hidden = !items.length;
    }
    function pick(i) {
      var u = items[i]; if (!u) return;
      var pos = input.selectionStart, before = input.value.slice(0, pos).replace(/@([a-z0-9_.]{1,30})$/i, '@' + u.username + ' ');
      input.value = before + input.value.slice(pos);
      input.setSelectionRange(before.length, before.length);
      items = []; render(); input.focus();
      input.dispatchEvent(new Event('input'));
    }
    input.addEventListener('input', function () {
      var w = word();
      clearTimeout(timer);
      if (!w) { items = []; render(); return; }
      timer = setTimeout(function () {
        api.get('/api/community/mention?q=' + encodeURIComponent(w)).then(function (d) { items = d.users; active = 0; render(); }, function () {});
      }, 200);
    });
    input.addEventListener('keydown', function (e) {
      if (box.hidden) return;
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') { e.preventDefault(); active = (active + (e.key === 'ArrowDown' ? 1 : items.length - 1)) % items.length; render(); }
      else if (e.key === 'Enter' || e.key === 'Tab') { e.preventDefault(); e.stopImmediatePropagation(); pick(active); }
      else if (e.key === 'Escape') { items = []; render(); }
    }, true);
    box.addEventListener('mousedown', function (e) { var b = e.target.closest('[data-pick]'); if (b) { e.preventDefault(); pick(Number(b.getAttribute('data-pick'))); } });
    input.addEventListener('blur', function () { setTimeout(function () { items = []; render(); }, 150); });
  }

  function initGlobalClicks() {
    document.addEventListener('click', function (e) {
      var lo = e.target.closest('[data-logout]');
      if (lo) { e.preventDefault(); logout(); return; }
      var h = e.target.closest('[data-href]');
      if (h) { location.href = h.getAttribute('data-href'); }
    });
  }

  /**
   * Ghi nhận lượt xem (như visits của HHT Tuyển sinh): mã người truy cập ngẫu nhiên lưu trên máy (không có thông tin cá nhân),
   * mã phiên theo tab, nguồn đến (Google, Facebook, Zalo…) và loại thiết bị do máy chủ suy ra.
   */
  function randomId(prefix) {
    var a = new Uint8Array(12);
    (window.crypto || window.msCrypto).getRandomValues(a);
    return prefix + Array.prototype.map.call(a, function (b) { return ('0' + b.toString(16)).slice(-2); }).join('');
  }
  function trackVisit() {
    if (window.top !== window) return;   // trang mở trong khung (Admin kiểm tra trợ năng & SEO) không tính lượt truy cập
    var page = document.body.getAttribute('data-page');
    if (!page || page.indexOf('admin') === 0) return;
    var visitorId = null, sessionId = null, isNew = false, seen = false;
    try {
      visitorId = window.localStorage.getItem('mmc_vid');
      if (!visitorId) { visitorId = randomId('v-'); isNew = true; window.localStorage.setItem('mmc_vid', visitorId); }
    } catch (e) { visitorId = randomId('v-'); }
    try {
      sessionId = window.sessionStorage.getItem('mmc_sid');
      if (!sessionId) { sessionId = randomId('s-'); window.sessionStorage.setItem('mmc_sid', sessionId); }
      var key = 'mmc_visit_' + page;
      seen = !!window.sessionStorage.getItem(key);
      window.sessionStorage.setItem(key, '1');
    } catch (e) { sessionId = sessionId || randomId('s-'); }
    if (seen) return; // mỗi trang chỉ đếm một lần trong một phiên
    var params = new URLSearchParams(location.search);
    api.post('/api/public/visit', {
      page: page, visitorId: visitorId, sessionId: sessionId, isNew: isNew,
      referrer: document.referrer && document.referrer.indexOf(location.origin) !== 0 ? document.referrer : '',
      utmSource: params.get('utm_source') || ''
    }, { auth: false }).catch(function () {});
  }

  var BANNER_STYLE = {
    INFO: { cls: 'bg-light-surface-container-high text-light-on-surface', icon: 'campaign' },
    WARN: { cls: 'bg-light-surface-variant text-light-on-surface', icon: 'event_busy' },
    URGENT: { cls: 'bg-light-primary text-light-on-primary', icon: 'priority_high' }
  };
  function siteBanner(b) {
    if (!b || !b.text) return;
    var key = 'mmc_banner_closed_' + b.text.length + '_' + b.text.slice(0, 20);
    try { if (window.sessionStorage.getItem(key) && b.level !== 'URGENT') return; } catch (e) { /* bỏ qua */ }
    var st = BANNER_STYLE[b.level] || BANNER_STYLE.INFO;
    var bar = document.createElement('div');
    bar.setAttribute('role', b.level === 'URGENT' ? 'alert' : 'status');
    bar.className = 'relative px-10 py-gutter-sm font-label text-label-md text-center border-b border-light-outline-variant ' + st.cls;
    var link = b.link ? safeUrl(b.link) : '';
    bar.innerHTML = '<span class="material-symbols-outlined text-[18px] align-middle mr-1" aria-hidden="true">' + st.icon + '</span>' + esc(b.text) +
      (link ? ' <a class="underline font-semibold ml-1" href="' + esc(link) + '">Xem chi tiết</a>' : '') +
      (b.level !== 'URGENT' ? '<button type="button" class="absolute right-2 top-1/2 -translate-y-1/2 p-1 rounded hover:opacity-70" aria-label="Đóng thông báo"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button>' : '');
    var close = bar.querySelector('button');
    if (close) close.addEventListener('click', function () {
      bar.remove();
      try { window.sessionStorage.setItem(key, '1'); } catch (e) { /* bỏ qua */ }
    });
    document.body.insertBefore(bar, document.body.firstChild);
  }

  function maintenanceBanner() {
    var page = document.body.getAttribute('data-page') || '';
    if (page.indexOf('admin') === 0) return;
    api.cached('/api/public/config', 120000, { auth: false }).then(function (cfg) {
      MMC.siteConfig = cfg;
      document.dispatchEvent(new CustomEvent('mmc:config', { detail: cfg }));
      siteBanner(cfg.banner);
      if (!cfg.maintenance || Auth.isStaff()) return;
      var bar = document.createElement('div');
      bar.className = 'px-gutter-md py-gutter-sm bg-light-surface-variant text-light-on-surface font-label text-label-md text-center border-b border-light-outline-variant';
      bar.textContent = 'Hệ thống đang bảo trì để nâng cấp máy chủ. Một số nội dung tạm thời chưa hiển thị.';
      document.body.insertBefore(bar, document.body.firstChild);
    }).catch(function () {});
  }

  function renderInto(el, html) {
    if (typeof el === 'string') el = document.getElementById(el);
    if (el) el.innerHTML = html;
    return el;
  }

  function errorBox(message, retry) {
    return '<div class="col-span-full p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col sm:flex-row sm:items-center justify-between gap-gutter-md">' +
      '<span class="font-body text-body-md text-light-on-surface-variant">' + esc(message) + '</span>' +
      (retry ? '<button type="button" data-retry class="' + BTN_SECONDARY + '">Thử lại</button>' : '') + '</div>';
  }

  function emptyBox(message) {
    return '<p class="col-span-full p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest text-center font-body text-body-md text-light-on-surface-variant">' + esc(message) + '</p>';
  }

  /** Tải dữ liệu và hiển thị lỗi kèm nút "Thử lại" nếu thất bại. */
  function load(container, fn) {
    var el = typeof container === 'string' ? document.getElementById(container) : container;
    function run() {
      return fn().catch(function (e) {
        if (!el) return;
        el.innerHTML = errorBox(e.message || 'Không tải được dữ liệu', true);
        var b = el.querySelector('[data-retry]');
        if (b) b.addEventListener('click', run);
      });
    }
    return run();
  }

  /**
   * Tải ảnh lên máy chủ: thu nhỏ còn tối đa maxSize px (JPEG) ngay trên trình duyệt để nhẹ, rồi gửi.
   * Trả về Promise<{url}>; url dạng /api/media/123 (dùng ui.mediaUrl để hiển thị).
   */
  var smartcropPromise = null;
  /** Thư viện smartcrop.js (MIT, tự lưu trong assets/js/vendor) để tự căn ảnh, chỉ tải khi cần. */
  function loadSmartcrop() {
    if (window.smartcrop) return Promise.resolve(window.smartcrop);
    if (smartcropPromise) return smartcropPromise;
    var me = document.querySelector('script[src*="assets/js/common.js"]');
    var base = me ? me.src.replace(/common\.js.*$/, '') : 'assets/js/';
    smartcropPromise = new Promise(function (res, rej) {
      var s = document.createElement('script');
      s.src = base + 'vendor/smartcrop.js';
      s.onload = function () { window.smartcrop ? res(window.smartcrop) : rej(new Error('smartcrop')); };
      s.onerror = rej;
      document.head.appendChild(s);
    });
    return smartcropPromise;
  }

  function uploadImage(file, purpose, maxSize) {
    maxSize = maxSize || 900;
    return new Promise(function (resolve, reject) {
      if (!file) return reject(new Error('Chưa chọn ảnh'));
      if (!/^image\/(jpeg|png|webp|gif)$/.test(file.type)) return reject(new Error('Chỉ nhận ảnh JPG, PNG, WebP hoặc GIF'));
      if (file.size > 15 * 1024 * 1024) return reject(new Error('Ảnh quá lớn (tối đa 15MB trước khi thu nhỏ)'));
      var reader = new FileReader();
      reader.onerror = function () { reject(new Error('Không đọc được ảnh')); };
      reader.onload = function () {
        if (file.type === 'image/gif') return resolve(reader.result);
        var img = new Image();
        img.onerror = function () { reject(new Error('Ảnh bị lỗi, hãy chọn ảnh khác')); };
        img.onload = function () {
          var draw = function (sx, sy, sw, sh) {
            var scale = Math.min(1, maxSize / Math.max(sw, sh));
            var c = document.createElement('canvas');
            c.width = Math.round(sw * scale); c.height = Math.round(sh * scale);
            var g = c.getContext('2d');
            g.fillStyle = '#fff'; g.fillRect(0, 0, c.width, c.height);
            g.drawImage(img, sx, sy, sw, sh, 0, 0, c.width, c.height);
            resolve(c.toDataURL('image/jpeg', 0.86));
          };
          if (purpose !== 'AVATAR' && purpose !== 'PROFILE') return draw(0, 0, img.width, img.height);
          // Ảnh đại diện / hồ sơ: tự căn khuôn mặt vào giữa khung vuông (nhận diện da + chi tiết), chừa khoảng trên đầu
          maxSize = Math.min(maxSize, 640);
          var side = Math.min(img.width, img.height);
          var fallback = function () {
            draw(img.width > img.height ? Math.round((img.width - side) / 2) : 0, img.height > img.width ? Math.round(Math.min(img.height - side, img.height * 0.06)) : 0, side, side);
          };
          if (img.width === img.height) return draw(0, 0, side, side);
          loadSmartcrop().then(function (sc) {
            return sc.crop(img, { width: 100, height: 100, minScale: 1, ruleOfThirds: false });
          }).then(function (r) {
            var t = r && r.topCrop;
            if (!t) return fallback();
            var s2 = Math.min(side, Math.max(t.width, t.height));
            var cx = t.x + t.width / 2, cy = t.y + t.height / 2 - s2 * 0.08;   // nhích lên để giữ tóc
            var x = Math.max(0, Math.min(img.width - s2, Math.round(cx - s2 / 2)));
            var y = Math.max(0, Math.min(img.height - s2, Math.round(cy - s2 / 2)));
            draw(x, y, s2, s2);
          }).catch(fallback);
          return;

        };
        img.src = reader.result;
      };
      reader.readAsDataURL(file);
    }).then(function (dataUrl) {
      return api.post('/api/media', { dataBase64: dataUrl, fileName: file.name, purpose: purpose || 'OTHER' });
    });
  }

  function defaultImg() { return (/\/admin\//.test(location.pathname) ? '../' : '') + 'assets/img/avatar.svg'; }

  /** Ô chọn ảnh dùng trong hộp thoại: html + gắn sự kiện. Giá trị lưu ở input[name=field] (ẩn). */
  function imageField(name, label, value, purpose) {
    return '<div class="flex flex-col gap-gutter-xs" data-image-field="' + esc(name) + '" data-purpose="' + esc(purpose || 'OTHER') + '">' +
      '<span class="font-label text-label-md text-light-on-surface">' + esc(label) + '</span>' +
      '<div class="flex items-center gap-gutter-md"><img data-preview src="' + esc(mediaUrl(value) || defaultImg()) + '" alt="" class="w-16 h-16 rounded-md object-cover border border-light-outline-variant bg-light-surface-container">' +
      '<label class="' + BTN_SECONDARY + ' cursor-pointer"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">upload</span><span data-upload-label>Chọn ảnh</span>' +
      '<input type="file" accept="image/jpeg,image/png,image/webp,image/gif" class="sr-only"></label>' +
      (value ? '<button type="button" data-remove-image class="font-label text-label-sm text-light-primary hover:underline">Bỏ ảnh</button>' : '') + '</div>' +
      '<input type="hidden" name="' + esc(name) + '" value="' + esc(value || '') + '"><span class="font-body text-body-sm text-light-on-surface-variant">JPG, PNG, WebP hoặc GIF. Ảnh lớn được tự thu nhỏ.</span></div>';
  }
  function bindImageFields(root) {
    root.querySelectorAll('[data-image-field]').forEach(function (box) {
      var input = box.querySelector('input[type=file]'), hidden = box.querySelector('input[type=hidden]');
      var label = box.querySelector('[data-upload-label]'), prev = box.querySelector('[data-preview]');
      input.addEventListener('change', function () {
        var f = input.files[0];
        if (!f) return;
        label.textContent = 'Đang tải…';
        uploadImage(f, box.getAttribute('data-purpose')).then(function (r) {
          hidden.value = r.url; prev.src = mediaUrl(r.url); label.textContent = 'Đổi ảnh';
        }, function (e) { label.textContent = 'Chọn ảnh'; toast(e.message, 'error'); });
      });
      var rm = box.querySelector('[data-remove-image]');
      if (rm) rm.addEventListener('click', function () { hidden.value = ''; prev.src = defaultImg(); rm.remove(); });
    });
  }


  // ---------------- Chọn trường từ danh mục (gõ khác dấu, viết tắt, mã trường đều ra đúng một trường) ----------------
  var schoolCache = {};
  function schoolSearch(q) {
    var k = q.trim().toLowerCase();
    if (schoolCache[k]) return Promise.resolve(schoolCache[k]);
    return api.get('/api/schools?limit=8&q=' + encodeURIComponent(q), { auth: false }).then(function (d) { schoolCache[k] = d.items; return d.items; });
  }
  var KIND_LABEL = { DH: 'Đại học', HV: 'Học viện', CD: 'Cao đẳng', KHAC: '' };
  function attachSchoolPicker(input) {
    if (input.__school) return;
    input.__school = true;
    input.setAttribute('autocomplete', 'off');
    input.setAttribute('role', 'combobox');
    input.setAttribute('aria-autocomplete', 'list');
    input.setAttribute('aria-expanded', 'false');
    var listId = 'sp-' + Math.random().toString(36).slice(2, 8);
    input.setAttribute('aria-controls', listId);
    var box = document.createElement('ul');
    box.id = listId; box.setAttribute('role', 'listbox'); box.hidden = true;
    box.className = 'fixed z-[1000] max-h-72 overflow-auto rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg py-1';
    document.body.appendChild(box);
    var hint = document.createElement('p');
    hint.className = 'font-body text-body-sm text-light-on-surface-variant';
    hint.hidden = true;
    input.insertAdjacentElement('afterend', hint);
    var items = [], active = -1, timer = null, chosen = input.value.trim();
    function place() {
      var r = input.getBoundingClientRect();
      box.style.left = r.left + 'px'; box.style.top = (r.bottom + 4) + 'px'; box.style.width = Math.max(r.width, 260) + 'px';
    }
    function close() { box.hidden = true; input.setAttribute('aria-expanded', 'false'); active = -1; }
    function render() {
      if (!items.length) { box.innerHTML = '<li class="px-gutter-md py-2 font-body text-body-sm text-light-on-surface-variant">Không thấy trường phù hợp. Gõ tên đầy đủ, Admin sẽ thêm vào danh mục.</li>'; }
      else box.innerHTML = items.map(function (s, i) {
        var meta = [KIND_LABEL[s.kind], s.province, s.code, s.shortNames].filter(Boolean).join(' · ');
        return '<li role="option" id="' + listId + '-' + i + '" data-i="' + i + '" aria-selected="' + (i === active) + '" class="px-gutter-md py-2 cursor-pointer ' + (i === active ? 'bg-light-surface-container-high' : 'hover:bg-light-surface-container-low') + '">' +
          '<span class="block font-label text-label-md text-light-on-surface" data-no-i18n>' + esc(s.name) + '</span><span class="block font-label text-label-sm text-light-on-surface-variant">' + esc(meta) + '</span></li>';
      }).join('');
      if (active >= 0) input.setAttribute('aria-activedescendant', listId + '-' + active); else input.removeAttribute('aria-activedescendant');
      place(); box.hidden = false; input.setAttribute('aria-expanded', 'true');
    }
    function pick(s) {
      input.value = s.name; chosen = s.name; close();
      hint.hidden = true;
      input.dispatchEvent(new Event('change', { bubbles: true }));
    }
    function query() {
      var q = input.value.trim();
      if (q.length < 2) { close(); return; }
      schoolSearch(q).then(function (list) { if (input.value.trim() !== q) return; items = list; active = list.length ? 0 : -1; if (document.activeElement === input) render(); }).catch(function () {});
    }
    input.addEventListener('input', function () { chosen = ''; clearTimeout(timer); timer = setTimeout(query, 160); });
    input.addEventListener('focus', function () { if (input.value.trim().length >= 2 && !chosen) query(); });
    input.addEventListener('keydown', function (e) {
      if (box.hidden) return;
      if (e.key === 'ArrowDown') { e.preventDefault(); active = Math.min(items.length - 1, active + 1); render(); }
      else if (e.key === 'ArrowUp') { e.preventDefault(); active = Math.max(0, active - 1); render(); }
      else if (e.key === 'Enter' && active >= 0 && items[active]) { e.preventDefault(); e.stopPropagation(); pick(items[active]); }
      else if (e.key === 'Escape') { e.stopPropagation(); close(); }
    });
    box.addEventListener('mousedown', function (e) {
      var li = e.target.closest('[data-i]');
      if (li) { e.preventDefault(); pick(items[+li.getAttribute('data-i')]); }
    });
    input.addEventListener('blur', function () {
      setTimeout(close, 150);
      var v = input.value.trim();
      if (!v || v === chosen) return;
      // Gõ tay không bấm gợi ý: hỏi máy chủ tên chuẩn
      api.get('/api/schools/resolve?name=' + encodeURIComponent(v), { auth: false }).then(function (r) {
        if (input.value.trim() !== v) return;
        if (r.match && !r.pending) {
          if (r.match !== v) { input.value = r.match; hint.innerHTML = 'Đã đổi thành tên chuẩn: <b data-no-i18n>' + esc(r.match) + '</b>'; hint.hidden = false; }
          chosen = r.match; return;
        }
        var sug = r.suggestions || [];
        hint.innerHTML = 'Trường này chưa có trong danh sách' + (sug.length ? '. Có phải bạn muốn: ' + sug.map(function (s, i) { return '<button type="button" data-sug="' + i + '" class="underline text-light-secondary" data-no-i18n>' + esc(s.name) + '</button>'; }).join(', ') + '?' : '') +
          ' Nếu không, tên bạn gõ sẽ được gửi Admin duyệt.';
        hint.hidden = false;
        hint.querySelectorAll('[data-sug]').forEach(function (b) { b.addEventListener('click', function () { pick(sug[+b.getAttribute('data-sug')]); }); });
      }).catch(function () {});
    });
    window.addEventListener('scroll', function () { if (!box.hidden) place(); }, true);
    window.addEventListener('resize', function () { if (!box.hidden) place(); });
    // Ô nằm trong hộp thoại: hộp thoại đóng thì bỏ danh sách
    new MutationObserver(function () { if (!document.body.contains(input)) { box.remove(); } }).observe(document.body, { childList: true });
  }
  document.addEventListener('focusin', function (e) {
    var t = e.target;
    if (t && t.tagName === 'INPUT' && (t.hasAttribute('data-school-picker') || t.name === 'school' || t.name === 'nomineeSchool')) attachSchoolPicker(t);
  });

  // ---------------- Xác thực email ----------------
  function publicConfig() { return api.cached('/api/public/config', 120000, { auth: false }); }
  function verifyEmailModal() {
    var u = Auth.user();
    if (!u) return;
    publicConfig().then(function (cfg) {
      if (!cfg.mailEnabled) { toast('Web chưa bật gửi email nên chưa xác thực được. Bạn vẫn dùng web bình thường.'); return; }
      modal({
        title: 'Xác thực email', submitLabel: 'Xác nhận',
        description: 'Bấm "Gửi mã" để nhận mã 6 số tới ' + (u.email || 'email của bạn') + '. Sai email? Sửa ở Thông tin tài khoản trước.',
        fields: [{ name: 'code', label: 'Mã 6 số', placeholder: '123456', required: true }],
        html: '<div class="flex items-center gap-gutter-sm"><button type="button" data-send-code class="' + BTN_SECONDARY + '">Gửi mã</button><span data-send-msg class="font-body text-body-sm text-light-on-surface-variant"></span></div>',
        onSubmit: function (v) {
          return api.post('/api/auth/verify-email', { code: v.code.replace(/\s/g, '') }).then(function (r) {
            toast(r.message);
            return api.get('/api/auth/me').then(function (d) { Auth.updateUser(d.user); refreshAccountUi(d.user); var b = document.getElementById('mmc-verify-bar'); if (b) b.remove(); });
          });
        }
      });
      var btn = document.querySelector('[data-send-code]'), msg = document.querySelector('[data-send-msg]');
      var inp = document.getElementById('mf-code'); if (inp) { inp.setAttribute('inputmode', 'numeric'); inp.setAttribute('autocomplete', 'one-time-code'); inp.maxLength = 6; }
      if (btn) btn.addEventListener('click', function () {
        btn.disabled = true;
        api.post('/api/auth/verify-email/send', {}).then(function (r) { msg.textContent = r.message; setTimeout(function () { btn.disabled = false; btn.textContent = 'Gửi lại mã'; }, 60000); },
          function (e) { msg.textContent = e.message; btn.disabled = false; });
      });
    });
  }
  function verifyBanner() {
    var u = Auth.user();
    if (!u || u.emailVerified !== false || document.getElementById('mmc-verify-bar')) return;
    try { if (sessionStorage.getItem('mmc_verify_hide')) return; } catch (e) { /* bỏ qua */ }
    publicConfig().then(function (cfg) {
      if (!cfg.mailEnabled || document.getElementById('mmc-verify-bar')) return;
      var bar = document.createElement('div');
      bar.id = 'mmc-verify-bar';
      bar.className = 'relative px-gutter-md py-gutter-sm pr-10 bg-light-secondary-container text-light-on-secondary-container font-label text-label-md text-center border-b border-light-outline-variant';
      bar.innerHTML = 'Email của bạn chưa được xác thực' + (cfg.emailVerifyRequired ? ', cần xác thực trước khi đăng bài, chat hay đăng ký sự kiện' : '') +
        '. <button type="button" data-verify-now class="underline font-semibold">Xác thực ngay</button>' +
        '<button type="button" data-verify-hide class="absolute right-2 top-1/2 -translate-y-1/2 p-1 rounded hover:opacity-70" aria-label="Ẩn"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button>';
      bar.querySelector('[data-verify-now]').addEventListener('click', verifyEmailModal);
      bar.querySelector('[data-verify-hide]').addEventListener('click', function () { bar.remove(); try { sessionStorage.setItem('mmc_verify_hide', '1'); } catch (e) { /* bỏ qua */ } });
      document.body.insertBefore(bar, document.body.firstChild);
    }).catch(function () {});
  }
  document.addEventListener('mmc:need-verify', function () { if (!document.querySelector('.mmc-overlay')) verifyEmailModal(); });

  // ---------------- Leader/Admin tự sửa hồ sơ trên trang Giới thiệu (hiện ngay, không chờ duyệt) ----------------
  function introProfileModal() {
    api.get('/api/me/overview').then(function (ov) {
      var u = Auth.user() || {}, p = ov.profile, r = ov.request;
      var src = r && r.status === 'PENDING' ? r.data : p || { fullName: u.fullName, school: u.school, major: u.major, avatarUrl: u.avatarUrl, position: u.role === 'LEADER' ? 'Leader' : '' };
      var list = function (x) { return Array.isArray(x) ? x.join('\n') : (x || ''); };
      var base = /\/admin\//.test(location.pathname) ? '../' : '';
      modal({
        title: 'Hồ sơ trên trang Giới thiệu', submitLabel: 'Lưu & hiện ngay', wide: true,
        description: 'Bạn là ' + (u.role === 'ADMIN' ? 'Admin' : 'Leader') + ' nên hồ sơ hiện ngay ở trang Giới thiệu, không cần chờ duyệt.' + (p && p.slug ? '' : ' Bạn chưa có hồ sơ, lưu lần đầu là tạo.'),
        html: p && p.slug ? '<a href="' + base + 'thanh-vien/' + encodeURIComponent(p.slug) + '" target="_blank" rel="noopener" class="font-label text-label-md text-light-secondary hover:underline">Xem hồ sơ đang hiện ↗</a>' : '',
        fields: [
          { name: 'avatarUrl', label: 'Ảnh chân dung', type: 'image', value: src.avatarUrl || '', purpose: 'PROFILE' },
          { name: 'fullName', label: 'Họ tên hiển thị', required: true, value: src.fullName || '' },
          { name: 'position', label: 'Vai trò trong cộng đồng', value: src.position || '', placeholder: 'vd: Leader nhóm Dữ liệu' },
          { name: 'school', label: 'Trường', type: 'school', value: src.school || '' },
          { name: 'major', label: 'Chuyên ngành', value: src.major || '' },
          { name: 'yearLabel', label: 'Năm học', value: src.yearLabel || '', placeholder: 'vd: Năm 3' },
          { name: 'field', label: 'Lĩnh vực', value: src.field || '', placeholder: 'vd: Công nghệ & Hệ thống' },
          { name: 'email', label: 'Email liên hệ công khai', type: 'email', value: src.email || '' },
          { name: 'contactExtra', label: 'Liên hệ khác (web, Facebook…)', value: src.contactExtra || '' },
          { name: 'shortBio', label: 'Giới thiệu ngắn', type: 'textarea', rows: 2, value: src.shortBio || '' },
          { name: 'experiences', label: 'Kinh nghiệm (mỗi dòng một ý)', type: 'textarea', rows: 4, value: list(src.experiences) },
          { name: 'achievements', label: 'Thành tích (mỗi dòng một ý)', type: 'textarea', rows: 3, value: list(src.achievements) },
          { name: 'certificates', label: 'Chứng chỉ (mỗi dòng một ý)', type: 'textarea', rows: 3, value: list(src.certificates) }
        ],
        onSubmit: function (v) { return api.post('/api/me/profile-request', v).then(function (res) { toast(res.message); }); }
      });
    }, function (e) { toast(e.message, 'error'); });
  }

  // ---------------- Gắn / gỡ tài khoản Google ----------------
  function loadGis() {
    if (window.google && google.accounts && google.accounts.id) return Promise.resolve();
    return new Promise(function (res, rej) {
      var s = document.createElement('script');
      s.src = 'https://accounts.google.com/gsi/client'; s.async = true;
      s.onload = res; s.onerror = function () { rej(new Error('Không tải được nút Google (mạng chặn accounts.google.com?)')); };
      document.head.appendChild(s);
    });
  }
  function googleModal() {
    var u = Auth.user();
    if (!u) return;
    publicConfig().then(function (cfg) {
      if (!cfg.googleClientId) { toast('Đăng nhập Google chưa được bật (Admin cần đặt GOOGLE_CLIENT_ID).'); return; }
      if (u.googleLinked) {
        modal({ title: 'Tài khoản Google', submitLabel: 'Gỡ Google', cancelLabel: 'Đóng',
          description: 'Tài khoản @' + u.username + ' đang gắn với một tài khoản Google, bạn đăng nhập được bằng nút "Đăng nhập với Google".' + (u.passwordRandom ? ' Bạn chưa đặt mật khẩu: hãy "Đặt mật khẩu" trước khi gỡ Google.' : ''),
          onSubmit: function () { return api.post('/api/auth/google/unlink', {}).then(function (r) { toast(r.message); return api.get('/api/auth/me').then(function (d) { Auth.updateUser(d.user); refreshAccountUi(d.user); }); }); } });
        return;
      }
      modal({ title: 'Gắn tài khoản Google', cancelLabel: 'Đóng',
        description: 'Sau khi gắn, bạn đăng nhập bằng một chạm với Google. Email Google trùng email tài khoản thì email được xác thực luôn.',
        html: '<div id="google-link-btn" class="flex justify-center min-h-[44px]"></div><p data-g-msg class="font-body text-body-sm text-light-on-surface-variant text-center"></p>' });
      loadGis().then(function () {
        google.accounts.id.initialize({ client_id: cfg.googleClientId, callback: function (resp) {
          var msg = document.querySelector('[data-g-msg]');
          api.post('/api/auth/google/link', { credential: resp.credential }).then(function (r) {
            toast(r.message);
            var ov = document.querySelector('.mmc-overlay [data-close]'); if (ov) ov.click();
            return api.get('/api/auth/me').then(function (d) { Auth.updateUser(d.user); refreshAccountUi(d.user); });
          }, function (e) { if (msg) msg.textContent = e.message; });
        } });
        var el = document.getElementById('google-link-btn');
        if (el) google.accounts.id.renderButton(el, { theme: 'outline', size: 'large', text: 'continue_with', locale: 'vi', width: 280 });
      }, function (e) { var msg = document.querySelector('[data-g-msg]'); if (msg) msg.textContent = e.message; });
    });
  }

  MMC.ui = {
    uploadImage: uploadImage, imageField: imageField, bindImageFields: bindImageFields,
    esc: esc, safeUrl: safeUrl, fmtDate: fmtDate, fmtTime: fmtTime, fmtNumber: fmtNumber, fmtRelative: fmtRelative,
    initials: initials, avatar: avatar, toast: toast, modal: modal, emailPreview: emailPreview, passkey: passkey, confirm: confirmDialog, showSecret: showSecret,
    renderInto: renderInto, mediaUrl: mediaUrl, errorBox: errorBox, emptyBox: emptyBox, load: load, logout: logout,
    INPUT_CLS: INPUT_CLS, BTN_PRIMARY: BTN_PRIMARY, BTN_SECONDARY: BTN_SECONDARY, richText: richText, md: md, siteRoot: siteRoot, attachMention: attachMention,
    loadQrLib: loadQrLib, loadGis: loadGis, verifyEmailModal: verifyEmailModal, introProfileModal: introProfileModal, googleModal: googleModal, attachSchoolPicker: attachSchoolPicker, mountAccountMenu: mountAccountMenu, profileModal: profileModal, passwordModal: passwordModal, twoFactorModal: twoFactorModal, bellHtml: bellHtml, openSearch: openSearch, setTheme: setTheme, noti: { itemHtml: notiItemHtml, markRead: markRead, setCount: setBellCount, catLabel: NOTI_CAT_LABEL, ding: ding },
    initialsHtml: function (name, cls) {
      return '<span class="' + esc(cls) + ' inline-flex items-center justify-center bg-light-surface-variant text-light-on-surface-variant font-label text-label-sm" aria-label="' + esc(name) + '">' + esc(initials(name)) + '</span>';
    },
    initialsEl: function (name, cls) {
      var s = document.createElement('span');
      s.className = cls + ' inline-flex items-center justify-center bg-light-surface-variant text-light-on-surface-variant font-label text-label-sm';
      s.textContent = initials(name);
      return s;
    }
  };

  /** "Có gì mới": hộp nhỏ góc dưới khi có tin mới kể từ lần xem trước (đã đăng nhập: lưu trên máy chủ; khách: lưu trên trình duyệt). */
  function whatsNew() {
    var KEY = 'mmc_cl_seen';
    var local = function () { try { return Number(localStorage.getItem(KEY)) || 0; } catch (e) { return 0; } };
    var setLocal = function (id) { try { localStorage.setItem(KEY, String(id)); } catch (e) { /* bỏ qua */ } };
    MMC.whatsNew = { markSeen: function (id) {
      setLocal(Math.max(local(), id));
      if (!!Auth.token()) api.post('/api/changelog/seen', { id: id }).catch(function () {});
      var box = document.getElementById('mmc-whatsnew'); if (box) box.remove();
    } };
    if (/co-gi-moi\.html|dang-nhap|dang-ky|quen-mat-khau|xac-thuc-email/.test(location.pathname)) return;
    setTimeout(function () {
      api.get('/api/changelog').then(function (d) {
        if (!d.latest) return;
        var seen = !!Auth.token() && d.seen != null ? Math.max(d.seen, local()) : local();
        if (!!!Auth.token() && !local()) { setLocal(d.latest); return; }     // khách lần đầu: không làm phiền
        if (d.latest <= seen) return;
        var fresh = d.entries.filter(function (e) { return e.id > seen; });
        var root = siteRoot();
        var box = document.createElement('aside');
        box.id = 'mmc-whatsnew';
        box.setAttribute('aria-label', 'Có gì mới');
        box.className = 'fixed z-40 left-4 ' + (/\/admin\//.test(location.pathname) ? 'bottom-20 lg:bottom-4' : 'bottom-4') + ' max-w-[340px] w-[calc(100%-2rem)] p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-lg flex flex-col gap-gutter-xs';
        box.innerHTML = '<div class="flex items-start justify-between gap-gutter-sm"><span class="inline-flex items-center gap-1 font-label text-label-md text-light-primary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">new_releases</span>Có gì mới' +
          (fresh.length > 1 ? ' (' + fresh.length + ')' : '') + '</span><button type="button" data-wn-close aria-label="Đóng" class="w-8 h-8 -mt-1 -mr-1 rounded inline-flex items-center justify-center text-light-on-surface-variant hover:bg-light-surface-container"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">close</span></button></div>' +
          '<p class="font-title text-title-md text-light-on-surface">' + esc(fresh[0].title) + '</p>' +
          '<p class="font-body text-body-sm text-light-on-surface-variant line-clamp-3">' + esc(fresh[0].body.replace(/^[-*]\s*/gm, '').replace(/\n+/g, ' · ')) + '</p>' +
          '<a href="' + root + 'co-gi-moi.html" data-wn-open class="self-start font-label text-label-md text-light-secondary hover:underline">Xem chi tiết</a>';
        document.body.appendChild(box);
        box.addEventListener('click', function (e) { if (e.target.closest('[data-wn-close]') || e.target.closest('[data-wn-open]')) MMC.whatsNew.markSeen(d.latest); });
      }).catch(function () {});
    }, 1800);
  }

  document.querySelectorAll('[data-year]').forEach(function (el) { el.textContent = new Date().getFullYear(); });
  initMobileMenu();
  initPasswordToggles();
  initGlobalClicks();
  renderAuthSlots();
  if (!/\/admin\//.test(location.pathname)) mountTools();
  initBell();
  // Mục chỉ dành cho Admin/Leader (vd "Không gian Leader" trong khu cộng đồng); máy chủ vẫn kiểm tra quyền.
  document.querySelectorAll('[data-staff-only]').forEach(function (el) { el.hidden = !MMC.Auth.isStaff(); });
  trackVisit();
  maintenanceBanner();
  verifyBanner();
  whatsNew();
})();
