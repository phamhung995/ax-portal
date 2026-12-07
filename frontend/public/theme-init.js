// Áp theme đã lưu trước khi render để tránh nháy sáng/tối (FOUC).
// File ngoài vì CSP trong index.html là script-src 'self' (chặn inline).
// Key phải khớp THEME_KEY trong src/stores/theme.ts.
(function () {
  try {
    if (localStorage.getItem('app.theme') === 'light') {
      document.documentElement.dataset.theme = 'light'
    }
  } catch (e) {
    /* localStorage không khả dụng — giữ mặc định dark */
  }
})()
