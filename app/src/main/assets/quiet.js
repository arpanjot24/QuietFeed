// Runs inside instagram.com from the start of every page. Hides what the app's settings say (stories bar, ads,
// suggested posts, suggested accounts to follow) and stops taps that would open stories while they're hidden.
// Instagram's class names change all the time, so this goes by labels and text.
(function () {
  if (window.__quiet) { window.__quiet.apply(); return; }

  var STORY = 'a[href*="/stories/"], [aria-label*="story" i][role="button"], [aria-label*="story" i][role="link"]';
  var KINDS = ['stories', 'ads', 'suggestedPosts', 'suggestedPeople'];

  function hidden(kind) {
    try { return !(window.QuietApp && QuietApp.show(kind)); } catch (e) { return true; }
  }

  // Collapse instead of display:none. Instagram only draws the posts near the screen and tracks them as they
  // scroll by; a display:none block is never "seen", which made the feed stop drawing posts further down.
  // Reel ads keep their space (Reels moves one screen per swipe) but are invisible and get skipped.
  var CSS = '[data-quiet="reelAd"]{visibility:hidden!important}'
      + 'html.quiet-reels,html.quiet-reels body,html.quiet-reels main{background:#000!important}'
      + '[data-quiet]:not([data-quiet="reelAd"]){height:0!important;min-height:0!important;max-height:0!important;overflow:hidden!important;'
      + 'visibility:hidden!important;margin:0!important;padding:0!important;border:0!important}';
  function addStyle() {
    if (document.getElementById('quiet-style') || !document.head) return;
    var s = document.createElement('style');
    s.id = 'quiet-style';
    s.textContent = CSS;
    document.head.appendChild(s);
  }

  function text(el) { return (el.textContent || '').trim(); }

  // First few labels of a post (its header): "Sponsored", "Suggested for you"...
  function headerHas(article, words) {
    var els = article.querySelectorAll('span, a, div[role="button"]');
    for (var i = 0; i < els.length && i < 60; i++) if (words.indexOf(text(els[i])) >= 0) return true;
    return false;
  }

  // The stories bar: the smallest block holding 2+ story items, widened while it stays a short strip
  // and doesn't reach into posts.
  function trayOf(item) {
    var n = item.parentElement, tray = null;
    while (n && n !== document.body) {
      if (!tray && n.querySelectorAll(STORY).length >= 2) tray = n;
      var next = n.parentElement;
      if (tray) {
        if (!next || next === document.body || next.querySelector('article, main, nav, h1')) break;
        var h = next.getBoundingClientRect().height;
        if (h === 0 || h > 220) break;
        tray = next;
      }
      n = next;
    }
    if (!tray) return null;
    var r = tray.getBoundingClientRect();
    return r.height > 0 && r.height <= 220 && r.width > r.height * 2 ? tray : null; // a strip, not a list
  }

  // A reel in the Reels tab: climb from the label to the block that is one full screen of the scrolling list.
  function reelOf(el) {
    var n = el;
    while (n && n.parentElement && n.parentElement !== document.body) {
      var p = n.parentElement, cs = getComputedStyle(p);
      var scrolls = /(auto|scroll)/.test(cs.overflowY) && p.scrollHeight > p.clientHeight * 1.5;
      if (scrolls || p.getBoundingClientRect().height > innerHeight * 2) return n.getBoundingClientRect().height >= innerHeight * 0.5 ? n : null;
      n = p;
    }
    return null;
  }

  // When a hidden ad reel comes on screen: silence it and scroll on to the next reel, the way you were going.
  var skipper = null, lastTop = new WeakMap();
  function skipWhenShown(reel) {
    if (reel.__quietSkip) return;
    reel.__quietSkip = true;
    var list = reel.parentElement;
    if (list && !lastTop.has(list)) {
      lastTop.set(list, { top: list.scrollTop, down: true });
      list.addEventListener('scroll', function () {
        var t = lastTop.get(list);
        if (list.scrollTop !== t.top) { t.down = list.scrollTop > t.top; t.top = list.scrollTop; }
      }, { passive: true });
    }
    if (!skipper) skipper = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        var el = en.target;
        if (!en.isIntersecting || el.getAttribute('data-quiet') !== 'reelAd') return;
        el.querySelectorAll('video').forEach(function (v) { v.muted = true; v.pause(); });
        var box = el.parentElement, t = lastTop.get(box), h = el.getBoundingClientRect().height;
        if (box) box.scrollBy({ top: t && !t.down ? -h : h, behavior: 'smooth' });
      });
    }, { threshold: 0.6 });
    skipper.observe(reel);
  }

  function followButtons(el) {
    var n = 0;
    el.querySelectorAll('button, div[role="button"]').forEach(function (b) { if (text(b) === 'Follow') n++; });
    return n;
  }

  // "Suggested for you" lists of people (side column, cards in the feed): the smallest block around the
  // heading that also holds 2+ Follow buttons.
  function suggestionBoxOf(heading) {
    var n = heading.parentElement;
    for (var i = 0; n && n !== document.body && i < 12; i++) {
      if (n.querySelector('article, main, nav')) return null;
      if (followButtons(n) >= 2) return n;
      n = n.parentElement;
    }
    return null;
  }

  function mark(el, kind) { if (!el.hasAttribute('data-quiet')) el.setAttribute('data-quiet', kind); }

  function apply() {
    addStyle();
    KINDS.forEach(function (k) {
      if (hidden(k)) return;
      var sel = '[data-quiet="' + k + '"]' + (k === 'ads' ? ', [data-quiet="reelAd"]' : '');
      document.querySelectorAll(sel).forEach(function (e) { e.removeAttribute('data-quiet'); });
    });

    var path = location.pathname;
    document.documentElement.classList.toggle('quiet-reels', path.indexOf('/reels') === 0); // black page behind full-screen video
    if (hidden('stories') && path === '/') { // the stories bar only exists on the home feed
      document.querySelectorAll(STORY).forEach(function (item) {
        if (item.closest('[data-quiet]') || item.closest('article')) return; // posts keep their header
        var tray = trayOf(item);
        if (tray) mark(tray, 'stories');
      });
    }

    var hideAds = hidden('ads'), hideSuggestedPosts = hidden('suggestedPosts');
    document.querySelectorAll('article:not([data-quiet])').forEach(function (a) {
      if (hideAds && headerHas(a, ['Sponsored', 'Ad'])) mark(a, 'ads');
      else if (hideSuggestedPosts && headerHas(a, ['Suggested for you', 'Suggested posts'])) mark(a, 'suggestedPosts');
    });

    if (hideAds && path.indexOf('/reels') === 0) {
      var labels = document.evaluate('//*[not(ancestor-or-self::*[@data-quiet]) and (normalize-space(text())="Sponsored" or normalize-space(text())="Ad")]',
          document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
      for (var j = 0; j < labels.snapshotLength; j++) {
        var reel = reelOf(labels.snapshotItem(j));
        if (reel) { mark(reel, 'reelAd'); skipWhenShown(reel); }
      }
    }

    if (hidden('suggestedPeople')) {
      var found = document.evaluate(
          '//*[not(ancestor::article) and not(ancestor-or-self::*[@data-quiet]) and (normalize-space(text())="Suggested for you"'
          + ' or normalize-space(text())="Suggestions for you" or normalize-space(text())="Suggested for You")]',
          document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null);
      for (var i = 0; i < found.snapshotLength; i++) {
        var box = suggestionBoxOf(found.snapshotItem(i));
        if (box) mark(box, 'suggestedPeople');
      }
    }
  }

  // A tap on a profile picture with a story ring (or any story link) would open stories: swallow it.
  document.addEventListener('click', function (e) {
    if (!hidden('stories')) return;
    var t = e.target.closest && e.target.closest(STORY);
    if (!t || location.pathname.indexOf('/direct') === 0 || e.target.closest('a[href^="/direct"]')) return;
    e.preventDefault();
    e.stopPropagation();
    if (window.QuietApp) QuietApp.blocked();
  }, true);

  // Re-check on the next frame after Instagram changes the page, so hidden things never flash on screen.
  var queued = false;
  new MutationObserver(function () {
    if (queued) return;
    queued = true;
    requestAnimationFrame(function () { queued = false; apply(); });
  }).observe(document, { childList: true, subtree: true });

  window.__quiet = { apply: apply };
  apply();
})();
