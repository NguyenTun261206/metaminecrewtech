/* Đa ngôn ngữ: Tiếng Việt (gốc), English, 中文, 日本語, 한국어, Français.
 * - Từ điển có sẵn cho phần khung trang (menu, nút, tiêu đề hay dùng).
 * - Phần còn lại (kể cả nội dung tải sau) gửi máy chủ dịch bằng AI, lưu vào database để lần sau dùng lại,
 *   và lưu tạm trong trình duyệt. Số (giờ, ngày, số lượng) được giữ nguyên.
 * - Chọn lại Tiếng Việt thì trả nguyên văn gốc. */
(function () {
  var LANGS = [['vi', 'Tiếng Việt'], ['en', 'English'], ['zh', '中文'], ['ja', '日本語'], ['ko', '한국어'], ['fr', 'Français']];
  // [vi, en, zh, ja, ko, fr]
  var CORE = [
    ['Trang chủ', 'Home', '首页', 'ホーム', '홈', 'Accueil'],
    ['Giới thiệu', 'About', '介绍', '紹介', '소개', 'À propos'],
    ['Dự án', 'Projects', '项目', 'プロジェクト', '프로젝트', 'Projets'],
    ['Bài Báo', 'Articles', '文章', '記事', '기사', 'Articles'],
    ['Sự kiện', 'Events', '活动', 'イベント', '이벤트', 'Événements'],
    ['Cộng đồng', 'Community', '社区', 'コミュニティ', '커뮤니티', 'Communauté'],
    ['Liên hệ', 'Contact', '联系', 'お問い合わせ', '문의', 'Contact'],
    ['Đăng nhập', 'Log in', '登录', 'ログイン', '로그인', 'Connexion'],
    ['Đăng ký', 'Sign up', '注册', '新規登録', '가입', 'Inscription'],
    ['Đăng xuất', 'Log out', '退出登录', 'ログアウト', '로그아웃', 'Déconnexion'],
    ['Thông báo', 'Notifications', '通知', '通知', '알림', 'Notifications'],
    ['Đánh dấu tất cả đã đọc', 'Mark all as read', '全部标为已读', 'すべて既読にする', '모두 읽음으로 표시', 'Tout marquer comme lu'],
    ['Xem tất cả thông báo', 'See all notifications', '查看全部通知', 'すべての通知を見る', '모든 알림 보기', 'Voir toutes les notifications'],
    ['Tất cả', 'All', '全部', 'すべて', '전체', 'Tout'],
    ['Chưa đọc', 'Unread', '未读', '未読', '읽지 않음', 'Non lus'],
    ['Nhắc tên', 'Mentions', '提及', 'メンション', '멘션', 'Mentions'],
    ['Thông tin tài khoản', 'Account details', '账户信息', 'アカウント情報', '계정 정보', 'Informations du compte'],
    ['Đổi mật khẩu', 'Change password', '修改密码', 'パスワード変更', '비밀번호 변경', 'Changer le mot de passe'],
    ['Tài khoản của tôi', 'My account', '我的账户', 'マイアカウント', '내 계정', 'Mon compte'],
    ['Trang quản trị', 'Admin panel', '管理后台', '管理画面', '관리자 페이지', 'Administration'],
    ['Xem trang công khai', 'View public site', '查看公开网站', '公開サイトを見る', '공개 사이트 보기', 'Voir le site public'],
    ['Cài đặt thông báo', 'Notification settings', '通知设置', '通知設定', '알림 설정', 'Paramètres de notification'],
    ['Tìm nhanh', 'Quick search', '快速搜索', 'クイック検索', '빠른 검색', 'Recherche rapide'],
    ['Lịch chung', 'Shared calendar', '共享日历', '共有カレンダー', '공유 캘린더', 'Calendrier partagé'],
    ['Chế độ tối', 'Dark mode', '深色模式', 'ダークモード', '다크 모드', 'Mode sombre'],
    ['Chế độ sáng', 'Light mode', '浅色模式', 'ライトモード', '라이트 모드', 'Mode clair'],
    ['Ngôn ngữ', 'Language', '语言', '言語', '언어', 'Langue'],
    ['Hỏi trợ lý', 'Ask assistant', '询问助手', 'アシスタントに質問', '도우미에게 묻기', "Demander à l'assistant"],
    ['Bảng tin cộng đồng', 'Community feed', '社区动态', 'コミュニティフィード', '커뮤니티 피드', 'Fil de la communauté'],
    ['Bảng tin', 'Feed', '动态', 'フィード', '피드', 'Fil'],
    ['Chat tổng', 'Group chat', '群聊', 'グループチャット', '단체 채팅', 'Discussion'],
    ['Thư viện tài liệu', 'Document library', '资料库', '資料ライブラリ', '자료실', 'Bibliothèque'],
    ['Quản trị viên', 'Administrator', '管理员', '管理者', '관리자', 'Administrateur'],
    ['Thành viên', 'Member', '成员', 'メンバー', '회원', 'Membre'],
    ['Tổng quan', 'Overview', '概览', '概要', '개요', "Vue d'ensemble"],
    ['Hệ thống', 'System', '系统', 'システム', '시스템', 'Système'],
    ['Hôm nay', 'Today', '今天', '今日', '오늘', "Aujourd'hui"],
    ['Hôm qua', 'Yesterday', '昨天', '昨日', '어제', 'Hier'],
    ['Tuần này', 'This week', '本周', '今週', '이번 주', 'Cette semaine'],
    ['Lưu', 'Save', '保存', '保存', '저장', 'Enregistrer'],
    ['Lưu thay đổi', 'Save changes', '保存更改', '変更を保存', '변경 저장', 'Enregistrer les modifications'],
    ['Hủy', 'Cancel', '取消', 'キャンセル', '취소', 'Annuler'],
    ['Đóng', 'Close', '关闭', '閉じる', '닫기', 'Fermer'],
    ['Xóa', 'Delete', '删除', '削除', '삭제', 'Supprimer'],
    ['Đang tải dữ liệu…', 'Loading…', '加载中…', '読み込み中…', '불러오는 중…', 'Chargement…'],
    ['Đang tải…', 'Loading…', '加载中…', '読み込み中…', '불러오는 중…', 'Chargement…'],
    ['Đăng ký vào cộng đồng', 'Join the community', '加入社区', 'コミュニティに参加', '커뮤니티 가입', 'Rejoindre la communauté'],
    ['Gặp gỡ thành viên chủ chốt', 'Meet the core members', '认识核心成员', 'コアメンバー紹介', '핵심 멤버 만나기', "Rencontrer l'équipe"],
    ['Trường kết nối', 'Partner schools', '合作学校', '連携校', '연결된 학교', 'Écoles partenaires'],
    ['Dự án hoàn thiện', 'Completed projects', '已完成项目', '完了したプロジェクト', '완료된 프로젝트', 'Projets réalisés'],
    ['Thành viên sinh hoạt', 'Active members', '活跃成员', 'アクティブメンバー', '활동 회원', 'Membres actifs'],
    ['Thành viên chủ chốt', 'Core members', '核心成员', 'コアメンバー', '핵심 멤버', 'Membres clés']
  ];
  var IDX = { en: 1, zh: 2, ja: 3, ko: 4, fr: 5 };
  var SKIP = { SCRIPT: 1, STYLE: 1, NOSCRIPT: 1, CODE: 1, PRE: 1, TEXTAREA: 1, svg: 1, SVG: 1 };
  var ATTRS = ['placeholder', 'title', 'aria-label', 'alt'];
  var lang = 'vi';
  try { lang = localStorage.getItem('mmc_lang') || 'vi'; } catch (e) {}
  if (!IDX[lang]) lang = 'vi';

  var orig = new WeakMap();      // node -> văn bản gốc
  var origAttr = new WeakMap();  // element -> {attr: gốc}
  var mine = new WeakMap();      // node -> văn bản đã dịch (để bỏ qua thay đổi do chính mình)
  var tracked = new Set();       // các nút đã dịch, để trả lại tiếng Việt
  var cache = {}, missing = {}, pending = {}, queue = [], timer = null, observer = null, aiOff = false;

  function storeKey() { return 'mmc_i18n_' + lang; }
  function loadCache() {
    cache = {};
    try { cache = JSON.parse(localStorage.getItem(storeKey()) || '{}') || {}; } catch (e) { cache = {}; }
    if (IDX[lang]) CORE.forEach(function (r) { cache[r[0]] = r[IDX[lang]]; });
  }
  var saveTimer = null;
  function saveCache() {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(function () {
      try {
        var keys = Object.keys(cache);
        if (keys.length > 4000) keys.slice(0, keys.length - 4000).forEach(function (k) { delete cache[k]; });
        localStorage.setItem(storeKey(), JSON.stringify(cache));
      } catch (e) { /* hết chỗ lưu: bỏ qua */ }
    }, 800);
  }

  // Thay số bằng {n} để một mẫu câu dùng được cho mọi con số
  var NUM = /\d+(?:[.,:/]\d+)*/g;
  function template(s) {
    var nums = [];
    var t = s.replace(NUM, function (m) { nums.push(m); return '{n}'; });
    return { t: t, nums: nums };
  }
  function fill(t, nums) {
    var i = 0;
    return t.replace(/\{n\}/g, function () { return i < nums.length ? nums[i++] : ''; });
  }
  function hasWords(s) { return /[A-Za-zÀ-ỹ\u00C0-\u024F]/.test(s) && /[^\s{}n0-9.,:/()·•–\-+%#@]/.test(s); }

  function lookup(text) {
    var core = text.trim();
    if (!core || !hasWords(core) || /^Meta-mind-crew$/i.test(core) || /^@[\w.]+$/.test(core)) return null;
    var tp = template(core);
    var hit = cache[tp.t];
    if (hit === undefined && core.length <= 3) return null;   // chữ viết tắt, tên viết tắt: chỉ dịch nếu có trong từ điển
    if (hit === undefined) {
      if (!missing[tp.t] && !pending[tp.t]) { pending[tp.t] = 1; queue.push(tp.t); schedule(); }
      return null;
    }
    var lead = text.match(/^\s*/)[0], tail = text.match(/\s*$/)[0];
    return lead + fill(hit, tp.nums) + tail;
  }

  function schedule() {
    if (timer || aiOff) return;
    timer = setTimeout(flush, 350);
  }
  function flush() {
    timer = null;
    if (!queue.length || lang === 'vi') return;
    var batch = queue.splice(0, 60);
    var base = (window.MMC_CONFIG && MMC_CONFIG.API_BASE) || '';
    fetch(base + '/api/i18n/translate', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ lang: lang, texts: batch }) })
      .then(function (r) { return r.ok ? r.json() : { translations: {}, ai: false }; })
      .then(function (d) {
        var tr = d.translations || {};
        batch.forEach(function (k) {
          delete pending[k];
          if (tr[k] !== undefined) cache[k] = tr[k]; else missing[k] = 1;
        });
        if (d.ai === false) aiOff = true;
        saveCache();
        apply(document.body);
        if (queue.length) schedule();
      }, function () { batch.forEach(function (k) { delete pending[k]; missing[k] = 1; }); })
      .then(function () { if (!queue.length) document.documentElement.classList.remove('mmc-translating'); });
  }

  function skipEl(el) {
    for (var e = el; e && e !== document.body; e = e.parentElement) {
      if (SKIP[e.tagName] || (e.hasAttribute && (e.hasAttribute('data-no-i18n') || e.isContentEditable))) return true;
      if (e.classList && (e.classList.contains('material-symbols-outlined') || e.classList.contains('material-symbols-rounded'))) return true;
    }
    return false;
  }

  function doText(n) {
    var cur = n.nodeValue;
    if (mine.get(n) === cur) return;           // chính mình vừa đặt
    orig.set(n, cur); mine.delete(n);           // nội dung (mới) do trang đặt
    var src = orig.get(n);
    var out = lookup(src);
    if (out != null && out !== cur) { mine.set(n, out); n.nodeValue = out; tracked.add(n); }
  }
  function doAttrs(el) {
    var o = origAttr.get(el) || {};
    ATTRS.forEach(function (a) {
      var v = el.getAttribute(a);
      if (!v) return;
      if (o[a] === undefined || (o['__' + a] !== v)) o[a] = v;
      var out = lookup(o[a]);
      if (out != null && out !== v) { el.setAttribute(a, out); o['__' + a] = out; tracked.add(el); }
    });
    origAttr.set(el, o);
  }
  function apply(root) {
    if (lang === 'vi' || !root) return;
    if (root.nodeType === 3) { if (!skipEl(root.parentElement)) doText(root); return; }
    if (root.nodeType !== 1 || skipEl(root)) return;
    var w = document.createTreeWalker(root, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_ELEMENT, {
      acceptNode: function (n) {
        if (n.nodeType === 1) return SKIP[n.tagName] || n.hasAttribute('data-no-i18n') || (n.classList && n.classList.contains('material-symbols-outlined')) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
        return n.nodeValue && n.nodeValue.trim() ? NodeFilter.FILTER_ACCEPT : NodeFilter.FILTER_SKIP;
      }
    });
    if (root.nodeType === 1) doAttrs(root);
    var n;
    while ((n = w.nextNode())) { if (n.nodeType === 3) doText(n); else doAttrs(n); }
    if (!document.__mmcTitle) document.__mmcTitle = document.title.replace(/^\(\d+\+?\) /, '');
    var t = lookup(document.__mmcTitle);
    if (t) { var c = document.title.match(/^\(\d+\+?\) /); document.title = (c ? c[0] : '') + t; }
  }

  function observe() {
    if (observer || !window.MutationObserver) return;
    observer = new MutationObserver(function (list) {
      list.forEach(function (m) {
        if (m.type === 'characterData') { if (!skipEl(m.target.parentElement)) doText(m.target); }
        else if (m.type === 'attributes') { if (ATTRS.indexOf(m.attributeName) >= 0 && !skipEl(m.target)) doAttrs(m.target); }
        else m.addedNodes.forEach(function (n) { apply(n); });
      });
    });
    observer.observe(document.body, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ATTRS });
  }

  function restore() {
    if (observer) { observer.disconnect(); observer = null; }
    tracked.forEach(function (n) {
      if (n.nodeType === 3) { if (orig.has(n)) n.nodeValue = orig.get(n); }
      else { var o = origAttr.get(n) || {}; ATTRS.forEach(function (a) { if (o[a] !== undefined) n.setAttribute(a, o[a]); }); }
    });
    tracked.clear();
    if (document.__mmcTitle) document.title = document.title.replace(/^(\(\d+\+?\) )?.*$/, function (m, c) { return (c || '') + document.__mmcTitle; });
  }

  function set(next) {
    if (!next || (next !== 'vi' && !IDX[next])) next = 'vi';
    try { localStorage.setItem('mmc_lang', next); } catch (e) {}
    var token = null; try { token = window.MMC && MMC.Auth && MMC.Auth.token(); } catch (e) {}
    if (token && window.MMC && MMC.api) MMC.api.put('/api/auth/lang', { lang: next }, { redirectOn401: false }).then(null, function () {});
    restore();
    lang = next;
    document.documentElement.lang = next;
    missing = {}; pending = {}; queue = []; aiOff = false;
    if (lang === 'vi') { document.documentElement.classList.remove('mmc-translating'); return; }
    document.documentElement.classList.add('mmc-translating');
    loadCache();
    apply(document.body);
    observe();
    if (!queue.length) document.documentElement.classList.remove('mmc-translating');
  }

  window.MMC = window.MMC || {};
  MMC.i18n = { langs: LANGS, current: function () { return lang; }, set: set, t: function (s) { return lang === 'vi' ? s : (lookup(s) || s); } };

  function start() {
    if (lang === 'vi') return;
    document.documentElement.lang = lang;
    loadCache();
    apply(document.body);
    observe();
    if (!queue.length) document.documentElement.classList.remove('mmc-translating');
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
})();
