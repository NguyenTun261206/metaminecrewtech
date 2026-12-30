/* Không gian Leader: hàng chờ duyệt, báo cáo vi phạm, nhóm phụ trách (thành viên, giao việc, thông báo) */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var IN_ADMIN = /\/admin\//.test(location.pathname), ROOT = IN_ADMIN ? '../' : '';
  var ov = null, queueTab = 'posts', groups = [], groupId = null, members = [], tasks = [];
  var CHIP_ON = 'border-light-primary bg-light-primary text-light-on-primary';
  var CHIP_OFF = 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface hover:bg-light-surface-container';
  var BTN_SM = 'inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-md text-light-on-surface hover:bg-light-surface-container-low disabled:opacity-50';
  var BTN_SM_PRIMARY = 'inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-primary bg-light-primary font-label text-label-md text-light-on-primary hover:bg-light-primary-container disabled:opacity-50';
  var STATUS = { TODO: 'Cần làm', DOING: 'Đang làm', DONE: 'Xong' };

  function deny(msg) {
    document.getElementById('leader-app').innerHTML = '<div class="p-gutter-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col items-start gap-gutter-md">' +
      '<p class="font-body text-body-md text-light-on-surface">' + esc(msg) + '</p>' +
      '<a href="' + ROOT + (Auth.token() ? 'cong-dong.html' : 'dang-nhap.html?next=%2Fadmin%2Fkhong-gian-leader.html') + '" class="' + ui.BTN_PRIMARY + '">' + (Auth.token() ? 'Về bảng tin cộng đồng' : 'Đăng nhập') + '</a></div>';
  }
  if (!Auth.token()) return deny('Bạn cần đăng nhập bằng tài khoản Leader hoặc Admin.');
  if (!Auth.isStaff()) return deny('Trang này dành cho Leader và Admin. Bạn vẫn có thể tham gia bảng tin và chat tổng của cộng đồng.');

  function chip(label, on, attr) {
    return '<button type="button" ' + attr + ' aria-pressed="' + on + '" class="px-gutter-md py-2 rounded border font-label text-label-md ' + (on ? CHIP_ON : CHIP_OFF) + '">' + label + '</button>';
  }
  function empty(msg) { return '<li class="p-gutter-lg rounded border border-dashed border-light-outline-variant text-center font-body text-body-sm text-light-on-surface-variant">' + esc(msg) + '</li>'; }

  // ---------------- Số liệu ----------------
  function loadOverview() {
    return api.get('/api/leader/overview').then(function (d) {
      ov = d;
      var k = d.kpis;
      var cards = [
        ['Thành viên trong nhóm', k.members, 'Tổng các nhóm bạn phụ trách', false],
        ['Bài chờ duyệt / tự ẩn', k.pendingPosts, 'Trong phạm vi của bạn', k.pendingPosts > 0],
        ['Báo cáo vi phạm', k.openReports, 'Nên xử lý trong 24 giờ', k.openReports > 0],
        ['Hồ sơ chờ duyệt', d.canReviewProfiles ? k.pendingProfiles : '—', 'Thành viên tự sửa hồ sơ', k.pendingProfiles > 0],
        ['Việc quá hạn', k.overdueTasks, 'Trên bảng giao việc', k.overdueTasks > 0]
      ];
      document.getElementById('kpis').innerHTML = cards.map(function (c) {
        return '<div class="p-gutter-md rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + c[0] + '</span>' +
          '<span class="font-headline text-headline-md tabular-nums ' + (c[3] ? 'text-light-primary' : 'text-light-on-surface') + '">' + c[1] + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + c[2] + '</span></div>';
      }).join('');
      renderQueueTabs();
    });
  }

  // ---------------- Hàng chờ ----------------
  function renderQueueTabs() {
    var k = ov.kpis;
    var tabs = [['posts', 'Bài cộng đồng', k.pendingPosts], ['reports', 'Báo cáo vi phạm', k.openReports]];
    if (ov.canReviewProfiles) tabs.push(['profiles', 'Hồ sơ thành viên', k.pendingProfiles]);
    tabs.push(['docs', 'Tài liệu bị giữ', null]);
    document.getElementById('queue-tabs').innerHTML = tabs.map(function (t) { return chip(esc(t[1]) + (t[2] == null ? '' : ' (' + t[2] + ')'), queueTab === t[0], 'data-qtab="' + t[0] + '"'); }).join('');
  }

  function loadQueue() {
    var el = document.getElementById('queue-list');
    if (queueTab === 'posts') return api.get('/api/leader/queue/posts').then(function (d) {
      el.innerHTML = d.posts.length ? d.posts.map(function (p) {
        var hidden = p.status === 'HIDDEN';
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs">' +
          '<div class="flex flex-wrap items-baseline justify-between gap-gutter-sm"><span class="font-title text-title-md text-light-on-surface">' + esc(p.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(p.authorName) + ' (@' + esc(p.authorUsername) + ')' + (p.groupName ? ' · ' + esc(p.groupName) : ' · chưa vào nhóm') + ' · ' + esc(ui.fmtRelative(p.updatedAt)) + '</span></div>' +
          (p.aiFlag ? '<span class="inline-flex items-center gap-1 font-label text-label-sm text-light-primary"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">flag</span>Bộ lọc tự động: ' + esc(p.aiFlag) + '</span>' : '') +
          '<span class="font-label text-label-sm ' + (hidden ? 'text-light-primary' : 'text-light-secondary') + '">' + (hidden ? 'Đang ẩn' + (p.reports ? ' · ' + p.reports + ' báo cáo' : '') + (p.reviewNote ? ' · ' + esc(p.reviewNote) : '') : 'Chờ duyệt · ' + esc(p.tagLabel)) + '</span>' +
          '<details><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Xem nội dung</summary><p class="mt-1 font-body text-body-sm text-light-on-surface whitespace-pre-line break-words">' + esc(p.body) + '</p>' +
          (p.imageUrl ? '<img src="' + esc(ui.mediaUrl(p.imageUrl)) + '" alt="Ảnh trong bài" class="mt-1 max-h-48 rounded border border-light-outline-variant">' : '') + '</details>' +
          '<div class="flex flex-wrap gap-gutter-xs pt-gutter-xs">' +
          '<button type="button" data-post-act="' + (hidden ? 'restore' : 'approve') + '" data-id="' + p.id + '" class="' + BTN_SM_PRIMARY + '">' + (hidden ? 'Hiện lại' : 'Duyệt đăng') + '</button>' +
          (hidden ? '' : '<button type="button" data-post-act="revision" data-id="' + p.id + '" class="' + BTN_SM + '">Yêu cầu sửa</button>' +
            '<button type="button" data-post-act="hide" data-id="' + p.id + '" class="' + BTN_SM + '">Từ chối, ẩn bài</button>') +
          '<button type="button" data-ai-review="' + p.id + '" class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">auto_awesome</span>AI đánh giá</button>' +
          '</div><div data-ai-review-box="' + p.id + '" hidden class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm"></div></li>';
      }).join('') : empty('Không có bài nào chờ xử lý. Bài của thành viên quen (trên 7 ngày) tự đăng, không vào hàng chờ.');
    });
    if (queueTab === 'reports') return api.get('/api/leader/queue/reports').then(function (d) {
      var TYPE = { POST: 'Bài viết', COMMENT: 'Bình luận', MESSAGE: 'Tin nhắn chat' };
      el.innerHTML = d.reports.length ? d.reports.map(function (r) {
        var link = ROOT + (r.targetType === 'POST' ? 'cong-dong.html?post=' + r.targetId : r.targetType === 'COMMENT' ? 'cong-dong.html?post=' + r.postId : 'chat.html#' + (r.channel || 'chung'));
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-xs">' +
          '<div class="flex flex-wrap items-baseline justify-between gap-gutter-sm"><span class="font-label text-label-md text-light-primary">' + TYPE[r.targetType] + ' · ' + r.reports + ' báo cáo' + (r.hidden ? ' · đã tạm ẩn' : '') + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(r.authorName || 'Trợ lý AI') + ' · ' + esc(ui.fmtRelative(r.lastAt)) + '</span></div>' +
          '<p class="font-body text-body-sm text-light-on-surface whitespace-pre-line break-words">' + esc(r.content || '(nội dung đã xóa)') + '</p>' +
          (r.reasons ? '<span class="font-label text-label-sm text-light-on-surface-variant">Lý do: ' + esc(r.reasons) + '</span>' : '') +
          '<div class="flex flex-wrap gap-gutter-xs pt-gutter-xs">' +
          '<button type="button" data-report-act="remove" data-type="' + r.targetType + '" data-id="' + r.targetId + '" class="' + BTN_SM_PRIMARY + '">Gỡ nội dung</button>' +
          '<button type="button" data-report-act="dismiss" data-type="' + r.targetType + '" data-id="' + r.targetId + '" class="' + BTN_SM + '">Bỏ qua, giữ nội dung</button>' +
          '<a href="' + esc(link) + '" target="_blank" class="' + BTN_SM + '">Xem tại chỗ</a></div></li>';
      }).join('') : empty('Không có báo cáo vi phạm nào cần xử lý.');
    });
    if (queueTab === 'docs') return api.get('/api/leader/queue/docs').then(function (d) {
      el.innerHTML = d.documents.length ? d.documents.map(function (x) {
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-wrap items-center justify-between gap-gutter-sm">' +
          '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">' + esc(x.title) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant">' + esc(x.uploaderName || '') + ' · ' + esc(x.fileName || x.url || '') + ' · ' + esc(ui.fmtRelative(x.createdAt)) + '</span>' +
          (x.description ? '<span class="font-body text-body-sm text-light-on-surface-variant">' + esc(x.description) + '</span>' : '') + '</div>' +
          '<div class="flex gap-gutter-xs"><button type="button" data-doc-show="' + x.id + '" class="' + BTN_SM_PRIMARY + '">Cho hiện</button>' +
          '<button type="button" data-doc-del="' + x.id + '" class="' + BTN_SM + '">Xóa</button></div></li>';
      }).join('') : empty('Không có tài liệu nào bị giữ lại.');
    });
    return api.get('/api/admin/profile-requests?status=PENDING').then(function (d) {
      var list = (d.requests || []).filter(function (r) { return r.status === 'PENDING'; });
      el.innerHTML = list.length ? list.map(function (r) {
        var x = r.data || {};
        return '<li class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-wrap items-center justify-between gap-gutter-sm">' +
          '<div class="flex items-center gap-gutter-sm min-w-0">' + ui.avatar(x.avatarUrl, x.fullName, 'w-10 h-10 rounded-full object-cover border border-light-outline-variant shrink-0') +
          '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">' + esc(x.fullName) + '</span>' +
          '<span class="font-label text-label-sm text-light-on-surface-variant truncate">@' + esc(r.username) + ' · ' + esc([x.major, x.school].filter(Boolean).join(' · ') || 'hồ sơ') + ' · ' + esc(ui.fmtRelative(r.createdAt)) + '</span></div></div>' +
          '<div class="flex flex-wrap gap-gutter-xs"><button type="button" data-prof-act="approve" data-id="' + r.id + '" class="' + BTN_SM_PRIMARY + '">Duyệt</button>' +
          '<button type="button" data-prof-act="reject" data-id="' + r.id + '" class="' + BTN_SM + '">Trả lại</button>' +
          '<a href="' + (IN_ADMIN ? '' : 'admin/') + 'ho-so-cong-khai.html" class="' + BTN_SM + '">Xem chi tiết</a></div></li>';
      }).join('') : empty('Không có hồ sơ nào chờ duyệt.');
    });
  }

  function refreshQueue() { return Promise.all([loadOverview(), ui.load('queue-list', loadQueue)]); }

  // ---------------- Nhóm ----------------
  function loadGroups(keep) {
    return api.get('/api/leader/groups').then(function (d) {
      groups = d.groups;
      if (!keep || !groups.some(function (g) { return g.id === groupId; })) groupId = groups.length ? groups[0].id : null;
      var sel = document.getElementById('group-select');
      sel.innerHTML = groups.map(function (g) { return '<option value="' + g.id + '"' + (g.id === groupId ? ' selected' : '') + '>' + esc(g.name) + ' (' + g.memberCount + ')</option>'; }).join('');
      sel.hidden = !groups.length;
      document.getElementById('group-actions').innerHTML = ov && ov.canManageGroups ?
        '<button type="button" data-group-act="new" class="' + BTN_SM_PRIMARY + '">Tạo nhóm</button>' +
        (groupId ? '<button type="button" data-group-act="edit" class="' + BTN_SM + '">Sửa nhóm</button><button type="button" data-group-act="delete" class="' + BTN_SM + '">Xóa nhóm</button>' : '') : '';
      var g = currentGroup();
      document.getElementById('scope-chips').innerHTML = (ov && ov.isAdmin ? ['Phạm vi: toàn cộng đồng (Admin)'] : ['Phạm vi: ' + (groups.length ? groups.map(function (x) { return x.name; }).join(', ') : 'chưa được giao nhóm')])
        .map(function (t) { return '<span class="px-2.5 py-1 rounded-sm border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface">' + esc(t) + '</span>'; }).join('');
      if (!g) {
        document.getElementById('group-body').innerHTML = '<p class="font-body text-body-md text-light-on-surface-variant">' +
          (ov && ov.canManageGroups ? 'Chưa có nhóm nào. Bấm "Tạo nhóm" để lập nhóm và giao Leader phụ trách.' : 'Bạn chưa được Admin giao phụ trách nhóm nào. Bạn vẫn xử lý được hàng chờ của thành viên chưa vào nhóm.') + '</p>';
        return;
      }
      return loadGroupBody();
    });
  }
  function currentGroup() { return groups.filter(function (g) { return g.id === groupId; })[0]; }

  function loadGroupBody() {
    var g = currentGroup();
    var body = document.getElementById('group-body');
    body.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">Đang tải nhóm…</p>';
    return Promise.all([api.get('/api/leader/groups/' + g.id + '/members'), api.get('/api/leader/groups/' + g.id + '/tasks')]).then(function (r) {
      members = r[0].members; tasks = r[1].tasks;
      body.innerHTML =
        '<div class="grid grid-cols-1 lg:grid-cols-12 gap-gutter-lg items-start">' +
        '<div class="lg:col-span-8 flex flex-col gap-gutter-sm min-w-0">' +
        '<div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h3 class="font-title text-title-md text-light-on-surface">Thành viên · ' + members.length +
        (g.leaderName ? ' <span class="font-label text-label-sm text-light-on-surface-variant">· Leader: ' + esc(g.leaderName) + '</span>' : '') + '</h3>' +
        '<span class="flex gap-gutter-xs"><button type="button" data-member-add class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">person_add</span>Thêm thành viên</button>' +
        '<button type="button" data-member-export class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">download</span>Xuất Excel</button></span></div>' +
        (g.description ? '<p class="font-body text-body-sm text-light-on-surface-variant">' + esc(g.description) + '</p>' : '') +
        '<div class="relative overflow-x-auto rounded border border-light-outline-variant"><table class="w-full min-w-[640px] text-left">' +
        '<thead class="bg-light-surface-container-low"><tr class="font-label text-label-sm text-light-on-surface-variant">' +
        '<th class="px-gutter-sm py-2">Thành viên</th><th class="px-gutter-sm py-2">Vai trò</th><th class="px-gutter-sm py-2 text-right">Bài (30 ngày)</th><th class="px-gutter-sm py-2 text-right">Điểm hoạt động</th><th class="px-gutter-sm py-2">Lần cuối hoạt động</th><th class="px-gutter-sm py-2"><span class="sr-only">Thao tác</span></th></tr></thead><tbody>' +
        (members.length ? members.map(function (m) {
          var seen = m.lastSeenAt ? new Date(m.lastSeenAt) : null;
          var online = seen && (Date.now() - seen.getTime() < 3 * 60000);
          var stale = !seen || (Date.now() - seen.getTime() > 14 * 86400000);
          return '<tr class="border-t border-light-outline-variant font-body text-body-sm"><td class="px-gutter-sm py-2"><span class="flex items-center gap-gutter-sm">' +
            ui.avatar(m.avatar, m.fullName, 'w-8 h-8 rounded-full object-cover border border-light-outline-variant shrink-0') +
            '<span class="flex flex-col"><span class="font-label text-label-md text-light-on-surface">' + esc(m.fullName) + '</span><span class="text-light-on-surface-variant">@' + esc(m.username) + '</span></span></span></td>' +
            '<td class="px-gutter-sm py-2">' + esc(m.roleLabel) + '</td><td class="px-gutter-sm py-2 text-right tabular-nums">' + m.postsMonth + '</td><td class="px-gutter-sm py-2 text-right tabular-nums">' + m.points + '</td>' +
            '<td class="px-gutter-sm py-2 ' + (online ? 'text-light-secondary' : stale ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + (online ? 'Đang online' : seen ? esc(ui.fmtRelative(m.lastSeenAt)) : 'Chưa hoạt động') + '</td>' +
            '<td class="px-gutter-sm py-2 text-right whitespace-nowrap">' + (m.id !== g.leaderId ? '<button type="button" data-violations="' + m.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary mr-gutter-sm">Vi phạm & khóa chat</button>' +
              '<button type="button" data-member-remove="' + m.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Bỏ khỏi nhóm</button>' : '') + '</td></tr>';
        }).join('') : '<tr><td colspan="6" class="px-gutter-sm py-gutter-md font-body text-body-sm text-light-on-surface-variant">Nhóm chưa có thành viên.</td></tr>') +
        '</tbody></table></div><p class="font-label text-label-sm text-light-on-surface-variant">Điểm hoạt động 30 ngày = lượt "Hữu ích" nhận được + số bình luận. Tên đỏ ở cột cuối: hơn 14 ngày chưa hoạt động.</p></div>' +
        '<form id="announce-form" class="lg:col-span-4 p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm">' +
        '<h3 class="font-title text-title-md text-light-on-surface">Gửi thông báo nhóm</h3>' +
        '<label for="announce-body" class="font-label text-label-md text-light-on-surface">Nội dung</label>' +
        '<textarea id="announce-body" rows="4" maxlength="1500" placeholder="Ví dụ: Thứ 6 này 20h họp nhóm online, link ở kênh #chung." class="' + ui.INPUT_CLS + '"></textarea>' +
        '<p class="font-label text-label-sm text-light-on-surface-variant">Đăng vào kênh #thong-bao, có ghi tên nhóm; thành viên nhóm nhận thông báo. Ghi vài ý rồi bấm "AI soạn giúp".</p>' +
        '<div class="flex flex-wrap gap-gutter-xs"><button type="button" id="ai-announce" class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">auto_awesome</span>AI soạn giúp</button>' +
        '<button type="submit" class="' + ui.BTN_PRIMARY + ' flex-1">Gửi thông báo</button></div></form></div>' +
        '<div class="flex flex-col gap-gutter-sm"><div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h3 class="font-title text-title-md text-light-on-surface">Giao việc trong nhóm</h3>' +
        '<button type="button" data-task-new class="' + BTN_SM_PRIMARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">add_task</span>Giao việc</button></div>' +
        '<div class="grid grid-cols-1 md:grid-cols-3 gap-gutter-md">' + ['TODO', 'DOING', 'DONE'].map(function (st) {
          var list = tasks.filter(function (t) { return t.status === st; });
          return '<div class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-gutter-sm"><span class="font-label text-label-md text-light-on-surface">' + STATUS[st] + ' · ' + list.length + '</span>' +
            (list.map(function (t) {
              var prev = st === 'DOING' ? 'TODO' : st === 'DONE' ? 'DOING' : null, next = st === 'TODO' ? 'DOING' : st === 'DOING' ? 'DONE' : null;
              return '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest flex flex-col gap-1">' +
                '<span class="font-label text-label-md text-light-on-surface break-words">' + esc(t.title) + '</span>' +
                '<span class="font-label text-label-sm ' + (t.overdue ? 'text-light-primary' : 'text-light-on-surface-variant') + '">' + esc(t.assigneeName || 'Chưa giao ai') + (t.dueDate ? ' · hạn ' + esc(ui.fmtDate(t.dueDate)) + (t.overdue ? ' (quá hạn)' : '') : '') + '</span>' +
                '<span class="flex flex-wrap gap-gutter-sm pt-1">' +
                (prev ? '<button type="button" data-task-move="' + t.id + '" data-to="' + prev + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary" aria-label="Chuyển về ' + STATUS[prev] + '">← ' + STATUS[prev] + '</button>' : '') +
                (next ? '<button type="button" data-task-move="' + t.id + '" data-to="' + next + '" class="font-label text-label-sm text-light-primary hover:underline" aria-label="Chuyển sang ' + STATUS[next] + '">' + STATUS[next] + ' →</button>' : '') +
                '<button type="button" data-task-edit="' + t.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Sửa</button>' +
                '<button type="button" data-task-del="' + t.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Xóa</button></span></div>';
            }).join('') || '<span class="font-body text-body-sm text-light-on-surface-variant">Trống</span>') + '</div>';
        }).join('') + '</div></div>' +
        '<div class="grid grid-cols-1 lg:grid-cols-2 gap-gutter-lg items-start">' +
        '<div class="flex flex-col gap-gutter-sm"><div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h3 class="font-title text-title-md text-light-on-surface">Điểm danh sinh hoạt</h3>' +
        '<button type="button" data-att-open class="' + BTN_SM_PRIMARY + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">how_to_reg</span>Mở điểm danh</button></div><div id="att-body"></div></div>' +
        '<div class="flex flex-col gap-gutter-sm"><div class="flex flex-wrap items-center justify-between gap-gutter-sm"><h3 class="font-title text-title-md text-light-on-surface">Báo cáo tuần</h3>' +
        '<span class="flex gap-gutter-xs"><button type="button" data-week-ai class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">auto_awesome</span>AI nhận xét</button>' +
        '<button type="button" data-week-print class="' + BTN_SM + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">print</span>In</button>' +
        '<button type="button" data-week-send class="' + BTN_SM_PRIMARY + '">Gửi Admin</button></span></div><div id="week-body" class="p-gutter-md rounded border border-light-outline-variant bg-light-surface-container-low"></div></div></div>';
      loadAttendance(); loadWeekly(false);
    }, function (e) { body.innerHTML = ui.errorBox(e.message); });
  }

  // ---------------- Điểm danh & báo cáo tuần ----------------
  function loadAttendance() {
    var el = document.getElementById('att-body');
    if (!el) return;
    api.get('/api/leader/groups/' + groupId + '/attendance').then(function (d) {
      el.innerHTML = (d.sessions.length ? '<ul class="flex flex-col gap-gutter-xs">' + d.sessions.map(function (s) {
        return '<li class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-low flex flex-col gap-1">' +
          '<div class="flex flex-wrap items-baseline justify-between gap-gutter-sm"><span class="font-label text-label-md text-light-on-surface">' + esc(s.title) + '</span>' +
          '<span class="font-label text-label-sm ' + (s.open ? 'text-light-secondary' : 'text-light-on-surface-variant') + '">' + (s.open ? 'Đang mở · mã <b class="font-mono text-light-on-surface">' + esc(s.code) + '</b>' : esc(ui.fmtDate(s.opensAt))) + '</span></div>' +
          '<span class="font-body text-body-sm text-light-on-surface-variant">' + s.present + ' có mặt' + (s.names ? ': ' + esc(s.names) : '') + '</span>' +
          (s.open ? '<button type="button" data-att-close="' + s.id + '" class="self-start font-label text-label-sm text-light-primary hover:underline">Đóng điểm danh</button>' : '') + '</li>';
      }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có buổi điểm danh nào.</p>') +
        (d.total ? '<details class="mt-gutter-xs"><summary class="cursor-pointer font-label text-label-sm text-light-on-surface-variant">Tỉ lệ đi sinh hoạt (' + d.total + ' buổi)</summary><ul class="mt-1 flex flex-col">' +
          d.rates.map(function (r) { return '<li class="flex justify-between py-1 border-t border-light-outline-variant font-body text-body-sm"><span>' + esc(r.fullName) + '</span><span class="tabular-nums ' + (r.rate < 50 ? 'text-light-primary' : 'text-light-on-surface') + '">' + r.present + '/' + d.total + ' · ' + r.rate + '%</span></li>'; }).join('') + '</ul></details>' : '');
    }, function (e) { el.innerHTML = ui.errorBox(e.message); });
  }

  // Kiểm duyệt nâng cao: lịch sử vi phạm, tạm khóa đăng bài và chat
  function violations(uid) {
    api.get('/api/leader/users/' + uid + '/violations').then(function (d) {
      var u = d.user, ACT = { MUTE: 'Tạm khóa', UNMUTE: 'Gỡ khóa', POST_HIDDEN: 'Bị ẩn bài' };
      var m = ui.modal({ title: 'Vi phạm: ' + u.fullName, wide: true, cancelLabel: 'Đóng',
        description: u.muted ? 'Đang bị tạm khóa đến ' + ui.fmtDate(u.mutedUntil) + ' ' + ui.fmtTime(u.mutedUntil) + (u.muteReason ? ' (' + u.muteReason + ')' : '') : 'Không bị khóa.',
        html: '<div class="flex flex-wrap gap-gutter-xs">' + (u.muted ? '<button type="button" data-unmute class="' + BTN_SM + '">Gỡ khóa ngay</button>'
            : '<select data-hours class="' + ui.INPUT_CLS + '"><option value="2">2 giờ</option><option value="24" selected>1 ngày</option><option value="72">3 ngày</option><option value="168">7 ngày</option><option value="720">30 ngày</option></select>' +
              '<input data-reason placeholder="Lý do (bắt buộc)" class="flex-1 min-w-[12rem] ' + ui.INPUT_CLS + '"><button type="button" data-mute class="' + BTN_SM + ' border-light-primary text-light-primary">Tạm khóa đăng bài & chat</button>') + '</div>' +
          '<h3 class="font-title text-title-md">Báo cáo từ cộng đồng (' + d.reports.length + ')</h3>' +
          (d.reports.length ? '<ul class="flex flex-col gap-1 max-h-[30vh] overflow-y-auto font-body text-body-sm">' + d.reports.map(function (r) { return '<li class="py-1 border-b border-light-outline-variant">' + esc(ui.fmtDate(r.createdAt)) + ' · ' + esc(r.targetType) + ' · ' + esc(r.status) + ': <i>' + esc(r.content || '') + '</i>' + (r.reason ? ' — ' + esc(r.reason) : '') + '</li>'; }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa bị báo cáo.</p>') +
          '<h3 class="font-title text-title-md">Xử lý của Leader/Admin (' + d.actions.length + ')</h3>' +
          (d.actions.length ? '<ul class="flex flex-col gap-1 font-body text-body-sm">' + d.actions.map(function (a) { return '<li class="py-1 border-b border-light-outline-variant">' + esc(ui.fmtDate(a.createdAt)) + ' · <b>' + esc(ACT[a.action] || a.action) + '</b>' + (a.reason ? ': ' + esc(a.reason) : '') + (a.byName ? ' · bởi ' + esc(a.byName) : '') + '</li>'; }).join('') + '</ul>' : '<p class="font-body text-body-sm text-light-on-surface-variant">Chưa có.</p>') });
      m.el.addEventListener('click', function (e) {
        if (e.target.closest('[data-unmute]')) api.post('/api/leader/users/' + uid + '/unmute', {}).then(function () { ui.toast('Đã gỡ khóa'); m.close(); violations(uid); }, function (er) { ui.toast(er.message, 'error'); });
        if (e.target.closest('[data-mute]')) api.post('/api/leader/users/' + uid + '/mute', { hours: Number(m.el.querySelector('[data-hours]').value), reason: m.el.querySelector('[data-reason]').value })
          .then(function () { ui.toast('Đã tạm khóa, thành viên nhận thông báo'); m.close(); violations(uid); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }, function (er) { ui.toast(er.message, 'error'); });
  }
  var weekly = null;
  function loadWeekly(ai) {
    var el = document.getElementById('week-body');
    if (!el) return;
    el.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">' + (ai ? 'AI đang viết nhận xét…' : 'Đang tổng hợp…') + '</p>';
    api.get('/api/leader/groups/' + groupId + '/weekly-report' + (ai ? '?ai=1' : '')).then(function (d) {
      weekly = d;
      var s = d.stats;
      var row = function (k, v, warn) { return '<li class="flex justify-between py-1 border-t border-light-outline-variant first:border-t-0"><span>' + k + '</span><span class="tabular-nums ' + (warn ? 'text-light-primary' : '') + '">' + v + '</span></li>'; };
      el.innerHTML = '<div id="week-print" class="flex flex-col gap-gutter-sm font-body text-body-sm text-light-on-surface">' +
        '<span class="font-label text-label-md">' + esc(d.group) + ' · ' + esc(ui.fmtDate(d.from)) + ' – ' + esc(ui.fmtDate(d.to)) + (d.leader ? ' · Leader: ' + esc(d.leader) : '') + '</span>' +
        '<ul class="flex flex-col">' + row('Thành viên', s.members) + row('Bài đăng mới', s.posts) + row('Bình luận', s.comments) + row('Tin nhắn chat', s.messages) +
        row('Việc hoàn thành', s.tasksDone) + row('Việc đang mở', s.tasksOpen) + row('Việc quá hạn', s.tasksOverdue, s.tasksOverdue > 0) +
        row('Buổi điểm danh', s.sessions) + row('Lượt có mặt', s.attendances) + '</ul>' +
        (d.active.length ? '<span>Tích cực nhất: ' + d.active.map(function (a) { return esc(a.fullName); }).join(', ') + '</span>' : '') +
        (d.idle.length ? '<span class="text-light-primary">Lâu không hoạt động (trên 14 ngày): ' + d.idle.map(function (a) { return esc(a.fullName); }).join(', ') + '</span>' : '') +
        (d.aiComment ? '<div class="p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest"><span class="font-label text-label-sm text-light-primary">Nhận xét của AI</span><p class="whitespace-pre-line">' + esc(d.aiComment) + '</p></div>' : '') +
        (d.aiMessage ? '<span class="text-light-on-surface-variant">' + esc(d.aiMessage) + '</span>' : '') + '</div>';
    }, function (e) { el.innerHTML = ui.errorBox(e.message); });
  }

  function groupModal(g) {
    api.get('/api/leader/leaders').then(function (d) {
      ui.modal({
        title: g ? 'Sửa nhóm' : 'Tạo nhóm', submitLabel: g ? 'Lưu' : 'Tạo nhóm',
        description: 'Leader phụ trách quản lý thành viên, giao việc và duyệt nội dung của thành viên trong nhóm.',
        fields: [
          { name: 'name', label: 'Tên nhóm', value: g ? g.name : '', required: true, placeholder: 'Ví dụ: Nhóm Dữ liệu' },
          { name: 'description', label: 'Mô tả', type: 'textarea', rows: 2, value: g ? g.description || '' : '' },
          { name: 'leaderId', label: 'Leader phụ trách', type: 'select', value: g && g.leaderId ? String(g.leaderId) : '',
            options: [{ value: '', label: '— Chưa giao —' }].concat(d.leaders.map(function (l) { return { value: String(l.id), label: l.fullName + ' (@' + l.username + ')' + (l.role === 'ADMIN' ? ' · Admin' : '') }; })) }
        ],
        onSubmit: function (v) {
          v.leaderId = v.leaderId ? Number(v.leaderId) : null;
          var req = g ? api.put('/api/admin/groups/' + g.id, v) : api.post('/api/admin/groups', v);
          return req.then(function (r) { ui.toast(g ? 'Đã lưu nhóm' : 'Đã tạo nhóm'); if (!g) groupId = r.id; loadGroups(true); loadOverview(); });
        }
      });
    }, function (e) { ui.toast(e.message, 'error'); });
  }

  function addMemberModal() {
    var g = currentGroup();
    ui.modal({
      title: 'Thêm thành viên vào ' + g.name, submitLabel: 'Thêm vào nhóm',
      description: 'Gõ ít nhất 2 ký tự của họ tên, tên đăng nhập hoặc email rồi chọn người trong danh sách.',
      fields: [
        { name: 'q', label: 'Tìm thành viên', placeholder: 'Ví dụ: Minh Anh' },
        { name: 'userId', label: 'Chọn người', type: 'select', options: [{ value: '', label: '— Gõ tên để tìm —' }] },
        { name: 'roleLabel', label: 'Vai trò trong nhóm', value: 'Thành viên' }
      ],
      onSubmit: function (v) {
        if (!v.userId) return Promise.reject(new Error('Chọn một người trong danh sách'));
        return api.post('/api/leader/groups/' + g.id + '/members', { userId: Number(v.userId), roleLabel: v.roleLabel }).then(function () { ui.toast('Đã thêm vào nhóm'); loadGroups(true); loadOverview(); });
      }
    });
    var dlgs = document.querySelectorAll('.mmc-dialog'), dlg = dlgs[dlgs.length - 1];
    var q = dlg.querySelector('[name=q]'), sel = dlg.querySelector('[name=userId]');
    var t = null;
    if (q) q.addEventListener('input', function () {
      clearTimeout(t);
      t = setTimeout(function () {
        if (q.value.trim().length < 2) return;
        api.get('/api/leader/users?q=' + encodeURIComponent(q.value.trim())).then(function (d) {
          var inGroup = members.map(function (m) { return m.id; });
          sel.innerHTML = d.users.length ? d.users.map(function (u) {
            return '<option value="' + u.id + '">' + esc(u.fullName) + ' (@' + esc(u.username) + ')' + (u.school ? ' · ' + esc(u.school) : '') + (inGroup.indexOf(u.id) >= 0 ? ' · đã trong nhóm' : '') + '</option>';
          }).join('') : '<option value="">Không tìm thấy</option>';
        });
      }, 300);
    });
  }

  function taskModal(t) {
    var g = currentGroup();
    ui.modal({
      title: t ? 'Sửa việc' : 'Giao việc', submitLabel: t ? 'Lưu' : 'Giao việc',
      fields: [
        { name: 'title', label: 'Tên việc', value: t ? t.title : '', required: true, placeholder: 'Ví dụ: Chuẩn bị slide buổi chia sẻ SQL' },
        { name: 'assigneeId', label: 'Người nhận', type: 'select', value: t && t.assigneeId ? String(t.assigneeId) : '',
          options: [{ value: '', label: '— Chưa giao ai —' }].concat(members.map(function (m) { return { value: String(m.id), label: m.fullName }; })) },
        { name: 'dueDate', label: 'Hạn', type: 'date', value: t && t.dueDate ? t.dueDate : '' },
        { name: 'status', label: 'Trạng thái', type: 'select', value: t ? t.status : 'TODO', options: Object.keys(STATUS).map(function (k) { return { value: k, label: STATUS[k] }; }) }
      ],
      onSubmit: function (v) {
        v.assigneeId = v.assigneeId ? Number(v.assigneeId) : null;
        if (!v.dueDate) v.dueDate = null;
        var req = t ? api.put('/api/leader/tasks/' + t.id, v) : api.post('/api/leader/groups/' + g.id + '/tasks', v);
        return req.then(function () { ui.toast(t ? 'Đã lưu việc' : 'Đã giao việc'); loadGroupBody(); loadOverview(); });
      }
    });
  }

  // ---------------- Sự kiện ----------------
  document.addEventListener('click', function (e) {
    var t;
    if ((t = e.target.closest('[data-qtab]'))) { queueTab = t.getAttribute('data-qtab'); renderQueueTabs(); ui.load('queue-list', loadQueue); return; }
    if ((t = e.target.closest('[data-post-act]'))) {
      var act = t.getAttribute('data-post-act'), id = t.getAttribute('data-id');
      if (act === 'revision' || act === 'hide') {
        ui.modal({
          title: act === 'revision' ? 'Yêu cầu tác giả sửa bài' : 'Từ chối và ẩn bài', submitLabel: act === 'revision' ? 'Gửi yêu cầu' : 'Ẩn bài',
          description: 'Tác giả sẽ thấy ghi chú này ở mục "Bài của tôi".',
          fields: [{ name: 'note', label: 'Ghi chú cho tác giả', type: 'textarea', rows: 3, required: act === 'revision', value: act === 'hide' ? 'Bài chưa phù hợp với quy tắc cộng đồng' : '' }],
          onSubmit: function (v) { return api.post('/api/leader/posts/' + id + '/' + act, v).then(function () { ui.toast('Đã xử lý'); refreshQueue(); }); }
        });
        return;
      }
      t.disabled = true;
      api.post('/api/leader/posts/' + id + '/' + act).then(function () { ui.toast(act === 'approve' ? 'Đã duyệt, bài đã lên bảng tin' : 'Đã hiện lại bài'); refreshQueue(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-report-act]'))) {
      t.disabled = true;
      api.post('/api/leader/reports/resolve', { type: t.getAttribute('data-type'), id: Number(t.getAttribute('data-id')), action: t.getAttribute('data-report-act') })
        .then(function () { ui.toast('Đã xử lý báo cáo'); refreshQueue(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-prof-act]'))) {
      var pid = t.getAttribute('data-id');
      if (t.getAttribute('data-prof-act') === 'approve') {
        t.disabled = true;
        api.post('/api/admin/profile-requests/' + pid + '/approve', {}).then(function () { ui.toast('Đã duyệt hồ sơ'); refreshQueue(); }, function (er) { t.disabled = false; ui.toast(er.message, 'error'); });
      } else {
        ui.modal({
          title: 'Trả lại hồ sơ', submitLabel: 'Trả lại', fields: [{ name: 'note', label: 'Lý do', type: 'textarea', rows: 2, required: true }],
          onSubmit: function (v) { return api.post('/api/admin/profile-requests/' + pid + '/reject', v).then(function () { ui.toast('Đã trả lại hồ sơ'); refreshQueue(); }); }
        });
      }
      return;
    }
    if ((t = e.target.closest('[data-group-act]'))) {
      var ga = t.getAttribute('data-group-act');
      if (ga === 'new') groupModal(null);
      else if (ga === 'edit') groupModal(currentGroup());
      else ui.confirm('Xóa nhóm "' + currentGroup().name + '"?', 'Danh sách thành viên nhóm và bảng giao việc của nhóm sẽ bị xóa. Tài khoản thành viên vẫn giữ nguyên.', 'Xóa nhóm').then(function (ok) {
        if (ok) api.del('/api/admin/groups/' + groupId).then(function () { ui.toast('Đã xóa nhóm'); loadGroups(false); loadOverview(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if (e.target.closest('[data-member-add]')) { addMemberModal(); return; }
    if (e.target.closest('[data-member-export]')) { api.download('/api/leader/groups/' + groupId + '/members/export', undefined, 'thanh-vien-nhom.xlsx'); return; }
    if ((t = e.target.closest('[data-violations]'))) { violations(Number(t.getAttribute('data-violations'))); return; }
    if ((t = e.target.closest('[data-member-remove]'))) {
      var uid = Number(t.getAttribute('data-member-remove'));
      var m = members.filter(function (x) { return x.id === uid; })[0];
      ui.confirm('Bỏ ' + m.fullName + ' khỏi nhóm?', 'Tài khoản vẫn giữ nguyên, chỉ không còn trong nhóm này.', 'Bỏ khỏi nhóm').then(function (ok) {
        if (ok) api.del('/api/leader/groups/' + groupId + '/members/' + uid).then(function () { ui.toast('Đã bỏ khỏi nhóm'); loadGroups(true); loadOverview(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if (e.target.closest('[data-task-new]')) { taskModal(null); return; }
    if ((t = e.target.closest('[data-ai-review]'))) {
      var rid = t.getAttribute('data-ai-review'), rb = document.querySelector('[data-ai-review-box="' + rid + '"]');
      rb.hidden = false; rb.textContent = 'AI đang đọc bài…'; t.disabled = true;
      api.post('/api/leader/posts/' + rid + '/ai-review').then(function (r) {
        var DEC = { APPROVE: 'Nên duyệt', REVISION: 'Nên yêu cầu sửa', HIDE: 'Nên từ chối' };
        rb.innerHTML = '<span class="font-label text-label-md text-light-primary">' + (r.engine === 'ai' ? 'AI: ' : 'Bộ lọc: ') + (DEC[r.decision] || r.decision) + '</span>' +
          '<p>' + esc(r.reason) + '</p>' + (r.noteForAuthor ? '<p class="text-light-on-surface-variant">Góp ý gợi ý cho tác giả: ' + esc(r.noteForAuthor) + '</p>' : '');
        t.disabled = false;
      }, function (er) { rb.textContent = er.message; t.disabled = false; });
      return;
    }
    if ((t = e.target.closest('[data-doc-show]'))) {
      api.post('/api/documents/' + t.getAttribute('data-doc-show') + '/hide', { show: true }).then(function () { ui.toast('Đã cho hiện tài liệu'); ui.load('queue-list', loadQueue); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-doc-del]'))) {
      var ddid = t.getAttribute('data-doc-del');
      ui.confirm('Xóa tài liệu này?', 'Không khôi phục được.', 'Xóa').then(function (ok) {
        if (ok) api.del('/api/documents/' + ddid).then(function () { ui.toast('Đã xóa'); ui.load('queue-list', loadQueue); });
      });
      return;
    }
    if (e.target.closest('#ai-announce')) {
      var ab = e.target.closest('#ai-announce'), ta = document.getElementById('announce-body');
      if (!ta.value.trim()) { ui.toast('Ghi vài ý chính trước, ví dụ: họp thứ 6 8h tối online', 'error'); return; }
      ab.disabled = true;
      api.post('/api/ai/assist', { kind: 'announce', groupId: groupId, idea: ta.value }).then(function (r) { ta.value = r.text; ui.toast('AI đã soạn, bạn đọc lại trước khi gửi'); }, function (er) { ui.toast(er.message, 'error'); })
        .then(function () { ab.disabled = false; });
      return;
    }
    if (e.target.closest('[data-att-open]')) {
      // Gắn buổi điểm danh với sự kiện (gần đây) để tự cấp giấy chứng nhận
      Promise.all([api.get('/api/public/events'), api.get('/api/public/events?scope=past')]).then(function (res) {
        var now = Date.now();
        var evs = res[0].events.concat(res[1].events).filter(function (x) { return Math.abs(new Date(x.eventDate + 'T12:00:00').getTime() - now) < 4 * 86400000; });
        ui.modal({
          title: 'Mở điểm danh', submitLabel: 'Mở điểm danh',
          description: 'Thành viên nhóm nhận thông báo, vào Tài khoản của tôi › Việc được giao và nhập mã 4 số bạn đọc tại buổi.',
          fields: [{ name: 'title', label: 'Tên buổi', required: true, value: 'Sinh hoạt ' + ui.fmtDate(new Date().toISOString()) }, { name: 'minutes', label: 'Mở trong (phút)', type: 'number', min: 1, max: 240, value: 15 },
            { name: 'eventId', label: 'Gắn với sự kiện (tự cấp giấy chứng nhận khi điểm danh)', type: 'select',
              options: [{ value: '', label: '— Không gắn —' }].concat(evs.map(function (x) { return { value: x.id, label: x.title + ' (' + ui.fmtDate(x.eventDate) + ')' }; })) }],
          onSubmit: function (v) {
            return api.post('/api/leader/groups/' + groupId + '/attendance', { title: v.title, minutes: v.minutes || 15, eventId: v.eventId ? Number(v.eventId) : null }).then(function (r) {
              loadAttendance();
              ui.modal({ title: 'Mã điểm danh', cancelLabel: 'Đóng', html: '<p class="font-body text-body-md text-light-on-surface-variant">Đọc mã này cho thành viên tại buổi (hiệu lực ' + r.minutes + ' phút):</p>' +
                '<p class="text-center font-mono text-[56px] leading-none tracking-[0.3em] text-light-primary py-gutter-md" data-no-i18n>' + esc(r.code) + '</p>' });
            });
          }
        });
      }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-att-close]'))) {
      api.post('/api/leader/attendance/' + t.getAttribute('data-att-close') + '/close').then(loadAttendance);
      return;
    }
    if (e.target.closest('[data-week-ai]')) { loadWeekly(true); return; }
    if (e.target.closest('[data-week-print]')) {
      var html = document.getElementById('week-print');
      if (!html) return;
      var w = window.open('', '_blank');
      if (!w) { ui.toast('Trình duyệt chặn cửa sổ in, bạn cho phép cửa sổ bật lên nhé', 'error'); return; }
      w.document.write('<!doctype html><html lang="vi"><head><meta charset="utf-8"><title>Báo cáo tuần</title><style>body{font-family:Arial,sans-serif;font-size:13px;padding:24px;color:#1F1B17}ul{list-style:none;padding:0}li{display:flex;justify-content:space-between;border-top:1px solid #E1BFBB;padding:4px 0}</style></head><body><h2>Báo cáo tuần</h2>' + html.innerHTML + '</body></html>');
      w.document.close(); w.focus(); w.print();
      return;
    }
    if (e.target.closest('[data-week-send]')) {
      ui.modal({
        title: 'Gửi báo cáo tuần cho Admin', submitLabel: 'Gửi',
        description: 'Số liệu tuần được gửi kèm. Thêm nhận xét của bạn (hoặc dùng nhận xét của AI).',
        fields: [{ name: 'comment', label: 'Nhận xét', type: 'textarea', rows: 4, value: weekly && weekly.aiComment ? weekly.aiComment : '' }],
        onSubmit: function (v) { return api.post('/api/leader/groups/' + groupId + '/weekly-report/send', v).then(function (r) { ui.toast(r.message); }); }
      });
      return;
    }
    if ((t = e.target.closest('[data-task-edit]'))) { taskModal(tasks.filter(function (x) { return String(x.id) === t.getAttribute('data-task-edit'); })[0]); return; }
    if ((t = e.target.closest('[data-task-move]'))) {
      api.put('/api/leader/tasks/' + t.getAttribute('data-task-move'), { status: t.getAttribute('data-to') }).then(function () { loadGroupBody(); loadOverview(); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-task-del]'))) {
      var tid = t.getAttribute('data-task-del');
      ui.confirm('Xóa việc này?', '', 'Xóa').then(function (ok) {
        if (ok) api.del('/api/leader/tasks/' + tid).then(function () { loadGroupBody(); loadOverview(); }, function (er) { ui.toast(er.message, 'error'); });
      });
    }
  });

  document.addEventListener('change', function (e) {
    if (e.target.id === 'group-select') { groupId = Number(e.target.value); loadGroups(true); }
  });
  document.addEventListener('submit', function (e) {
    if (e.target.id !== 'announce-form') return;
    e.preventDefault();
    var ta = document.getElementById('announce-body');
    if (!ta.value.trim()) { ui.toast('Nhập nội dung thông báo', 'error'); return; }
    var b = e.target.querySelector('button'); b.disabled = true;
    api.post('/api/leader/groups/' + groupId + '/announce', { body: ta.value.trim() }).then(function (r) { ui.toast(r.message); ta.value = ''; }, function (er) { ui.toast(er.message, 'error'); })
      .then(function () { b.disabled = false; });
  });

  ui.load('kpis', loadOverview).then(function () {
    ui.load('queue-list', loadQueue);
    ui.load('group-body', function () { return loadGroups(false); });
  });
})();
