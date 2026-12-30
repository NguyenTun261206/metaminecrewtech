/* Cấu hình build Tailwind (CSS tĩnh cho production). Chạy: npm run build:css */
const base = require('./assets/js/tailwind-config.js');
module.exports = {
  ...base,
  content: ['./*.html', './admin/*.html', './assets/js/**/*.js', '!./assets/js/vendor/**'],
  plugins: [require('@tailwindcss/forms'), require('@tailwindcss/container-queries')],
};
