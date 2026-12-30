/* Admin › Quét vé QR tại cửa: dùng camera điện thoại (hoặc nhập mã), điểm danh và tự cấp chứng nhận */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var stream = null, timer = null, last = { code: '', at: 0 }, history = [], detector = null, jsqr = null;
  var app = document.getElementById('quet-ve-app');

  function beep(ok) {
    try {
      var c = new (window.AudioContext || window.webkitAudioContext)(), o = c.createOscillator(), g = c.createGain();
      o.frequency.value = ok ? 880 : 220; g.gain.value = 0.08; o.connect(g); g.connect(c.destination); o.start(); o.stop(c.currentTime + (ok ? 0.12 : 0.35));
    } catch (e) { /* bỏ qua */ }
    if (navigator.vibrate) navigator.vibrate(ok ? 60 : [80, 60, 80]);
  }
  function show(kind, title, detail) {
    var cls = kind === 'ok' ? 'border-light-secondary bg-light-surface-container-low' : kind === 'warn' ? 'border-light-outline bg-light-surface-container-high' : 'border-light-primary bg-light-error-container text-light-on-error-container';
    var icon = kind === 'ok' ? 'check_circle' : kind === 'warn' ? 'info' : 'error';
    document.getElementById('qv-result').innerHTML = '<div role="status" class="p-gutter-md rounded-md border-2 ' + cls + ' flex items-center gap-gutter-sm">' +
      '<span class="material-symbols-outlined text-[36px]" aria-hidden="true">' + icon + '</span><span class="flex flex-col"><span class="font-title text-title-lg">' + esc(title) + '</span>' +
      (detail ? '<span class="font-body text-body-sm">' + esc(detail) + '</span>' : '') + '</span></div>';
  }
  function renderHistory() {
    document.getElementById('qv-history').innerHTML = history.length ? history.slice(0, 30).map(function (h) {
      return '<li class="flex justify-between gap-gutter-xs font-body text-body-sm py-1 border-b border-light-outline-variant"><span data-no-i18n>' + esc(h.name) + '</span><span class="text-light-on-surface-variant">' + esc(h.note) + ' · ' + esc(h.time) + '</span></li>';
    }).join('') : '<li class="font-body text-body-sm text-light-on-surface-variant">Chưa quét vé nào.</li>';
  }
  function checkin(code) {
    code = String(code || '').trim();
    if (!code) return;
    var now = Date.now();
    if (code === last.code && now - last.at < 4000) return;
    last = { code: code, at: now };
    var ev = document.getElementById('qv-event').value;
    api.post('/api/admin/tickets/checkin', { code: code, eventId: ev ? +ev : null }).then(function (r) {
      beep(!r.already);
      show(r.already ? 'warn' : 'ok', r.message, r.title + (r.school ? ' · ' + r.school : '') + (r.certificate ? ' · đã cấp chứng nhận' : '') + (r.already && r.checkedBy ? ' · quét bởi ' + r.checkedBy : ''));
      history.unshift({ name: r.fullName, note: r.already ? 'đã quét trước' : 'có mặt', time: new Date().toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }) });
      renderHistory();
    }, function (er) { beep(false); show('bad', 'Không điểm danh được', er.message); });
  }
  function loadJsQR() {
    if (jsqr) return Promise.resolve(jsqr);
    return new Promise(function (res, rej) {
      var s = document.createElement('script');
      s.src = '../assets/js/vendor/jsQR.js';   // jsQR 1.4.0 (Apache-2.0), lưu sẵn trong dự án
      s.onload = function () { jsqr = window.jsQR; jsqr ? res(jsqr) : rej(new Error('jsQR')); };
      s.onerror = function () { rej(new Error('Không tải được bộ đọc mã QR')); };
      document.head.appendChild(s);
    });
  }
  function scanLoop(video, canvas) {
    var ctx = canvas.getContext('2d', { willReadFrequently: true });
    function tick() {
      if (!stream) return;
      if (video.readyState >= 2) {
        if (detector) {
          detector.detect(video).then(function (codes) { if (codes && codes[0]) checkin(codes[0].rawValue); }).catch(function () {});
        } else if (jsqr) {
          var w = video.videoWidth, h = video.videoHeight, s = Math.min(1, 640 / Math.max(w, h));
          canvas.width = Math.round(w * s); canvas.height = Math.round(h * s);
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
          var img = ctx.getImageData(0, 0, canvas.width, canvas.height), r = jsqr(img.data, img.width, img.height, { inversionAttempts: 'dontInvert' });
          if (r && r.data) checkin(r.data);
        }
      }
      timer = setTimeout(tick, 250);
    }
    tick();
  }
  function start() {
    var video = document.getElementById('qv-video'), canvas = document.createElement('canvas');
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) { show('bad', 'Trình duyệt không mở được camera', 'Hãy dùng Chrome/Safari trên điện thoại, hoặc nhập mã vé bên dưới.'); return; }
    var prep = ('BarcodeDetector' in window) ? window.BarcodeDetector.getSupportedFormats().then(function (f) { if (f.indexOf('qr_code') >= 0) detector = new window.BarcodeDetector({ formats: ['qr_code'] }); else return loadJsQR(); }) : loadJsQR();
    prep.then(function () {
      return navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' }, audio: false });
    }).then(function (s) {
      stream = s; video.srcObject = s; video.hidden = false; video.play();
      document.getElementById('qv-start').hidden = true; document.getElementById('qv-stop').hidden = false;
      show('warn', 'Đưa mã QR trên vé vào khung hình', 'Vé ở Tài khoản › Sự kiện trên điện thoại người tham gia.');
      scanLoop(video, canvas);
    }).catch(function (e) { show('bad', 'Không mở được camera', e && e.name === 'NotAllowedError' ? 'Bạn cần cho phép trang dùng camera.' : (e.message || '')); });
  }
  function stop() {
    if (stream) stream.getTracks().forEach(function (t) { t.stop(); });
    stream = null; clearTimeout(timer);
    var v = document.getElementById('qv-video'); v.hidden = true; v.srcObject = null;
    document.getElementById('qv-start').hidden = false; document.getElementById('qv-stop').hidden = true;
  }
  function render(events) {
    var today = new Date().toLocaleDateString('sv-SE');
    var near = events.filter(function (e) { return e.eventDate >= new Date(Date.now() - 2 * 86400000).toLocaleDateString('sv-SE'); });
    var pick = near.filter(function (e) { return e.eventDate === today; })[0];
    app.innerHTML = '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg items-start"><section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm">' +
      '<label class="flex flex-col gap-1 font-label text-label-md">Sự kiện đang điểm danh<select id="qv-event" class="' + ui.INPUT_CLS + '"><option value="">Mọi sự kiện (không kiểm tra)</option>' +
      near.map(function (e) { return '<option value="' + e.id + '"' + (pick && pick.id === e.id ? ' selected' : '') + '>' + esc(e.title) + ' – ' + esc(ui.fmtDate(e.eventDate)) + ' (' + (e.checkedIn || 0) + '/' + e.registered + ')</option>'; }).join('') + '</select></label>' +
      '<video id="qv-video" hidden playsinline muted class="w-full aspect-square object-cover rounded border border-light-outline-variant bg-black"></video>' +
      '<div class="flex flex-wrap gap-gutter-xs"><button type="button" id="qv-start" class="' + ui.BTN_PRIMARY + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">qr_code_scanner</span>Bật camera quét vé</button>' +
      '<button type="button" id="qv-stop" hidden class="' + ui.BTN_SECONDARY + '">Tắt camera</button></div>' +
      '<form id="qv-manual" class="flex gap-gutter-xs"><label for="qv-code" class="sr-only">Mã vé</label><input id="qv-code" placeholder="Hoặc nhập mã vé, ví dụ V7K2M9QXA" autocomplete="off" class="flex-1 uppercase ' + ui.INPUT_CLS + '"><button class="' + ui.BTN_SECONDARY + '">Điểm danh</button></form>' +
      '<div id="qv-result"></div></section>' +
      '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm"><h2 class="font-title text-title-lg">Vừa quét</h2><ul id="qv-history"></ul></section></div>';
    renderHistory();
  }
  app.addEventListener('click', function (e) {
    if (e.target.closest('#qv-start')) start();
    if (e.target.closest('#qv-stop')) stop();
  });
  app.addEventListener('submit', function (e) {
    if (e.target.id !== 'qv-manual') return;
    e.preventDefault();
    var i = document.getElementById('qv-code'); last.code = ''; checkin(i.value.toUpperCase()); i.value = '';
  });
  window.addEventListener('pagehide', stop);
  A.ready.then(function () {
    if (A.denied) return;
    ui.load('quet-ve-app', function () { return api.get('/api/admin/events?scope=all').then(function (d) { render(d.events); }); });
  });
})();
