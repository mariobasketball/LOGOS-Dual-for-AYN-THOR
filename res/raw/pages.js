/*
 * While the screens are locked, they read like two pages of one long page: the second screen (the lower or right one)
 * starts where the text of the first one ends. Runs inside each Logos page and tells the app where that border is, as an
 * offset in the book and as a verse. The same book on both screens uses the offset, two different ones use the verse.
 *
 * Logos draws a book with an engine of its own. It reports the first and the last character on the screen, and it can
 * be scrolled in small steps. While the screens are linked, both start with the same verse. Unless they are locked too, they
 * scroll apart from each other, and only a place that the user goes to counts for both, such as a verse typed into Logos'
 * box. Logos sends its engine there with a command of its own, which scrolling never uses. The movement itself is
 * read from what the engine draws, picture by picture, so that the other screen can glide along: the screen in use says
 * where in the text it is, to a fraction of a line, and the other one steers there. When the engine cannot be found,
 * nothing is reported and the app compares verses only.
 */
(function () {
  if (window.__duoPages) return;
  var me = window.__duoPages = { side: '',     // as one long page 'first' or 'second'; with the same verse on both 'same'; else ''
    loose: false,                              // not locked: each screen scrolls by itself
    meant: false };                            // the user's last touch was a tap or a verse typed, not a scroll
  var now = null, probe = null, engine = null; // the characters on the screen; a measurement under way; whose they are
  var quiet = 0, down = false, turn = 0;       // nobody has touched this page until then; a finger is on it; which move is the latest
  var live = 0, settled = 0, watch = 0, resize = 0, sentAt = null;
  var density = 0, line = 0;                   // characters in one step of the engine, and in one line
  var pos = null, starts = [], layout = '';    // the upper and the lower edge in the text, to a fraction of a line; where lines begin
  var rest = 0, out = 0, drawn = 0, told = 0;            // steps that the engine has not drawn yet; its last picture; the last word to the other screen
  var went = false, placing = false;           // Logos was sent to a place by the user; it is being sent by this script
  var name = Math.floor(Math.random() * 1e9), run = 0, ran = 0; // how far this page was scrolled, in characters
  var apart = false;                           // the other screen's book has no place in common with this one
  var glide = { on: false, left: 0, rest: 0, from: null, x: 0, to: null, last: 0, put: 0, then: null };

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

  /** How far this screen still is from where the other one wants it, besides what is on its way. */
  function missing() {
    return glide.to === null || !pos || !density ? 0 : (glide.to - pos[me.side === 'first' ? 1 : 0]) / density - out - glide.left - glide.rest;
  }

  /** Moves smoothly by this many steps from here on. */
  function slide(b, by, then) {
    glide.left += by;
    if (then) glide.then = then;
    if (glide.on) return;
    glide.on = true;
    var last = performance.now(), idle = 0;
    requestAnimationFrame(function frame(t) {
      var ms = Math.max(1, Math.min(120, t - last));
      last = t;
      out *= last - drawn > 150 ? 0 : Math.exp(-ms / 200); // the engine leaves out some of it when much comes at once, or at the end of a book
      if (idle) keep(true, true);
      var miss = missing(), busy = Math.abs(miss) > 3 && last - glide.last < 1500;
      if (busy) glide.left += miss * (1 - Math.exp(-ms / (Math.abs(miss) > height(b) / 3 ? 60 : 200))); // the last bit too gently to see
      var go = glide.left * (1 - Math.exp(-ms / 45));
      if (Math.abs(glide.left) < 1.5) go = glide.left;
      glide.left -= go;
      glide.rest += go;
      var whole = Math.trunc(glide.rest);
      if (whole) { glide.rest -= whole; quiet = Date.now() + 1500; out += whole; scroll(b, whole); }
      idle = whole || busy || Math.abs(glide.left) > 0.5 ? 0 : idle + ms;
      if (idle < 60) return requestAnimationFrame(frame);
      glide.on = false;
      glide.left = glide.rest = 0;
      glide.to = null;
      var f = glide.then;
      glide.then = null;
      if (f) f();
    });
  }

  function halt() { glide.left = glide.rest = out = 0; glide.to = glide.then = null; }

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
        if (d && !probe) shifted(b, d * height(b) / cv.height);
      });
    });
  }

  // Where a line begins is known for each line that came in at an edge of the screen since the text was laid out.

  function begins(at) {
    for (var i = starts.length; i > 0 && starts[i - 1] >= at; i--);
    if (starts[i] === at) return;
    starts.splice(i, 0, at);
    if (starts.length > 500) if (i > 250) starts.shift(); else starts.pop();
  }

  function next(at) {
    var some = Math.max(line, 40);
    for (var i = 0; i < starts.length; i++) if (starts[i] > at) return Math.min(starts[i], at + 4 * some);
    return at + 1.5 * some;
  }

  function before(at) {
    var some = Math.max(line, 40);
    for (var i = starts.length - 1; i >= 0; i--) if (starts[i] < at) return Math.max(starts[i], at - 4 * some);
    return at - 1.5 * some;
  }

  /** Keeps both edges within the lines that the engine says they are in: not above them, not below them. */
  function keep(above, below) {
    if (!pos || !now) return;
    if (above) { pos[0] = Math.max(pos[0], now[0]); pos[1] = Math.max(pos[1], before(now[1] + 1)); }
    if (below) { pos[0] = Math.min(pos[0], next(now[0])); pos[1] = Math.min(pos[1], now[1] + 1); }
  }

  /** This page was scrolled by so many steps. Not while the text is being laid out anew: then the tiles jump about. */
  function shifted(b, by) {
    if (!density || resize) return;
    drawn = performance.now();
    out = out * by <= 0 || Math.abs(out) <= Math.abs(by) ? 0 : out - by;
    var far = by * density;
    run += far;
    if (pos) { // the engine tells its lines just before or just after the picture, so each side counts when it is surely right
      keep(by < 0, by > 0);
      pos[0] += far;
      pos[1] += far;
      keep(by > 0, by < 0);
    }
    if (!me.side || me.loose || !pos || Date.now() < quiet || Math.abs(run - ran) < 0.5) return;
    ran = run;
    told = Date.now();
    var at = pos[me.side === 'first' ? 1 : 0], v = verse(b, at);
    console.debug('duo-pages ~' + JSON.stringify([name, Math.round(run * 10) / 10, b.props.resourceId, (b.props.resourceInfo || {}).version,
      Math.round(at * 10) / 10, v && plain(v.m.rawReference), v && Math.round(v.part * 10000) / 10000]));
  }

  // ------------------------------------------------------------------ places

  /** "bible+esv.1.1.14" and "bible.1.1.14" are the same verse. Anything but a Bible verse means nothing in another book. */
  function plain(ref) { return /^bible/.test(ref || '') ? ref.replace(/^bible[^.]*/, 'bible') : null; }

  /** What Logos has loaded of the book's places: its parts with their Bible verses in order, and where each one starts. */
  function places(b) {
    var r = b.props.milestoneRanges || {}, all = [], many = 0;
    Object.keys(r).forEach(function (k) { (r[k] || []).forEach(function (a) { all.push(a); many += 1 + (a.milestones || []).length; }); });
    if (marks && marks.of === r && marks.many === many) return marks;
    marks = { of: r, many: many, parts: [], refs: new Map(), labels: new Map() };
    all.forEach(function (a) {
      var verses = [];
      (a.milestones || []).forEach(function (m) {
        var p = plain(m.rawReference);
        if (p) { verses.push(m); if (!marks.refs.has(p)) marks.refs.set(p, m.indexedOffset); }
        if (!marks.labels.has(m.label)) marks.labels.set(m.label, m.indexedOffset);
      });
      verses.sort(function (p, q) { return p.indexedOffset - q.indexedOffset; });
      marks.parts.push({ from: a.indexedOffset, to: a.indexedOffset + a.length, verses: verses });
    });
    return marks;
  }
  var marks = null;

  /** The last verse that starts at or before this offset, how much of it is before that, and where it ends. */
  function verse(b, at) {
    var best = null, end = 0;
    places(b).parts.forEach(function (a) {
      if (at < a.from || at > a.to) return;
      for (var i = a.verses.length - 1; i >= 0; i--) {
        var m = a.verses[i];
        if (m.indexedOffset > at) continue;
        if (!best || m.indexedOffset >= best.indexedOffset) { best = m; end = i + 1 < a.verses.length ? a.verses[i + 1].indexedOffset : a.to; }
        return;
      }
    });
    return best && { m: best, end: end, part: end > best.indexedOffset ? Math.min(1, (at - best.indexedOffset) / (end - best.indexedOffset)) : 0 };
  }

  /**
   * Where that place is in this book. Two different books only have the verse in common, so there it is roughly the same
   * part of it; at the border a line more shows on this screen, so that no words get lost between the two.
   */
  function offsetOf(b, p) {
    if (p.id === b.props.resourceId && p.ver === (b.props.resourceInfo || {}).version) return p.at;
    var hit = p.ref ? places(b).refs.get(p.ref) : p.label ? places(b).labels.get(p.label) : null;
    if (hit === undefined || hit === null) return null;
    var v = p.part ? verse(b, hit) : null;
    if (!v) return hit;
    var at = hit + p.part * (v.end - hit), more = p.exact && !p.within ? Math.max(line, 40) : 0;
    return Math.round(me.side === 'first' ? Math.min(v.end, at + more) : Math.max(hit, at - more));
  }

  /** Whether this book goes by Bible verses at all. */
  function verses(b) { return places(b).refs.size > 0; }

  function report(b, at, exact, goes) {
    var v = verse(b, at), i = box();
    say({
      id: b.props.resourceId, ver: (b.props.resourceInfo || {}).version, at: Math.round(at), exact: exact, within: me.side === 'same',
      ref: v && plain(v.m.rawReference), label: v ? v.m.label : me.side === 'same' && i ? i.value : null,
      part: v && Math.round(v.part * 1000) / 1000, by: told ? name : 0, went: went || !!goes
    });
    went = false;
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

  /**
   * The screen has come to rest: find the exact place. A line that is cut off at the border counts for the other screen.
   * A part of the book that was not open yet has no verses for a moment, and without them another book cannot follow.
   */
  function settle(all, looks) {
    settled = 0;
    var b = book();
    if (!b || !now || !me.side || (!all && Date.now() < quiet)) return;
    if (down || probe || (all && glide.on)) { settled = setTimeout(settle, 120, all, looks); return; }
    looks = looks || 0;
    if (looks < 15 && !verse(b, now[0]) && verses(b)) {
      settled = setTimeout(settle, 200, all, looks + 1);
      if (looks || me.side === 'same') return; // the same book can go by the offset right away
    }
    keep(true, true);
    var first = me.side === 'first', f = now[0], l = now[1];
    if (me.side === 'same') { // the verse that Logos names may begin within the first lines
      var i = box(), at = i && places(b).labels.get(i.value);
      return report(b, at > f && at < f + 2.5 * Math.max(line, 40) ? at : f, true, all);
    }
    if (first && f < 600) return report(b, l + 1, true); // no room above to measure in
    edge(b, first ? 1 : 0, 25, function (e) {
      if (now[0] !== f) send(b, f); // the measurement did not end where it began
      var cut = e && e.shown < 0.7;
      report(b, first ? (cut ? e.next + 1 : l + 1) : (cut ? e.next : f), true);
    });
  }

  function moved(b, same, resized) {
    if (!me.side || (me.loose && resized)) return;
    if (resized) { // turned, or a banner went away: whoever leads, the text no longer ends where it did
      clearTimeout(resize);
      resize = setTimeout(function () { resize = 0; say({ resized: true }); }, 400);
      return;
    }
    if (Date.now() < quiet) return;
    clearTimeout(settled); // the engine calls for every picture while it moves
    settled = setTimeout(settle, 220);
    if (me.loose || live || same) return;
    live = setTimeout(function () {
      live = 0;
      if (!me.side || !now || Date.now() < quiet || probe || Date.now() - told < 150) return; // told already, picture by picture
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
      var same = now && now[0] === here[0] && now[1] === here[1], how = Math.round(height(b)) + '/' + b.sinaiXController.sinaiCanvas.clientWidth;
      if (e.isResize || how !== layout) { starts = []; pos = null; layout = how; }
      if (!same) {
        var d = (here[1] - here[0] + 1) / height(b), by = now ? Math.abs(here[0] - now[0]) : 0;
        density = density ? density * 0.8 + d * 0.2 : d;
        if (by && by < 400) line = line ? line * 0.8 + by * 0.2 : by;
      }
      now = here;
      begins(here[0]);
      begins(here[1] + 1);
      if (!pos || Math.abs(pos[0] - here[0]) > 12 * Math.max(line, 40)) pos = [here[0], here[1] + 1]; // it was sent somewhere else
      clearTimeout(rest);
      rest = setTimeout(keep, 150, true, true);
      moved(b, same, e.isResize);
      return was.apply(this, arguments);
    };
    f.__duo = true;
    if (engine === b.sinaiXController) return;
    engine = b.sinaiXController; // a book was just opened; finding its place is not the user moving
    now = pos = null;
    density = line = told = 0;
    quiet = Date.now() + 2500;
    halt();
    try { heed(b); } catch (e) { /* then only the button brings the other screen along */ }
    try { track(b); } catch (e) { /* then the other screen moves line by line */ }
    nudge(b);
    say({ ready: true, sent: location.pathname.indexOf('/references/') > 0 });
  }

  /** Notices when Logos sends the book to a place, even one that is on the screen already. */
  function heed(b) {
    var g = b.sinaiXController.sinaiWebGLClient, was = g.postCustomMessage;
    if (was.__duo) return;
    (g.postCustomMessage = function (m) {
      if (!placing && m && m.requestId === 'ResourceControl.setToTextPosition') {
        went = true;
        clearTimeout(settled);
        settled = setTimeout(settle, 400);
      }
      return was.apply(this, arguments);
    }).__duo = true;
  }

  /** This script sends the book there, not the user. */
  function send(b, at) {
    placing = true;
    try { b.navigateToAbsoluteOffset(at); } finally { placing = false; }
  }

  /** One step down and up again: too small to see, but it makes the engine say where it is. */
  function nudge(b) { wheel(b, 1); wheel(b, -1); }

  /** Reports the border right away, whoever moved last. */
  me.tell = function () {
    if (!me.side) return 'no';
    var b = book();
    if (!b) return panel() ? 'wait' : 'no';
    listen();
    halt(); // this screen leads now
    turn++;
    clearTimeout(watch);
    quiet = 0;
    down = false;
    clearTimeout(settled);
    if (!now) nudge(b);
    settled = setTimeout(settle, now ? 0 : 250, true);
    return 'ok';
  };

  // ------------------------------------------------------------------ this screen follows

  /** The other screen, by that name, has been scrolled so many characters in all and is at that place now. See shifted(). */
  me.glide = function (m) {
    var b = book(), by = glide.from === m[0] ? m[1] - glide.x : 0;
    glide.from = m[0];
    glide.x = m[1];
    if (!me.side || !b || !density || !now || !pos || apart) return;
    var at = offsetOf(b, { id: m[2], ver: m[3], at: m[4], ref: m[5], part: m[6] });
    if (at === null) return; // not loaded here yet; the exact place comes at the end
    turn++;
    clearTimeout(watch);
    clearTimeout(settled);
    glide.then = null;
    quiet = Date.now() + 1500;
    glide.to = at;
    glide.last = performance.now();
    if (Math.abs(missing()) < 10 * height(b)) slide(b, by / density);
    else if (glide.last - glide.put > 300) {
      halt();
      glide.put = glide.last;
      put(b, at);
    }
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
    apart = none && !!p.id && (p.ref ? !verses(b) : me.side !== 'same'); // two dictionaries may have the same word
    if (none) return p.exact && p.label && !apart ? 'verse' : 'no'; // that part of the book is not loaded yet
    quiet = Date.now() + 1500;
    var off = now && density ? (at - (first ? now[1] + 1 : now[0])) / density : 1e9, far = Math.abs(off) > 2 * height(b);

    if (!p.exact) {
      if (p.by && p.by === glide.from && !far) return 'ok'; // it glides along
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
        } else if (d && !(me.side === 'same' && Math.abs(d) < 0.8 * height(b) * line / (now[1] - now[0] + 1))) slide(b, d, function () { check(4); });
        else check(4); // while linked, less than a line is not worth a move
      });
    };
    // The line often begins with the end of the verse before, and then Logos' box would name that one.
    var meant = function () {
      var i = box();
      if (me.side !== 'same' || p.named || !p.label || !i || i.value === p.label) return;
      p.named = true;
      send(b, at);
    };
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
        if ((now[0] === landed || !landed) && right()) { meant(); if (looks > 1) check(looks - 1); return; }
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
    send(b, at);
    if (me.side === 'first') scroll(b, -Math.ceil(height(b)));
  }

  /** For checks: the first and the last character on the screen, how far it was scrolled, and where the edges are thought to be. */
  me.at = function () { return now && now.concat(Math.round(run), pos ? [Math.round(pos[0]), Math.round(pos[1])] : []); };

  ['pointerdown', 'wheel', 'keydown', 'touchstart'].forEach(function (k) {
    window.addEventListener(k, function (e) {
      if (!e.isTrusted) return;
      quiet = 0;
      went = me.meant = false; // so far
      turn++; // the user has taken over
      halt();
      clearTimeout(watch);
      if (k === 'pointerdown' || k === 'touchstart') down = true;
    }, { capture: true, passive: true });
  });
  ['pointerup', 'pointercancel', 'touchend', 'touchcancel'].forEach(function (k) {
    window.addEventListener(k, function (e) { if (!e.touches || !e.touches.length) down = false; }, { capture: true, passive: true });
  });
  window.addEventListener('submit', function () { me.meant = true; }, true);
  window.addEventListener('click', function (e) {
    if (e.isTrusted && !(e.target.closest && e.target.closest('.resourcetext') && !e.target.closest('a[href]'))) me.meant = true;
  }, true);
  window.addEventListener('touchmove', function () { me.meant = false; }, { capture: true, passive: true });
  setInterval(listen, 600);
  listen();
})();
