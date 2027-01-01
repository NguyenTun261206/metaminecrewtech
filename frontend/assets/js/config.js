/*
 * Cấu hình địa chỉ backend (API Java).
 * - Chạy local: frontend mở bằng Live Server / backend phục vụ luôn → tự nhận diện.
 * - Deploy Render: sửa PRODUCTION_API thành URL Web Service backend của bạn.
 * - Máy chủ Ubuntu (deploy/ubuntu): backend phục vụ luôn giao diện và tự gán MMC_API_BASE = '' → gọi API cùng tên miền.
 */
(function () {
  var PRODUCTION_API = 'https://metamindcrew-api.onrender.com';

  var host = location.hostname;
  var isLocal = host === 'localhost' || host === '127.0.0.1' || host === '';
  var base;
  if (typeof window.MMC_API_BASE === 'string') {
    base = window.MMC_API_BASE;                    // backend tự phục vụ giao diện (Ubuntu) gán '' = cùng tên miền; hoặc ghi đè thủ công
  } else if (isLocal) {
    base = location.port === '8080' ? '' : 'http://localhost:8080';
  } else if (/onrender\.com$/.test(host) && host.indexOf('-api') > 0) {
    base = '';                                     // đang mở thẳng domain backend
  } else {
    base = PRODUCTION_API;
  }
  window.MMC_CONFIG = { API_BASE: base.replace(/\/$/, '') };
})();
