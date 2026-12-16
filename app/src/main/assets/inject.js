// Runs inside the page when it is opened in the Android app «لعلّك ترضى».
// It does not change the page: it only watches the page's own audio and Media Session
// so the app can keep playing in the background and show lock-screen controls.
(function () {
  if (window.__lqApp) return;
  window.__lqApp = 1;

  function post(o) {
    try { if (window.LQBridge) window.LQBridge.postMessage(JSON.stringify(o)); } catch (e) {}
  }

  // ---- Media Session: remember the page's action handlers and its state ----
  var H = {};
  if (!window.MediaMetadata) {
    window.MediaMetadata = function (d) {
      d = d || {};
      this.title = d.title || ''; this.artist = d.artist || '';
      this.album = d.album || ''; this.artwork = d.artwork || [];
    };
  }
  var ms = navigator.mediaSession;
  if (!ms) {
    ms = { metadata: null, playbackState: 'none', setActionHandler: function () {}, setPositionState: function () {} };
    try { Object.defineProperty(navigator, 'mediaSession', { value: ms, configurable: true }); } catch (e) {}
  }
  var origSet = ms.setActionHandler;
  try {
    ms.setActionHandler = function (n, f) {
      H[n] = f || null; soon();
      try { return origSet.call(ms, n, f); } catch (e) {}
    };
  } catch (e) {}
  ['metadata', 'playbackState'].forEach(function (p) {
    var proto = Object.getPrototypeOf(ms);
    var d = proto && Object.getOwnPropertyDescriptor(proto, p);
    var store = null;
    try { store = ms[p]; } catch (e) {}
    try {
      Object.defineProperty(ms, p, {
        configurable: true, enumerable: true,
        get: function () { if (d && d.get) { try { return d.get.call(ms); } catch (e) {} } return store; },
        set: function (v) { store = v; if (d && d.set) { try { d.set.call(ms, v); } catch (e) {} } soon(); }
      });
    } catch (e) {}
  });

  // ---- Which audio element is the page playing ----
  var el = null, force = false, lastEv = '';
  function isMedia(t) { return t && typeof HTMLMediaElement !== 'undefined' && t instanceof HTMLMediaElement; }
  try {
    var origPlay = HTMLMediaElement.prototype.play;
    HTMLMediaElement.prototype.play = function () {
      if (!this.muted) { el = this; lastEv = 'play'; force = true; soon(); }
      return origPlay.apply(this, arguments);
    };
  } catch (e) {}
  function track(e) {
    var t = e.target;
    if (!isMedia(t)) return;
    if (t.muted) return; // the page's silent pre-loader
    if (e.type === 'play' || e.type === 'playing' || !el) el = t;
    if (t !== el) return;
    if (e.type === 'timeupdate') { tick(); return; }
    if (e.type !== 'durationchange' && e.type !== 'loadedmetadata') { force = true; lastEv = e.type; }
    soon();
  }
  ['play', 'playing', 'pause', 'ended', 'emptied', 'loadedmetadata', 'durationchange', 'seeked', 'ratechange', 'timeupdate', 'waiting']
    .forEach(function (n) { document.addEventListener(n, track, true); });

  function state() {
    var a = el, ps = '';
    try { ps = ms.playbackState; } catch (e) {}
    if (a && !a.paused && !a.ended) return 'playing';
    if (a && a.ended) return 'paused';
    var hasSrc = a && (a.getAttribute('src') || a.currentSrc);
    if (ps === 'playing' && hasSrc) return 'playing'; // the page is reloading the same file
    if (hasSrc) return 'paused';
    return 'none';
  }

  var lastKey = '', tmr = 0, lastSent = 0;
  function soon() {
    if (tmr) return;
    tmr = setTimeout(function () { tmr = 0; send(false); }, 250);
  }
  function tick() {
    var n = Date.now();
    if (n - lastSent > 5000) send(true); else soon();
  }
  function send(f) {
    var a = el, m = null;
    try { m = ms.metadata; } catch (e) {}
    var o = {
      t: 'media',
      state: state(),
      ev: lastEv,
      title: (m && m.title) || document.title || 'لعلّك ترضى',
      artist: (m && m.artist) || 'لعلّك ترضى',
      album: (m && m.album) || '',
      next: typeof H.nexttrack === 'function',
      prev: typeof H.previoustrack === 'function',
      dur: a && isFinite(a.duration) ? a.duration : -1,
      pos: a ? (a.currentTime || 0) : 0,
      rate: a ? (a.playbackRate || 1) : 1
    };
    var k = [o.state, o.title, o.artist, o.next, o.prev, Math.round(o.dur)].join('|');
    if (!f && !force && k === lastKey) return;
    force = false; lastEv = ''; lastKey = k; lastSent = Date.now();
    post(o);
  }

  // ---- Commands from the notification, lock screen and headphones ----
  window.__lqCmd = function (c, v) {
    var a = el || document.querySelector('audio');
    function call(n, d) {
      var f = H[n];
      if (typeof f === 'function') { try { f(d || { action: n }); return true; } catch (e) {} }
      return false;
    }
    function play() { if (!call('play') && a) { var p = a.play(); if (p && p.catch) p.catch(function () {}); } }
    function pause() { if (!call('pause') && a) a.pause(); }
    if (c === 'play') play();
    else if (c === 'pause') pause();
    else if (c === 'toggle') { if (state() === 'playing') pause(); else play(); }
    else if (c === 'next') call('nexttrack');
    else if (c === 'prev') call('previoustrack');
    else if (c === 'ff') { if (!call('seekforward', { action: 'seekforward', seekOffset: 15 }) && a) a.currentTime += 15; }
    else if (c === 'rew') { if (!call('seekbackward', { action: 'seekbackward', seekOffset: 15 }) && a) a.currentTime = Math.max(0, a.currentTime - 15); }
    else if (c === 'seekto') { if (!call('seekto', { action: 'seekto', seekTime: v }) && a) { try { a.currentTime = v; } catch (e) {} } }
    else if (c === 'stop') { if (!call('stop') && a) a.pause(); }
    setTimeout(function () { send(true); }, 400);
  };

  // ---- Share: Android's own share sheet (the page's share buttons) ----
  if (!navigator.share) {
    try {
      navigator.share = function (d) {
        d = d || {};
        return new Promise(function (ok, no) {
          var f = d.files && d.files[0];
          if (f) {
            var r = new FileReader();
            r.onload = function () {
              post({ t: 'shareFile', name: f.name || 'file', mime: f.type || 'application/octet-stream',
                data: String(r.result).split(',')[1] || '', text: d.text || '', title: d.title || '' });
              ok();
            };
            r.onerror = function () { no(new Error('read')); };
            r.readAsDataURL(f);
          } else {
            post({ t: 'share', title: d.title || '', text: d.text || '', url: d.url || '' });
            ok();
          }
        });
      };
      if (!navigator.canShare) navigator.canShare = function () { return true; };
    } catch (e) {}
  }

  // ---- Files the page makes for download (like the reminders calendar file) ----
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest && e.target.closest('a[download]');
    if (!a) return;
    var h = a.href || '';
    if (!/^(blob|data):/.test(h)) return;
    e.preventDefault();
    fetch(h).then(function (r) { return r.blob(); }).then(function (b) {
      var fr = new FileReader();
      fr.onload = function () {
        post({ t: 'openFile', name: a.getAttribute('download') || 'file', mime: b.type || 'application/octet-stream',
          data: String(fr.result).split(',')[1] || '' });
      };
      fr.readAsDataURL(b);
    }).catch(function () {});
  }, true);
})();
