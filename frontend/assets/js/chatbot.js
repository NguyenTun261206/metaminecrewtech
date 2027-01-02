/* Trợ lý Meta-mind-crew (v17 – khung chat dễ đọc, trả lời dần từng chữ).
   - Tiêu đề một dòng, câu trả lời không đóng khung, chữ to; một nút làm chính; nguồn gộp lại (mở khi cần).
   - Trả lời dần qua /api/assistant/stream (Ollama trên máy chủ); lỗi thì dùng /api/assistant/ask như cũ.
   - Nhớ nhiều cuộc trò chuyện trên máy này; phóng to có danh sách cuộc trò chuyện bên trái.
   - 👍/👎 gửi phản hồi để Admin "dạy" lại trợ lý; "Hỏi người thật" chuyển câu hỏi cho ban điều phối.
   Admin bật/tắt ở Điều khiển hệ thống. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var START = ['Meta-mind-crew là gì?', 'Sắp tới có sự kiện gì?', 'Có dự án nào đang tìm người?', 'Làm sao để đăng ký thành viên?', 'Làm sao để đăng dự án của mình?', 'Đội ngũ chủ chốt gồm những ai?'];
  var PAGE_START = {
    'su-kien': ['Sự kiện nào sắp diễn ra?', 'Làm sao lấy vé QR?'], 'du-an': ['Dự án nào đang tìm người?', 'Làm sao đăng dự án của mình?'],
    'gioi-thieu': ['Ai giỏi thiết kế?', 'Đội ngũ chủ chốt gồm những ai?'], 'lo-trinh': ['Nên bắt đầu học lộ trình nào?', 'Làm sao theo dõi tiến độ?'],
    'viec-lam': ['Có việc thực tập nào mới?', 'Ứng tuyển như thế nào?'], 'cong-dong': ['Đăng bài thế nào để được duyệt nhanh?', 'Có bài hỏi đáp nào chưa có lời giải?'],
    'tai-khoan': ['Vé sự kiện của tôi ở đâu?', 'Làm sao thêm passkey?'], 'dang-ky': ['Đăng ký có mất phí không?', 'Không nhận được mã xác thực?'],
    'ke-hoach': ['Tuần này mình cần làm gì?', 'Tiến độ kế hoạch của mình']
  };
  var PAGE = (location.pathname.split('/').pop() || 'index.html').replace(/\.html$/, '');
  var Rec = window.SpeechRecognition || window.webkitSpeechRecognition, rec = null, listening = false;
  var convs = [], cur = null, busy = false, built = false, big = false, ctrl = null;

  // ---------- Lưu trên máy này (mỗi tài khoản một danh sách) ----------
  function key() { var u = MMC.Auth.user(); return 'mmc_bot_v3_' + (u ? u.id : 'guest'); }
  function load() {
    try { convs = JSON.parse(localStorage.getItem(key()) || '[]'); } catch (e) { convs = []; }
    if (!Array.isArray(convs)) convs = [];
    // chuyển lịch sử cũ (v2, trong phiên) sang cuộc trò chuyện đầu tiên
    try {
      var old = JSON.parse(sessionStorage.getItem('mmc_chat_history_v2') || '[]');
      if (old.length && !convs.length) convs.push({ id: 'c' + Date.now(), title: (old[0] && old[0].text || 'Trò chuyện').slice(0, 60), at: Date.now(), msgs: old });
      sessionStorage.removeItem('mmc_chat_history_v2');
    } catch (e) { /* bỏ qua */ }
    cur = convs[0] && convs[0].msgs.length && Date.now() - convs[0].at < 6 * 3600e3 ? convs[0] : null;
  }
  function save() {
    convs = convs.filter(function (c) { return c.msgs && c.msgs.length; }).slice(0, 20);
    try { localStorage.setItem(key(), JSON.stringify(convs.map(function (c) { return { id: c.id, title: c.title, at: c.at, msgs: c.msgs.slice(-40) }; }))); } catch (e) { /* đầy bộ nhớ: bỏ qua */ }
  }
  function msgs() { return cur ? cur.msgs : []; }
  function newConv() { cur = null; render(); focusInput(); if (window.speechSynthesis) speechSynthesis.cancel(); }
  function ensureConv(firstQ) {
    if (cur) return cur;
    cur = { id: 'c' + Date.now(), title: firstQ.slice(0, 60), at: Date.now(), msgs: [] };
    convs.unshift(cur);
    return cur;
  }

  // ---------- Vẽ ----------
  var IC = {
    plus: '<path d="M12 5v14M5 12h14"/>', expand: '<path d="M14 4h6v6M10 20H4v-6M20 4l-7 7M4 20l7-7"/>', shrink: '<path d="M4 14h6v6M20 10h-6V4M14 10l7-7M3 21l7-7"/>',
    close: '<path d="M6 6l12 12M18 6L6 18"/>', up: '<path d="M7 10v11H3V10h4zM7 10l5-7a2 2 0 013 2l-1 5h6a2 2 0 012 2l-2 8a2 2 0 01-2 1H7"/>',
    down: '<path d="M17 14V3h4v11h-4zM17 14l-5 7a2 2 0 01-3-2l1-5H4a2 2 0 01-2-2l2-8a2 2 0 012-1h11"/>', copy: '<rect x="9" y="9" width="11" height="11" rx="2"/><path d="M5 15V5a2 2 0 012-2h8"/>',
    speak: '<path d="M11 5L6 9H3v6h3l5 4V5zM16 9a4 4 0 010 6M19 6a8 8 0 010 12"/>', mic: '<rect x="9" y="3" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0014 0M12 18v3"/>',
    send: '<path d="M12 19V5M6 11l6-6 6 6"/>', stop: '<rect x="7" y="7" width="10" height="10" rx="2"/>', arrow: '<path d="M5 12h14M13 6l6 6-6 6"/>', bot: '<rect x="4" y="8" width="16" height="12" rx="3"/><path d="M12 4v4M9 13h.01M15 13h.01"/>'
  };
  function svg(n, s) { return '<svg width="' + (s || 18) + '" height="' + (s || 18) + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + IC[n] + '</svg>'; }
  function href(l) { return /^https?:/.test(l) ? l : ui.siteRoot() + String(l || '').replace(/^\/+/, ''); }

  function botHtml(m, i, last, streaming) {
    var out = '<div class="mb-bot" data-i="' + i + '">';
    out += '<div class="mb-text' + (m.error ? ' mb-err' : '') + '">' + (streaming ? withCaret(m.text) : m.text ? ui.md(m.text) : '') + '</div>';
    if (!streaming) {
      var acts = (m.actions || []).slice(0, big ? 2 : 1);
      if (acts.length) out += '<div class="mb-acts">' + acts.map(function (a, k) {
        return '<a href="' + esc(href(a.link)) + '" class="' + (k === 0 ? 'mb-primary' : 'mb-ghost') + '"><span>' + esc(a.label) + '</span>' + (k === 0 ? svg('arrow', 16) : '') + '</a>';
      }).join('') + '</div>';
      var src = m.sources || [];
      if (src.length) {
        if (big) out += '<div class="mb-src-line">Nguồn: ' + src.map(function (s) { return '<a href="' + esc(href(s.link)) + '" title="' + esc(s.kind || '') + '">' + esc(s.title) + '</a>'; }).join(' · ') + '</div>';
        else out += '<details class="mb-src"><summary>' + src.length + ' nguồn trên web</summary><div>' + src.map(function (s) {
          return '<a href="' + esc(href(s.link)) + '"><span class="mb-kind">' + esc(s.kind || 'Trang') + '</span>' + esc(s.title) + '</a>';
        }).join('') + '</div></details>';
      }
      if (!m.error && m.engine !== 'handoff') {
        var weak = m.engine === 'rules' || /chưa (có|tìm thấy) thông tin/i.test(m.text || '');
        out += '<div class="mb-tools' + (last ? ' is-last' : '') + '" aria-label="Đánh giá câu trả lời">' +
          '<button type="button" data-fb="' + i + '" data-v="1" aria-label="Hữu ích" title="Hữu ích" class="' + (m.fb === 1 ? 'on' : '') + '">' + svg('up', 16) + '</button>' +
          '<button type="button" data-fb="' + i + '" data-v="0" aria-label="Chưa đúng" title="Chưa đúng" class="' + (m.fb === 0 ? 'on' : '') + '">' + svg('down', 16) + '</button>' +
          '<button type="button" data-copy="' + i + '" aria-label="Sao chép" title="Sao chép">' + svg('copy', 16) + '</button>' +
          (window.speechSynthesis ? '<button type="button" data-speak="' + i + '" aria-label="Đọc to" title="Đọc to">' + svg('speak', 16) + '</button>' : '') +
          (last ? '<button type="button" data-handoff="' + i + '" class="mb-human' + (weak || m.fb === 0 ? ' hot' : '') + '">Hỏi người thật</button>' : '') +
          (m.engine === 'rules' ? '<span class="mb-note" title="' + esc(m.warning || 'Trả lời từ dữ liệu có sẵn') + '">trả lời nhanh</span>' : '') +
          (m.ms && m.engine === 'ai' && big ? '<span class="mb-note">' + (m.cached ? 'có sẵn' : (m.ms / 1000).toFixed(1) + ' giây') + '</span>' : '') + '</div>';
      }
    }
    return out + '</div>';
  }
  function userHtml(m) { return '<div class="mb-user">' + esc(m.text) + '</div>'; }
  function greeting() {
    var u = MMC.Auth.user();
    return 'Chào' + (u ? ' **' + u.fullName.split(' ').slice(-1)[0] + '**' : ' bạn') + '! Mình tìm giúp thành viên, dự án, sự kiện, tài liệu, việc làm… và chỉ cách dùng web. Cứ hỏi tự nhiên nhé.';
  }

  function render() {
    var log = document.getElementById('mmc-chat-log');
    if (!log) return;
    var ms = msgs(), lastBot = -1;
    ms.forEach(function (m, i) { if (m.role === 'bot') lastBot = i; });
    log.innerHTML = '<div class="mb-col">' + (ms.length ? '' : '<div class="mb-bot"><div class="mb-text">' + ui.md(greeting()) + '</div></div>') +
      ms.map(function (m, i) { return m.role === 'user' ? userHtml(m) : botHtml(m, i, i === lastBot && !busy, busy && i === ms.length - 1); }).join('') +
      (busy && (!ms.length || ms[ms.length - 1].role === 'user') ? '<div class="mb-bot"><span class="mmc-dots mb-wait" aria-label="Đang trả lời"><i></i><i></i><i></i></span></div>' : '') + '</div>';
    log.scrollTop = log.scrollHeight;
    pills();
    side();
    var title = document.getElementById('mmc-chat-title');
    if (title) title.textContent = big && cur ? cur.title : 'Trợ lý Meta-mind-crew';
    var sb = document.getElementById('mmc-chat-send');
    if (sb) { sb.innerHTML = svg(busy ? 'stop' : 'send', 18); sb.setAttribute('aria-label', busy ? 'Dừng trả lời' : 'Gửi câu hỏi'); }
  }
  function pills() {
    var box = document.getElementById('mmc-chat-pills');
    if (!box) return;
    var ms = msgs(), last = null;
    for (var i = ms.length - 1; i >= 0; i--) if (ms[i].role === 'bot') { last = ms[i]; break; }
    var list = busy ? [] : last ? (last.suggestions || []) : (PAGE_START[PAGE] || []).concat(START).slice(0, 5);
    box.innerHTML = list.map(function (s) { return '<button type="button" data-suggest="' + esc(s) + '">' + esc(s) + '</button>'; }).join('');
    box.hidden = !list.length;
  }
  function side() {
    var box = document.getElementById('mmc-chat-side-list');
    if (!box || !big) return;
    var day = new Date(); day.setHours(0, 0, 0, 0);
    var today = convs.filter(function (c) { return c.at >= day.getTime(); }), before = convs.filter(function (c) { return c.at < day.getTime(); });
    var row = function (c) { return '<button type="button" data-conv="' + esc(c.id) + '" class="' + (cur && cur.id === c.id ? 'on' : '') + '">' + esc(c.title) + '</button>'; };
    box.innerHTML = (today.length ? '<span>Hôm nay</span>' + today.map(row).join('') : '') + (before.length ? '<span>Trước đó</span>' + before.map(row).join('') : '') +
      (!convs.length ? '<p>Các cuộc trò chuyện của bạn sẽ hiện ở đây (chỉ lưu trên máy này).</p>' : '');
  }
  // Con trỏ nhấp nháy nằm ngay sau chữ cuối (trong đoạn cuối), không xuống dòng riêng
  function withCaret(t) {
    var h = t ? ui.md(t) : '', c = '<span class="mb-caret" aria-hidden="true"></span>';
    var i = Math.max(h.lastIndexOf('</p>'), h.lastIndexOf('</li>'));
    return i >= 0 && i >= h.length - 12 ? h.slice(0, i) + c + h.slice(i) : h + c;
  }
  function paintStreaming() {
    var ms = msgs(), m = ms[ms.length - 1], log = document.getElementById('mmc-chat-log');
    if (!m || m.role !== 'bot' || !m.streaming || !log) return;
    var node = log.querySelector('.mb-bot[data-i="' + (ms.length - 1) + '"] .mb-text');
    if (!node) return render();
    var near = log.scrollHeight - log.scrollTop - log.clientHeight < 80;
    node.innerHTML = withCaret(m.text);
    if (near) log.scrollTop = log.scrollHeight;
  }

  // ---------- Hỏi: trả lời dần, lỗi thì hỏi kiểu cũ ----------
  function ask(q) {
    q = (q || '').trim();
    if (!q || busy) return;
    if (q.length > 1000) { ui.toast('Câu hỏi tối đa 1000 ký tự', 'error'); return; }
    var c = ensureConv(q);
    var past = c.msgs.filter(function (m) { return !m.error; }).slice(-6).map(function (m) { return { role: m.role === 'bot' ? 'assistant' : 'user', text: m.text }; });
    c.msgs.push({ role: 'user', text: q });
    c.at = Date.now();
    convs.sort(function (a, b) { return b.at - a.at; });
    busy = true;
    render();
    var body = { question: q, history: past, page: location.pathname };
    var t0 = Date.now();
    stream(body, c).catch(function (e) {
      if (e && e.fallback) return askOnce(body, c);
      finish(c, { role: 'bot', q: q, text: (e && e.message) || 'Trợ lý đang bận, bạn thử lại sau nhé.', error: true });
    }).then(function () {
      busy = false; ctrl = null; save(); render(); focusInput();
      var m = c.msgs[c.msgs.length - 1];
      if (m && m.role === 'bot' && !m.ms) m.ms = Date.now() - t0;
    });
  }
  function finish(c, m) {
    var last = c.msgs[c.msgs.length - 1];
    if (last && last.role === 'bot' && last.streaming) { Object.assign(last, m); delete last.streaming; }
    else c.msgs.push(m);
  }
  function askOnce(body, c) {
    return api.post('/api/assistant/ask', body).then(function (r) {
      finish(c, { role: 'bot', q: body.question, text: r.answer || 'Mình chưa có câu trả lời cho câu này.', sources: r.sources || [], suggestions: r.suggestions || [], actions: r.actions || [], engine: r.engine, warning: r.warning, cached: r.cached });
    }, function (e) {
      finish(c, { role: 'bot', q: body.question, text: e.message || 'Trợ lý đang bận, bạn thử lại sau nhé.', error: true });
    });
  }
  function stream(body, c) {
    if (!window.fetch || !window.ReadableStream || !window.TextDecoder) return Promise.reject({ fallback: true });
    ctrl = window.AbortController ? new AbortController() : null;
    var t = MMC.Auth.token(), started = false, m = null, raf = 0;
    var headers = { 'Content-Type': 'application/json', 'Accept': 'text/event-stream' };
    if (t) headers.Authorization = 'Bearer ' + t;
    return fetch(window.MMC_CONFIG.API_BASE + '/api/assistant/stream', { method: 'POST', headers: headers, body: JSON.stringify(body), signal: ctrl ? ctrl.signal : undefined }).then(function (res) {
      if (!res.ok) return res.text().then(function (txt) {
        var msg = 'Trợ lý đang bận, bạn thử lại sau nhé.';
        try { msg = JSON.parse(txt).error || msg; } catch (e) { /* bỏ qua */ }
        if (res.status === 404 || res.status >= 500) throw { fallback: true };
        throw new Error(msg);
      });
      if (!/event-stream/.test(res.headers.get('Content-Type') || '') || !res.body) throw { fallback: true };
      var reader = res.body.getReader(), dec = new TextDecoder(), buf = '';
      function handle(ev, d) {
        if (ev === 'meta') {
          started = true;
          m = { role: 'bot', q: body.question, text: '', sources: d.sources || [], actions: d.actions || [], engine: d.engine, cached: d.cached, streaming: true };
          c.msgs.push(m);
          render();
        } else if (ev === 'delta' && m) {
          m.text = d.replace ? d.t : m.text + d.t;
          if (!raf) raf = requestAnimationFrame(function () { raf = 0; paintStreaming(); });
        } else if (ev === 'done' && m) {
          m.suggestions = d.suggestions || []; m.engine = d.engine; m.warning = d.warning; m.ms = d.ms; m.cached = d.cached; delete m.streaming;
        } else if (ev === 'error') {
          if (m) { m.text = m.text || d.error; m.error = !m.text || m.text === d.error; delete m.streaming; }
          else c.msgs.push({ role: 'bot', q: body.question, text: d.error || 'Trợ lý đang bận.', error: true });
        }
      }
      function pump() {
        return reader.read().then(function (r) {
          if (r.done) return;
          buf += dec.decode(r.value, { stream: true });
          var parts = buf.split('\n\n');
          buf = parts.pop();
          parts.forEach(function (blk) {
            var ev = 'message', data = '';
            blk.split('\n').forEach(function (ln) { if (ln.indexOf('event: ') === 0) ev = ln.slice(7); else if (ln.indexOf('data: ') === 0) data += ln.slice(6); });
            if (!data) return;
            try { handle(ev, JSON.parse(data)); } catch (e) { /* mẩu lỗi: bỏ qua */ }
          });
          return pump();
        });
      }
      return pump().then(function () {
        if (m && m.streaming) { delete m.streaming; if (!m.text) { m.text = 'Câu trả lời bị ngắt giữa chừng, bạn hỏi lại nhé.'; m.error = true; } }
        if (!started) throw { fallback: true };
      });
    }, function (e) {
      if (e && e.name === 'AbortError') return;
      throw { fallback: !started };
    }).catch(function (e) {
      if (e && e.name === 'AbortError') { if (m) { delete m.streaming; m.text = (m.text || '') + (m.text ? '\n\n' : '') + '_(đã dừng)_'; } return; }
      if (started && m) { delete m.streaming; return; }
      throw e;
    });
  }

  // ---------- Nói, đọc, gặp người thật, phản hồi ----------
  function plain(t) { return String(t || '').replace(/\*\*/g, '').replace(/\[([^\]]+)\]\(([^)]+)\)/g, '$1').replace(/^[-*]\s+/gm, ''); }
  function speak(t) {
    if (!window.speechSynthesis) return;
    speechSynthesis.cancel();
    var u = new SpeechSynthesisUtterance(plain(t));
    u.lang = 'vi-VN';
    var v = speechSynthesis.getVoices().filter(function (x) { return /^vi/i.test(x.lang); })[0];
    if (v) u.voice = v;
    speechSynthesis.speak(u);
  }
  function mic() {
    var b = document.getElementById('mmc-chat-mic');
    if (listening && rec) { rec.stop(); return; }
    rec = new Rec(); rec.lang = 'vi-VN'; rec.interimResults = true; rec.maxAlternatives = 1;
    var input = document.getElementById('mmc-chat-input'), finalText = '';
    rec.onresult = function (e) {
      var t = ''; for (var i = e.resultIndex; i < e.results.length; i++) { if (e.results[i].isFinal) finalText += e.results[i][0].transcript; else t += e.results[i][0].transcript; }
      input.value = (finalText + t).trim(); input.dispatchEvent(new Event('input'));
    };
    rec.onerror = function (e) { ui.toast(e.error === 'not-allowed' ? 'Bạn cần cho phép dùng micro để nói câu hỏi' : 'Không nghe rõ, bạn thử lại nhé', 'error'); };
    rec.onend = function () { listening = false; b.classList.remove('on'); b.setAttribute('aria-pressed', 'false'); if (finalText.trim()) { input.value = ''; input.dispatchEvent(new Event('input')); ask(finalText); } };
    listening = true; b.classList.add('on'); b.setAttribute('aria-pressed', 'true');
    try { rec.start(); } catch (e) { listening = false; }
  }
  function handoff(i) {
    var ms = msgs(), m = ms[i], user = MMC.Auth.user();
    var past = ms.slice(Math.max(0, i - 6), i + 1).map(function (x) { return { role: x.role === 'bot' ? 'assistant' : 'user', text: x.text }; });
    var fields = [{ name: 'question', label: 'Câu hỏi gửi ban điều phối', type: 'textarea', rows: 4, required: true, value: (m && m.q) || '' }];
    if (!user) fields.push({ name: 'name', label: 'Tên của bạn', required: true }, { name: 'email', label: 'Email để nhận trả lời', type: 'email', required: true });
    ui.modal({ title: 'Hỏi người thật', description: user ? 'Câu hỏi và đoạn trò chuyện gần nhất được chuyển cho ban điều phối. Câu trả lời về Tài khoản của tôi › Tin nhắn với Admin.' : 'Ban điều phối sẽ trả lời qua email của bạn.', submitLabel: 'Gửi',
      fields: fields,
      onSubmit: function (v) {
        v.history = past;
        return api.post('/api/assistant/handoff', v).then(function (r) {
          if (cur) cur.msgs.push({ role: 'bot', text: r.message, engine: 'handoff' }); save(); render(); ui.toast('Đã gửi cho ban điều phối');
        });
      } });
  }
  function feedback(i, helpful) {
    var m = msgs()[i];
    if (!m || m.fb != null) return;
    m.fb = helpful ? 1 : 0; save(); render();
    api.post('/api/assistant/feedback', { question: m.q || '', answer: m.text, helpful: helpful, engine: m.engine }).catch(function () {});
    ui.toast(helpful ? 'Cảm ơn bạn!' : 'Cảm ơn, ban điều phối sẽ dạy lại trợ lý câu này.');
  }

  // ---------- Mở / phóng to ----------
  function focusInput() { var inp = document.getElementById('mmc-chat-input'); if (inp && window.matchMedia('(min-width: 640px)').matches) inp.focus(); }
  function open(show) {
    var panel = document.getElementById('mmc-chat-panel'), btn = document.getElementById('mmc-chat-btn');
    panel.hidden = !show;
    btn.setAttribute('aria-expanded', show);
    btn.hidden = show;
    if (show) { render(); setTimeout(function () { document.getElementById('mmc-chat-input').focus(); }, 30); }
    else if (big) { big = false; resize(); }
  }
  function resize() {
    var panel = document.getElementById('mmc-chat-panel');
    panel.classList.toggle('is-big', big);
    var b = document.getElementById('mmc-chat-big');
    b.innerHTML = svg(big ? 'shrink' : 'expand', 18);
    b.setAttribute('aria-label', big ? 'Thu nhỏ' : 'Phóng to');
    b.title = big ? 'Thu nhỏ' : 'Phóng to';
    document.getElementById('mmc-chat-input').placeholder = big ? 'Hỏi tiếp…' : 'Hỏi về thành viên, dự án, sự kiện…';
  }

  function build() {
    if (built) return;
    built = true;
    load();
    var wrap = document.createElement('div');
    wrap.innerHTML =
      '<button type="button" id="mmc-chat-btn" aria-expanded="false" aria-controls="mmc-chat-panel" class="mb-fab">' + svg('bot', 22) + '<span>Hỏi trợ lý</span></button>' +
      '<section id="mmc-chat-panel" hidden role="dialog" aria-label="Trợ lý Meta-mind-crew" class="mb-panel">' +
      '<aside class="mb-side"><button type="button" data-new class="mb-newbtn">' + svg('plus', 16) + 'Cuộc trò chuyện mới</button><div id="mmc-chat-side-list" class="mb-side-list"></div></aside>' +
      '<div class="mb-main">' +
      '<header class="mb-head"><img src="' + ui.siteRoot() + 'assets/img/logo-mmc-96.webp" alt="" width="38" height="38" class="mb-logo">' +
      '<div class="mb-head-t"><div id="mmc-chat-title" class="mb-title">Trợ lý Meta-mind-crew</div><div class="mb-online"><i></i>Đang trực tuyến · trả lời ngay</div></div>' +
      '<button type="button" data-new class="mb-ib" aria-label="Cuộc trò chuyện mới" title="Cuộc trò chuyện mới">' + svg('plus', 19) + '</button>' +
      '<button type="button" id="mmc-chat-big" class="mb-ib mb-big" aria-label="Phóng to" title="Phóng to">' + svg('expand', 18) + '</button>' +
      '<button type="button" id="mmc-chat-close" class="mb-ib" aria-label="Đóng trợ lý" title="Đóng">' + svg('close', 18) + '</button></header>' +
      '<div id="mmc-chat-log" role="log" aria-live="polite" class="mb-log"></div>' +
      '<div id="mmc-chat-pills" class="mb-pills"></div>' +
      '<form id="mmc-chat-form" class="mb-form"><label for="mmc-chat-input" class="sr-only">Câu hỏi của bạn</label>' +
      '<textarea id="mmc-chat-input" rows="1" maxlength="1000" placeholder="Hỏi về thành viên, dự án, sự kiện…"></textarea>' +
      (Rec ? '<button type="button" id="mmc-chat-mic" class="mb-ib" aria-pressed="false" aria-label="Nói câu hỏi" title="Nói câu hỏi (tiếng Việt)">' + svg('mic', 19) + '</button>' : '') +
      '<button type="submit" id="mmc-chat-send" class="mb-send" aria-label="Gửi câu hỏi">' + svg('send', 18) + '</button></form>' +
      '<p class="mb-disc">Trợ lý có thể nhầm, kiểm tra lại thông tin quan trọng.</p></div></section>';
    while (wrap.firstChild) document.body.appendChild(wrap.firstChild);
    var panel = document.getElementById('mmc-chat-panel');
    var input = document.getElementById('mmc-chat-input');
    var grow = function () { input.style.height = 'auto'; input.style.height = Math.min(input.scrollHeight, 120) + 'px'; };
    document.getElementById('mmc-chat-btn').addEventListener('click', function () { open(true); });
    document.getElementById('mmc-chat-close').addEventListener('click', function () { open(false); if (window.speechSynthesis) speechSynthesis.cancel(); if (listening && rec) rec.stop(); });
    document.getElementById('mmc-chat-big').addEventListener('click', function () { big = !big; resize(); render(); });
    panel.addEventListener('click', function (e) {
      if (e.target.closest('[data-new]')) return newConv();
      var cv = e.target.closest('[data-conv]');
      if (cv && !busy) { cur = convs.filter(function (c) { return c.id === cv.getAttribute('data-conv'); })[0] || null; render(); return; }
      var s = e.target.closest('[data-suggest]');
      if (s) return ask(s.getAttribute('data-suggest'));
      var f = e.target.closest('[data-fb]');
      if (f) return feedback(+f.getAttribute('data-fb'), f.getAttribute('data-v') === '1');
      var sp = e.target.closest('[data-speak]');
      if (sp) { var mm = msgs()[+sp.getAttribute('data-speak')]; if (mm) speak(mm.text); return; }
      var ho = e.target.closest('[data-handoff]');
      if (ho) return handoff(+ho.getAttribute('data-handoff'));
      var c = e.target.closest('[data-copy]');
      if (c) { var m = msgs()[+c.getAttribute('data-copy')]; if (m && navigator.clipboard) navigator.clipboard.writeText(plain(m.text)).then(function () { ui.toast('Đã sao chép'); }); }
    });
    var mb = document.getElementById('mmc-chat-mic');
    if (mb) mb.addEventListener('click', mic);
    document.getElementById('mmc-chat-form').addEventListener('submit', function (e) {
      e.preventDefault();
      if (busy) { if (ctrl) ctrl.abort(); return; }
      var q = input.value; input.value = ''; grow(); ask(q);
    });
    input.addEventListener('input', grow);
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); if (!busy) document.getElementById('mmc-chat-form').requestSubmit(); } });
    panel.addEventListener('keydown', function (e) { if (e.key === 'Escape') { open(false); document.getElementById('mmc-chat-btn').focus(); } });
    // Nơi khác trên trang mở trợ lý kèm câu hỏi: <button data-ask-bot="Câu hỏi">
    document.addEventListener('click', function (e) {
      var a = e.target.closest('[data-ask-bot]');
      if (a) { e.preventDefault(); open(true); newConv(); ask(a.getAttribute('data-ask-bot')); }
    });
  }

  function init(cfg) {
    if (cfg && cfg.aiAssistant === false) return;
    if (cfg && cfg.maintenance && !MMC.Auth.isStaff()) return;
    build();
  }
  if (MMC.siteConfig) init(MMC.siteConfig);
  else document.addEventListener('mmc:config', function (e) { init(e.detail); }, { once: true });
})();
