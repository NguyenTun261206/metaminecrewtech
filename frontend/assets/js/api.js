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
    clear: function () { removeItem(TOKEN_KEY); removeItem(USER_KEY); },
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
        if (!res.ok) {
          if (res.status === 401 && t) {
            Auth.clear();
            if (opts.redirectOn401 !== false && /\/admin\//.test(location.pathname)) {
              location.href = '../dang-nhap.html?next=' + encodeURIComponent(location.pathname);
            }
          }
          throw new ApiError(res.status, (data && data.error) || 'Lỗi kết nối máy chủ (' + res.status + ')');
        }
        return data;
      });
    }, function () {
      throw new ApiError(0, 'Không kết nối được máy chủ. Máy chủ miễn phí có thể đang khởi động, vui lòng thử lại sau ít giây.');
    });
  }

  window.MMC = window.MMC || {};
  window.MMC.Auth = Auth;
  window.MMC.api = {
    get: function (p, o) { return request('GET', p, undefined, o); },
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
