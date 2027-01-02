/* Trang Thông báo (đầy đủ) + Cài đặt thông báo. Dùng chung cho trang thành viên và trang quản trị. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, N = MMC.ui.noti;
  var IN_ADMIN = /\/admin\//.test(location.pathname);
  if (!MMC.Auth.token()) { location.replace((IN_ADMIN ? '../' : '') + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }

  var state = { filter: 'all', category: 'ALL', q: '', before: null, items: [] };
  var CHIP_ON = 'bg-light-primary text-light-on-primary border-light-primary';
  var CHIP_OFF = 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low';

  // ---------------- Chuyển giữa Thông báo / Cài đặt ----------------
  function showView(v) {
    var list = v !== 'settings';
    document.getElementById('noti-view-list').hidden = !list;
    document.getElementById('noti-view-settings').hidden = list;
    document.querySelectorAll('[data-noti-view]').forEach(function (b) {
      var on = b.getAttribute('data-noti-view') === v;
      b.setAttribute('aria-selected', on);
      b.className = 'px-gutter-md h-11 font-label text-label-md ' + (b.getAttribute('data-noti-view') === 'settings' ? 'border-l border-light-outline-variant ' : '') +
        (on ? 'bg-light-primary text-light-on-primary' : 'bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container-low');
    });
    if (!list && !prefsLoaded) loadPrefs();
  }
  document.querySelectorAll('[data-noti-view]').forEach(function (b) {
    b.addEventListener('click', function () {
      var v = b.getAttribute('data-noti-view');
      history.replaceState(null, '', v === 'settings' ? '#cai-dat' : location.pathname);
      showView(v);
    });
  });
  window.addEventListener('hashchange', function () { showView(location.hash === '#cai-dat' ? 'settings' : 'list'); });

  // ---------------- Danh sách ----------------
  function dayLabel(iso) {
    var d = new Date(iso), now = new Date();
    var start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    var diff = Math.floor((start - new Date(d.getFullYear(), d.getMonth(), d.getDate())) / 86400000);
    if (diff <= 0) return 'Hôm nay';
    if (diff === 1) return 'Hôm qua';
    if (diff < 7) return 'Tuần này';
    if (diff < 31) return 'Tháng này';
    return 'Cũ hơn';
  }
  function rowHtml(n) {
    var html = N.itemHtml(n, false);
    var actions = '<div class="flex flex-wrap gap-gutter-xs pl-[52px] pr-gutter-md pb-gutter-sm -mt-1">' +
      '<button type="button" data-act="toggle" data-id="' + n.id + '" class="h-8 px-2.5 rounded border border-light-outline-variant font-label text-label-sm hover:bg-light-surface-container-low">' + (n.readAt ? 'Đánh dấu chưa đọc' : 'Đánh dấu đã đọc') + '</button>' +
      '<button type="button" data-act="delete" data-id="' + n.id + '" class="h-8 px-2.5 rounded font-label text-label-sm text-light-on-surface-variant hover:bg-light-surface-container-low">Xóa</button>' +
      (n.category && n.category !== 'SECURITY' ? '<button type="button" data-act="mute" data-cat="' + esc(n.category) + '" class="h-8 px-2.5 rounded font-label text-label-sm text-light-on-surface-variant hover:bg-light-surface-container-low">Tắt loại này</button>' : '') +
      '</div>';
    // Bỏ viền dưới của dòng gốc, đặt hàng nút ngay bên dưới trong cùng khối
    html = html.replace('border-b border-light-outline-variant', '');
    return '<li class="border-b border-light-outline-variant ' + (n.readAt ? '' : 'bg-light-surface-container-low') + '"><ul>' + html + '</ul>' + actions + '</li>';
  }
  function render() {
    var box = document.getElementById('noti-list');
    if (!state.items.length) {
      box.innerHTML = '<p class="px-gutter-md py-gutter-xl text-center font-body text-body-md text-light-on-surface-variant">' +
        (state.filter === 'unread' ? 'Bạn đã đọc hết thông báo.' : state.q ? 'Không có thông báo nào khớp “' + esc(state.q) + '”.' : 'Không có thông báo nào ở mục này.') + '</p>';
      return;
    }
    var groups = [], cur = null;
    state.items.forEach(function (n) {
      var l = dayLabel(n.createdAt);
      if (!cur || cur.label !== l) { cur = { label: l, items: [] }; groups.push(cur); }
      cur.items.push(n);
    });
    box.innerHTML = groups.map(function (g) {
      return '<h3 class="px-gutter-md py-2 bg-light-surface-container-low font-label text-label-sm uppercase tracking-wider text-light-on-surface-variant">' + esc(g.label) + '</h3>' +
        '<ul>' + g.items.map(rowHtml).join('') + '</ul>';
    }).join('');
  }
  function renderFilters(d) {
    var f = [['all', 'Tất cả'], ['unread', 'Chưa đọc (' + d.unread + ')'], ['mention', 'Nhắc đến tôi' + (d.mentions ? ' (' + d.mentions + ')' : '')]];
    document.getElementById('noti-filters').innerHTML = f.map(function (x) {
      var on = state.filter === x[0];
      return '<button type="button" data-filter="' + x[0] + '" aria-pressed="' + on + '" class="h-10 px-gutter-sm rounded border font-label text-label-md ' + (on ? CHIP_ON : CHIP_OFF) + '">' + esc(x[1]) + '</button>';
    }).join('');
    var cats = [{ key: 'ALL', label: 'Tất cả loại', count: d.categories.reduce(function (s, c) { return s + c.count; }, 0) }].concat(d.categories.filter(function (c) { return c.count > 0 || c.key === state.category; }));
    document.getElementById('noti-cats').innerHTML = cats.map(function (c) {
      var on = state.category === c.key;
      return '<button type="button" data-cat="' + esc(c.key) + '" aria-pressed="' + on + '" class="flex items-center justify-between h-10 px-gutter-sm rounded border font-label text-label-md text-left ' +
        (on ? 'border-light-primary bg-light-surface-container-low text-light-primary' : 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low') + '">' +
        '<span>' + esc(c.label) + '</span><span class="text-light-on-surface-variant">' + c.count + '</span></button>';
    }).join('');
  }
  function load(append) {
    var qs = '?limit=30&filter=' + state.filter + '&category=' + encodeURIComponent(state.category) + (state.q ? '&q=' + encodeURIComponent(state.q) : '') + (append && state.before ? '&before=' + state.before : '');
    return api.get('/api/notifications' + qs).then(function (d) {
      state.items = append ? state.items.concat(d.notifications) : d.notifications;
      state.before = state.items.length ? state.items[state.items.length - 1].id : null;
      N.setCount(d.unread);
      renderFilters(d);
      render();
      document.getElementById('noti-more').innerHTML = d.more ? '<button type="button" id="noti-load-more" class="h-10 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">Xem thêm thông báo cũ hơn</button>' : '';
    }, function (e) { document.getElementById('noti-list').innerHTML = ui.errorBox ? ui.errorBox(e.message) : '<p class="p-gutter-md text-light-primary">' + esc(e.message) + '</p>'; });
  }
  function loadSummary() {
    api.get('/api/notifications/summary').then(function (d) {
      document.getElementById('noti-summary').innerHTML = d.lines.length
        ? d.lines.map(function (l) { return '<li class="flex gap-2"><span class="text-light-primary" aria-hidden="true">•</span><span>' + esc(l) + '</span></li>'; }).join('')
        : '<li class="text-light-on-surface-variant">' + esc(d.text) + '</li>';
    }, function () {});
  }

  var viewList = document.getElementById('noti-view-list');
  viewList.addEventListener('click', function (e) {
    var f = e.target.closest('[data-filter]');
    if (f) { state.filter = f.getAttribute('data-filter'); load(false); return; }
    var c = e.target.closest('#noti-cats [data-cat]');
    if (c) { state.category = c.getAttribute('data-cat'); load(false); return; }
    if (e.target.closest('#noti-load-more')) { load(true); return; }
    var a = e.target.closest('[data-act]');
    if (!a) return;
    var act = a.getAttribute('data-act');
    if (act === 'mute') {
      var cat = a.getAttribute('data-cat');
      ui.confirm('Tắt thông báo loại “' + (N.catLabel[cat] || cat) + '”?', 'Bạn sẽ không nhận loại này trên web và qua email nữa. Bật lại ở Cài đặt thông báo.', 'Tắt loại này').then(function (ok) {
        if (!ok) return;
        api.get('/api/notifications/prefs').then(function (d) {
          var s = d.settings; s.prefs[cat] = [false, false, false];
          return api.put('/api/notifications/prefs', s).then(function () { ui.toast('Đã tắt thông báo loại ' + (N.catLabel[cat] || cat)); prefsLoaded = false; document.dispatchEvent(new CustomEvent('mmc:noti-prefs', { detail: s })); });
        }).catch(function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    var id = Number(a.getAttribute('data-id'));
    var n = state.items.filter(function (x) { return x.id === id; })[0];
    if (act === 'toggle') {
      (n && n.readAt ? api.post('/api/notifications/unread', { id: id }) : api.post('/api/notifications/read', { id: id })).then(function (d) {
        if (n) n.readAt = n.readAt ? null : new Date().toISOString();
        if (state.filter === 'unread') state.items = state.items.filter(function (x) { return !x.readAt; });
        N.setCount(d.unread); render(); loadSummary();
      }, function (er) { ui.toast(er.message, 'error'); });
    } else if (act === 'delete') {
      api.post('/api/notifications/delete', { id: id }).then(function (d) {
        state.items = state.items.filter(function (x) { return x.id !== id; });
        N.setCount(d.unread); render();
      }, function (er) { ui.toast(er.message, 'error'); });
    }
  });
  document.getElementById('noti-search').addEventListener('submit', function (e) { e.preventDefault(); state.q = document.getElementById('noti-q').value.trim(); load(false); });
  document.getElementById('noti-q').addEventListener('search', function () { state.q = this.value.trim(); load(false); });
  document.getElementById('noti-readall').addEventListener('click', function () {
    N.markRead(null).then(function () { ui.toast('Đã đánh dấu tất cả là đã đọc'); load(false); loadSummary(); });
  });
  document.getElementById('noti-clear').addEventListener('click', function () {
    ui.confirm('Xóa các thông báo đã đọc?', 'Thông báo chưa đọc vẫn được giữ lại. Không khôi phục được.', 'Xóa').then(function (ok) {
      if (!ok) return;
      api.post('/api/notifications/clear-read', {}).then(function (d) { ui.toast('Đã xóa ' + d.deleted + ' thông báo'); load(false); }, function (er) { ui.toast(er.message, 'error'); });
    });
  });
  // Chuông đánh dấu đọc hoặc có thông báo mới -> làm mới danh sách
  document.addEventListener('mmc:noti-read', function () { if (!document.getElementById('noti-view-list').hidden) load(false); });
  document.addEventListener('mmc:noti-new', function () { if (!document.getElementById('noti-view-list').hidden && !state.before) load(false); else load(false); loadSummary(); });

  // ---------------- Cài đặt ----------------
  var prefsLoaded = false, prefs = null, cats = [];
  var CH = ['Trên web', 'Email', 'Âm thanh', 'Telegram'];
  function sw(on, label, cat, i) {
    return '<button type="button" role="switch" aria-checked="' + on + '" aria-label="' + esc(label) + '" data-sw="' + cat + ':' + i + '" ' +
      'class="w-12 h-7 rounded-full p-[3px] flex ' + (on ? 'justify-end bg-light-primary' : 'justify-start bg-light-outline-variant') + '"><span class="w-[22px] h-[22px] rounded-full bg-white shadow" aria-hidden="true"></span></button>';
  }
  function renderPrefs() {
    var grid = 'grid grid-cols-[minmax(220px,1fr)_80px_80px_80px_80px] items-center gap-gutter-xs px-gutter-md min-w-[580px]';
    document.getElementById('pref-table').innerHTML =
      '<div class="' + grid + ' py-gutter-sm border-b border-light-outline-variant font-label text-label-sm text-light-on-surface-variant"><span>Loại thông báo</span>' +
      CH.map(function (c) { return '<span class="text-center">' + c + '</span>'; }).join('') + '</div>' +
      cats.map(function (c) {
        var a = prefs.prefs[c.key] || [true, false, false, false];
        return '<div class="' + grid + ' py-gutter-sm border-b border-light-outline-variant"><span class="flex flex-col gap-0.5"><span class="font-label text-label-lg text-light-on-surface">' + esc(c.label) + '</span>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(c.hint) + '</span></span>' +
          [0, 1, 2, 3].map(function (i) { return '<span class="flex justify-center">' + sw(!!a[i], c.label + ' – ' + CH[i], c.key, i) + '</span>'; }).join('') + '</div>';
      }).join('');
    document.getElementById('quiet-from').value = prefs.quietFrom || '';
    document.getElementById('quiet-to').value = prefs.quietTo || '';
    document.getElementById('digest-opts').innerHTML = [['now', 'Gửi ngay từng email'], ['day', 'Gom 1 email mỗi ngày (20:00)'], ['week', 'Gom 1 email mỗi tuần (tối Chủ nhật)']].map(function (o) {
      var on = prefs.digest === o[0];
      return '<button type="button" role="radio" aria-checked="' + on + '" data-digest="' + o[0] + '" class="text-left min-h-[44px] py-2 px-gutter-sm rounded border font-label text-label-md ' +
        (on ? 'border-light-primary bg-light-surface-container-low text-light-primary' : 'border-light-outline-variant text-light-on-surface hover:bg-light-surface-container-low') + '">' + o[1] + '</button>';
    }).join('');
  }
  // Kết nối Telegram: lấy mã, mở bot, bấm Start
  function renderTelegram(d) {
    var box = document.getElementById('tg-box');
    if (!box) {
      box = document.createElement('div'); box.id = 'tg-box';
      box.className = 'flex flex-wrap items-center justify-between gap-gutter-sm p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-lowest';
      var note = document.getElementById('mail-note'); note.parentNode.insertBefore(box, note.nextSibling);
    }
    var icon = '<span class="material-symbols-outlined text-[24px] text-light-secondary" aria-hidden="true">send</span>';
    if (!d.telegramEnabled) { box.innerHTML = '<div class="flex items-center gap-gutter-sm">' + icon + '<span class="font-body text-body-sm text-light-on-surface-variant">Thông báo qua Telegram chưa bật. Admin đặt biến TELEGRAM_BOT_TOKEN trong cấu hình máy chủ (tạo bot miễn phí với @BotFather).</span></div>'; return; }
    box.innerHTML = '<div class="flex items-center gap-gutter-sm">' + icon + '<span class="flex flex-col"><span class="font-label text-label-lg text-light-on-surface">Telegram</span><span class="font-body text-body-sm text-light-on-surface-variant">' +
      (d.telegramLinked ? 'Đã kết nối. Thông báo có bật cột Telegram sẽ gửi tới điện thoại của bạn. Trong bot có thể nhắn câu hỏi cho trợ lý, hoặc gõ /sukien, /ve, /thongbao, /tim.' : 'Nhận thông báo quan trọng ngay trên điện thoại, xem vé, hỏi trợ lý ngay trong Telegram. Không cần cài thêm gì.') + '</span></span></div>' +
      '<div class="flex flex-wrap gap-gutter-xs">' + (d.telegramLinked
        ? '<button type="button" id="tg-test" class="' + ui.BTN_SECONDARY + '">Gửi thử</button><button type="button" id="tg-unlink" class="' + ui.BTN_SECONDARY + '">Ngắt kết nối</button>'
        : '<button type="button" id="tg-link" class="' + ui.BTN_PRIMARY + '">Kết nối Telegram</button>') + '</div>';
  }
  document.getElementById('noti-view-settings').addEventListener('click', function (e) {
    if (e.target.closest('#tg-link')) {
      api.post('/api/notifications/telegram/link', {}).then(function (d) {
        var url = d.url || ('https://t.me/' + (d.bot || ''));
        ui.modal({ title: 'Kết nối Telegram', submitLabel: 'Tôi đã bấm Start', description: 'Bấm "Mở Telegram", rồi bấm nút Start trong bot. Nếu không tự điền, gửi cho bot mã: ' + d.code + ' (hết hạn sau 30 phút).',
          html: '<div class="flex flex-wrap items-center gap-gutter-sm"><code class="px-gutter-md py-2 rounded border border-light-outline-variant bg-light-surface-container-low font-mono text-mono-sm select-all">' + esc(d.code) + '</code>' +
            '<a href="' + esc(url) + '" target="_blank" rel="noopener" class="' + ui.BTN_PRIMARY + '">Mở Telegram</a></div>',
          onSubmit: function () { return api.get('/api/notifications/prefs').then(function (p) { if (!p.telegramLinked) throw new Error('Chưa thấy kết nối. Hãy bấm Start trong bot rồi thử lại.'); renderTelegram(p); ui.toast('Đã kết nối Telegram'); }); } });
      }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if (e.target.closest('#tg-test')) { api.post('/api/notifications/telegram/test', {}).then(function (d) { ui.toast(d.message); }, function (er) { ui.toast(er.message, 'error'); }); return; }
    if (e.target.closest('#tg-unlink')) {
      ui.confirm('Ngắt kết nối Telegram?', 'Bạn sẽ không nhận thông báo qua Telegram nữa.', 'Ngắt').then(function (ok) {
        if (ok) api.del('/api/notifications/telegram').then(function () { ui.toast('Đã ngắt'); loadPrefs(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });
  function loadPrefs() {
    api.get('/api/notifications/prefs').then(function (d) {
      prefsLoaded = true; prefs = d.settings; cats = d.categories;
      document.getElementById('mail-note').textContent = d.mailEnabled ? '' : 'Máy chủ chưa cấu hình gửi email, nên hiện chỉ nhận thông báo trên web. Admin cấu hình ở Render (RESEND_API_KEY).';
      renderTelegram(d);
      renderPrefs();
    }, function (e) { document.getElementById('pref-table').innerHTML = '<p class="p-gutter-md text-light-primary">' + esc(e.message) + '</p>'; });
  }
  document.getElementById('noti-view-settings').addEventListener('click', function (e) {
    var s = e.target.closest('[data-sw]');
    if (s) {
      var p = s.getAttribute('data-sw').split(':');
      var a = (prefs.prefs[p[0]] || [true, false, false]).slice(); a[+p[1]] = !a[+p[1]]; prefs.prefs[p[0]] = a;
      renderPrefs(); return;
    }
    var d = e.target.closest('[data-digest]');
    if (d) { prefs.digest = d.getAttribute('data-digest'); renderPrefs(); }
  });
  document.getElementById('quiet-clear').addEventListener('click', function () { document.getElementById('quiet-from').value = ''; document.getElementById('quiet-to').value = ''; });
  document.getElementById('pref-test').addEventListener('click', function () { N.ding(); });
  document.getElementById('pref-save').addEventListener('click', function () {
    var btn = this;
    prefs.quietFrom = document.getElementById('quiet-from').value;
    prefs.quietTo = document.getElementById('quiet-to').value;
    if (!!prefs.quietFrom !== !!prefs.quietTo) { ui.toast('Điền đủ cả giờ bắt đầu và giờ kết thúc, hoặc để trống cả hai', 'error'); return; }
    btn.disabled = true;
    api.put('/api/notifications/prefs', prefs).then(function (d) {
      ui.toast(d.message);
      document.dispatchEvent(new CustomEvent('mmc:noti-prefs', { detail: prefs }));
    }, function (er) { ui.toast(er.message, 'error'); }).then(function () { btn.disabled = false; });
  });

  showView(location.hash === '#cai-dat' ? 'settings' : 'list');
  load(false);
  loadSummary();
})();
