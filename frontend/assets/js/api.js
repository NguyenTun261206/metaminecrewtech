/* Gọi API backend + lưu phiên đăng nhập */
(function () {
  var TOKEN_KEY = 'mmc_token';
  var USER_KEY = 'mmc_user';

  function store(kind) {
    try { return kind === 'session' ? window.sessionStorage : window.localStorage; } catch (e) { return null; }
  }
  var memory = {};

  function getItem(key) {
    var v = null;
    ['local', 'session'].forEach(function (k) {
      var s = store(k);
      if (!v && s) { try { v = s.getItem(key); } catch (e) { /* bỏ qua */ } }
    });
    return v || memory[key] || null;
  }
  function setItem(key, value, remember) {
    memory[key] = value;
    var s = store(remember ? 'local' : 'session');
    if (s) { try { s.setItem(key, value); } catch (e) { /* bỏ qua */ } }
  }
  function removeItem(key) {
    delete memory[key];
    ['local', 'session'].forEach(function (k) {
      var s = store(k);
      if (s) { try { s.removeItem(key); } catch (e) { /* bỏ qua */ } }
    });
  }

  var Auth = {
    token: function () { return getItem(TOKEN_KEY); },
    user: function () {
      try { return JSON.parse(getItem(USER_KEY) || 'null'); } catch (e) { return null; }
    },
    save: function (session, remember) {
      setItem(TOKEN_KEY, session.token, remember !== false);
      setItem(USER_KEY, JSON.stringify(session.user), remember !== false);
    },
    updateUser: function (user) {
      var remember = false;
      try { remember = !!window.localStorage.getItem(TOKEN_KEY); } catch (e) { /* bỏ qua */ }
      setItem(USER_KEY, JSON.stringify(user), remember);
    },
    clear: function () { removeItem(TOKEN_KEY); removeItem(USER_KEY); try { Object.keys(sessionStorage).forEach(function (k) { if (k.indexOf('mmc_c:') === 0) sessionStorage.removeItem(k); }); } catch (e) { /* bỏ qua */ } },
    isStaff: function () {
      var u = Auth.user();
      return !!u && (u.role === 'ADMIN' || u.role === 'LEADER');
    }
  };

  function ApiError(status, message) {
    this.status = status;
    this.message = message;
  }
  ApiError.prototype = Object.create(Error.prototype);

  function request(method, path, body, opts) {
    opts = opts || {};
    var headers = { 'Accept': 'application/json' };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    var t = Auth.token();
    if (t && opts.auth !== false) headers['Authorization'] = 'Bearer ' + t;
    return fetch(window.MMC_CONFIG.API_BASE + path, {
      method: method,
      headers: headers,
      body: body !== undefined ? JSON.stringify(body) : undefined
    }).then(function (res) {
      if (opts.raw) {
        if (!res.ok) {
          return res.text().then(function (txt) {
            var m = 'Không tải được tệp';
            try { m = JSON.parse(txt).error || m; } catch (e) { /* bỏ qua */ }
            throw new ApiError(res.status, m);
          });
        }
        return res;
      }
      return res.text().then(function (txt) {
        var data = null;
        try { data = txt ? JSON.parse(txt) : null; } catch (e) { data = null; }
        if (res.ok && method !== 'GET' && !/^\/api\/(public\/visit|client-errors|auth\/heartbeat)/.test(path)) clearCached();
        if (!res.ok) {
          if (res.status === 401 && t) {
            Auth.clear();
            if (opts.redirectOn401 !== false && /\/admin\//.test(location.pathname)) {
              location.href = '../dang-nhap.html?next=' + encodeURIComponent(location.pathname);
            }
          }
          var msg = (data && data.error) || 'Lỗi kết nối máy chủ (' + res.status + ')';
          if (res.status === 403 && /xác thực email/i.test(msg)) setTimeout(function () { document.dispatchEvent(new CustomEvent('mmc:need-verify')); }, 0);
          throw new ApiError(res.status, msg);
        }
        return data;
      });
    }, function () {
      // Máy chủ miễn phí vừa thức dậy thường mất vài giây: tự thử lại lệnh đọc (GET) tối đa 3 lần
      var n = opts._retry || 0;
      if (method === 'GET' && n < 3) {
        if (n === 0) wakeNotice(true);
        return new Promise(function (r) { setTimeout(r, 2500 + n * 2500); }).then(function () {
          return request(method, path, body, Object.assign({}, opts, { _retry: n + 1 }));
        });
      }
      wakeNotice(false);
      throw new ApiError(0, 'Không kết nối được máy chủ. Máy chủ miễn phí có thể đang khởi động, vui lòng thử lại sau ít giây.');
    }).then(function (d) { if (opts._retry) wakeNotice(false); return d; });
  }

  // Dải thông báo nhỏ "Máy chủ đang khởi động…" khi đang tự thử lại
  function wakeNotice(on) {
    var el = document.getElementById('mmc-wake');
    if (!on) { if (el) el.remove(); return; }
    if (el || !document.body) return;
    el = document.createElement('div');
    el.id = 'mmc-wake'; el.setAttribute('role', 'status');
    el.style.cssText = 'position:fixed;left:50%;top:12px;transform:translateX(-50%);z-index:70;padding:8px 16px;border-radius:999px;background:#1F1B17;color:#fff;font:500 14px/1.4 system-ui,sans-serif;box-shadow:0 4px 16px rgba(0,0,0,.2)';
    el.textContent = 'Máy chủ đang khởi động, đợi vài giây…';
    document.body.appendChild(el);
  }

  // Đệm ngắn trong phiên (sessionStorage) cho dữ liệu dùng ở mọi trang: chuyển trang không phải gọi lại máy chủ.
  // Mọi thao tác ghi thành công (POST/PUT/DELETE) xóa đệm để không thấy dữ liệu cũ.
  var CK = 'mmc_c:';
  function clearCached() {
    try { Object.keys(sessionStorage).forEach(function (k) { if (k.indexOf(CK) === 0) sessionStorage.removeItem(k); }); } catch (e) { /* bỏ qua */ }
  }
  function cached(p, ttl, o) {
    var key = CK + (Auth.token() ? String(Auth.token()).slice(-12) : 'guest') + ':' + p;
    try {
      var hit = JSON.parse(sessionStorage.getItem(key) || 'null');
      if (hit && hit.t > Date.now() - ttl) return Promise.resolve(hit.d);
    } catch (e) { /* bỏ qua */ }
    return request('GET', p, undefined, o).then(function (d) {
      try { sessionStorage.setItem(key, JSON.stringify({ t: Date.now(), d: d })); } catch (e) { /* đầy bộ nhớ: bỏ qua */ }
      return d;
    });
  }

  window.MMC = window.MMC || {};
  window.MMC.Auth = Auth;
  window.MMC.api = {
    get: function (p, o) { return request('GET', p, undefined, o); },
    cached: cached, clearCached: clearCached,
    post: function (p, b, o) { return request('POST', p, b === undefined ? {} : b, o); },
    put: function (p, b, o) { return request('PUT', p, b === undefined ? {} : b, o); },
    del: function (p, o) { return request('DELETE', p, undefined, o); },
    raw: function (p) { return request('GET', p, undefined, { raw: true }); },
    /** Tải tệp từ API (GET hoặc POST) và lưu về máy với tên máy chủ đặt. */
    download: function (p, body, fallbackName) {
      var method = body === undefined ? 'GET' : 'POST';
      return request(method, p, body, { raw: true }).then(function (res) {
        var cd = res.headers.get('Content-Disposition') || '';
        var m = /filename="?([^";]+)"?/i.exec(cd);
        var name = m ? m[1] : (fallbackName || 'tai-xuong');
        return res.blob().then(function (blob) {
          var url = URL.createObjectURL(blob);
          var a = document.createElement('a');
          a.href = url; a.download = name;
          document.body.appendChild(a); a.click(); a.remove();
          setTimeout(function () { URL.revokeObjectURL(url); }, 2000);
          return name;
        });
      });
    }
  };
})();
