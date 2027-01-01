/* Trợ lý Meta-mind-crew trên trang công khai (v12.3, nâng cấp v14: nút hành động, hiểu trang đang xem,
   nói để hỏi / đọc to câu trả lời, "Gặp người thật" chuyển câu hỏi cho ban điều phối).
   - Nhớ vài lượt trước để hiểu câu hỏi nối tiếp ("còn dự án nào nữa?").
   - Câu trả lời có liên kết tới đúng trang, kèm thẻ nguồn và gợi ý câu hỏi tiếp.
   - 👍/👎 gửi phản hồi để Admin bổ sung câu hỏi thường gặp.
   Admin bật/tắt ở Điều khiển hệ thống. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var KEY = 'mmc_chat_history_v2';
  var START = ['Meta-mind-crew là gì?', 'Sắp tới có sự kiện gì?', 'Có dự án nào đang tìm người?', 'Làm sao để đăng ký thành viên?', 'Làm sao để đăng dự án của mình?', 'Đội ngũ chủ chốt gồm những ai?'];
  // Câu gợi ý theo trang đang xem (đặt lên đầu)
  var PAGE_START = {
    'su-kien': ['Sự kiện nào sắp diễn ra?', 'Làm sao lấy vé QR?'], 'du-an': ['Dự án nào đang tìm người?', 'Làm sao đăng dự án của mình?'],
    'gioi-thieu': ['Ai giỏi thiết kế?', 'Đội ngũ chủ chốt gồm những ai?'], 'lo-trinh': ['Nên bắt đầu học lộ trình nào?', 'Làm sao theo dõi tiến độ?'],
    'viec-lam': ['Có việc thực tập nào mới?', 'Ứng tuyển như thế nào?'], 'cong-dong': ['Đăng bài thế nào để được duyệt nhanh?', 'Có bài hỏi đáp nào chưa có lời giải?'],
    'tai-khoan': ['Vé sự kiện của tôi ở đâu?', 'Làm sao thêm passkey?'], 'dang-ky': ['Đăng ký có mất phí không?', 'Không nhận được mã xác thực?']
  };
  var PAGE = (location.pathname.split('/').pop() || 'index.html').replace(/\.html$/, '');
  var voice = (function () { try { return localStorage.getItem('mmc_bot_voice') === '1'; } catch (e) { return false; } })();
  var Rec = window.SpeechRecognition || window.webkitSpeechRecognition, rec = null, listening = false;
  var history = [], busy = false, built = false, big = false;

  function load() { try { history = JSON.parse(sessionStorage.getItem(KEY) || '[]').slice(-30); } catch (e) { history = []; } }
  function save() { try { sessionStorage.setItem(KEY, JSON.stringify(history.slice(-30))); } catch (e) { /* bỏ qua */ } }

  var CHIP = 'px-2.5 py-1 rounded-full border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface hover:border-light-primary hover:text-light-primary text-left';
  var ICON_BTN = 'w-7 h-7 inline-flex items-center justify-center rounded text-light-on-surface-variant hover:bg-light-surface-container hover:text-light-on-surface';

  function botBubble(m, i, last) {
    var src = (m.sources || []).length ? '<div class="flex flex-wrap gap-1 pt-1.5">' + m.sources.map(function (s) {
      var href = /^https?:/.test(s.link) ? s.link : ui.siteRoot() + String(s.link).replace(/^\/+/, '');
      return '<a href="' + esc(href) + '" class="inline-flex items-center gap-1 max-w-full px-2 py-0.5 rounded border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-secondary hover:border-light-secondary" title="' + esc(s.kind || '') + '">' +
        '<span class="material-symbols-outlined text-[14px]" aria-hidden="true">link</span><span class="truncate">' + esc(s.title) + '</span></a>';
    }).join('') + '</div>' : '';
    var acts = (m.actions || []).length ? '<div class="flex flex-wrap gap-1.5 pt-2">' + m.actions.map(function (a) {
      var href = /^https?:/.test(a.link) ? a.link : ui.siteRoot() + String(a.link).replace(/^\/+/, '');
      return '<a href="' + esc(href) + '" class="inline-flex items-center gap-1 max-w-full px-2.5 py-1 rounded bg-light-primary text-light-on-primary font-label text-label-sm hover:bg-light-primary-container">' +
        '<span class="material-symbols-outlined text-[16px]" aria-hidden="true">arrow_forward</span><span class="truncate">' + esc(a.label) + '</span></a>';
    }).join('') + '</div>' : '';
    var weak = m.engine === 'rules' || /chưa (có|tìm thấy) thông tin|chưa có câu trả lời/i.test(m.text);
    var tools = m.error ? '' : '<div class="flex items-center gap-0.5 pt-1">' +
      '<button type="button" data-fb="' + i + '" data-v="1" aria-label="Câu trả lời hữu ích" class="' + ICON_BTN + (m.fb === 1 ? ' text-light-secondary' : '') + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">thumb_up</span></button>' +
      '<button type="button" data-fb="' + i + '" data-v="0" aria-label="Câu trả lời chưa tốt" class="' + ICON_BTN + (m.fb === 0 ? ' text-light-primary' : '') + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">thumb_down</span></button>' +
      '<button type="button" data-copy="' + i + '" aria-label="Sao chép câu trả lời" class="' + ICON_BTN + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">content_copy</span></button>' +
      (window.speechSynthesis ? '<button type="button" data-speak="' + i + '" aria-label="Đọc to câu trả lời" class="' + ICON_BTN + '"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">volume_up</span></button>' : '') +
      (last && m.engine !== 'handoff' ? '<button type="button" data-handoff="' + i + '" class="ml-1 inline-flex items-center gap-1 px-2 h-7 rounded border font-label text-label-sm hover:border-light-secondary ' + (weak || m.fb === 0 ? 'border-light-secondary text-light-secondary' : 'border-transparent text-light-on-surface-variant') + '"><span class="material-symbols-outlined text-[15px]" aria-hidden="true">support_agent</span>Gặp người thật</button>' : '') +
      (m.engine === 'rules' ? '<span class="ml-1 font-label text-label-sm text-light-outline" title="' + esc(m.warning || 'Trả lời từ dữ liệu có sẵn') + '">trả lời nhanh</span>' : '') + '</div>';
    var sug = last && (m.suggestions || []).length ? '<div class="flex flex-wrap gap-1.5 pt-2">' + m.suggestions.map(function (s) {
      return '<button type="button" data-suggest="' + esc(s) + '" class="' + CHIP + '">' + esc(s) + '</button>';
    }).join('') + '</div>' : '';
    return '<div class="flex justify-start gap-2"><span class="shrink-0 inline-flex items-center justify-center w-7 h-7 rounded-full bg-light-primary text-light-on-primary mt-0.5"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">smart_toy</span></span>' +
      '<div class="min-w-0 max-w-[88%]"><div class="px-3 py-2 rounded-md font-body text-body-sm leading-relaxed break-words ' +
      (m.error ? 'bg-light-error-container text-light-on-error-container border border-light-error' : 'bg-light-surface-container-low text-light-on-surface border border-light-outline-variant') + '">' +
      ui.md(m.text) + src + '</div>' + acts + tools + sug + '</div></div>';
  }
  function userBubble(m) {
    return '<div class="flex justify-end"><div class="max-w-[85%] px-3 py-2 rounded-md font-body text-body-sm bg-light-primary text-light-on-primary whitespace-pre-line break-words">' + esc(m.text) + '</div></div>';
  }

  function greeting() {
    var u = MMC.Auth.user();
    return 'Xin chào' + (u ? ' **' + u.fullName.split(' ').slice(-1)[0] + '**' : '') + '! Mình là trợ lý của Meta-mind-crew. Mình tìm giúp bạn thành viên, dự án, sự kiện, tài liệu, việc làm… và chỉ cách dùng web. Bạn cứ hỏi tự nhiên nhé.';
  }

  function render() {
    var log = document.getElementById('mmc-chat-log');
    if (!log) return;
    var lastBot = -1;
    history.forEach(function (m, i) { if (m.role === 'bot') lastBot = i; });
    log.innerHTML = (history.length ? '' : '<div class="flex justify-start gap-2"><span class="shrink-0 inline-flex items-center justify-center w-7 h-7 rounded-full bg-light-primary text-light-on-primary mt-0.5"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">smart_toy</span></span>' +
      '<div class="max-w-[88%] px-3 py-2 rounded-md bg-light-surface-container-low border border-light-outline-variant font-body text-body-sm text-light-on-surface">' + ui.md(greeting()) + '</div></div>' +
      '<div class="flex flex-wrap gap-1.5 pl-9">' + (PAGE_START[PAGE] || []).concat(START).slice(0, 6).map(function (s) { return '<button type="button" data-suggest="' + esc(s) + '" class="' + CHIP + '">' + esc(s) + '</button>'; }).join('') + '</div>') +
      history.map(function (m, i) { return m.role === 'user' ? userBubble(m) : botBubble(m, i, i === lastBot && !busy); }).join('') +
      (busy ? '<div class="flex justify-start gap-2"><span class="shrink-0 inline-flex items-center justify-center w-7 h-7 rounded-full bg-light-primary text-light-on-primary"><span class="material-symbols-outlined text-[16px]" aria-hidden="true">smart_toy</span></span>' +
        '<div class="px-3 py-2.5 rounded-md bg-light-surface-container-low border border-light-outline-variant" aria-label="Đang trả lời"><span class="mmc-dots"><i></i><i></i><i></i></span></div></div>' : '');
    log.scrollTop = log.scrollHeight;
  }

  function ask(q) {
    q = (q || '').trim();
    if (!q || busy) return;
    if (q.length > 1000) { ui.toast('Câu hỏi tối đa 1000 ký tự', 'error'); return; }
    var past = history.filter(function (m) { return !m.error; }).slice(-6).map(function (m) { return { role: m.role === 'bot' ? 'assistant' : 'user', text: m.text }; });
    history.push({ role: 'user', text: q });
    busy = true;
    render();
    api.post('/api/assistant/ask', { question: q, history: past, page: location.pathname }).then(function (r) {
      history.push({ role: 'bot', q: q, text: r.answer || 'Mình chưa có câu trả lời cho câu này.', sources: r.sources || [], suggestions: r.suggestions || [], actions: r.actions || [], engine: r.engine, warning: r.warning });
      if (voice) speak(history[history.length - 1].text);
    }, function (e) {
      history.push({ role: 'bot', q: q, text: e.message || 'Trợ lý đang bận, bạn thử lại sau nhé.', error: true });
    }).then(function () { busy = false; save(); render(); var inp = document.getElementById('mmc-chat-input'); if (inp && window.matchMedia('(min-width: 640px)').matches) inp.focus(); });
  }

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
    rec.onend = function () { listening = false; b.classList.remove('text-light-primary', 'animate-pulse'); b.setAttribute('aria-pressed', 'false'); if (finalText.trim()) { input.value = ''; input.dispatchEvent(new Event('input')); ask(finalText); } };
    listening = true; b.classList.add('text-light-primary', 'animate-pulse'); b.setAttribute('aria-pressed', 'true');
    try { rec.start(); } catch (e) { listening = false; }
  }
  function handoff(i) {
    var m = history[i], user = MMC.Auth.user();
    var past = history.slice(Math.max(0, i - 6), i + 1).map(function (x) { return { role: x.role === 'bot' ? 'assistant' : 'user', text: x.text }; });
    var fields = [{ name: 'question', label: 'Câu hỏi gửi ban điều phối', type: 'textarea', rows: 4, required: true, value: (m && m.q) || '' }];
    if (!user) fields.push({ name: 'name', label: 'Tên của bạn', required: true }, { name: 'email', label: 'Email để nhận trả lời', type: 'email', required: true });
    ui.modal({ title: 'Gặp người thật', description: user ? 'Câu hỏi và đoạn trò chuyện gần nhất được chuyển cho ban điều phối. Câu trả lời về Tài khoản của tôi › Tin nhắn với Admin.' : 'Ban điều phối sẽ trả lời qua email của bạn.', submitLabel: 'Gửi',
      fields: fields,
      onSubmit: function (v) {
        v.history = past;
        return api.post('/api/assistant/handoff', v).then(function (r) {
          history.push({ role: 'bot', text: r.message, engine: 'handoff' }); save(); render(); ui.toast('Đã gửi cho ban điều phối');
        });
      } });
  }

  function feedback(i, helpful) {
    var m = history[i];
    if (!m || m.fb != null) return;
    m.fb = helpful ? 1 : 0; save(); render();
    api.post('/api/assistant/feedback', { question: m.q || '', answer: m.text, helpful: helpful, engine: m.engine }).catch(function () {});
    ui.toast(helpful ? 'Cảm ơn bạn!' : 'Cảm ơn, ban điều phối sẽ bổ sung câu trả lời tốt hơn.');
  }

  function open(show) {
    var panel = document.getElementById('mmc-chat-panel'), btn = document.getElementById('mmc-chat-btn');
    panel.hidden = !show;
    btn.setAttribute('aria-expanded', show);
    btn.hidden = show;
    if (show) { render(); setTimeout(function () { document.getElementById('mmc-chat-input').focus(); }, 30); }
  }
  function resize() {
    var panel = document.getElementById('mmc-chat-panel');
    panel.classList.toggle('sm:w-[380px]', !big); panel.classList.toggle('sm:h-[600px]', !big);
    panel.classList.toggle('sm:w-[min(760px,calc(100vw-3rem))]', big); panel.classList.toggle('sm:h-[calc(100dvh-3rem)]', big);
    document.querySelector('#mmc-chat-big span').textContent = big ? 'close_fullscreen' : 'open_in_full';
  }

  function build() {
    if (built) return;
    built = true;
    load();
    var wrap = document.createElement('div');
    var hb = 'w-8 h-8 inline-flex items-center justify-center rounded hover:bg-light-surface-container-low';
    wrap.innerHTML =
      '<button type="button" id="mmc-chat-btn" aria-expanded="false" aria-controls="mmc-chat-panel" class="fixed z-40 right-4 bottom-4 md:right-6 md:bottom-6 inline-flex items-center gap-2 pl-3 pr-4 h-12 rounded-full bg-light-primary text-light-on-primary shadow-lg font-label text-label-md hover:bg-light-primary-container focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:ring-light-primary">' +
      '<span class="material-symbols-outlined text-[22px]" aria-hidden="true">smart_toy</span><span>Hỏi trợ lý</span></button>' +
      '<section id="mmc-chat-panel" hidden role="dialog" aria-label="Trợ lý Meta-mind-crew" class="fixed z-50 inset-x-0 bottom-0 sm:inset-x-auto sm:right-6 sm:bottom-6 sm:w-[380px] h-[85dvh] sm:h-[600px] max-h-[100dvh] flex flex-col rounded-t-md sm:rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-xl">' +
      '<header class="flex items-center justify-between gap-2 px-4 py-3 border-b border-light-outline-variant">' +
      '<div class="flex items-center gap-2 min-w-0"><span class="inline-flex items-center justify-center w-8 h-8 rounded-full bg-light-primary text-light-on-primary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">smart_toy</span></span>' +
      '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">Trợ lý Meta-mind-crew</span><span class="font-label text-label-sm text-light-on-surface-variant">Tìm trong dữ liệu thật của cộng đồng</span></div></div>' +
      '<div class="flex items-center gap-1">' + (window.speechSynthesis ? '<button type="button" id="mmc-chat-voice" aria-pressed="' + voice + '" title="Tự đọc to câu trả lời" aria-label="Tự đọc to câu trả lời" class="' + hb + (voice ? ' text-light-primary' : '') + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">' + (voice ? 'volume_up' : 'volume_off') + '</span></button>' : '') +
      '<button type="button" id="mmc-chat-big" title="Phóng to" aria-label="Phóng to hoặc thu nhỏ khung trợ lý" class="hidden sm:inline-flex ' + hb + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">open_in_full</span></button>' +
      '<button type="button" id="mmc-chat-clear" title="Cuộc trò chuyện mới" aria-label="Bắt đầu cuộc trò chuyện mới" class="' + hb + '"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">edit_square</span></button>' +
      '<button type="button" id="mmc-chat-close" aria-label="Đóng trợ lý" class="' + hb + '"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">close</span></button></div></header>' +
      '<div id="mmc-chat-log" role="log" aria-live="polite" class="flex-1 overflow-y-auto px-3 py-3 flex flex-col gap-2.5"></div>' +
      '<form id="mmc-chat-form" class="flex items-end gap-2 px-3 py-3 border-t border-light-outline-variant">' +
      '<label for="mmc-chat-input" class="sr-only">Câu hỏi của bạn</label>' +
      '<textarea id="mmc-chat-input" rows="1" maxlength="1000" placeholder="Hỏi về thành viên, dự án, sự kiện…" class="flex-1 resize-none max-h-28 px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm focus:border-light-primary focus:ring-1 focus:ring-light-primary focus:outline-none"></textarea>' +
      (Rec ? '<button type="button" id="mmc-chat-mic" aria-pressed="false" aria-label="Nói câu hỏi" title="Nói câu hỏi (tiếng Việt)" class="w-10 h-10 inline-flex items-center justify-center rounded border border-light-outline-variant text-light-on-surface-variant hover:bg-light-surface-container-low shrink-0"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">mic</span></button>' : '') +
      '<button type="submit" aria-label="Gửi câu hỏi" class="w-10 h-10 inline-flex items-center justify-center rounded bg-light-primary text-light-on-primary hover:bg-light-primary-container shrink-0"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">send</span></button></form>' +
      '<p class="px-4 pb-2 font-label text-label-sm text-light-outline">Trợ lý có thể sai, hãy kiểm tra lại thông tin quan trọng.</p></section>';
    while (wrap.firstChild) document.body.appendChild(wrap.firstChild);
    var input = document.getElementById('mmc-chat-input');
    var grow = function () { input.style.height = 'auto'; input.style.height = Math.min(input.scrollHeight, 112) + 'px'; };
    document.getElementById('mmc-chat-btn').addEventListener('click', function () { open(true); });
    document.getElementById('mmc-chat-close').addEventListener('click', function () { open(false); if (window.speechSynthesis) speechSynthesis.cancel(); if (listening && rec) rec.stop(); });
    document.getElementById('mmc-chat-big').addEventListener('click', function () { big = !big; resize(); render(); });
    document.getElementById('mmc-chat-clear').addEventListener('click', function () { history = []; save(); render(); input.focus(); if (window.speechSynthesis) speechSynthesis.cancel(); });
    var mb = document.getElementById('mmc-chat-mic');
    if (mb) mb.addEventListener('click', mic);
    var vb = document.getElementById('mmc-chat-voice');
    if (vb) vb.addEventListener('click', function () {
      voice = !voice;
      try { localStorage.setItem('mmc_bot_voice', voice ? '1' : '0'); } catch (e) { /* bỏ qua */ }
      vb.setAttribute('aria-pressed', voice); vb.classList.toggle('text-light-primary', voice);
      vb.querySelector('span').textContent = voice ? 'volume_up' : 'volume_off';
      if (!voice && window.speechSynthesis) speechSynthesis.cancel();
    });
    document.getElementById('mmc-chat-form').addEventListener('submit', function (e) { e.preventDefault(); var q = input.value; input.value = ''; grow(); ask(q); });
    input.addEventListener('input', grow);
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) { e.preventDefault(); document.getElementById('mmc-chat-form').requestSubmit(); } });
    document.getElementById('mmc-chat-panel').addEventListener('keydown', function (e) { if (e.key === 'Escape') { open(false); document.getElementById('mmc-chat-btn').focus(); } });
    document.getElementById('mmc-chat-log').addEventListener('click', function (e) {
      var s = e.target.closest('[data-suggest]');
      if (s) return ask(s.getAttribute('data-suggest'));
      var f = e.target.closest('[data-fb]');
      if (f) return feedback(+f.getAttribute('data-fb'), f.getAttribute('data-v') === '1');
      var sp = e.target.closest('[data-speak]');
      if (sp) { var mm = history[+sp.getAttribute('data-speak')]; if (mm) speak(mm.text); return; }
      var ho = e.target.closest('[data-handoff]');
      if (ho) return handoff(+ho.getAttribute('data-handoff'));
      var c = e.target.closest('[data-copy]');
      if (c) { var m = history[+c.getAttribute('data-copy')]; if (m && navigator.clipboard) navigator.clipboard.writeText(m.text.replace(/\*\*/g, '').replace(/\[([^\]]+)\]\(([^)]+)\)/g, '$1')).then(function () { ui.toast('Đã sao chép'); }); }
    });
    // Nơi khác trên trang mở trợ lý kèm câu hỏi: <button data-ask-bot="Câu hỏi">
    document.addEventListener('click', function (e) {
      var a = e.target.closest('[data-ask-bot]');
      if (a) { e.preventDefault(); open(true); ask(a.getAttribute('data-ask-bot')); }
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
