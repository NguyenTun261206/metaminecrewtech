/* Chat tổng: kênh chung, kênh nhóm, tin nhắn riêng; trả lời, cảm xúc, @nhắc tên, bình chọn, AI tóm tắt.
   Tự tải tin mới mỗi vài giây (không cần WebSocket). */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api, Auth = MMC.Auth;
  var POLL_MS = 4000, LIST_MS = 20000;
  var EMOJI = ['👍', '❤️', '😂', '😮', '🎉', '🙏'];
  var channels = [], current = null, lastId = 0, firstId = 0, canModerate = false, sending = false, replyTo = null, dmWith = null, msgs = {};
  var log = document.getElementById('chat-log');
  var input = document.getElementById('chat-input');
  var form = document.getElementById('chat-form');

  if (!Auth.token()) {
    document.getElementById('chat-app').hidden = true;
    var g = document.getElementById('chat-guest');
    g.hidden = false;
    g.innerHTML = '<div class="p-gutter-xl rounded-md border border-light-outline-variant bg-light-surface-container-lowest flex flex-col items-start gap-gutter-md">' +
      '<h1 data-design-text-token="headline-md" class="font-headline text-headline-md text-light-on-surface">Chat tổng dành cho thành viên</h1>' +
      '<p class="font-body text-body-md text-light-on-surface-variant max-w-prose">Đăng nhập để trò chuyện theo kênh, nhắn riêng, tham gia kênh nhóm và hỏi trợ lý AI.</p>' +
      '<div class="flex gap-gutter-sm"><a href="dang-nhap.html?next=%2Fchat.html" class="' + ui.BTN_PRIMARY + '">Đăng nhập</a><a href="dang-ky.html" class="' + ui.BTN_SECONDARY + '">Đăng ký</a></div></div>';
    return;
  }
  function icon(n, cls) { return '<span class="material-symbols-outlined ' + (cls || 'text-[18px]') + '" aria-hidden="true">' + n + '</span>'; }

  // Thanh công cụ của khung chat: trả lời, tóm tắt, bình chọn
  form.insertAdjacentHTML('beforebegin', '<div id="reply-bar" hidden class="px-gutter-md md:px-gutter-lg py-gutter-xs border-t border-light-outline-variant bg-light-surface-container-low flex items-center gap-gutter-sm"></div>');
  var head = document.getElementById('chat-hint');
  head.insertAdjacentHTML('afterend', '<div id="chat-tools" class="flex flex-wrap gap-gutter-xs">' +
    '<button type="button" id="chat-summary" class="inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">' + icon('auto_awesome') + 'Tóm tắt AI</button>' +
    '<button type="button" id="chat-poll" class="inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">' + icon('ballot') + 'Bình chọn</button>' +
    '<span id="dm-tools" class="flex gap-gutter-xs"></span></div>');
  ui.attachMention(input);

  function slugFromHash() { return decodeURIComponent((location.hash || '').replace(/^#/, '')); }

  function chItem(c) {
    var on = current && c.slug === current.slug;
    var mark = c.isBot ? icon('smart_toy') : c.kind === 'DM' ? icon('person') : c.kind === 'GROUP' ? icon('groups') : c.kind === 'STUDY' ? icon('school') : c.kind === 'STAFF' ? icon('shield_person') : '#';
    return '<li class="shrink-0"><button type="button" data-channel="' + esc(c.slug) + '"' + (on ? ' aria-current="true"' : '') +
      ' class="w-full flex items-center justify-between gap-gutter-sm px-gutter-sm py-2 rounded border font-label text-label-md whitespace-nowrap ' +
      (on ? 'border-light-outline-variant bg-light-surface-container-low text-light-primary' : 'border-transparent text-light-on-surface-variant hover:bg-light-surface-container-low') + '">' +
      '<span class="inline-flex items-center gap-1 min-w-0"><span class="shrink-0">' + mark + '</span><span class="truncate">' + esc(c.name) + '</span>' +
      (c.staffOnlyPost ? '<span class="material-symbols-outlined text-[16px] text-light-outline" aria-label="Chỉ Admin, Leader được đăng">lock</span>' : '') + '</span>' +
      (!on && c.unread > 0 ? '<span class="inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full bg-light-primary text-light-on-primary font-label text-label-sm">' + (c.unread > 99 ? '99+' : c.unread) + '</span>' : '') +
      '</button></li>';
  }
  function section(title, list) {
    if (!list.length) return '';
    return '<li class="shrink-0 lg:w-full px-gutter-xs pt-gutter-sm font-label text-label-sm text-light-outline whitespace-nowrap">' + title + '</li>' + list.map(chItem).join('');
  }
  function renderChannels() {
    var pub = channels.filter(function (c) { return c.kind === 'PUBLIC'; }), grp = channels.filter(function (c) { return c.kind === 'GROUP'; }), dm = channels.filter(function (c) { return c.kind === 'DM'; });
    var staff = channels.filter(function (c) { return c.kind === 'STAFF'; }), study = channels.filter(function (c) { return c.kind === 'STUDY'; });
    document.getElementById('chat-channels').innerHTML = pub.map(chItem).join('') + section('Nội bộ ban điều phối', staff) + section('Kênh nhóm', grp) + section('Nhóm học', study) + section('Tin nhắn riêng', dm);
    var total = channels.reduce(function (s, c) { return s + (current && c.slug === current.slug ? 0 : c.unread); }, 0);
    var badge = document.querySelector('[data-badge="chat"]');
    if (badge) { badge.hidden = !total; badge.textContent = total > 99 ? '99+' : total; }
  }

  function loadChannels(keep) {
    return api.get('/api/chat/channels' + (keep ? '?keep=' + encodeURIComponent(keep) : current && current.kind === 'DM' ? '?keep=' + encodeURIComponent(current.slug) : '')).then(function (d) {
      channels = d.channels;
      if (d.emoji) EMOJI = d.emoji;
      var want = keep || (!current ? slugFromHash() : null);
      if (want || !current) {
        var c = channels.filter(function (x) { return x.slug === want; })[0] || (!current ? channels[0] : null);
        if (c && (!current || c.slug !== current.slug)) { openChannel(c, true); return; }
      }
      if (current) current = channels.filter(function (c) { return c.slug === current.slug; })[0] || current;
      renderChannels();
    });
  }

  function loadOnline() {
    api.get('/api/chat/online').then(function (d) {
      var me = Auth.user();
      document.getElementById('chat-online-count').textContent = '· ' + d.users.length;
      document.getElementById('chat-online').innerHTML = d.users.map(function (u) {
        var self = me && u.username === me.username;
        return '<li class="flex items-center gap-gutter-sm px-gutter-xs py-1"><span class="relative shrink-0">' + ui.avatar(u.avatar, u.name, 'w-7 h-7 rounded-full object-cover border border-light-outline-variant') +
          '<span class="absolute -right-0.5 -bottom-0.5 w-2.5 h-2.5 rounded-full bg-light-secondary border-2 border-light-surface-container-lowest" aria-hidden="true"></span></span>' +
          '<a href="ho-so.html?u=' + esc(u.username) + '" class="flex-1 font-body text-body-sm text-light-on-surface truncate hover:underline">' + esc(u.name) + (u.badge ? ' <span class="text-light-secondary">(' + esc(u.badge) + ')</span>' : '') + '</a>' +
          (self ? '' : '<button type="button" data-dm="' + esc(u.username) + '" aria-label="Nhắn riêng ' + esc(u.name) + '" class="text-light-on-surface-variant hover:text-light-primary">' + icon('mail') + '</button>') + '</li>';
      }).join('') || '<li class="font-body text-body-sm text-light-on-surface-variant px-gutter-xs">Chỉ có bạn.</li>';
    }, function () {});
  }

  var lastDay = '';
  function dayLabel(iso) {
    var d = new Date(iso), t = new Date();
    if (d.toDateString() === t.toDateString()) return 'Hôm nay';
    var y = new Date(t); y.setDate(t.getDate() - 1);
    if (d.toDateString() === y.toDateString()) return 'Hôm qua';
    return ui.fmtDate(iso);
  }

  function reactionsHtml(m) {
    return '<span data-reacts="' + m.id + '" class="flex flex-wrap gap-1">' + (m.reactions || []).map(function (r) {
      return '<button type="button" data-react="' + m.id + '" data-emoji="' + r.emoji + '" aria-pressed="' + !!r.mine + '" aria-label="' + r.emoji + ' ' + r.n + ' người" class="inline-flex items-center gap-1 px-1.5 py-0.5 rounded-full border font-label text-label-sm ' +
        (r.mine ? 'border-light-primary bg-light-surface-variant text-light-primary' : 'border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface') + '">' + r.emoji + ' ' + r.n + '</button>';
    }).join('') + '</span>';
  }

  function pollHtml(p) {
    if (!p) return '';
    var total = p.options.reduce(function (s, o) { return s + o.votes; }, 0);
    return '<div data-poll="' + p.id + '" class="mt-1 p-gutter-sm rounded border border-light-outline-variant bg-light-surface-container-lowest text-light-on-surface flex flex-col gap-gutter-xs min-w-[240px]">' +
      '<span class="font-label text-label-md">' + esc(p.question) + '</span>' +
      p.options.map(function (o, i) {
        var pct = total ? Math.round(o.votes * 100 / total) : 0;
        return '<button type="button" data-vote="' + p.id + '" data-idx="' + i + '"' + (p.closed ? ' disabled' : '') + ' aria-pressed="' + o.mine + '" class="relative text-left px-gutter-sm py-1.5 rounded border overflow-hidden ' + (o.mine ? 'border-light-primary' : 'border-light-outline-variant') + ' disabled:cursor-default">' +
          '<span class="absolute inset-y-0 left-0 bg-light-surface-variant" style="width:' + pct + '%" aria-hidden="true"></span>' +
          '<span class="relative flex justify-between gap-gutter-sm font-body text-body-sm"><span>' + (o.mine ? '✓ ' : '') + esc(o.label) + '</span><span class="tabular-nums">' + o.votes + ' · ' + pct + '%</span></span></button>';
      }).join('') +
      '<span class="font-label text-label-sm text-light-on-surface-variant">' + p.voters + ' người bình chọn' + (p.multi ? ' · chọn nhiều' : '') +
      (p.closed ? ' · đã đóng' : p.closesAt ? ' · đóng lúc ' + esc(ui.fmtTime(p.closesAt)) + ' ' + esc(ui.fmtDate(p.closesAt)) : '') + '</span>' +
      (p.canClose && !p.closed ? '<button type="button" data-poll-close="' + p.id + '" class="self-start font-label text-label-sm text-light-primary hover:underline">Đóng bình chọn</button>' : '') + '</div>';
  }

  function msgHtml(m) {
    msgs[m.id] = m;
    var day = new Date(m.createdAt).toDateString(), sep = '';
    if (day !== lastDay) { lastDay = day; sep = '<div class="self-center px-gutter-sm py-0.5 rounded-full border border-light-outline-variant bg-light-surface-container-low font-label text-label-sm text-light-on-surface-variant">' + dayLabel(m.createdAt) + '</div>'; }
    var mine = m.mine;
    var tools = '<span class="flex flex-wrap gap-gutter-sm opacity-80 group-hover:opacity-100 focus-within:opacity-100">' +
      (!current.isBot ? '<button type="button" data-reply="' + m.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Trả lời</button>' +
        '<button type="button" data-react-pick="' + m.id + '" aria-label="Thả cảm xúc" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">' + icon('add_reaction', 'text-[16px]') + '</button>' : '') +
      (mine || canModerate || (m.isBot && current && current.isBot) ? '<button type="button" data-del-msg="' + m.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">' + (mine ? 'Thu hồi' : 'Ẩn') + '</button>' : '') +
      (!mine && !m.isBot ? '<button type="button" data-report-msg="' + m.id + '" class="font-label text-label-sm text-light-on-surface-variant hover:text-light-primary">Báo cáo</button>' : '') + '</span>';
    var avatar = m.isBot ? '<span class="w-9 h-9 shrink-0 rounded-full bg-light-surface-container border border-light-outline-variant inline-flex items-center justify-center text-light-primary">' + icon('smart_toy', 'text-[20px]') + '</span>'
      : '<a href="ho-so.html?u=' + esc(m.authorUsername) + '" class="shrink-0">' + ui.avatar(m.authorAvatar, m.authorName, 'w-9 h-9 rounded-full object-cover border border-light-outline-variant') + '</a>';
    var quote = m.replyTo ? '<a href="#msg-' + m.replyTo.id + '" data-jump="' + m.replyTo.id + '" class="block px-gutter-sm py-1 rounded border-l-4 border-light-outline bg-light-surface-container-low text-light-on-surface-variant font-body text-body-sm max-w-full truncate">↪ ' + esc(m.replyTo.name) + ': ' + esc(m.replyTo.body) + '</a>' : '';
    return sep + '<div id="msg-' + m.id + '" class="group flex gap-gutter-sm items-start ' + (mine ? 'flex-row-reverse' : '') + '">' + avatar +
      '<div class="flex flex-col gap-1 max-w-[85%] md:max-w-[70%] ' + (mine ? 'items-end' : 'items-start') + '">' +
      '<span class="font-label text-label-sm text-light-on-surface-variant"><span class="text-light-on-surface">' + esc(mine ? 'Bạn' : m.authorName) + '</span>' +
      (m.authorBadge ? ' <span class="text-light-secondary">' + esc(m.authorBadge) + '</span>' : '') + ' · ' + esc(ui.fmtTime(m.createdAt)) + '</span>' + quote +
      (m.poll ? pollHtml(m.poll) : '<div class="px-gutter-md py-2 rounded-md border font-body text-body-md whitespace-pre-line break-words ' +
        (mine ? 'bg-light-primary text-light-on-primary border-light-primary [&_a]:text-light-on-primary' : m.isBot ? 'bg-light-surface-container-low border-light-outline-variant text-light-on-surface' : 'bg-light-surface-container-lowest border-light-outline-variant text-light-on-surface') + '">' +
        (m.isBot ? ui.md(m.body) : ui.richText(m.body)) + '</div>') +
      reactionsHtml(m) + tools + '</div></div>';
  }

  function nearBottom() { return log.scrollHeight - log.scrollTop - log.clientHeight < 120; }
  function append(list, force) {
    if (!list.length) return;
    var stick = force || nearBottom();
    var fresh = list.filter(function (m) { return !document.getElementById('msg-' + m.id); });
    log.insertAdjacentHTML('beforeend', fresh.map(msgHtml).join(''));
    lastId = Math.max(lastId, list[list.length - 1].id);
    if (stick) log.scrollTop = log.scrollHeight;
  }

  function setReply(m) {
    replyTo = m;
    var bar = document.getElementById('reply-bar');
    bar.hidden = !m;
    if (m) {
      bar.innerHTML = '<span class="flex-1 min-w-0 truncate font-body text-body-sm text-light-on-surface-variant">↪ Trả lời <b class="text-light-on-surface">' + esc(m.mine ? 'chính bạn' : m.authorName) + '</b>: ' + esc(m.poll ? m.poll.question : m.body) + '</span>' +
        '<button type="button" data-cancel-reply aria-label="Bỏ trả lời" class="text-light-on-surface-variant hover:text-light-primary">' + icon('close') + '</button>';
      input.focus();
    }
  }

  function openChannel(c, initial) {
    current = c; lastId = 0; firstId = 0; lastDay = ''; dmWith = null; msgs = {}; setReply(null);
    if (!initial || slugFromHash() !== c.slug) history.replaceState(null, '', '#' + c.slug);
    document.getElementById('chat-title').textContent = c.isBot ? 'Trợ lý AI' : c.kind === 'DM' ? c.name : (c.kind === 'PUBLIC' || c.kind === 'STAFF' ? '# ' : '') + c.name;
    document.getElementById('chat-desc').textContent = c.description || '';
    document.getElementById('chat-hint').hidden = !!c.isBot || c.kind === 'DM';
    document.getElementById('chat-summary').hidden = !!c.isBot;
    document.getElementById('chat-poll').hidden = !!c.isBot || c.kind === 'DM' || (c.kind === 'PUBLIC' && !Auth.isStaff()) || c.canPost === false;
    document.getElementById('dm-tools').innerHTML = '';
    var canPost = c.canPost !== false;
    input.disabled = !canPost;
    input.placeholder = !canPost ? 'Chỉ Admin và Leader được đăng ở kênh này' : c.isBot ? 'Hỏi trợ lý về thành viên, dự án, sự kiện của Meta-mind-crew…' :
      c.kind === 'DM' ? 'Nhắn riêng cho ' + c.name + '…' : 'Nhắn vào ' + c.name + '… (gõ @ để nhắc tên, Enter để gửi)';
    form.querySelector('button[type=submit]').disabled = !canPost;
    log.innerHTML = '<p class="font-body text-body-sm text-light-on-surface-variant">Đang tải tin nhắn…</p>';
    renderChannels();
    return api.get('/api/chat/channels/' + encodeURIComponent(c.slug) + '/messages?limit=40').then(function (d) {
      canModerate = d.canModerate;
      dmWith = d.dmWith || null;
      if (dmWith) {
        document.getElementById('chat-desc').innerHTML = 'Chỉ hai người thấy · <a href="ho-so.html?u=' + esc(dmWith.username) + '" class="text-light-secondary hover:underline">Xem hồ sơ</a>';
        document.getElementById('dm-tools').innerHTML = '<button type="button" id="dm-block" class="inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">' + icon('block') + (dmWith.blockedByMe ? 'Bỏ chặn' : 'Chặn') + '</button>';
      }
      log.innerHTML = d.hasMore ? '<button type="button" data-older class="self-center font-label text-label-md text-light-primary hover:underline">Xem tin cũ hơn</button>' : '';
      if (!d.messages.length) log.insertAdjacentHTML('beforeend', '<p data-empty class="self-center my-auto font-body text-body-sm text-light-on-surface-variant text-center max-w-md">' +
        (c.isBot ? 'Hỏi trợ lý bất cứ điều gì về cộng đồng. Câu hỏi và câu trả lời ở kênh này chỉ bạn thấy.' : c.kind === 'DM' ? 'Bắt đầu cuộc trò chuyện riêng.' : 'Chưa có tin nhắn. Hãy mở lời!') + '</p>');
      firstId = d.messages.length ? d.messages[0].id : 0;
      append(d.messages, true);
      c.unread = 0; renderChannels();
    }, function (e) { log.innerHTML = ui.errorBox(e.message); });
  }

  function poll() {
    if (!current || document.hidden || sending) return;
    api.get('/api/chat/channels/' + encodeURIComponent(current.slug) + '/messages?after=' + lastId).then(function (d) {
      if (d.messages.length) { var e = log.querySelector('[data-empty]'); if (e) e.remove(); }
      append(d.messages, false);
    }, function () {});
  }

  function loadOlder(btn) {
    btn.disabled = true;
    api.get('/api/chat/channels/' + encodeURIComponent(current.slug) + '/messages?limit=40&before=' + firstId).then(function (d) {
      var h = log.scrollHeight, saveDay = lastDay; lastDay = '';
      var html = d.messages.map(msgHtml).join('');
      lastDay = saveDay;
      btn.remove();
      log.insertAdjacentHTML('afterbegin', (d.hasMore ? '<button type="button" data-older class="self-center font-label text-label-md text-light-primary hover:underline">Xem tin cũ hơn</button>' : '') + html);
      if (d.messages.length) firstId = d.messages[0].id;
      log.scrollTop = log.scrollHeight - h;
    });
  }

  function send() {
    var text = input.value.trim();
    if (!text || sending || !current) return;
    sending = true;
    var btn = form.querySelector('button[type=submit]');
    btn.disabled = true;
    var waiting = current.isBot || /^\s*@(tro-ly|trợ[- ]lý|troly|bot)\b/i.test(text);
    if (waiting) btn.lastChild.textContent = 'Đang hỏi…';
    var body = { body: text };
    if (replyTo) body.replyToId = replyTo.id;
    api.post('/api/chat/channels/' + encodeURIComponent(current.slug) + '/messages', body).then(function (d) {
      input.value = ''; autosize(); setReply(null);
      var e = log.querySelector('[data-empty]'); if (e) e.remove();
      append(d.messages, true);
    }, function (er) { ui.toast(er.message, 'error'); }).then(function () {
      sending = false; btn.disabled = false; btn.lastChild.textContent = 'Gửi'; input.focus();
    });
  }
  function autosize() { input.style.height = 'auto'; input.style.height = Math.min(input.scrollHeight, 160) + 'px'; }

  function pollModal() {
    var dlg = ui.modal({
      title: 'Tạo bình chọn ở ' + current.name, submitLabel: 'Tạo bình chọn',
      fields: [
        { name: 'question', label: 'Câu hỏi', required: true, placeholder: 'Ví dụ: Buổi sinh hoạt tới nên tổ chức hôm nào?' },
        { name: 'options', label: 'Các lựa chọn (mỗi dòng một lựa chọn, 2–8 dòng)', type: 'textarea', rows: 4, required: true },
        { name: 'closesInHours', label: 'Tự đóng sau (giờ, để trống là không tự đóng)', type: 'number', min: 1, max: 720 },
        { name: 'multi', label: 'Cho chọn nhiều đáp án', type: 'checkbox' }
      ],
      html: '<button type="button" id="ai-poll" class="self-start inline-flex items-center gap-1 px-gutter-sm py-1.5 rounded border border-light-outline-variant font-label text-label-md hover:bg-light-surface-container-low">' + icon('auto_awesome') + 'AI gợi ý lựa chọn</button>',
      onSubmit: function (v) {
        var opts = v.options.split(/\n+/).map(function (x) { return x.trim(); }).filter(Boolean);
        return api.post('/api/chat/channels/' + encodeURIComponent(current.slug) + '/polls', { question: v.question, options: opts, multi: v.multi, closesInHours: v.closesInHours || 0 })
          .then(function (d) { append(d.messages, true); ui.toast('Đã tạo bình chọn'); });
      }
    });
    var root = dlg && dlg.el ? dlg.el : document;
    var b = root.querySelector('#ai-poll');
    if (b) b.addEventListener('click', function () {
      var q = root.querySelector('[name=question]').value.trim();
      if (!q) { ui.toast('Nhập câu hỏi trước', 'error'); return; }
      b.disabled = true;
      api.post('/api/ai/assist', { kind: 'poll_options', question: q }).then(function (r) {
        root.querySelector('[name=options]').value = r.options.join('\n');
      }, function (er) { ui.toast(er.message, 'error'); }).then(function () { b.disabled = false; });
    });
  }

  function openDm(username) {
    api.post('/api/chat/dm', { username: username }).then(function (r) {
      current = null;
      loadChannels(r.slug);
    }, function (er) { ui.toast(er.message, 'error'); });
  }

  form.addEventListener('submit', function (e) { e.preventDefault(); send(); });
  input.addEventListener('keydown', function (e) { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); send(); } });
  input.addEventListener('input', autosize);

  document.addEventListener('click', function (e) {
    var t;
    if ((t = e.target.closest('[data-channel]'))) {
      var c = channels.filter(function (x) { return x.slug === t.getAttribute('data-channel'); })[0];
      if (c && (!current || c.slug !== current.slug)) openChannel(c);
      return;
    }
    if ((t = e.target.closest('[data-older]'))) { loadOlder(t); return; }
    if ((t = e.target.closest('[data-reply]'))) { setReply(msgs[t.getAttribute('data-reply')]); return; }
    if (e.target.closest('[data-cancel-reply]')) { setReply(null); return; }
    if ((t = e.target.closest('[data-jump]'))) {
      var el = document.getElementById('msg-' + t.getAttribute('data-jump'));
      if (el) { e.preventDefault(); el.scrollIntoView({ block: 'center' }); el.classList.add('ring-2', 'ring-light-primary', 'rounded'); setTimeout(function () { el.classList.remove('ring-2', 'ring-light-primary', 'rounded'); }, 1500); }
      return;
    }
    if ((t = e.target.closest('[data-react-pick]'))) {
      var mid = t.getAttribute('data-react-pick');
      var open = document.getElementById('picker-' + mid);
      document.querySelectorAll('[id^=picker-]').forEach(function (p) { p.remove(); });
      if (open) return;
      t.insertAdjacentHTML('afterend', '<span id="picker-' + mid + '" role="group" aria-label="Chọn cảm xúc" class="inline-flex gap-1 px-1 rounded-full border border-light-outline-variant bg-light-surface-container-lowest">' +
        EMOJI.map(function (em) { return '<button type="button" data-react="' + mid + '" data-emoji="' + em + '" class="px-1 text-[18px] hover:scale-110">' + em + '</button>'; }).join('') + '</span>');
      return;
    }
    if ((t = e.target.closest('[data-react]'))) {
      var rid = t.getAttribute('data-react');
      document.querySelectorAll('[id^=picker-]').forEach(function (p) { p.remove(); });
      api.post('/api/chat/messages/' + rid + '/react', { emoji: t.getAttribute('data-emoji') }).then(function (r) {
        var m = msgs[rid]; if (m) m.reactions = r.reactions;
        var box = document.querySelector('[data-reacts="' + rid + '"]');
        if (box) box.outerHTML = reactionsHtml({ id: rid, reactions: r.reactions });
      }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-vote]'))) {
      var pid = t.getAttribute('data-vote'), idx = Number(t.getAttribute('data-idx'));
      var box2 = t.closest('[data-poll]'), msgEl = t.closest('[id^=msg-]'), m2 = msgs[msgEl.id.slice(4)];
      var picks = m2.poll.options.map(function (o, i) { return o.mine ? i : -1; }).filter(function (i) { return i >= 0; });
      if (m2.poll.multi) { picks = picks.indexOf(idx) >= 0 ? picks.filter(function (i) { return i !== idx; }) : picks.concat([idx]); }
      else picks = picks.length === 1 && picks[0] === idx ? [] : [idx];
      api.post('/api/chat/polls/' + pid + '/vote', { options: picks }).then(function (r) { m2.poll = r.poll; box2.outerHTML = pollHtml(r.poll); }, function (er) { ui.toast(er.message, 'error'); });
      return;
    }
    if ((t = e.target.closest('[data-poll-close]'))) {
      var cid = t.getAttribute('data-poll-close'), box3 = t.closest('[data-poll]'), m3 = msgs[t.closest('[id^=msg-]').id.slice(4)];
      api.post('/api/chat/polls/' + cid + '/vote', { close: true }).then(function (r) { m3.poll = r.poll; box3.outerHTML = pollHtml(r.poll); });
      return;
    }
    if (e.target.closest('#chat-summary')) {
      var sb = e.target.closest('#chat-summary'); sb.disabled = true;
      api.post('/api/chat/channels/' + encodeURIComponent(current.slug) + '/summary', {}).then(function (r) {
        ui.modal({ title: 'Tóm tắt ' + current.name, cancelLabel: 'Đóng', html: '<p class="font-label text-label-sm text-light-primary">' + (r.engine === 'ai' ? 'Tóm tắt bởi AI, 80 tin gần nhất' : 'Thống kê nhanh (chưa có khóa AI)') + '</p>' +
          '<p class="font-body text-body-md text-light-on-surface whitespace-pre-line">' + esc(r.summary) + '</p>' });
      }, function (er) { ui.toast(er.message, 'error'); }).then(function () { sb.disabled = false; });
      return;
    }
    if (e.target.closest('#chat-poll')) { pollModal(); return; }
    if (e.target.closest('#dm-block')) {
      var block = !dmWith.blockedByMe;
      api.post('/api/chat/block', { userId: dmWith.id, blocked: block }).then(function () { dmWith.blockedByMe = block; ui.toast(block ? 'Đã chặn tin nhắn riêng từ ' + dmWith.fullName : 'Đã bỏ chặn'); openChannel(current, true); });
      return;
    }
    if ((t = e.target.closest('[data-dm]'))) { openDm(t.getAttribute('data-dm')); return; }
    if ((t = e.target.closest('[data-del-msg]'))) {
      var id = t.getAttribute('data-del-msg');
      ui.confirm('Ẩn tin nhắn này?', 'Tin nhắn sẽ không hiện với mọi người nữa.', 'Ẩn tin').then(function (ok) {
        if (ok) api.del('/api/chat/messages/' + id).then(function () { var el = document.getElementById('msg-' + id); if (el) el.remove(); }, function (er) { ui.toast(er.message, 'error'); });
      });
      return;
    }
    if ((t = e.target.closest('[data-report-msg]'))) {
      var rpid = t.getAttribute('data-report-msg');
      ui.modal({
        title: 'Báo cáo tin nhắn', submitLabel: 'Gửi báo cáo', description: 'Leader sẽ xem xét. Tin bị nhiều người báo cáo sẽ tạm ẩn.',
        fields: [{ name: 'reason', label: 'Lý do', type: 'select', options: ['Quảng cáo, spam', 'Xúc phạm, gây hấn', 'Lộ thông tin cá nhân', 'Khác'] }],
        onSubmit: function (v) { return api.post('/api/community/report', { type: 'MESSAGE', id: Number(rpid), reason: v.reason }).then(function (r) { ui.toast(r.message); }); }
      });
    }
  });

  window.addEventListener('hashchange', function () {
    var c = channels.filter(function (x) { return x.slug === slugFromHash(); })[0];
    if (c && (!current || c.slug !== current.slug)) openChannel(c, true);
    else if (!c && /^dm-/.test(slugFromHash())) { current = null; loadChannels(slugFromHash()); }
  });
  document.addEventListener('visibilitychange', function () { if (!document.hidden) { poll(); loadChannels(); } });

  var dmParam = new URLSearchParams(location.search).get('dm');
  (dmParam ? Promise.resolve(openDm(dmParam)) : ui.load('chat-log', function () { return loadChannels(/^dm-/.test(slugFromHash()) ? slugFromHash() : null); })).then(function () {
    // Có kết nối thời gian thực thì tin hiện ngay; không có thì hỏi máy chủ 4 giây một lần như cũ
    setInterval(function () { if (!(MMC.live && MMC.live.connected)) poll(); }, POLL_MS);
    setInterval(function () { if (MMC.live && MMC.live.connected) poll(); }, 30000);
    setInterval(function () { if (!document.hidden) { loadChannels(); loadOnline(); } }, LIST_MS);
    var listTimer = null;
    document.addEventListener('mmc:live-chat', function (e) {
      var d = e.detail || {};
      if (current && d.channel === current.slug) { poll(); return; }
      if (!listTimer) listTimer = setTimeout(function () { listTimer = null; loadChannels(); }, 800);   // cập nhật số tin chưa đọc
    });
    document.addEventListener('mmc:live', function (e) { if (e.detail) poll(); });
  });
  loadOnline();
})();
