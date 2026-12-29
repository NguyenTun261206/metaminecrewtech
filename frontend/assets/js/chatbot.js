/* Trợ lý AI trên trang công khai: nút tròn góc phải dưới, mở khung hỏi đáp.
   Trả lời từ dữ liệu thật của Meta-mind-crew (thành viên, dự án, bài báo, sự kiện, liên hệ). Admin bật/tắt ở Điều khiển hệ thống. */
(function () {
  var ui = MMC.ui, esc = ui.esc, api = MMC.api;
  var KEY = 'mmc_chat_history';
  var SUGGEST = ['Meta-mind-crew là gì?', 'Làm sao để đăng ký thành viên?', 'Sắp tới có sự kiện gì?', 'Liên hệ ban điều phối thế nào?'];
  var history = [], busy = false, built = false;

  function load() {
    try { history = JSON.parse(sessionStorage.getItem(KEY) || '[]').slice(-30); } catch (e) { history = []; }
  }
  function save() {
    try { sessionStorage.setItem(KEY, JSON.stringify(history.slice(-30))); } catch (e) { /* bỏ qua */ }
  }

  /** Chữ thường -> HTML an toàn: xuống dòng, gạch đầu dòng, liên kết http(s), email, trang nội bộ .html */
  function format(text) {
    return esc(text)
      .replace(/(https?:\/\/[^\s<]+[^\s<.,;:!?)])/g, '<a href="$1" target="_blank" rel="noopener noreferrer" class="underline">$1</a>')
      .replace(/([\w.+-]+@[\w-]+(\.[\w-]+)+)/g, '<a href="mailto:$1" class="underline">$1</a>')
      .replace(/\*\*([^*]+)\*\*/g, '<b>$1</b>')
      .replace(/\n/g, '<br>');
  }

  function bubble(m) {
    var me = m.role === 'user';
    return '<div class="flex ' + (me ? 'justify-end' : 'justify-start') + '"><div class="max-w-[85%] px-3 py-2 rounded-md font-body text-body-sm ' +
      (me ? 'bg-light-primary text-light-on-primary' : m.error ? 'bg-light-error-container text-light-on-error-container border border-light-error' : 'bg-light-surface-container-low text-light-on-surface border border-light-outline-variant') +
      '">' + format(m.text) + '</div></div>';
  }

  function render() {
    var log = document.getElementById('mmc-chat-log');
    if (!log) return;
    log.innerHTML = (history.length ? '' :
      '<div class="flex justify-start"><div class="max-w-[85%] px-3 py-2 rounded-md bg-light-surface-container-low border border-light-outline-variant font-body text-body-sm text-light-on-surface">' +
      'Xin chào! Mình là trợ lý của Meta-mind-crew. Bạn hỏi gì về cộng đồng, thành viên, dự án, sự kiện hay cách tham gia nhé.</div></div>' +
      '<div class="flex flex-wrap gap-1.5 pt-1">' + SUGGEST.map(function (s) {
        return '<button type="button" data-suggest="' + esc(s) + '" class="px-2.5 py-1 rounded-full border border-light-outline-variant bg-light-surface-container-lowest font-label text-label-sm text-light-on-surface hover:border-light-primary">' + esc(s) + '</button>';
      }).join('') + '</div>') +
      history.map(bubble).join('') +
      (busy ? '<div class="flex justify-start"><div class="px-3 py-2 rounded-md bg-light-surface-container-low border border-light-outline-variant font-body text-body-sm text-light-on-surface-variant">Đang trả lời…</div></div>' : '');
    log.scrollTop = log.scrollHeight;
  }

  function ask(q) {
    q = (q || '').trim();
    if (!q || busy) return;
    if (q.length > 1000) { ui.toast('Câu hỏi tối đa 1000 ký tự', 'error'); return; }
    history.push({ role: 'user', text: q });
    busy = true;
    render();
    api.post('/api/assistant/ask', { question: q }).then(function (r) {
      history.push({ role: 'bot', text: r.answer || 'Mình chưa có câu trả lời cho câu này.' });
    }, function (e) {
      history.push({ role: 'bot', text: e.message || 'Trợ lý đang bận, bạn thử lại sau nhé.', error: true });
    }).then(function () { busy = false; save(); render(); });
  }

  function open(show) {
    var panel = document.getElementById('mmc-chat-panel'), btn = document.getElementById('mmc-chat-btn');
    panel.hidden = !show;
    btn.setAttribute('aria-expanded', show);
    btn.hidden = show;
    if (show) { render(); setTimeout(function () { document.getElementById('mmc-chat-input').focus(); }, 30); }
  }

  function build() {
    if (built) return;
    built = true;
    load();
    var wrap = document.createElement('div');
    wrap.innerHTML =
      '<button type="button" id="mmc-chat-btn" aria-expanded="false" aria-controls="mmc-chat-panel" class="fixed z-40 right-4 bottom-4 md:right-6 md:bottom-6 inline-flex items-center gap-2 pl-3 pr-4 h-12 rounded-full bg-light-primary text-light-on-primary shadow-lg font-label text-label-md hover:bg-light-primary-container focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:ring-light-primary">' +
      '<span class="material-symbols-outlined text-[22px]" aria-hidden="true">smart_toy</span><span>Hỏi trợ lý</span></button>' +
      '<section id="mmc-chat-panel" hidden role="dialog" aria-label="Trợ lý Meta-mind-crew" class="fixed z-50 inset-x-0 bottom-0 sm:inset-x-auto sm:right-6 sm:bottom-6 sm:w-[380px] h-[75vh] sm:h-[560px] max-h-[100dvh] flex flex-col rounded-t-md sm:rounded-md border border-light-outline-variant bg-light-surface-container-lowest shadow-xl">' +
      '<header class="flex items-center justify-between gap-2 px-4 py-3 border-b border-light-outline-variant">' +
      '<div class="flex items-center gap-2 min-w-0"><span class="inline-flex items-center justify-center w-8 h-8 rounded-full bg-light-primary text-light-on-primary"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">smart_toy</span></span>' +
      '<div class="flex flex-col min-w-0"><span class="font-title text-title-md text-light-on-surface">Trợ lý Meta-mind-crew</span><span class="font-label text-label-sm text-light-on-surface-variant">Trả lời từ dữ liệu của cộng đồng</span></div></div>' +
      '<div class="flex items-center gap-1"><button type="button" id="mmc-chat-clear" title="Xóa cuộc trò chuyện" aria-label="Xóa cuộc trò chuyện" class="w-8 h-8 inline-flex items-center justify-center rounded hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[18px]" aria-hidden="true">delete_sweep</span></button>' +
      '<button type="button" id="mmc-chat-close" aria-label="Đóng trợ lý" class="w-8 h-8 inline-flex items-center justify-center rounded hover:bg-light-surface-container-low"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">close</span></button></div></header>' +
      '<div id="mmc-chat-log" role="log" aria-live="polite" class="flex-1 overflow-y-auto px-4 py-3 flex flex-col gap-2"></div>' +
      '<form id="mmc-chat-form" class="flex items-end gap-2 px-3 py-3 border-t border-light-outline-variant">' +
      '<label for="mmc-chat-input" class="sr-only">Câu hỏi của bạn</label>' +
      '<textarea id="mmc-chat-input" rows="1" maxlength="1000" placeholder="Nhập câu hỏi…" class="flex-1 resize-none max-h-28 px-3 py-2 rounded border border-light-outline-variant bg-light-surface-container-lowest font-body text-body-sm focus:border-light-primary focus:ring-1 focus:ring-light-primary focus:outline-none"></textarea>' +
      '<button type="submit" aria-label="Gửi câu hỏi" class="w-10 h-10 inline-flex items-center justify-center rounded bg-light-primary text-light-on-primary hover:bg-light-primary-container shrink-0"><span class="material-symbols-outlined text-[20px]" aria-hidden="true">send</span></button></form>' +
      '<p class="px-4 pb-2 font-label text-label-sm text-light-outline">Trợ lý có thể sai, hãy kiểm tra lại thông tin quan trọng.</p></section>';
    while (wrap.firstChild) document.body.appendChild(wrap.firstChild);
    var input = document.getElementById('mmc-chat-input');
    document.getElementById('mmc-chat-btn').addEventListener('click', function () { open(true); });
    document.getElementById('mmc-chat-close').addEventListener('click', function () { open(false); });
    document.getElementById('mmc-chat-clear').addEventListener('click', function () { history = []; save(); render(); });
    document.getElementById('mmc-chat-form').addEventListener('submit', function (e) { e.preventDefault(); var q = input.value; input.value = ''; ask(q); });
    input.addEventListener('keydown', function (e) { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); document.getElementById('mmc-chat-form').requestSubmit(); } });
    document.getElementById('mmc-chat-panel').addEventListener('keydown', function (e) { if (e.key === 'Escape') { open(false); document.getElementById('mmc-chat-btn').focus(); } });
    document.getElementById('mmc-chat-log').addEventListener('click', function (e) {
      var s = e.target.closest('[data-suggest]');
      if (s) ask(s.getAttribute('data-suggest'));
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
