// Runs inside instagram.com from the start of every page. Does what the app's Settings switches say: hides the
// stories bar, ads, suggested posts and accounts, Reels in the feed, tabs and counts; Reels auto-scroll, sound and
// time limit; pull-to-refresh state; a Save button. Instagram's class names change all the time, so this goes by
// labels, links and text.
(function () {
  if (window.__quiet) { window.__quiet.apply(); return; }

  var STORY = 'a[href*="/stories/"], [aria-label*="story" i][role="button"], [aria-label*="story" i][role="link"]';
  // Which switch keeps each kind of hidden block hidden.
  var FLAG_OF = { stories: 'hideStories', ads: 'hideAds', reelAd: 'hideAds', suggestedPosts: 'hideSuggestedPosts',
    suggestedPeople: 'hidePeople', feedReels: 'hideFeedReels', explore: 'hideExplore', reelsTab: 'hideReelsTab',
    afterCaughtUp: 'caughtUp' };

  var F = { hideStories: true, hideAds: true, hideSuggestedPosts: true, hidePeople: true };
  function loadFlags() {
    try { if (window.QuietApp) F = JSON.parse(QuietApp.flags()); } catch (e) { }
  }
  function hidden(kind) { return !!F[FLAG_OF[kind]]; }
  function isReels() { return location.pathname.indexOf('/reels') === 0 || location.pathname.indexOf('/reel/') === 0; }

  // Collapse instead of display:none. Instagram only draws the posts near the screen and tracks them as they
  // scroll by; a display:none block is never "seen", which made the feed stop drawing posts further down.
  // Reel ads keep their space (Reels moves one screen per swipe) but are invisible and get skipped.
  var CSS = '[data-quiet="reelAd"],[data-quiet-count]{visibility:hidden!important}'
      + 'html.quiet-reels,html.quiet-reels body,html.quiet-reels main{background:#000!important}'
      + 'html.quiet-reels.quiet-land.quiet-fit video{object-fit:contain!important;background:#000!important}'
      + '[data-quiet]:not([data-quiet="reelAd"]){height:0!important;min-height:0!important;max-height:0!important;overflow:hidden!important;'
      + 'visibility:hidden!important;margin:0!important;padding:0!important;border:0!important}'
      + '[data-quiet-save]{display:inline-flex;align-items:center;justify-content:center;width:36px;height:36px;border-radius:18px;'
      + 'cursor:pointer;color:inherit;opacity:.85;flex:none}'
      + '[data-quiet-save]:active{opacity:.4}'
      + '#quiet-reel-save{position:fixed;right:14px;top:14px;z-index:9999;background:rgba(0,0,0,.45);color:#fff}'
      + '#quiet-limit{position:fixed;inset:0;z-index:2147483647;background:rgba(0,0,0,.94);color:#fff;display:flex;flex-direction:column;'
      + 'align-items:center;justify-content:center;text-align:center;font:16px/1.5 system-ui,sans-serif;padding:32px}'
      + '#quiet-limit b{font-size:22px;margin-bottom:8px}'
      + '#quiet-limit button{margin-top:24px;padding:12px 28px;border:0;border-radius:10px;background:#fff;color:#000;font-size:16px;font-weight:600}';
  function addStyle() {
    if (document.getElementById('quiet-style') || !document.head) return;
    var s = document.createElement('style');
    s.id = 'quiet-style';
    s.textContent = CSS;
    document.head.appendChild(s);
  }

  function text(el) { return (el.textContent || '').trim(); }
  function xpath(q) {
    var r = document.evaluate(q, document, null, XPathResult.ORDERED_NODE_SNAPSHOT_TYPE, null), out = [];
    for (var i = 0; i < r.snapshotLength; i++) out.push(r.snapshotItem(i));
    return out;
  }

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

  // The element that scrolls the Reels list.
  function scrollerOf(el) {
    for (var p = el.parentElement; p && p !== document.body; p = p.parentElement) {
      if (/(auto|scroll)/.test(getComputedStyle(p).overflowY) && p.scrollHeight > p.clientHeight * 1.5) return p;
    }
    return null;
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

  // ---- Like, comment and view counts ----
  var COUNT = /^\d[\d,.]*[KkMm]?(\s(likes?|views?|plays?|comments?))?$/; // not times like \"8 m\"
  function hideCounts(scope) {
    scope.querySelectorAll('span, a').forEach(function (el) {
      if (el.hasAttribute('data-quiet-count') || el.closest('[data-quiet-count]') || el.closest('nav')) return;
      var t = text(el);
      if (!t || t.length > 40) return;
      if (COUNT.test(t) && el.children.length <= 1) el.setAttribute('data-quiet-count', '');
      else if (/^Liked by /.test(t) || /^View all [\d,.]+ comments?$/.test(t) || / others$/.test(t) && /^Liked by/.test(text(el.parentElement || el)))
        (el.closest('section, div') || el).setAttribute('data-quiet-count', '');
    });
  }

  // ---- Save button ----
  var ICON = '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" '
      + 'stroke-linecap="round" stroke-linejoin="round"><path d="M12 3v12m0 0l-5-5m5 5l5-5M4 19h16"/></svg>';
  function shortcodeOf(article) {
    var links = article ? article.querySelectorAll('a[href*="/p/"], a[href*="/reel/"]') : [];
    for (var i = 0; i < links.length; i++) {
      var m = links[i].getAttribute('href').match(/\/(?:p|reel)\/([^/?#]+)/);
      if (m) return m[1];
    }
    var p = location.pathname.match(/\/(?:p|reels?)\/([^/?#]+)/);
    return p ? p[1] : null;
  }
  function mediaId(code) {
    var A = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_', id = 0n;
    for (var i = 0; i < code.length && i < 11; i++) id = id * 64n + BigInt(A.indexOf(code[i]));
    return id.toString();
  }
  function best(item) {
    if (item.video_versions && item.video_versions.length) return { url: item.video_versions[0].url, video: true };
    var c = item.image_versions2 && item.image_versions2.candidates;
    return c && c.length ? { url: c[0].url, video: false } : null;
  }
  function save(code) {
    if (!code) { QuietApp.toast('Open the post first, then tap Save'); return; }
    QuietApp.toast('Saving…');
    // The same request Instagram's own page makes to show a post.
    fetch('/api/v1/media/' + mediaId(code) + '/info/', { headers: { 'X-IG-App-ID': '936619743392459' }, credentials: 'include' })
      .then(function (r) { return r.json(); })
      .then(function (j) {
        var it = j.items && j.items[0];
        if (!it) throw new Error('no media');
        var parts = it.carousel_media || [it], n = 0;
        parts.forEach(function (p, i) {
          var m = best(p);
          if (!m) return;
          n++;
          QuietApp.save(m.url, (it.user ? it.user.username : 'instagram') + '_' + code + (parts.length > 1 ? '_' + (i + 1) : '')
              + (m.video ? '.mp4' : '.jpg'), m.video);
        });
        if (!n) throw new Error('nothing to save');
      })
      .catch(function () { QuietApp.toast("Couldn't save this one"); });
  }
  function saveButton(code) {
    var b = document.createElement('div');
    b.setAttribute('data-quiet-save', '');
    b.setAttribute('role', 'button');
    b.setAttribute('aria-label', 'Save to gallery');
    b.innerHTML = ICON;
    b.addEventListener('click', function (e) {
      e.preventDefault(); e.stopPropagation();
      save(typeof code === 'function' ? code() : code);
    }, true);
    return b;
  }
  function addSaveButtons() {
    document.querySelectorAll('article:not([data-quiet])').forEach(function (a) {
      if (a.querySelector('[data-quiet-save]')) return;
      var more = a.querySelector('svg[aria-label="More options" i]');
      var btn = more && (more.closest('button, div[role="button"]') || more.parentElement);
      if (!btn || !btn.parentElement) return;
      // Sits just left of the "…" button, whatever way Instagram stacks that button's box.
      var box = btn.parentElement, b = saveButton(function () { return shortcodeOf(a); });
      if (getComputedStyle(box).position === 'static') box.style.position = 'relative';
      b.style.cssText = 'position:absolute;right:100%;top:50%;transform:translateY(-50%);margin-right:4px';
      box.appendChild(b);
    });
    var reel = document.getElementById('quiet-reel-save');
    if (isReels() && !reel && document.body) {
      reel = saveButton(function () { return shortcodeOf(null); });
      reel.id = 'quiet-reel-save';
      document.body.appendChild(reel);
    } else if (!isReels() && reel) reel.remove();
  }
  function removeSaveButtons() { document.querySelectorAll('[data-quiet-save]').forEach(function (b) { b.remove(); }); }

  // ---- "You're all caught up": hide what Instagram adds after it ----
  function stopAtCaughtUp() {
    xpath('//*[contains(text(),"all caught up")]').forEach(function (el) {
      var n = el;
      while (n.parentElement && n.parentElement !== document.body && !n.parentElement.querySelector(':scope > article, :scope > div article')) n = n.parentElement;
      for (var s = n.nextElementSibling; s; s = s.nextElementSibling) mark(s, 'afterCaughtUp');
    });
  }

  // ---- Pull to refresh: tell the app when a pull-down at the top should reload ----
  var lastTopState = null;
  function reportTop() {
    var p = location.pathname;
    var ok = !!F.pullRefresh && (window.scrollY || document.documentElement.scrollTop) <= 0
        && !/^\/(direct|reels?|stories|accounts)\b/.test(p) && !document.querySelector('[role="dialog"]');
    if (ok !== lastTopState) { lastTopState = ok; try { QuietApp.top(ok); } catch (e) { } }
  }
  addEventListener('scroll', reportTop, { passive: true, capture: true });

  function apply() {
    loadFlags();
    addStyle();
    Object.keys(FLAG_OF).forEach(function (k) {
      if (!hidden(k)) document.querySelectorAll('[data-quiet="' + k + '"]').forEach(function (e) { e.removeAttribute('data-quiet'); });
    });

    var path = location.pathname, root = document.documentElement;
    root.classList.toggle('quiet-reels', isReels()); // black page behind full-screen video
    root.classList.toggle('quiet-land', innerWidth > innerHeight);
    root.classList.toggle('quiet-fit', !!F.landscapeFit);

    if (hidden('stories') && path === '/') { // the stories bar only exists on the home feed
      document.querySelectorAll(STORY).forEach(function (item) {
        if (item.closest('[data-quiet]') || item.closest('article')) return; // posts keep their header
        var tray = trayOf(item);
        if (tray) mark(tray, 'stories');
      });
    }

    var hideAds = hidden('ads'), hideSuggestedPosts = hidden('suggestedPosts'), hideFeedReels = hidden('feedReels') && path === '/';
    document.querySelectorAll('article:not([data-quiet])').forEach(function (a) {
      if (hideAds && headerHas(a, ['Sponsored', 'Ad'])) mark(a, 'ads');
      else if (hideSuggestedPosts && headerHas(a, ['Suggested for you', 'Suggested posts'])) mark(a, 'suggestedPosts');
      else if (hideFeedReels && a.querySelector('a[href*="/reel/"], video')) mark(a, 'feedReels');
    });

    if (hideAds && isReels()) {
      xpath('//*[not(ancestor-or-self::*[@data-quiet]) and (normalize-space(text())="Sponsored" or normalize-space(text())="Ad")]').forEach(function (l) {
        var reel = reelOf(l);
        if (reel) { mark(reel, 'reelAd'); skipWhenShown(reel); }
      });
    }

    if (hidden('suggestedPeople')) {
      xpath('//*[not(ancestor::article) and not(ancestor-or-self::*[@data-quiet]) and (normalize-space(text())="Suggested for you"'
          + ' or normalize-space(text())="Suggestions for you" or normalize-space(text())="Suggested for You")]').forEach(function (h) {
        var box = suggestionBoxOf(h);
        if (box) mark(box, 'suggestedPeople');
      });
    }

    // Explore: keep the page (it holds Search on tablets and phones) but hide its grid of posts.
    if (hidden('explore') && path.indexOf('/explore') === 0) {
      document.querySelectorAll('main a[href*="/p/"], main a[href*="/reel/"]').forEach(function (a) {
        if (a.closest('[data-quiet]')) return;
        for (var n = a.parentElement; n && n.tagName !== 'MAIN'; n = n.parentElement) {
          if (n.querySelectorAll('a[href*="/p/"], a[href*="/reel/"]').length >= 6) { mark(n, 'explore'); return; }
        }
      });
    }
    if (hidden('reelsTab')) document.querySelectorAll('a[href="/reels/"]').forEach(function (a) { if (!a.closest('article')) mark(a, 'reelsTab'); });
    if (F.caughtUp && path === '/') stopAtCaughtUp();

    if (F.hideCounts) {
      document.querySelectorAll('article').forEach(hideCounts);
      if (isReels()) document.querySelectorAll('main').forEach(hideCounts);
    } else document.querySelectorAll('[data-quiet-count]').forEach(function (e) { e.removeAttribute('data-quiet-count'); });

    if (F.saveButton) addSaveButtons(); else removeSaveButtons();
    if (!isReels()) hideLimit();
    reportTop();
  }

  // ---- Reels: next reel when one ends, remembered sound, daily limit ----
  var lastTime = new WeakMap(), lastInput = 0, ourChange = false;
  ['pointerdown', 'keydown', 'click'].forEach(function (t) { addEventListener(t, function () { lastInput = Date.now(); }, true); });

  function onScreen(v) {
    var r = v.getBoundingClientRect();
    return r.height > 0 && r.top < innerHeight / 2 && r.bottom > innerHeight / 2;
  }
  // A real swipe from the app, so Instagram moves on exactly as when you swipe (address, view count, next video).
  var lastNext = 0;
  function nextReel(v) {
    if (Date.now() - lastNext < 1500) return;
    lastNext = Date.now();
    try { QuietApp.swipeUp(); } catch (e) {
      var s = scrollerOf(v);
      if (s) s.scrollBy({ top: s.clientHeight, behavior: 'smooth' });
    }
  }
  document.addEventListener('timeupdate', function (e) {
    var v = e.target;
    if (!(v instanceof HTMLVideoElement)) return;
    var prev = lastTime.get(v) || 0;
    lastTime.set(v, v.currentTime);
    // Instagram loops each reel: when the time jumps back from the end, it has played once.
    if (F.autoScroll && isReels() && onScreen(v) && v.duration > 2 && prev > v.duration - 1.5 && v.currentTime < prev - 1) nextReel(v);
  }, true);
  document.addEventListener('ended', function (e) {
    if (F.autoScroll && isReels() && e.target instanceof HTMLVideoElement && onScreen(e.target)) nextReel(e.target);
  }, true);

  document.addEventListener('volumechange', function (e) {
    var v = e.target;
    if (ourChange || !(v instanceof HTMLVideoElement) || Date.now() - lastInput > 1500) return; // only your own taps
    try { localStorage.setItem('quietSound', v.muted ? '0' : '1'); } catch (x) { }
  }, true);
  document.addEventListener('play', function (e) {
    var v = e.target;
    if (!(v instanceof HTMLVideoElement)) return;
    if (limitShown() && isReels()) { v.pause(); return; }
    var wantSound = false;
    try { wantSound = localStorage.getItem('quietSound') === '1'; } catch (x) { }
    if (F.keepSound && wantSound && v.muted) {
      ourChange = true;
      v.muted = false;
      setTimeout(function () { ourChange = false; }, 0);
    }
  }, true);

  function limitShown() { return !!document.getElementById('quiet-limit'); }
  function hideLimit() { var l = document.getElementById('quiet-limit'); if (l) l.remove(); }
  function showLimit(minutes) {
    if (limitShown() || !document.body) return;
    document.querySelectorAll('video').forEach(function (v) { v.pause(); });
    var d = document.createElement('div');
    d.id = 'quiet-limit';
    d.innerHTML = '<b>That’s your Reels time for today</b><div>You’ve watched ' + minutes
        + ' minutes. Change the limit in Quiet Feed’s Settings.</div><button>Back to the feed</button>';
    d.querySelector('button').addEventListener('click', function () { hideLimit(); location.assign('/'); });
    document.body.appendChild(d);
  }
  setInterval(function () {
    if (!F.reelsLimit || !isReels() || document.hidden || !window.QuietApp) return;
    var playing = Array.prototype.some.call(document.querySelectorAll('video'), function (v) { return !v.paused && onScreen(v); });
    var used = playing ? QuietApp.reelsTick(5) : QuietApp.reelsTick(0);
    if (used >= F.limitMinutes * 60) showLimit(Math.round(used / 60));
  }, 5000);
  addEventListener('resize', function () { document.documentElement.classList.toggle('quiet-land', innerWidth > innerHeight); });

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
