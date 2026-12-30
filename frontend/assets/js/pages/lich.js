/* Lịch chung: lịch tháng (máy tính) / danh sách (điện thoại), lọc theo loại, thêm vào Google Calendar, tải .ics */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var IN_ADMIN = /\/admin\//.test(location.pathname);
  if (!MMC.Auth.token()) { location.replace((IN_ADMIN ? '../' : '') + 'dang-nhap.html?next=' + encodeURIComponent(location.pathname)); return; }

  var TYPES = {
    EVENT: ['Sự kiện', 'event', 'bg-light-primary text-light-on-primary'],
    TASK: ['Hạn việc', 'task_alt', 'bg-light-secondary text-light-on-secondary'],
    ATTENDANCE: ['Điểm danh', 'how_to_reg', 'bg-light-tertiary text-light-on-tertiary'],
    APPOINTMENT: ['Lịch hẹn', 'schedule', 'bg-light-inverse-surface text-light-inverse-on-surface'],
    MENTOR: ['Mentor 1-1', 'co_present', 'bg-light-primary-container text-light-on-primary'],
    STUDY: ['Học nhóm', 'groups', 'bg-light-secondary-container text-light-on-secondary-container'],
    LOAN: ['Hạn trả đồ', 'inventory_2', 'bg-light-surface-variant text-light-on-surface-variant']
  };
  var MONTHS = ['tháng 1', 'tháng 2', 'tháng 3', 'tháng 4', 'tháng 5', 'tháng 6', 'tháng 7', 'tháng 8', 'tháng 9', 'tháng 10', 'tháng 11', 'tháng 12'];
  var today = new Date(); today.setHours(0, 0, 0, 0);
  var cur = new Date(today.getFullYear(), today.getMonth(), 1);
  var off = {}, items = [];
  try { off = JSON.parse(localStorage.getItem('mmc_cal_off') || '{}') || {}; } catch (e) {}

  function iso(d) { return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0'); }
  function href(link) {
    if (!link) return '#';
    if (!IN_ADMIN) return link;
    if (/^admin\//.test(link)) return link.slice(6);
    if (/^(cong-dong|chat|thu-vien|ho-so|thong-bao|lich|mentor|thu-thach|khoa-hoc)\.html/.test(link)) return link;
    return '../' + link;
  }
  function target(link) { return IN_ADMIN && link && !/^admin\/|^(cong-dong|chat|thu-vien|ho-so|thong-bao|lich|mentor|thu-thach|khoa-hoc)\.html/.test(link) ? ' target="_blank" rel="noopener"' : ''; }
  function chip(it, compact) {
    var t = TYPES[it.type] || TYPES.EVENT;
    var time = it.start ? it.start + (it.end ? '–' + it.end : '') + ' ' : '';
    return '<a href="' + esc(href(it.link)) + '"' + target(it.link) + ' title="' + esc(time + it.title + (it.where ? ' · ' + it.where : '')) + '" class="block truncate rounded px-1.5 py-0.5 font-label text-label-sm ' + t[2] +
      (it.done ? ' line-through opacity-70' : '') + (it.mine || it.type !== 'EVENT' ? '' : ' opacity-80') + '">' + (compact ? '' : '') + esc(time + it.title) + '</a>';
  }
  function renderFilters() {
    document.getElementById('cal-filters').innerHTML = Object.keys(TYPES).map(function (k) {
      var on = !off[k], n = items.filter(function (i) { return i.type === k; }).length;
      return '<button type="button" data-type="' + k + '" aria-pressed="' + on + '" class="inline-flex items-center gap-1.5 h-10 px-gutter-sm rounded border font-label text-label-md ' +
        (on ? 'border-light-outline bg-light-surface-container-lowest text-light-on-surface' : 'border-light-outline-variant text-light-on-surface-variant line-through') + '">' +
        '<span class="w-3 h-3 rounded-sm ' + TYPES[k][2].split(' ')[0] + '" aria-hidden="true"></span>' + TYPES[k][0] + ' <span class="text-light-on-surface-variant">' + n + '</span></button>';
    }).join('');
  }
  function render() {
    document.getElementById('cal-title').textContent = MONTHS[cur.getMonth()] + ' ' + cur.getFullYear();
    var shown = items.filter(function (i) { return !off[i.type]; });
    var byDay = {};
    shown.forEach(function (i) { (byDay[i.date] = byDay[i.date] || []).push(i); });
    var start = new Date(cur); start.setDate(1 - ((cur.getDay() + 6) % 7));
    var cells = [];
    for (var k = 0; k < 42; k++) {
      var d = new Date(start); d.setDate(start.getDate() + k);
      if (k === 35 && d.getMonth() !== cur.getMonth()) break;
      var key = iso(d), list = byDay[key] || [], inMonth = d.getMonth() === cur.getMonth(), isToday = d.getTime() === today.getTime();
      cells.push('<div class="min-h-[112px] p-1.5 border-b border-r border-light-outline-variant flex flex-col gap-1 ' + (inMonth ? '' : 'bg-light-surface-container-low') + '">' +
        '<span class="self-start inline-flex items-center justify-center min-w-[26px] h-[26px] px-1 rounded-full font-label text-label-sm ' +
        (isToday ? 'bg-light-primary text-light-on-primary' : inMonth ? 'text-light-on-surface' : 'text-light-outline') + '">' + d.getDate() + '</span>' +
        list.slice(0, 3).map(function (i) { return chip(i, true); }).join('') +
        (list.length > 3 ? '<span class="font-label text-label-sm text-light-on-surface-variant">+' + (list.length - 3) + ' mục khác</span>' : '') + '</div>');
    }
    document.getElementById('cal-grid').innerHTML = cells.join('');
    // Điện thoại: danh sách theo ngày trong tháng
    var monthItems = shown.filter(function (i) { return i.date.slice(0, 7) === iso(cur).slice(0, 7); });
    var days = {};
    monthItems.forEach(function (i) { (days[i.date] = days[i.date] || []).push(i); });
    document.getElementById('cal-list').innerHTML = Object.keys(days).sort().map(function (k) {
      var d = new Date(k + 'T00:00:00');
      return '<li class="p-gutter-md flex flex-col gap-gutter-xs"><span class="font-label text-label-md ' + (d.getTime() === today.getTime() ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' +
        ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'][d.getDay()] + ', ' + d.getDate() + '/' + (d.getMonth() + 1) + '</span>' +
        days[k].map(function (i) {
          var t = TYPES[i.type] || TYPES.EVENT;
          return '<a href="' + esc(href(i.link)) + '"' + target(i.link) + ' class="flex items-start gap-gutter-sm py-1"><span class="material-symbols-outlined text-[20px] text-light-primary" aria-hidden="true">' + t[1] + '</span>' +
            '<span class="flex flex-col"><span class="font-label text-label-lg text-light-on-surface ' + (i.done ? 'line-through' : '') + '">' + esc(i.title) + '</span>' +
            '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc([t[0], i.start ? i.start + (i.end ? '–' + i.end : '') : 'Cả ngày', i.where].filter(Boolean).join(' · ')) + '</span></span></a>';
        }).join('') + '</li>';
    }).join('') || '<li class="p-gutter-md font-body text-body-md text-light-on-surface-variant">Tháng này chưa có lịch nào.</li>';
    var e = document.getElementById('cal-empty');
    e.hidden = monthItems.length > 0;
    e.textContent = 'Tháng này chưa có sự kiện, hạn việc hay buổi điểm danh nào.';
    renderFilters();
  }
  function load() {
    var from = new Date(cur); from.setDate(1 - ((cur.getDay() + 6) % 7));
    var to = new Date(from); to.setDate(from.getDate() + 42);
    document.getElementById('cal-grid').innerHTML = '<p class="col-span-7 p-gutter-md font-body text-body-sm text-light-on-surface-variant">Đang tải…</p>';
    api.get('/api/calendar?from=' + iso(from) + '&to=' + iso(to)).then(function (d) { items = d.items; render(); }, function (er) { ui.toast(er.message, 'error'); });
  }
  document.getElementById('cal-prev').addEventListener('click', function () { cur = new Date(cur.getFullYear(), cur.getMonth() - 1, 1); load(); });
  document.getElementById('cal-next').addEventListener('click', function () { cur = new Date(cur.getFullYear(), cur.getMonth() + 1, 1); load(); });
  document.getElementById('cal-today').addEventListener('click', function () { cur = new Date(today.getFullYear(), today.getMonth(), 1); load(); });
  document.getElementById('cal-filters').addEventListener('click', function (e) {
    var b = e.target.closest('[data-type]'); if (!b) return;
    var k = b.getAttribute('data-type'); off[k] = !off[k];
    try { localStorage.setItem('mmc_cal_off', JSON.stringify(off)); } catch (er) {}
    render();
  });
  document.getElementById('cal-download').addEventListener('click', function () {
    var base = (window.MMC_CONFIG && MMC_CONFIG.API_BASE) || '';
    fetch(base + '/api/calendar/export', { headers: { Authorization: 'Bearer ' + MMC.Auth.token() } }).then(function (r) {
      if (!r.ok) throw new Error('Không tải được lịch');
      return r.blob();
    }).then(function (b) {
      var a = document.createElement('a'); a.href = URL.createObjectURL(b); a.download = 'lich-meta-mind-crew.ics'; document.body.appendChild(a); a.click();
      setTimeout(function () { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
    }).catch(function (er) { ui.toast(er.message, 'error'); });
  });
  document.getElementById('cal-subscribe').addEventListener('click', function () {
    api.get('/api/calendar/link').then(function (d) {
      var base = (window.MMC_CONFIG && MMC_CONFIG.API_BASE) || location.origin;
      var url = (base || location.origin) + d.path;
      var gcal = 'https://calendar.google.com/calendar/r?cid=' + encodeURIComponent(url.replace(/^https?:/, 'webcal:'));
      ui.modal({
        title: 'Thêm Lịch chung vào Google Calendar',
        description: 'Google Calendar tự cập nhật lịch này vài giờ một lần. Đường dẫn là riêng của bạn, đừng chia sẻ cho người khác.',
        html: '<div class="flex flex-col gap-gutter-sm"><label class="font-label text-label-md text-light-on-surface" for="cal-url">Đường dẫn lịch</label>' +
          '<div class="flex gap-gutter-xs"><input id="cal-url" readonly value="' + esc(url) + '" class="flex-1 min-w-0 h-11 px-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low font-body text-body-sm">' +
          '<button type="button" id="cal-copy" class="h-11 px-gutter-md rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">Sao chép</button></div>' +
          '<a href="' + esc(gcal) + '" target="_blank" rel="noopener" class="inline-flex items-center justify-center gap-2 h-11 px-gutter-md rounded bg-light-primary text-light-on-primary font-label text-label-md">Mở Google Calendar</a>' +
          '<p class="font-body text-body-sm text-light-on-surface-variant">Trên Google Calendar: Cài đặt › Thêm lịch › Từ URL, dán đường dẫn trên. Outlook, Apple Calendar cũng dùng được.</p>' +
          '<button type="button" id="cal-reset" class="self-start font-label text-label-sm text-light-primary hover:underline">Tạo đường dẫn mới (đường dẫn cũ ngừng hoạt động)</button></div>',
        submitLabel: 'Xong', onSubmit: function () {}
      });
      setTimeout(function () {
        var c = document.getElementById('cal-copy');
        if (c) c.addEventListener('click', function () {
          var i = document.getElementById('cal-url'); i.select();
          (navigator.clipboard ? navigator.clipboard.writeText(i.value) : Promise.reject()).then(function () { ui.toast('Đã sao chép đường dẫn'); }, function () { document.execCommand('copy'); ui.toast('Đã sao chép đường dẫn'); });
        });
        var r = document.getElementById('cal-reset');
        if (r) r.addEventListener('click', function () {
          api.post('/api/calendar/link/reset', {}).then(function (x) { document.getElementById('cal-url').value = (base || location.origin) + x.path; ui.toast(x.message); });
        });
      }, 50);
    }, function (er) { ui.toast(er.message, 'error'); });
  });
  load();
})();
