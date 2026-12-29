/*
 * While the screens are locked, they read like two pages of one long page: the second screen (the lower or right one)
 * starts where the text of the first one ends. Runs inside each Logos page and tells the app where that border is, as an
 * offset in the book and as a verse. The same book on both screens uses the offset, two different ones use the verse.
 *
 * Logos draws a book with an engine of its own. It reports the first and the last character on the screen, and it can
 * be scrolled in small steps. While the screens are linked instead, they show the same verse, and this only brings a book
 * to the verse that the app names. The movement itself is read from what it draws, picture by picture, so that the other
 * screen can glide along. When the engine cannot be found, nothing is reported and the app compares verses only.
 */
(function () {
  if (window.__duoPages) return;
  var me = window.__duoPages = { side: '' };   // while locked 'first' or 'second'; 'same' while linked; else ''
  var now = null, probe = null, engine = null; // the characters on the screen; a measurement under way; whose they are
  var quiet = 0, down = false, turn = 0;       // nobody has touched this page until then; a finger is on it; which move is the latest
  var live = 0, settled = 0, watch = 0, resize = 0, sentAt = null;
  var density = 0, line = 0;                   // characters in one step of the engine, and in one line
  var name = Math.floor(Math.random() * 1e9), run = 0, ran = 0; // how far this page was scrolled, in characters
  var apart = false;                           // the other screen's book has no place in common with this one
  var glide = { on: false, left: 0, rest: 0, from: null, x: 0, drift: 0, then: null };

  function locked() { return me.side === 'first' || me.side === 'second'; }

  function say(o) { console.debug('duo-pages ' + JSON.stringify(o)); }

  function box() {
    return [].slice.call(document.querySelectorAll('input[data-amplitude-id="resource-navigation-input"]'))
      .filter(function (e) { return e.offsetParent; })[0];
  }

  function panel() { var i = box(); return i ? i.closest('.panel-container') : null; }

  /** The open book's component, with its engine; null when there is none or it is still opening. */
  function book() {
    var p = panel(), e = p && p.querySelector('.sinaix-resource-wrapper.sinaix-loaded');
    if (!e) return null;
    var k = Object.keys(e).filter(function (k) { return k.indexOf('__reactFiber') === 0; })[0];
    for (var f = k && e[k], n = 0; f && n < 30; f = f.return, n++) {
      var c = f.stateNode, x = c && c.sinaiXController;
      if (x && x.callbacks && x.resource && x.sinaiWebGLClient && x.sinaiCanvas && c.navigateToAbsoluteOffset) return c;
    }
    return null;
  }

  // ------------------------------------------------------------------ scrolling

  /** Whole steps only; the engine drops the rest. */
  function wheel(b, by) {
    b.sinaiXController.sinaiWebGLClient.postCustomMessage({ op: 'synthesizeMouseWheelEvent', deltaX: 0, deltaY: by });
  }

  /** The engine takes at most 100 at a time. */
  function scroll(b, by) {
    for (var s = by < 0 ? -1 : 1, left = Math.abs(by); left > 0; left -= 50) wheel(b, s * Math.min(left, 50));
  }

  /** The height of the text on the screen in the engine's steps, which grow with the text size. */
  function height(b) {
    var x = b.sinaiXController, own = Object.getOwnPropertyDescriptor(x.control, 'setDisplayScale'), percent = 100;
    x.control.setDisplayScale = function (s) { percent = s.percent; }; // only to read it
    try { b.setContentZoomIndex(b.props.contentZoomIndex); } catch (e) { percent = 100; }
    if (own) Object.defineProperty(x.control, 'setDisplayScale', own); else delete x.control.setDisplayScale;
    if (!(percent > 0)) percent = 100;
    return x.sinaiCanvas.clientHeight / (percent < 10 ? percent : percent / 100);
  }

  /** Moves smoothly by this many steps from here on. */
  function slide(b, by, then) {
    glide.left += by;
    if (then) glide.then = then;
    if (glide.on) return;
    glide.on = true;
    var last = performance.now(), idle = 0;
    requestAnimationFrame(function frame(t) {
      var ms = Math.max(1, Math.min(60, t - last));
      last = t;
      if (glide.drift) { // what is missing is made up for over a second or so, too gently to see
        var some = glide.drift * (1 - Math.exp(-ms / 700));
        glide.drift -= some;
        glide.left += some;
      }
      var go = glide.left * (1 - Math.exp(-ms / 45));
      if (Math.abs(glide.left) < 1.5) go = glide.left;
      glide.left -= go;
      glide.rest += go;
      var whole = Math.trunc(glide.rest);
      if (whole) { glide.rest -= whole; quiet = Date.now() + 1500; scroll(b, whole); }
      idle = whole || Math.abs(glide.left) > 0.5 ? 0 : idle + ms;
      if (idle < 60) return requestAnimationFrame(frame);
      glide.on = false;
      glide.left = glide.rest = 0;
      var f = glide.then;
      glide.then = null;
      if (f) f();
    });
  }

  function halt() { glide.left = glide.rest = glide.drift = 0; glide.then = null; }

  /** The text is drawn as tiles. Where the same tile was a picture ago tells how far the book has moved since. */
  function track(b) {
    var cv = b.sinaiXController.sinaiCanvas, g = cv.getContext('webgl') || cv.getContext('webgl2');
    if (!g || g.__duo) return;
    g.__duo = true;
    var high = 0, y = null, tiles = null, before = null;
    var hook = function (n, f) { var was = g[n]; g[n] = function () { f.apply(null, arguments); return was.apply(g, arguments); }; };
    hook('viewport', function (l, t, w, h) { high = h; });
    hook('bufferData', function (to, data) {
      y = null;
      if (!tiles || high !== cv.height || !data || data.byteLength !== 80 || !data.buffer) return;
      var v = new DataView(data.buffer, data.byteOffset, 80);
      if (v.getFloat32(0, true) === 0) y = Math.min(v.getFloat32(4, true), v.getFloat32(44, true));
    });
    hook('bindTexture', function (to, tile) { if (tiles && y !== null && tile) tiles.set(tile, y); y = null; });
    hook('clear', function () {
      if (tiles) return;
      tiles = new Map();
      Promise.resolve().then(function () { // by then the whole picture is drawn
        var all = tiles, by = [];
        tiles = null;
        if (!all.size) return;
        if (before) all.forEach(function (at, tile) { if (before.has(tile)) by.push(before.get(tile) - at); });
        before = all;
        by.sort(function (p, q) { return p - q; });
        var d = by.length ? by[by.length >> 1] : 0;
        if (d && !probe) shifted(d * height(b) / cv.height);
      });
    });
  }

  /** This page was scrolled by so many steps. Not while the text is being laid out anew: then the tiles jump about. */
  function shifted(by) {
    if (!density || resize) return;
    run += by * density;
    if (!locked() || Date.now() < quiet || Math.abs(run - ran) < 0.5) return;
    ran = run;
    console.debug('duo-pages ~' + name + ',' + run.toFixed(1));
  }

  // ------------------------------------------------------------------ places

  /** "bible+esv.1.1.14" and "bible.1.1.14" are the same verse. Anything but a Bible verse means nothing in another book. */
  function plain(ref) { return /^bible/.test(ref || '') ? ref.replace(/^bible[^.]*/, 'bible') : null; }

  /** The last verse that starts at or before this offset, and where the next one starts. */
  function verse(b, at) {
    var r = b.props.milestoneRanges || {}, best = null, next = 0;
    Object.keys(r).forEach(function (k) {
      (r[k] || []).forEach(function (a) {
        if (at < a.indexedOffset || at > a.indexedOffset + a.length) return;
        (a.milestones || []).forEach(function (m) {
          if (!plain(m.rawReference)) return;
          if (m.indexedOffset > at) { if (!next || m.indexedOffset < next) next = m.indexedOffset; }
          else if (!best || m.indexedOffset >= best.indexedOffset) best = m;
        });
      });
    });
    return best && { m: best, part: next > best.indexedOffset ? (at - best.indexedOffset) / (next - best.indexedOffset) : 0, next: next };
  }

  /** Where that place is in this book. Between two different books it is the start of the verse, or roughly the same part of it. */
  function offsetOf(b, p) {
    if (p.id === b.props.resourceId && p.ver === (b.props.resourceInfo || {}).version) return p.at;
    var r = b.props.milestoneRanges || {}, hit = null;
    if (p.ref || p.label) Object.keys(r).forEach(function (k) {
      (r[k] || []).forEach(function (a) {
        (a.milestones || []).forEach(function (m) {
          if (hit === null && (p.ref ? plain(m.rawReference) === p.ref : m.label === p.label)) hit = m.indexedOffset;
        });
      });
    });
    if (hit === null || p.exact || !p.part) return hit;
    var v = verse(b, hit);
    return v && v.next ? Math.round(hit + p.part * (v.next - hit)) : hit;
  }

  /** Whether this book goes by Bible verses at all. */
  function verses(b) {
    var r = b.props.milestoneRanges || {};
    return Object.keys(r).some(function (k) {
      return (r[k] || []).some(function (a) { return (a.milestones || []).some(function (m) { return plain(m.rawReference); }); });
    });
  }

  function report(b, at, exact) {
    var v = verse(b, at);
    say({
      id: b.props.resourceId, ver: (b.props.resourceInfo || {}).version, at: at, exact: exact, half: Math.round(line / 2),
      ref: v && plain(v.m.rawReference), label: v && v.m.label, part: v && Math.round(v.part * 1000) / 1000, by: run ? name : 0
    });
  }

  // ------------------------------------------------------------------ measuring

  /** Scrolls in small steps and back within one picture, and hears from the engine what each step showed. */
  function measure(b, step, count, done) {
    var mine = probe = { list: [], heard: null }, end = 0;
    mine.heard = function () {
      clearTimeout(end);
      end = setTimeout(function () {
        if (probe !== mine) return;
        probe = null;
        var l = mine.list;
        if (l.length) now = l[l.length - 1];
        done(l.length >= count ? l.slice(0, count) : null);
      }, 60);
    };
    end = setTimeout(function () { if (probe === mine) { probe = null; done(null); } }, 1500);
    for (var i = 0; i < count; i++) wheel(b, step);
    scroll(b, -step * count);
  }

  /**
   * How much of the outermost line shows, and where the line next to it begins or ends. "which" is 1 for the last line,
   * found by scrolling up, and 0 for the first one, found by scrolling down.
   */
  function edge(b, which, tall, done) {
    var step = Math.max(2, Math.round(tall / 12)), from = now[which];
    measure(b, which ? -step : step, 26, function (l) {
      if (!l) return done(null);
      var a = -1, z = -1;
      for (var i = 0; i < l.length; i++) {
        if (a < 0) { if (l[i][which] !== from) a = i; }
        else if (l[i][which] !== l[a][which]) { z = i; break; }
      }
      if (z < 0) return tall > 300 ? done(null) : edge(b, which, tall * 2.5, done); // taller lines, such as an interlinear
      done({ next: l[a][which], shown: (a + 0.5) / (z - a) });
    });
  }

  /**
   * How far to scroll until this screen meets the border: its first line is then the one with that character in it. On
   * the first screen it is the last line, with the character before the border. Null when that is too far away, and
   * undefined when the engine did not answer, as happens in a book that has only just opened.
   */
  function gap(b, at, step, done) {
    if (!now) { nudge(b); return done(); }
    var which = me.side === 'first' ? 1 : 0, s = which ? -1 : 1, goal = which ? 1 - at : at, here = s * now[which], n = 60;
    var back = function () { // the right line, or a later one: go back until the line before it is about to show
      measure(b, -s * step, n, function (l) {
        if (!l) return done();
        var line = null;
        for (var i = 0; i < n; i++) {
          var v = s * l[i][which];
          if (line === null) { if (here <= goal) line = here; else if (v <= goal) line = v; }
          if (line !== null && v !== line && v < line) return done(-s * step * i);
        }
        done(null);
      });
    };
    if (here > goal) return back();
    measure(b, s * step, n, function (l) {
      if (!l) return done();
      for (var i = 0; i < n && s * l[i][which] <= goal; i++);
      if (i === n) return done(null);
      var line = i ? s * l[i - 1][which] : here;
      if (line === here) return back();
      for (var a = 0; s * l[a][which] !== line; a++);
      done(s * step * (a + 1));
    });
  }

  // ------------------------------------------------------------------ this screen leads

  /** The screen has come to rest: find the exact border. A line that is cut off counts for the other screen. */
  function settle(all) {
    settled = 0;
    var b = book();
    if (!b || !now || !locked() || probe || (!all && Date.now() < quiet)) return;
    if (down) { settled = setTimeout(settle, 250, all); return; }
    var first = me.side === 'first', f = now[0], l = now[1];
    if (first && f < 600) return report(b, l + 1, true); // no room above to measure in
    edge(b, first ? 1 : 0, 25, function (e) {
      if (now[0] !== f) b.navigateToAbsoluteOffset(f); // the measurement did not end where it began
      var cut = e && e.shown < 0.7;
      report(b, first ? (cut ? e.next + 1 : l + 1) : (cut ? e.next : f), true);
    });
  }

  function moved(b, same, resized) {
    if (!me.side) return;
    if (resized) { // turned, or a banner went away: whoever leads, the text no longer ends where it did
      clearTimeout(resize);
      resize = setTimeout(function () { resize = 0; say({ resized: true }); }, 400);
      return;
    }
    if (!locked() || Date.now() < quiet) return;
    clearTimeout(settled); // the engine calls for every picture while it moves
    settled = setTimeout(settle, 220);
    if (live || same) return;
    live = setTimeout(function () {
      live = 0;
      if (!locked() || !now || Date.now() < quiet || probe) return;
      var at = me.side === 'first' ? now[1] + 1 : now[0];
      if (at !== sentAt) report(b, sentAt = at, false);
    }, 90);
  }

  /** Listens to the engine. Logos may exchange its callbacks, so this looks again now and then. */
  function listen() {
    var b = book();
    if (!b) return;
    var cb = b.sinaiXController.callbacks, was = cb.onTitlePositionChanged;
    if (!was || was.__duo) return;
    var f = cb.onTitlePositionChanged = function (e) {
      var here = [e.firstVisibleIndexedOffset, e.lastVisibleIndexedOffset];
      if (probe) { probe.list.push(here); probe.heard(); return; }
      var same = now && now[0] === here[0] && now[1] === here[1];
      if (!same) {
        var d = (here[1] - here[0] + 1) / height(b), by = now ? Math.abs(here[0] - now[0]) : 0;
        density = density ? density * 0.8 + d * 0.2 : d;
        if (by && by < 400) line = line ? line * 0.8 + by * 0.2 : by;
      }
      now = here;
      moved(b, same, e.isResize);
      return was.apply(this, arguments);
    };
    f.__duo = true;
    if (engine === b.sinaiXController) return;
    engine = b.sinaiXController; // a book was just opened; finding its place is not the user moving
    now = null;
    density = line = 0;
    quiet = Date.now() + 2500;
    halt();
    try { track(b); } catch (e) { /* then the other screen moves line by line */ }
    nudge(b);
    say({ ready: true, sent: location.pathname.indexOf('/references/') > 0 });
  }

  /** One step down and up again: too small to see, but it makes the engine say where it is. */
  function nudge(b) { wheel(b, 1); wheel(b, -1); }

  /** Reports the border right away, whoever moved last. */
  me.tell = function () {
    if (!locked()) return 'no';
    var b = book();
    if (!b) return panel() ? 'wait' : 'no';
    listen();
    quiet = 0;
    clearTimeout(settled);
    if (!now) nudge(b);
    settled = setTimeout(settle, now ? 0 : 250, true);
    return 'ok';
  };

  // ------------------------------------------------------------------ this screen follows

  /** The other screen, by that name, has been scrolled so many characters in all. */
  me.glide = function (who, x) {
    var b = book(), by = glide.from === who ? x - glide.x : 0;
    glide.from = who;
    glide.x = x;
    if (!locked() || !b || !density || !by || apart) return;
    turn++;
    clearTimeout(watch);
    glide.then = null;
    quiet = Date.now() + 1500;
    if (Math.abs(by / density) < 3 * height(b)) slide(b, by / density);
  };

  /**
   * Puts this book at the border. Answers "ok", "wait" while a book is still opening, "verse" when the app has to send
   * the verse through Logos' own box first, or "no" when there is nothing to do.
   */
  me.go = function (p) {
    var q = panel(), b = book(), first = me.side === 'first';
    if (!me.side) return 'no';
    if (!q) return location.pathname.indexOf('/books/') === 0 ? 'wait' : 'no';
    if (q.querySelector('.resourcetext')) { // the limited view is an ordinary page
      var a = [].slice.call(q.querySelectorAll('a[data-reference]')).filter(function (e) { return e.getAttribute('data-reference') === p.label; })[0];
      if (a) a.scrollIntoView({ block: first ? 'end' : 'start' });
      return a ? 'ok' : p.label ? 'verse' : 'no';
    }
    if (!b) return 'wait';
    listen();
    var at = offsetOf(b, p);
    var none = at === null || at === undefined;
    apart = none && !!p.id && (!p.ref || !verses(b));
    if (none) return p.exact && p.label && !apart ? 'verse' : 'no'; // that part of the book is not loaded yet
    quiet = Date.now() + 1500;
    var off = now && density ? (at - (first ? now[1] + 1 : now[0])) / density : 1e9, far = Math.abs(off) > 2 * height(b);

    if (!p.exact) {
      if (p.by && p.by === glide.from && !far) { // it glides along; this only keeps it from drifting off
        // Both ends are known by the line only, and a line that is cut off shows on both screens: less than that is no drift.
        var lines = (2 * (p.half || 0) + line) / density, miss = off + (first ? 0.5 : -0.5) * lines - glide.left;
        glide.drift = 0.7 * glide.drift + 0.3 * (Math.abs(miss) > lines ? miss - Math.sign(miss) * lines : 0);
        return 'ok';
      }
      clearTimeout(watch);
      turn++;
      halt();
      put(b, at);
      return 'ok';
    }

    var mine = ++turn, waits = 0;
    clearTimeout(settled);
    clearTimeout(watch);
    halt();
    var land = function (step, tries) { // softly, however the lines end on this screen
      if (mine !== turn) return;
      if (glide.on || probe) { watch = setTimeout(land, 60, step, tries); return; }
      gap(b, at, step, function (d) {
        if (mine !== turn) return;
        quiet = Date.now() + 1500;
        if (d === undefined) {
          if (waits++ < 15) watch = setTimeout(land, 400, step, tries);
        } else if (d === null) {
          if (tries < 1) return;
          if (step < 5) return land(5, tries);
          put(b, at);
          if (first) watch = setTimeout(land, 250, 2, tries - 1); else check(4);
        } else if (d) slide(b, d, function () { meant(); check(4); });
        else { meant(); check(4); }
      });
    };
    // The line often begins with the end of the verse before, and then Logos' box would name that one.
    var meant = function () { if (me.side === 'same' && mine === turn) b.navigateToAbsoluteOffset(at); };
    // Something Logos still had on its way can move the book again, or it was still laying out the text when this measured it.
    var right = function () {
      var off = first ? now[1] + 1 - at : at - now[0], some = 3 * Math.max(line, 60);
      return off > (first ? -some : -1) && off < some;
    };
    var check = function (looks) {
      var landed = now && now[0];
      watch = setTimeout(function () {
        if (mine !== turn) return;
        if (!now) { nudge(b); if (looks > 1) check(looks - 1); return; }
        if ((now[0] === landed || !landed) && right()) { if (looks > 1) check(looks - 1); return; }
        p.again = (p.again || 0) + 1;
        if (p.again < 4) me.go(p);
      }, 600);
    };
    if (!far) land(2, 1);
    else {
      put(b, at);
      if (first) watch = setTimeout(land, 250, 2, 1); else watch = setTimeout(check, 250, 4);
    }
    return 'ok';
  };

  /** Without a glide. The first screen ends there, the second one starts there. */
  function put(b, at) {
    b.navigateToAbsoluteOffset(at);
    if (me.side === 'first') scroll(b, -Math.ceil(height(b)));
  }

  /** For checks: the first and the last character on the screen, and how far it was scrolled. */
  me.at = function () { return now && now.concat(Math.round(run)); };

  ['pointerdown', 'wheel', 'keydown', 'touchstart'].forEach(function (k) {
    window.addEventListener(k, function (e) {
      if (!e.isTrusted) return;
      quiet = 0;
      turn++; // the user has taken over
      halt();
      clearTimeout(watch);
      if (k === 'pointerdown' || k === 'touchstart') down = true;
    }, { capture: true, passive: true });
  });
  ['pointerup', 'pointercancel', 'touchend', 'touchcancel'].forEach(function (k) {
    window.addEventListener(k, function (e) { if (!e.touches || !e.touches.length) down = false; }, { capture: true, passive: true });
  });
  setInterval(listen, 600);
  listen();
})();
