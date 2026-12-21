// Nile Glass helpers shared by the landing page and the workshop: language (Arabic default) and 3D tilt.
(function () {
  'use strict';
  var KEY = 'mawja.lang';
  var listeners = [];

  function getLang() {
    try { var v = localStorage.getItem(KEY); if (v === 'ar' || v === 'en') return v; } catch (e) { /* storage blocked */ }
    var q = new URLSearchParams(location.search).get('lang');
    return q === 'en' ? 'en' : 'ar';
  }

  function applyLang(lang, dict) {
    var root = document.documentElement;
    root.lang = lang;
    root.dir = lang === 'ar' ? 'rtl' : 'ltr';
    if (dict) {
      document.querySelectorAll('[data-i18n]').forEach(function (el) {
        var k = el.getAttribute('data-i18n');
        if (dict[lang] && dict[lang][k] != null) el.textContent = dict[lang][k];
      });
      document.querySelectorAll('[data-i18n-attr]').forEach(function (el) {
        el.getAttribute('data-i18n-attr').split(';').forEach(function (pair) {
          var p = pair.split(':'); if (p.length !== 2) return;
          var v = dict[lang] && dict[lang][p[1].trim()];
          if (v != null) el.setAttribute(p[0].trim(), v);
        });
      });
      if (dict[lang] && dict[lang]['doc.title']) document.title = dict[lang]['doc.title'];
    }
    document.querySelectorAll('[data-lang-toggle]').forEach(function (b) {
      b.textContent = lang === 'ar' ? 'English' : 'العربية';
      b.setAttribute('aria-label', lang === 'ar' ? 'Switch to English' : 'التبديل للعربية');
    });
  }

  function setLang(lang, dict) {
    try { localStorage.setItem(KEY, lang); } catch (e) { /* storage blocked */ }
    applyLang(lang, dict);
    listeners.forEach(function (fn) { fn(lang); });
  }

  function initLang(dict) {
    var lang = getLang();
    applyLang(lang, dict);
    document.querySelectorAll('[data-lang-toggle]').forEach(function (b) {
      b.addEventListener('click', function () { setLang(document.documentElement.lang === 'ar' ? 'en' : 'ar', dict); });
    });
    return lang;
  }

  var reduce = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)');
  var fine = window.matchMedia && window.matchMedia('(hover: hover) and (pointer: fine)');

  function tiltOn() { return !(reduce && reduce.matches) && !!(fine && fine.matches); }

  /** Delegated tilt: any .tilt element under root follows the pointer by at most `max` degrees. */
  function initTilt(root, max) {
    max = max || 5;
    var current = null;
    function reset(el) { el.style.setProperty('--rx', '0deg'); el.style.setProperty('--ry', '0deg'); }
    (root || document).addEventListener('pointermove', function (e) {
      if (!tiltOn()) return;
      var el = e.target.closest ? e.target.closest('.tilt') : null;
      if (current && current !== el) reset(current);
      current = el;
      if (!el) return;
      var r = el.getBoundingClientRect();
      var x = (e.clientX - r.left) / r.width, y = (e.clientY - r.top) / r.height;
      el.style.setProperty('--ry', ((x - 0.5) * 2 * max).toFixed(2) + 'deg');
      el.style.setProperty('--rx', ((0.5 - y) * 2 * max).toFixed(2) + 'deg');
      el.style.setProperty('--mx', (x * 100).toFixed(1) + '%');
      el.style.setProperty('--my', (y * 100).toFixed(1) + '%');
    }, { passive: true });
    (root || document).addEventListener('pointerleave', function () { if (current) reset(current); current = null; }, true);
    if (reduce && reduce.addEventListener) reduce.addEventListener('change', function () { document.querySelectorAll('.tilt').forEach(reset); });
  }

  window.Nile = { initLang: initLang, setLang: setLang, getLang: function () { return document.documentElement.lang || getLang(); }, onLang: function (fn) { listeners.push(fn); }, initTilt: initTilt };
})();
