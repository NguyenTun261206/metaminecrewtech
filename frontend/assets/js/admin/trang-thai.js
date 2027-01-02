/* Admin › Sức khỏe hệ thống: dung lượng database, dịch vụ kết nối, cảnh báo */
(function () {
  if (!MMC.admin) return;
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, A = MMC.admin;
  function mb(b) { return (b / 1048576).toFixed(b > 10485760 ? 0 : 1) + ' MB'; }
  function row(label, value, ok) {
    return '<li class="flex items-center justify-between gap-gutter-sm py-2 border-b border-light-outline-variant"><span class="font-body text-body-md">' + label + '</span>' +
      '<span class="inline-flex items-center gap-1 font-label text-label-md ' + (ok === false ? 'text-light-primary' : ok ? 'text-light-secondary' : 'text-light-on-surface') + '">' +
      (ok != null ? '<span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + (ok ? 'check_circle' : 'error') + '</span>' : '') + value + '</span></li>';
  }
  function load() {
    return api.get('/api/admin/health').then(function (h) {
      var lv = { ERROR: 'border-light-error bg-light-error-container text-light-on-error-container', WARN: 'border-light-primary bg-light-surface-container-low text-light-on-surface', INFO: 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface-variant' };
      document.getElementById('health-warn').innerHTML = h.warnings.length ? h.warnings.map(function (w) {
        return '<p class="px-gutter-md py-gutter-sm rounded border font-body text-body-md flex gap-2 ' + lv[w.level] + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">' + (w.level === 'INFO' ? 'info' : 'warning') + '</span>' + esc(w.text) + '</p>';
      }).join('') : '<p class="px-gutter-md py-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-md text-light-secondary flex gap-2"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">verified</span>Mọi thứ đang ổn.</p>';
      var kpi = function (n, l) { return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col"><span class="font-headline text-headline-md tabular-nums">' + n + '</span><span class="font-label text-label-sm text-light-on-surface-variant">' + l + '</span></div>'; };
      document.getElementById('health-kpis').innerHTML = kpi(h.online + '/' + h.users, 'Đang online / tài khoản') + kpi(h.dbLatencyMs + ' ms', 'Database phản hồi') +
        kpi(h.memoryUsedMb + '/' + h.memoryMaxMb + ' MB', 'Bộ nhớ máy chủ') + kpi(Math.floor(h.uptimeMinutes / 60) + ' giờ ' + (h.uptimeMinutes % 60) + ' phút', 'Máy chủ đã chạy');
      var pct = Math.min(100, h.dbPercent);
      document.getElementById('health-db').innerHTML = '<div class="flex justify-between font-label text-label-md"><span>' + mb(h.dbBytes) + ' / ' + h.dbLimitMb + ' MB</span><span class="tabular-nums">' + h.dbPercent + '%</span></div>' +
        '<div class="h-3 rounded-full bg-light-surface-container-high overflow-hidden" role="progressbar" aria-valuenow="' + pct + '" aria-valuemin="0" aria-valuemax="100" aria-label="Dung lượng database"><div class="h-full ' + (pct >= 80 ? 'bg-light-error' : 'bg-light-primary') + '" style="width:' + pct + '%"></div></div>' +
        '<ul class="flex flex-col">' + row('Ảnh lưu trong database', mb(h.mediaBytes)) + row('Tài liệu lưu trong database', mb(h.documentBytes)) +
        h.tables.map(function (t) { return row('Bảng ' + esc(t.name), mb(t.bytes)); }).join('') + '</ul>';
      var en = h.environment || {};
      document.getElementById('health-svc').innerHTML = '<h3 class="font-title text-title-md">Môi trường</h3><ul class="flex flex-col">' +
        row('Máy chủ', esc(en.platform || '') + (en.os && en.platform !== en.os ? ' · ' + esc(en.os) : '') + (en.cpus ? ' · ' + en.cpus + ' CPU' : '') + (en.ramMb ? ' · ' + (en.ramMb / 1024).toFixed(1) + ' GB RAM' : '')) +
        row('Database', esc(en.database || '') + (en.dbVersion ? ' ' + esc(String(en.dbVersion).split(' ')[0]) : '')) +
        (en.diskFreeGb != null ? row('Ổ đĩa còn trống', en.diskFreeGb + ' / ' + en.diskTotalGb + ' GB', en.diskFreePercent == null || en.diskFreePercent >= 10) : '') +
        (en.tlsDaysLeft != null ? row('Chứng chỉ HTTPS', 'còn ' + en.tlsDaysLeft + ' ngày (tự gia hạn)', en.tlsDaysLeft >= 14) : '') +
        (en.lastDump ? row('Sao lưu database hằng đêm trên máy', esc(A.fmtDateTime(en.lastDumpAt)) + ' · ' + en.lastDumpMb + ' MB', Date.now() - new Date(en.lastDumpAt) < 2 * 864e5) : '') +
        row('AI Ollama trên máy chủ', esc(en.ollama || 'Không có') + (h.ollama ? ' · <a class="underline" href="ai-ollama.html">quản lý</a>' : ''), h.ollama ? true : null) +
        row('Java', esc(en.java || '')) + '</ul><h3 class="font-title text-title-md pt-gutter-sm">Dịch vụ</h3><ul class="flex flex-col">' +
        row('Nơi lưu ảnh & tệp', h.storage === 'Cloudinary' ? 'Cloudinary (ngoài database)' : 'Trong database', h.storage === 'Cloudinary') +
        row('Khóa AI đang bật', h.aiKeys + ' khóa' + (h.ollama && !h.aiKeys ? ' (đang dùng Ollama)' : ''), h.aiKeys > 0 || h.ollama) + (h.configFromFile && h.configFromFile.length ? '<li class="py-2 font-body text-body-sm text-light-on-surface-variant break-words">Biến đọc từ Secret File / .env: ' + h.configFromFile.map(esc).join(', ') + '</li>' : '') +
        row('Lượt gọi AI 24 giờ', h.aiCalls24h + ' (lỗi ' + h.aiErrors24h + ')' + (h.aiPaused ? ' · đang tạm nghỉ 10 phút' : ''), h.aiErrors24h * 2 <= Math.max(1, h.aiCalls24h)) +
        (h.aiLastError ? '<li class="py-2 font-body text-body-sm text-light-primary break-words">Lỗi gần nhất của khóa AI: ' + esc(h.aiLastError) + '</li>' : '') +
        (h.aiErrorBy && h.aiErrorBy.length ? '<li class="py-2 font-body text-body-sm text-light-on-surface-variant">Lỗi nhiều ở: ' + h.aiErrorBy.map(function (x) { return esc(x.assistant) + ' (' + x.n + ')'; }).join(', ') + '</li>' : '') +
        row('Gửi email', h.mail ? 'Đã cấu hình' : 'Chưa cấu hình', h.mail) +
        row('Thông báo Telegram', h.telegram ? 'Đã bật bot' : 'Chưa bật (TELEGRAM_BOT_TOKEN)', h.telegram) +
        row('Đệm trang công khai', h.publicCache + ' trang đang đệm') +
        row('Lỗi giao diện 24 giờ', h.clientErrors24h + ' lần', h.clientErrors24h < 20) +
        row('Sao lưu gần nhất', h.lastBackup ? esc(A.fmtDateTime(h.lastBackup.createdAt)) : 'Chưa có', !!h.lastBackup) +
        row('Sao lưu lên Google Drive', h.drive === 'OAUTH' ? 'Đã bật (tài khoản Gmail)' : h.drive === 'SERVICE_ACCOUNT' ? 'Đã bật (service account)' : 'Chưa bật (GOOGLE_DRIVE_*)', !!h.drive) +
        (h.driveLastError ? '<li class="py-2 font-body text-body-sm text-light-primary break-words">Lần gửi Drive gần nhất lỗi: ' + esc(h.driveLastError) + '</li>' : (h.driveLastAt ? '<li class="py-2 font-body text-body-sm text-light-secondary">Gửi Drive thành công lúc ' + esc(A.fmtDateTime(h.driveLastAt)) + '</li>' : '')) + '</ul>' +
        '<p class="font-body text-body-sm text-light-on-surface-variant">Máy chủ tự kiểm tra mỗi giờ và báo vào chuông của Admin khi có cảnh báo. Trang công khai cho mọi người: <a class="underline text-light-secondary" href="../tinh-trang.html" target="_blank" rel="noopener">Tình trạng hệ thống</a>.</p>';
    });
  }
  // Lỗi giao diện do trình duyệt người dùng gửi về
  function loadErrors() {
    var host = document.getElementById('client-errors');
    if (!host) {
      host = document.createElement('section'); host.id = 'client-errors';
      host.className = 'p-gutter-lg rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-gutter-sm';
      var anchor = document.getElementById('health-svc').closest('.grid') || document.getElementById('health-svc');
      anchor.parentNode.insertBefore(host, anchor.nextSibling);
    }
    return api.get('/api/admin/client-errors').then(function (d) {
      host.innerHTML = '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><div class="flex flex-col"><h2 class="font-title text-title-lg">Lỗi giao diện</h2>' +
        '<span class="font-body text-body-sm text-light-on-surface-variant">Lỗi JavaScript trình duyệt người dùng gặp phải (đã bỏ tham số URL). ' + d.last24h + ' lần trong 24 giờ.</span></div>' +
        (d.errors.length ? '<button type="button" id="ce-clear" class="' + A.BTN_SM + '">Xóa danh sách</button>' : '') + '</div>' +
        (d.errors.length ? '<ul class="flex flex-col gap-gutter-xs">' + d.errors.map(function (e) {
          return '<li class="p-gutter-sm rounded border border-light-outline-variant"><details><summary class="cursor-pointer flex flex-wrap justify-between gap-gutter-xs font-body text-body-sm"><span class="font-mono text-mono-sm break-all">' + esc(e.message) + '</span>' +
            '<span class="text-light-on-surface-variant">' + e.hits + ' lần · ' + esc(e.page || '') + ' · ' + esc(A.fmtDateTime(e.lastAt)) + '</span></summary>' +
            '<pre class="mt-1 p-gutter-sm rounded bg-light-surface-container-low font-mono text-[12px] whitespace-pre-wrap break-all">' + esc((e.source ? e.source + '\n' : '') + (e.stack || '') + '\n' + (e.userAgent || '') + (e.userName ? '\nNgười dùng: ' + e.userName : '')) + '</pre></details></li>';
        }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-secondary">Không có lỗi nào được ghi nhận.</p>');
      var c = document.getElementById('ce-clear');
      if (c) c.addEventListener('click', function () { A.action(c, api.del('/api/admin/client-errors'), 'Đã xóa').then(loadErrors); });
    });
  }
  var rb = document.getElementById('health-refresh');
  if (rb) rb.addEventListener('click', function () { ui.load('health-warn', load); });
  A.ready.then(function () { if (!A.denied) ui.load('health-warn', function () { return load().then(loadErrors); }); });
})();
