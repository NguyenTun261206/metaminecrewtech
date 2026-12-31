/* Meta-mind-crew – service worker (cài lên điện thoại, xem khi mất mạng). Phiên bản tự thay khi dựng lại giao diện. */
var V = '__VERSION__';
var STATIC = 'mmc-static-' + V, PAGES = 'mmc-pages-' + V, DATA = 'mmc-data-v1', FONTS = 'mmc-fonts-v1';
var PRECACHE = ['/offline.html', '/assets/img/logo-mmc-96.webp', '/assets/img/icon-192.png', '/manifest.webmanifest'];
var PRIVATE = /\/(admin\/|tai-khoan\.html|xac-thuc-email\.html|quen-mat-khau\.html|chat\.html|thong-bao\.html|cv\.html|thong-ke\.html|diem-thuong\.html)/;

self.addEventListener('install', function (e) {
  e.waitUntil(caches.open(STATIC).then(function (c) { return c.addAll(PRECACHE); }).then(function () { return self.skipWaiting(); }));
});
self.addEventListener('activate', function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return /^mmc-(static|pages)-/.test(k) && k !== STATIC && k !== PAGES; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});

function put(cacheName, req, res) {
  if (res && res.ok && res.type !== 'opaqueredirect') { var copy = res.clone(); caches.open(cacheName).then(function (c) { c.put(req, copy); }); }
  return res;
}

self.addEventListener('fetch', function (e) {
  var req = e.request, url = new URL(req.url);
  if (req.method !== 'GET') return;
  // Trang HTML: lấy mới từ mạng; mất mạng thì dùng bản đã xem (trừ trang riêng tư), cuối cùng là trang "Không có mạng"
  if (req.mode === 'navigate' && url.origin === location.origin) {
    if (PRIVATE.test(url.pathname)) { e.respondWith(fetch(req).catch(function () { return caches.match('/offline.html'); })); return; }
    e.respondWith(fetch(req).then(function (r) { return put(PAGES, req, r); })
      .catch(function () { return caches.match(req, { ignoreSearch: true }).then(function (m) { return m || caches.match('/offline.html'); }); }));
    return;
  }
  // CSS/JS/ảnh của web: có ?v= nên dùng bản đã lưu ngay
  if (url.origin === location.origin && url.pathname.indexOf('/assets/') === 0) {
    e.respondWith(caches.match(req).then(function (m) { return m || fetch(req).then(function (r) { return put(STATIC, req, r); }); }));
    return;
  }
  // Font Google: lưu lâu
  if (/fonts\.(googleapis|gstatic)\.com$/.test(url.hostname)) {
    e.respondWith(caches.open(FONTS).then(function (c) { return c.match(req).then(function (m) { return m || fetch(req).then(function (r) { if (r.ok || r.type === 'opaque') c.put(req, r.clone()); return r; }); }); }));
    return;
  }
  // Dữ liệu công khai (dự án, thành viên, sự kiện…): lấy mới, mất mạng thì dùng bản gần nhất
  if (url.pathname.indexOf('/api/public/') === 0 && !req.headers.get('Authorization')) {
    e.respondWith(fetch(req).then(function (r) { return put(DATA, req, r); }).catch(function () { return caches.match(req); }));
  }
});
