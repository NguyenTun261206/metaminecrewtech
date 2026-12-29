/* Admin › Điều khiển hệ thống: công tắc (kèm ai đổi lúc nào), thông báo đầu trang, bảo mật đăng nhập */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  var INPUT = 'w-full px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface font-body text-body-sm focus:border-light-primary focus:outline-none focus-visible:ring-2 focus-visible:ring-light-primary';
  var fmtDateTime = A.fmtDateTime;
  var items = {}, settings = {};
  function switchesHtml() {
    var sw = Object.keys(items).filter(function (k) { return items[k].group === 'SWITCH'; });
    return sw.map(function (k) {
      var it = items[k];
      var lc = it.lastChange ? 'Đổi bởi ' + it.lastChange.by + ' ' + ui.fmtRelative(it.lastChange.at) : '';
      return '<label class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex items-center justify-between gap-gutter-md cursor-pointer">' +
        '<div class="flex flex-col gap-gutter-xs"><span data-design-text-token="title-md" class="font-title text-title-md text-light-on-surface">' + esc(it.label) + '</span>' +
        '<span data-design-text-token="body-sm" class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.help) + '</span>' +
        (lc ? '<span class="font-label text-label-sm text-light-outline">' + esc(lc) + '</span>' : '') + '</div>' +
        '<input type="checkbox" data-setting="' + k + '"' + (it.value ? ' checked' : '') + ' class="w-5 h-5 rounded-sm border-light-outline text-light-primary focus:ring-light-primary"></label>';
    }).join('');
  }

  function bannerHtml() {
    if (!items.site_banner_enabled) return '';
    var v = function (k) { return items[k] ? items[k].value : ''; };
    return '<details class="rounded border border-light-outline-variant bg-light-surface-container-low"' + (v('site_banner_enabled') ? ' open' : '') + '>' +
      '<summary class="cursor-pointer px-gutter-md py-gutter-sm font-title text-title-md text-light-on-surface">Thông báo đầu trang ' +
      '<span class="font-label text-label-sm ' + (v('site_banner_enabled') ? 'text-light-primary' : 'text-light-outline') + '">' + (v('site_banner_enabled') ? '• Đang hiện' : '• Đang tắt') + '</span></summary>' +
      '<div class="px-gutter-md pb-gutter-md flex flex-col gap-gutter-sm">' +
      '<label class="flex items-center gap-gutter-sm font-body text-body-sm"><input id="bn-enabled" type="checkbox"' + (v('site_banner_enabled') ? ' checked' : '') + ' class="w-4 h-4 rounded-sm border-light-outline text-light-primary"> Hiện thanh thông báo trên mọi trang công khai</label>' +
      '<textarea id="bn-text" rows="2" maxlength="300" class="' + INPUT + '" placeholder="vd: Website bảo trì 22:00–23:00 tối nay">' + esc(v('site_banner_text')) + '</textarea>' +
      '<div class="grid grid-cols-1 sm:grid-cols-3 gap-gutter-sm">' +
      '<select id="bn-level" class="' + INPUT + '" aria-label="Mức thông báo">' + [['INFO', 'Tin thường'], ['WARN', 'Thay đổi lịch / lưu ý'], ['URGENT', 'Khẩn']].map(function (o) {
        return '<option value="' + o[0] + '"' + (v('site_banner_level') === o[0] ? ' selected' : '') + '>' + o[1] + '</option>'; }).join('') + '</select>' +
      '<input id="bn-link" class="' + INPUT + '" placeholder="Liên kết (không bắt buộc)" value="' + esc(v('site_banner_link')) + '">' +
      '<input id="bn-until" type="date" class="' + INPUT + '" aria-label="Tự ẩn sau ngày" value="' + esc(v('site_banner_until')) + '"></div>' +
      '<div class="flex justify-end"><button type="button" id="bn-save" class="' + A.BTN_MD_PRIMARY + '">Lưu thông báo</button></div></div></details>';
  }

  function securityHtml() {
    var keys = Object.keys(items).filter(function (k) { return items[k].group === 'SECURITY'; });
    if (!keys.length) return '';
    return '<details class="rounded border border-light-outline-variant bg-light-surface-container-low"><summary class="cursor-pointer px-gutter-md py-gutter-sm font-title text-title-md text-light-on-surface">Bảo mật đăng nhập</summary>' +
      '<div class="px-gutter-md pb-gutter-md grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + keys.map(function (k) {
        var it = items[k];
        return '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface">' + esc(it.label) +
          '<input data-sec="' + k + '" type="number" min="' + it.min + '" max="' + it.max + '" value="' + esc(it.value) + '" class="' + INPUT + '">' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(it.help) + ' (' + it.min + '–' + it.max + ')</span></label>';
      }).join('') + '<div class="sm:col-span-2 flex justify-end"><button type="button" id="sec-save" class="' + A.BTN_MD_PRIMARY + '">Lưu tham số bảo mật</button></div></div></details>';
  }

  var CONTACT = [['email', 'Email liên hệ', 'email'], ['phone', 'Số điện thoại', 'tel'], ['phoneOwner', 'Người nghe máy', 'text'], ['hours', 'Giờ hỗ trợ', 'text'],
    ['facebook', 'Facebook', 'url'], ['zalo', 'Zalo', 'url'], ['telegram', 'Telegram', 'url'], ['tiktok', 'TikTok', 'url']];
  function contactHtml() {
    if (!items.contact) return '';
    var c = items.contact.value || {};
    return '<details class="rounded border border-light-outline-variant bg-light-surface-container-low"><summary class="cursor-pointer px-gutter-md py-gutter-sm font-title text-title-md text-light-on-surface">Thông tin liên hệ trên trang công khai</summary>' +
      '<div class="px-gutter-md pb-gutter-md flex flex-col gap-gutter-sm"><p class="font-body text-body-sm text-light-on-surface-variant">Hiện ở trang Liên hệ. Để trống mục nào thì trang giữ nội dung mặc định của thiết kế.</p>' +
      '<div class="grid grid-cols-1 sm:grid-cols-2 gap-gutter-sm">' + CONTACT.map(function (f) {
        return '<label class="flex flex-col gap-0.5 font-label text-label-sm text-light-on-surface">' + esc(f[1]) +
          '<input data-contact-field="' + f[0] + '" type="' + f[2] + '" value="' + esc(c[f[0]] || '') + '" class="' + INPUT + '"></label>';
      }).join('') + '</div><div class="flex justify-end"><button type="button" id="contact-save" class="' + A.BTN_MD_PRIMARY + '">Lưu thông tin liên hệ</button></div></div></details>';
  }

  function renderControls() {
    var first = document.querySelector('[data-setting]');
    var box = first ? first.closest('.flex.flex-col.gap-gutter-sm') : document.getElementById('control-box');
    if (!box) return;
    box.id = 'control-box';
    box.innerHTML = (A.can('CONFIG') ? switchesHtml() : '') + bannerHtml() + (A.can('CONFIG') ? securityHtml() + contactHtml() : '');
  }

  function loadSettings() {
    return api.get('/api/admin/settings').then(function (d) {
      items = {};
      d.items.forEach(function (it) { items[it.key] = it; });
      settings = d.settings;
      renderControls();
    });
  }

  function putSettings(btn, body, msg) {
    return A.action(btn, api.put('/api/admin/settings', body), function (r) { return r.changed.length ? msg : 'Không có thay đổi'; }).then(loadSettings);
  }

  document.addEventListener('change', function (e) {
    var cb = e.target.closest('[data-setting]');
    if (!cb) return;
    var key = cb.getAttribute('data-setting'), value = cb.checked;
    var go = function () {
      var body = {};
      body[key] = value;
      api.put('/api/admin/settings', body).then(function () { ui.toast((value ? 'Đã bật: ' : 'Đã tắt: ') + items[key].label); loadSettings(); },
        function (er) { cb.checked = !value; ui.toast(er.message, 'error'); });
    };
    var risky = { maintenance_mode: value, registration_open: !value, ai_enabled: !value };
    if (risky[key]) {
      var desc = key === 'maintenance_mode' ? 'Khách và thành viên sẽ không xem được nội dung công khai cho tới khi tắt. Admin và Leader vẫn đăng nhập được.'
        : key === 'registration_open' ? 'Sinh viên sẽ không tự đăng ký tài khoản được nữa.' : 'Trợ lý và nhập liệu sẽ chỉ dùng bộ quy tắc, không gọi AI.';
      ui.confirm((value ? 'Bật ' : 'Tắt ') + items[key].label.toLowerCase() + '?', desc, 'Đồng ý').then(function (ok) { if (ok) go(); else cb.checked = !value; });
    } else go();
  });

  document.addEventListener('click', function (e) {
    var t = e.target, x;
    if ((x = t.closest('#bn-save'))) {
      putSettings(x, {
        site_banner_enabled: document.getElementById('bn-enabled').checked, site_banner_text: document.getElementById('bn-text').value.trim(),
        site_banner_level: document.getElementById('bn-level').value, site_banner_link: document.getElementById('bn-link').value.trim(),
        site_banner_until: document.getElementById('bn-until').value
      }, 'Đã lưu thông báo đầu trang');
      return;
    }
    if ((x = t.closest('#contact-save'))) {
      var c = {};
      document.querySelectorAll('[data-contact-field]').forEach(function (i) { if (i.value.trim()) c[i.getAttribute('data-contact-field')] = i.value.trim(); });
      putSettings(x, { contact: c }, 'Đã lưu thông tin liên hệ');
      return;
    }
    if ((x = t.closest('#sec-save'))) {
      var body = {};
      document.querySelectorAll('[data-sec]').forEach(function (i) { body[i.getAttribute('data-sec')] = parseInt(i.value, 10); });
      putSettings(x, body, 'Đã lưu tham số bảo mật');
      return;
    }
  });

  A.ready.then(function () {
    if (A.denied) return;
    if (!A.can('CONFIG')) {
      var sw = document.querySelector('[data-setting]');
      var sec = sw && sw.closest('section');
      if (sec) { var p = sec.querySelector('p'); if (p) p.textContent = 'Leader chỉnh được thông báo đầu trang; công tắc hệ thống do Admin điều khiển.'; }
    }
    loadSettings().catch(function (e) { ui.toast(e.message, 'error'); });
  });
})();
