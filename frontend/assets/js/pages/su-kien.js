/* Sự kiện công khai: sắp diễn ra / đã qua, thành viên đăng ký hoặc hủy đăng ký */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var scope = 'upcoming', events = [], mine = [];
  var DOW = ['Chủ nhật', 'Thứ 2', 'Thứ 3', 'Thứ 4', 'Thứ 5', 'Thứ 6', 'Thứ 7'];

  function tabs() {
    document.getElementById('event-tabs').innerHTML = [['upcoming', 'Sắp diễn ra'], ['past', 'Đã diễn ra']].map(function (t) {
      var on = t[0] === scope;
      return '<button type="button" data-scope="' + t[0] + '" aria-pressed="' + on + '" class="px-gutter-md py-2 rounded border font-label text-label-md ' +
        (on ? 'border-light-primary bg-light-primary text-light-on-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container') + '">' + t[1] + '</button>';
    }).join('');
  }

  function card(ev) {
    var d = new Date(ev.eventDate + 'T00:00:00');
    var past = scope === 'past';
    var isMine = mine.indexOf(ev.id) >= 0;
    var full = ev.capacity && ev.registered >= ev.capacity;
    var count = ev.registered + (ev.registrations || 0);
    var action;
    if (past) action = '<span class="font-label text-label-sm text-light-on-surface-variant">Đã diễn ra' + (isMine ? ' • Bạn đã tham gia' : '') + '</span>';
    else if (isMine) action = '<span class="inline-flex items-center gap-1 font-label text-label-md text-light-secondary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">check_circle</span>Bạn đã đăng ký</span>' +
      '<button type="button" data-cancel="' + ev.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary hover:underline">Hủy đăng ký</button>';
    else if (!ev.isOpen) action = '<span class="font-label text-label-sm text-light-on-surface-variant">Đã đóng đăng ký</span>';
    else if (full) action = '<span class="font-label text-label-sm text-light-primary">Đã đủ số lượng</span>';
    else action = '<button type="button" data-register="' + ev.id + '" class="' + ui.BTN_PRIMARY + '">Đăng ký tham gia</button>';
    return '<article id="su-kien-' + ev.id + '" data-component-id="card-elevated" class="scroll-mt-24 p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md">' +
      '<div class="flex items-start gap-gutter-md">' +
      '<div class="w-16 shrink-0 rounded border border-light-outline-variant text-center overflow-hidden"><div class="bg-light-primary text-light-on-primary font-label text-label-sm py-0.5">Th ' + (d.getMonth() + 1) + '</div>' +
      '<div class="font-headline text-headline-md text-light-on-surface py-1 tabular-nums">' + d.getDate() + '</div></div>' +
      '<div class="flex flex-col gap-gutter-xs min-w-0"><h2 data-design-text-token="title-lg" class="font-title text-title-lg text-light-on-surface">' + esc(ev.title) + '</h2>' +
      '<span class="font-label text-label-md text-light-on-surface-variant">' + DOW[d.getDay()] + ', ' + ui.fmtDate(ev.eventDate) + (ev.startTime ? ' • ' + esc(ev.startTime) + (ev.endTime ? '–' + esc(ev.endTime) : '') : '') + (ev.location ? ' • ' + esc(ev.location) : '') + '</span></div></div>' +
      (ev.description ? '<p class="font-body text-body-md text-light-on-surface-variant whitespace-pre-line">' + esc(ev.description) + '</p>' : '') +
      '<div class="flex flex-wrap items-center justify-between gap-gutter-sm pt-gutter-sm border-t border-light-outline-variant">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + count + ' người đăng ký' + (ev.capacity ? ' / ' + ev.capacity + ' chỗ' : '') + '</span>' +
      '<div class="flex flex-wrap items-center gap-gutter-sm">' + action + '</div></div></article>';
  }

  function load() {
    return api.get('/api/public/events' + (scope === 'past' ? '?scope=past' : '')).then(function (d) {
      events = d.events;
      mine = d.mine || [];
      document.getElementById('event-count').textContent = events.length + ' sự kiện';
      ui.renderInto('events-list', events.length ? events.map(card).join('')
        : ui.emptyBox(scope === 'past' ? 'Chưa có sự kiện nào đã diễn ra.' : 'Chưa có sự kiện sắp diễn ra. Bạn quay lại sau nhé!'));
    });
  }

  document.addEventListener('click', function (e) {
    var t = e.target.closest('[data-scope]');
    if (t) { scope = t.getAttribute('data-scope'); tabs(); ui.load('events-list', load); return; }
    var r = e.target.closest('[data-register]');
    if (r) {
      if (!MMC.Auth.token()) {
        ui.toast('Bạn cần đăng nhập để đăng ký sự kiện');
        setTimeout(function () { location.href = 'dang-nhap.html?next=' + encodeURIComponent('/su-kien.html'); }, 900);
        return;
      }
      var ev = events.filter(function (x) { return String(x.id) === r.getAttribute('data-register'); })[0];
      ui.modal({
        title: 'Đăng ký: ' + ev.title, submitLabel: 'Xác nhận đăng ký',
        description: 'Họ tên, email và trường lấy từ tài khoản của bạn. Ban tổ chức dùng số điện thoại để liên hệ khi cần.',
        fields: [{ name: 'phone', label: 'Số điện thoại (không bắt buộc)', type: 'tel' }].concat((ev.formFields || []).map(function (f) {
          return { name: 'ans_' + f.key, label: f.label, required: f.required && f.type !== 'checkbox', type: f.type === 'select' ? 'select' : f.type,
            options: f.type === 'select' ? [{ value: '', label: '— Chọn —' }].concat(f.options.map(function (o) { return { value: o, label: o }; })) : undefined, rows: 3 };
        })).concat([{ name: 'note', label: 'Ghi chú cho ban tổ chức', type: 'textarea', rows: 2 }]),
        onSubmit: function (v) {
          var body = { phone: v.phone || undefined, note: v.note, answers: {} };
          (ev.formFields || []).forEach(function (f) { body.answers[f.key] = v['ans_' + f.key]; });
          return api.post('/api/events/' + ev.id + '/register', body).then(function (res) { ui.toast(res.message); load(); });
        }
      });
      return;
    }
    var c = e.target.closest('[data-cancel]');
    if (c) {
      ui.confirm('Hủy đăng ký sự kiện này?', 'Bạn có thể đăng ký lại nếu sự kiện còn mở.', 'Hủy đăng ký').then(function (ok) {
        if (ok) api.del('/api/events/' + c.getAttribute('data-cancel') + '/register').then(function () { ui.toast('Đã hủy đăng ký'); load(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });

  tabs();
  ui.load('events-list', load);
})();
