// KidTube: runs at document start on m.youtube.com in a hidden WebView. Copies what YouTube's own
// player sends to googlevideo for SABR streaming (URL, request body) and its player response, and
// reports them to KidTubeHarvest.report(kind, value). The page is closed as soon as they are in.
(function () {
  if (window.__kidtubeHarvest) return;
  window.__kidtubeHarvest = true;
  var host = window.KidTubeHarvest;
  function report(kind, value) { try { host.report(kind, String(value)); } catch (e) {} }
  function b64(u8) {
    var s = '';
    for (var i = 0; i < u8.length; i += 0x8000) s += String.fromCharCode.apply(null, u8.subarray(i, i + 0x8000));
    return btoa(s);
  }
  function isSabr(url) { return /googlevideo\.com\/videoplayback/.test(url) && /[?&]sabr=1/.test(url); }
  function sendBody(promise) { promise.then(function (b) { report('sabr_body', b64(new Uint8Array(b))); }, function () {}); }

  var origFetch = window.fetch;
  window.fetch = function (input, init) {
    var url = typeof input === 'string' ? input : (input && input.url) || '';
    if (isSabr(url)) {
      report('sabr_url', url);
      var raw = init && init.body;
      if (raw instanceof ArrayBuffer) report('sabr_body', b64(new Uint8Array(raw)));
      else if (raw && ArrayBuffer.isView(raw)) report('sabr_body', b64(new Uint8Array(raw.buffer, raw.byteOffset, raw.byteLength)));
      else if (input && typeof input !== 'string' && input.clone) sendBody(input.clone().arrayBuffer());
    }
    return origFetch.apply(this, arguments);
  };

  var open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (m, u) { this.__ktUrl = String(u); return open.apply(this, arguments); };
  XMLHttpRequest.prototype.send = function (b) {
    if (isSabr(this.__ktUrl || '')) {
      report('sabr_url', this.__ktUrl);
      if (b instanceof ArrayBuffer) report('sabr_body', b64(new Uint8Array(b)));
      else if (b && ArrayBuffer.isView(b)) report('sabr_body', b64(new Uint8Array(b.buffer, b.byteOffset, b.byteLength)));
    }
    return send.apply(this, arguments);
  };

  var sentResponse = false;
  setInterval(function () {
    var v = document.querySelector('video');
    if (v && v.paused) { v.muted = true; var p = v.play(); if (p && p.catch) p.catch(function () {}); }
    if (sentResponse) return;
    var pr = window.ytInitialPlayerResponse;
    if (!pr) { var mp = document.querySelector('#movie_player'); if (mp && mp.getPlayerResponse) pr = mp.getPlayerResponse(); }
    if (pr && pr.streamingData) { sentResponse = true; report('player_response', JSON.stringify(pr)); }
  }, 500);
})();
