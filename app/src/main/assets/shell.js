/* =========================================================================
   shell.js — shim untuk wrapper URL Android (com.price.wrap)
   Diinjeksi ke setiap halaman https://daftar-hargaa.pages.dev:
   - patch fetch API harga agar selalu fresh (tanpa cache WebView)
   - tombol back, clipboard, unduhan blob, dan entri Update Aplikasi.
   ========================================================================= */
(function () {
  /* ---------- Paksa data harga selalu fresh ----------
     WebView bisa menyajikan respons API dari cache HTTP, sehingga harga emas
     tampak tidak sinkron dengan web asli. Patch ini memaksa request ke API
     harga agar selalu mengambil data terbaru. */
  if (!window.__androidPriceFetchPatched) {
    window.__androidPriceFetchPatched = true;
    try {
      var _fetch = window.fetch.bind(window);
      window.fetch = function (input, init) {
        try {
          var url = typeof input === 'string' ? input : (input && input.url) || '';
          if (/gold-api\.com|open\.er-api\.com|coingecko\.com|pax-gold|exchangerate/i.test(url)) {
            var next = Object.assign({}, init || {});
            next.cache = 'no-store';
            return _fetch(input, next);
          }
        } catch (e) { }
        return _fetch(input, init);
      };
    } catch (e) { }
  }

  if (window.__androidShellReady) return;
  window.__androidShellReady = true;

  function openUpdate() {
    try {
      if (window.AndroidDownloader && AndroidDownloader.openUpdate) {
        AndroidDownloader.openUpdate();
      }
    } catch (e) { }
  }

  function appVersion() {
    try {
      if (window.AndroidDownloader && AndroidDownloader.getVersionName) {
        return AndroidDownloader.getVersionName() || '1.0.0';
      }
    } catch (e) { }
    return '1.0.0';
  }

  /* ---------- Tombol back Android ---------- */
  window.__nativeBack = function () {
    try {
      var dd = document.getElementById('dd-menu');
      if (dd && !dd.classList.contains('hidden')) {
        if (typeof closeDropdown === 'function') closeDropdown();
        else { dd.classList.add('hidden'); dd.classList.remove('is-open'); }
        return 'back';
      }

      var modal = document.querySelector('.modal-wrap');
      if (modal) {
        var closeBtn = modal.querySelector('[data-close]');
        if (closeBtn) { closeBtn.click(); return 'back'; }
        var backdrop = modal.querySelector('.modal-backdrop');
        if (backdrop) { backdrop.click(); return 'back'; }
        modal.remove();
        return 'back';
      }

      var sheet = document.querySelector('.bottom-sheet.is-open');
      if (sheet) {
        if (typeof closeSheet === 'function') closeSheet();
        else {
          sheet.classList.remove('is-open');
          var bd = document.getElementById('sheet-backdrop');
          if (bd) bd.classList.add('hidden');
        }
        return 'back';
      }
    } catch (e) { }
    return 'exit';
  };

  /* ---------- Clipboard fallback ---------- */
  try {
    var bridge = window.AndroidDownloader;
    if (bridge) {
      var clip = navigator.clipboard || {};
      var origWrite = clip.writeText ? clip.writeText.bind(clip) : null;
      clip.writeText = function (text) {
        try { if (origWrite) return origWrite(text); } catch (e) { }
        try { bridge.copyToClipboard(String(text)); } catch (e) { }
        return Promise.resolve();
      };
      navigator.clipboard = clip;
    }
  } catch (e) { }

  /* ---------- Intersepsi unduhan blob (PNG/PDF export) ----------
     WebView tidak bisa mengunduh URL blob: lewat DownloadListener,
     jadi file dikirim ke bridge native untuk disimpan / dibagikan. */
  try {
    var origClick = HTMLAnchorElement.prototype.click;
    HTMLAnchorElement.prototype.click = function () {
      var anchor = this;
      var args = arguments;
      try {
        var href = anchor.href || '';
        var filename = anchor.getAttribute('download');
        if (href.indexOf('blob:') === 0 && filename && window.AndroidDownloader) {
          fetch(href)
            .then(function (res) { return res.blob(); })
            .then(function (blob) {
              var reader = new FileReader();
              reader.onload = function () {
                var base64 = String(reader.result || '').split(',')[1] || '';
                AndroidDownloader.downloadBase64File(
                  base64,
                  filename,
                  blob.type || 'application/octet-stream'
                );
              };
              reader.readAsDataURL(blob);
            })
            .catch(function () { origClick.apply(anchor, args); });
          return;
        }
      } catch (e) { }
      return origClick.apply(anchor, args);
    };
  } catch (e) { }

  /* ---------- Entri Update Aplikasi ----------
     Situs yang dimuat belum punya tile update, jadi ditambahkan dari sisi
     wrapper: tile di bottom sheet Tools dan baris di modal Menu. */
  function injectStyle() {
    try {
      if (document.getElementById('native-wrap-style')) return;
      var style = document.createElement('style');
      style.id = 'native-wrap-style';
      style.textContent =
        '.tile__icon--violet{background:var(--chrome-gloss),linear-gradient(145deg,#C4B5FD,#8B5CF6 45%,#4F46E5)}';
      document.head.appendChild(style);
    } catch (e) { }
  }

  function injectToolsTile() {
    try {
      var grids = document.querySelectorAll('.bottom-sheet .grid-3');
      for (var i = 0; i < grids.length; i++) {
        var grid = grids[i];
        if (grid.querySelector('[data-update-tile]')) continue;
        var btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'tile';
        btn.setAttribute('data-update-tile', '');
        btn.innerHTML =
          '<span class="tile__icon tile__icon--violet"><i class="fa-solid fa-rotate"></i></span>' +
          '<span class="tile__label">Update</span>';
        btn.addEventListener('click', openUpdate);
        grid.appendChild(btn);
      }
    } catch (e) { }
  }

  function injectMenuRow(modal) {
    try {
      if (!modal || !modal.querySelector('[data-theme-mode-group]')) return;
      var body = modal.querySelector('.modal-body');
      if (!body || body.querySelector('[data-native-update-section]')) return;

      var section = document.createElement('div');
      section.setAttribute('data-native-update-section', '');
      section.innerHTML =
        '<div style="font-size:10px;font-weight:700;letter-spacing:.8px;text-transform:uppercase;' +
        'color:var(--c-muted);margin:18px 0 8px">Aplikasi</div>' +
        '<button type="button" class="menu-row" data-native-update>' +
        '<span class="menu-row__icon" style="background:#EDE9FE;color:#7C3AED">' +
        '<i class="fa-solid fa-rotate"></i></span>' +
        '<span class="menu-row__text">' +
        '<span class="menu-row__title">Update Aplikasi</span>' +
        '<span class="menu-row__sub">Versi ' + appVersion() + ' · cek pembaruan</span>' +
        '</span>' +
        '<i class="fa-solid fa-chevron-right menu-row__chev"></i>' +
        '</button>';

      var row = section.querySelector('[data-native-update]');
      row.addEventListener('click', function () {
        var close = modal.querySelector('[data-close]');
        if (close) close.click();
        setTimeout(openUpdate, 250);
      });
      body.appendChild(section);
    } catch (e) { }
  }

  function boot() {
    injectStyle();
    injectToolsTile();
    try {
      var observer = new MutationObserver(function (mutations) {
        mutations.forEach(function (mutation) {
          for (var i = 0; i < mutation.addedNodes.length; i++) {
            var node = mutation.addedNodes[i];
            if (!node || node.nodeType !== 1) continue;
            if (node.classList && node.classList.contains('modal-wrap')) {
              injectMenuRow(node);
            } else if (node.querySelectorAll) {
              var modals = node.querySelectorAll('.modal-wrap');
              for (var j = 0; j < modals.length; j++) injectMenuRow(modals[j]);
            }
          }
        });
      });
      observer.observe(document.body, { childList: true, subtree: true });
    } catch (e) { }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
