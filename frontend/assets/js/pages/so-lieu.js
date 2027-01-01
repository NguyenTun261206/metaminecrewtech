/* Cộng đồng trong số liệu (công khai): thành viên theo trường, tỉnh/thành, loại trường; dự án theo lĩnh vực; tăng trưởng 12 tháng.
   Chỉ số tổng hợp, không có thông tin cá nhân. Biểu đồ vẽ bằng HTML/SVG, mỗi biểu đồ có bảng số đi kèm cho trình đọc màn hình. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var app = document.getElementById('so-lieu-app');
  if (!app) return;
  var CAT = { 'cong-nghe': 'Công nghệ', 'giao-duc': 'Giáo dục', 'kinh-te': 'Kinh tế', 'thiet-ke': 'Thiết kế' };
  var STATUS = { PLANNING: 'Lên kế hoạch', DOING: 'Đang làm', DONE: 'Hoàn thành', PAUSED: 'Tạm dừng' };
  var num = function (n) { return ui.fmtNumber(n); };

  function card(title, sub, body, extra) {
    return '<section class="p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-md min-w-0' + (extra || '') + '">' +
      '<div class="flex flex-col gap-1"><h2 class="font-title text-title-lg text-light-on-surface">' + esc(title) + '</h2>' +
      (sub ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(sub) + '</p>' : '') + '</div>' + body + '</section>';
  }
  function kpi(icon, label, v) {
    return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex items-center gap-gutter-sm min-w-0">' +
      '<span class="w-11 h-11 rounded-full bg-light-surface-container-low inline-flex items-center justify-center shrink-0"><span class="material-symbols-outlined text-[24px] text-light-primary" aria-hidden="true">' + icon + '</span></span>' +
      '<span class="flex flex-col min-w-0"><span class="font-headline text-headline-md tabular-nums text-light-on-surface">' + num(v) + '</span>' +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(label) + '</span></span></div>';
  }
  function empty(t) { return '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(t) + '</p>'; }

  /** Thanh ngang: nhãn bên trái, thanh tỉ lệ, số ở cuối thanh. Một màu (độ lớn đọc theo chiều dài). */
  function bars(rows, total) {
    if (!rows.length) return empty('Chưa có dữ liệu.');
    var max = Math.max.apply(null, rows.map(function (r) { return r.value; })) || 1;
    return '<ul class="flex flex-col gap-gutter-sm">' + rows.map(function (r) {
      var pct = Math.max(2, Math.round(r.value * 100 / max));
      var share = total ? ' (' + Math.round(r.value * 100 / total) + '%)' : '';
      return '<li class="flex flex-col gap-1"><div class="flex items-baseline justify-between gap-gutter-sm"><span class="font-body text-body-sm text-light-on-surface truncate" title="' + esc(r.label) + '">' + esc(r.label) + '</span>' +
        '<span class="font-label text-label-md tabular-nums text-light-on-surface shrink-0">' + num(r.value) + '<span class="text-light-on-surface-variant">' + share + '</span></span></div>' +
        '<div class="h-2.5 rounded-full bg-light-surface-container-high overflow-hidden" aria-hidden="true"><div class="h-full rounded-full bg-light-primary" style="width:' + pct + '%"></div></div></li>';
    }).join('') + '</ul>';
  }

  /** Tăng trưởng: đường tổng thành viên cộng dồn + cột thành viên mới mỗi tháng. */
  function growthChart(g) {
    var W = 960, H = 300, L = 40, R = 16, T = 30, B = 30, iw = W - L - R, ih = H - T - B;
    var maxT = Math.max(1, Math.max.apply(null, g.map(function (x) { return x.total; })));
    var step = Math.pow(10, Math.floor(Math.log10(maxT))) || 1;
    var top = Math.ceil(maxT / step) * step; if (top / step < 3) { step /= 2; }
    var ticks = []; for (var v = 0; v <= top + 1e-9; v += step) ticks.push(Math.round(v * 100) / 100);
    var x = function (i) { return L + (g.length === 1 ? iw / 2 : i * iw / (g.length - 1)); };
    var y = function (v) { return T + ih - v * ih / top; };
    var bw = Math.max(6, iw / g.length * 0.45);
    var grid = ticks.map(function (t) {
      return '<line x1="' + L + '" x2="' + (W - R) + '" y1="' + y(t) + '" y2="' + y(t) + '" stroke="currentColor" class="text-light-outline-variant" stroke-width="1"/>' +
        '<text x="' + (L - 6) + '" y="' + (y(t) + 4) + '" text-anchor="end" class="fill-current text-light-on-surface-variant" font-size="13">' + t + '</text>';
    }).join('');
    var cols = g.map(function (p, i) {
      var h = p.joined * ih / top;
      return '<rect x="' + (x(i) - bw / 2) + '" y="' + (T + ih - h) + '" width="' + bw + '" height="' + h + '" rx="2" class="fill-current text-light-primary" opacity="0.28"><title>' + esc(p.label) + ': ' + p.joined + ' thành viên mới</title></rect>';
    }).join('');
    var path = g.map(function (p, i) { return (i ? 'L' : 'M') + x(i).toFixed(1) + ' ' + y(p.total).toFixed(1); }).join(' ');
    var dots = g.map(function (p, i) {
      return '<circle cx="' + x(i) + '" cy="' + y(p.total) + '" r="' + (i === g.length - 1 ? 4.5 : 3) + '" class="fill-current text-light-primary" stroke="#fff" stroke-width="1.5"><title>' + esc(p.label) + ': tổng ' + p.total + ' thành viên</title></circle>';
    }).join('');
    var labels = g.map(function (p, i) {
      return i % 2 === (g.length - 1) % 2 ? '<text x="' + x(i) + '" y="' + (H - 8) + '" text-anchor="middle" class="fill-current text-light-on-surface-variant" font-size="13">' + esc(p.label.slice(0, 2)) + '/' + esc(p.label.slice(5)) + '</text>' : '';
    }).join('');
    var last = g[g.length - 1];
    var endLabel = '<text x="' + Math.min(x(g.length - 1), W - R) + '" y="' + (y(last.total) - 10) + '" text-anchor="end" class="fill-current text-light-on-surface" font-size="14" font-weight="600">' + last.total + '</text>';
    return '<div class="flex flex-wrap gap-gutter-md font-label text-label-sm text-light-on-surface-variant" aria-hidden="true">' +
      '<span class="inline-flex items-center gap-1.5"><span class="w-4 h-0.5 bg-light-primary inline-block"></span>Tổng thành viên</span>' +
      '<span class="inline-flex items-center gap-1.5"><span class="w-3 h-3 rounded-sm bg-light-primary/30 inline-block"></span>Thành viên mới trong tháng</span></div>' +
      '<div class="overflow-x-auto"><svg viewBox="0 0 ' + W + ' ' + H + '" class="w-full min-w-[520px] h-auto max-h-[340px]" role="img" aria-label="Tăng trưởng thành viên 12 tháng, hiện có ' + last.total + ' thành viên">' +
      grid + cols + '<path d="' + path + '" fill="none" stroke="currentColor" class="text-light-primary" stroke-width="2.5" stroke-linejoin="round" stroke-linecap="round"/>' + dots + endLabel + labels + '</svg></div>' +
      '<details class="font-body text-body-sm"><summary class="cursor-pointer text-light-on-surface-variant">Xem bảng số</summary><div class="overflow-x-auto pt-gutter-sm"><table class="w-full text-left tabular-nums">' +
      '<thead><tr class="border-b border-light-outline-variant">' + ['Tháng', 'Thành viên mới', 'Tổng', 'Bài chia sẻ', 'Dự án', 'Sự kiện'].map(function (h) { return '<th class="py-1.5 pr-gutter-sm font-label text-label-sm text-light-on-surface-variant">' + h + '</th>'; }).join('') + '</tr></thead><tbody>' +
      g.map(function (p) { return '<tr class="border-b border-light-outline-variant"><td class="py-1 pr-gutter-sm">' + esc(p.label) + '</td><td class="pr-gutter-sm">' + p.joined + '</td><td class="pr-gutter-sm">' + p.total + '</td><td class="pr-gutter-sm">' + p.posts + '</td><td class="pr-gutter-sm">' + p.projects + '</td><td>' + p.events + '</td></tr>'; }).join('') +
      '</tbody></table></div></details>';
  }

  /** Hoạt động 6 tháng gần nhất: cột nhóm nhỏ theo loại (mỗi loại một hàng thanh, tránh rối màu). */
  function activity(g) {
    var last = g.slice(-6), kinds = [['posts', 'Bài chia sẻ'], ['projects', 'Dự án mới'], ['events', 'Sự kiện']];
    var any = last.some(function (p) { return p.posts || p.projects || p.events; });
    if (!any) return empty('6 tháng qua chưa có hoạt động nào được ghi nhận.');
    return '<div class="flex flex-col gap-gutter-md">' + kinds.map(function (k) {
      var max = Math.max(1, Math.max.apply(null, last.map(function (p) { return p[k[0]]; })));
      return '<div class="flex flex-col gap-1"><span class="font-label text-label-md text-light-on-surface">' + k[1] + '</span>' +
        '<div class="grid grid-cols-6 gap-1.5 items-end h-20 border-b border-light-outline-variant" role="img" aria-label="' + k[1] + ' 6 tháng: ' + last.map(function (p) { return p.label + ' ' + p[k[0]]; }).join(', ') + '">' +
        last.map(function (p) {
          var h = p[k[0]] ? Math.max(6, Math.round(p[k[0]] * 100 / max)) : 0;
          return '<div class="flex flex-col items-center justify-end h-full gap-0.5"><span class="font-label text-[11px] tabular-nums text-light-on-surface-variant">' + (p[k[0]] || '') + '</span>' +
            '<div class="w-full rounded-t bg-light-primary' + (h ? '' : ' opacity-0') + '" style="height:' + h + '%"></div></div>';
        }).join('') + '</div><div class="grid grid-cols-6 gap-1.5 font-label text-[11px] text-light-on-surface-variant text-center" aria-hidden="true">' +
        last.map(function (p) { return '<span>' + esc(p.label.slice(0, 2)) + '/' + esc(p.label.slice(5)) + '</span>'; }).join('') + '</div></div>';
    }).join('') + '</div>';
  }

  function render(d) {
    var t = d.totals;
    var catRows = d.byCategory.map(function (c) { return { label: CAT[c.key] || c.key || 'Khác', value: c.value }; });
    var stRows = d.projectStatus.map(function (c) { return { label: STATUS[c.key] || c.key, value: c.value }; });
    var schoolTotal = d.bySchool.reduce(function (a, r) { return a + r.value; }, 0);
    app.innerHTML =
      '<div class="grid grid-cols-2 lg:grid-cols-4 gap-gutter-md">' +
        kpi('groups', 'Thành viên', t.members) + kpi('school', 'Trường', t.schools) + kpi('workspaces', 'Dự án', t.projects) + kpi('event', 'Sự kiện', t.events) +
      '</div>' +
      card('Cộng đồng lớn lên thế nào', '12 tháng gần nhất', growthChart(d.growth)) +
      '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg">' +
        card('Thành viên theo trường', schoolTotal ? num(schoolTotal) + ' thành viên đã ghi trường' : '', bars(d.bySchool, schoolTotal)) +
        '<div class="flex flex-col gap-gutter-lg">' +
          card('Theo tỉnh/thành', '', bars(d.byProvince)) +
          card('Đại học, cao đẳng, học viện', '', bars(d.byKind)) +
        '</div>' +
      '</div>' +
      '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg">' +
        card('Dự án theo lĩnh vực', num(t.projects) + ' dự án đang công khai', bars(catRows, t.projects) + (stRows.length ? '<h3 class="font-label text-label-lg text-light-on-surface pt-gutter-sm">Tình trạng</h3>' + bars(stRows, t.projects) : '')) +
        card('Hoạt động 6 tháng gần nhất', num(t.posts) + ' bài chia sẻ, ' + num(t.registrations) + ' lượt đăng ký sự kiện từ trước tới nay', activity(d.growth)) +
      '</div>' +
      '<p class="font-label text-label-sm text-light-on-surface-variant">Cập nhật lúc ' + esc(new Date(d.updatedAt).toLocaleString('vi-VN', { hour: '2-digit', minute: '2-digit', day: '2-digit', month: '2-digit', year: 'numeric' })) +
        '. Chỉ gồm tài khoản đang hoạt động và dự án đã duyệt công khai; không hiện thông tin cá nhân.</p>';
  }

  ui.load('so-lieu-app', function () { return api.get('/api/public/community-stats', { auth: false }).then(render); });
})();
