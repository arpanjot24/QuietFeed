// Runs inside instagram.com. Hides the stories bar and sponsored posts, and stops taps that would open stories.
// Instagram's class names change all the time, so this goes by links, labels and text instead.
(function () {
  if (window.__quiet) { window.__quiet.apply(); return; }

  var STORY = 'a[href*="/stories/"], [aria-label*="story" i][role="button"], [aria-label*="story" i][role="link"]';

  function hideStories() { return window.__quietShowStories !== true; }

  function mark(el, why) { el.style.setProperty('display', 'none', 'important'); el.setAttribute('data-quiet', why); }

  // The stories bar: the smallest block holding 2+ story items, widened while it stays a short strip.
  function trayOf(item) {
    var n = item.parentElement, tray = null;
    while (n && n !== document.body) {
      if (!tray && n.querySelectorAll(STORY).length >= 2) tray = n;
      if (tray) {
        if (n.getBoundingClientRect().height > 220) break;
        tray = n;
      }
      n = n.parentElement;
    }
    return tray;
  }

  function isSponsored(article) {
    var spans = article.querySelectorAll('span, a');
    for (var i = 0; i < spans.length && i < 60; i++) {
      var t = spans[i].textContent.trim();
      if (t === 'Sponsored' || t === 'Ad') return true;
    }
    return false;
  }

  function apply() {
    var hide = hideStories();
    document.querySelectorAll('[data-quiet="stories"]').forEach(function (e) {
      if (!hide) { e.style.removeProperty('display'); e.removeAttribute('data-quiet'); }
    });
    if (hide) {
      document.querySelectorAll(STORY).forEach(function (item) {
        if (item.closest('[data-quiet]') || item.closest('article')) return; // posts keep their header
        var tray = trayOf(item);
        if (tray) mark(tray, 'stories');
      });
    }
    document.querySelectorAll('article:not([data-quiet-checked])').forEach(function (a) {
      if (a.querySelector('img, video')) a.setAttribute('data-quiet-checked', '1');
      if (isSponsored(a)) mark(a, 'ad');
    });
  }

  // A tap on a profile picture with a story ring (or any story link) would open stories: swallow it.
  document.addEventListener('click', function (e) {
    if (!hideStories()) return;
    var t = e.target.closest && e.target.closest(STORY);
    if (!t) return;
    e.preventDefault();
    e.stopPropagation();
    if (window.QuietApp) QuietApp.blocked();
  }, true);

  var queued = false;
  new MutationObserver(function () {
    if (queued) return;
    queued = true;
    setTimeout(function () { queued = false; apply(); }, 150);
  }).observe(document.documentElement, { childList: true, subtree: true });

  window.__quiet = { apply: apply };
  apply();
})();
