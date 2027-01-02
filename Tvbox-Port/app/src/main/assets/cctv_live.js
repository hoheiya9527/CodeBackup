(function () {
  if (window.__tvboxInstalled) {
    try { if (window.__tvboxTick) window.__tvboxTick(); } catch (e) {}
    return;
  }
  window.__tvboxInstalled = true;
  if (typeof window.__tvboxVolume !== 'number') {
    window.__tvboxVolume = 0.8;
  }
  if (typeof window.__tvboxUserPaused !== 'boolean') {
    window.__tvboxUserPaused = false;
  }

  // 禁止页面打开原生 controls：Android WebView 在首帧渲染前会绘制巨大的原生播放按钮占位，
  // 桌面端 WebView2 不存在该占位层，这里通过脚本层彻底屏蔽。
  try {
    Object.defineProperty(HTMLMediaElement.prototype, 'controls', {
      configurable: true,
      get: function () { return false; },
      set: function () {}
    });
    var originalSetAttribute = Element.prototype.setAttribute;
    Element.prototype.setAttribute = function (name, value) {
      if (this instanceof HTMLMediaElement && String(name).toLowerCase() === 'controls') {
        return;
      }
      return originalSetAttribute.call(this, name, value);
    };
  } catch (e) {}

  var HIDE_STYLE_ID = '__tvboxHideStyle';
  var HIDE_CSS = [
    'html,body{background:#000 !important;overflow:hidden !important;margin:0 !important;}',
    '#player{position:fixed !important;left:0 !important;top:0 !important;right:0 !important;bottom:0 !important;',
    'width:100vw !important;height:100vh !important;min-width:0 !important;min-height:0 !important;',
    'max-width:none !important;max-height:none !important;margin:0 !important;padding:0 !important;border:0 !important;',
    'z-index:2147483647 !important;background:#000 !important;background-image:none !important;overflow:hidden !important;',
    'transform:none !important;opacity:1 !important;visibility:visible !important;display:block !important;}',
    '#logo_player,#loading_player,#control_bar_player,#pic_in_pic_player,#contextmenu_player,',
    '#player_resolution_bar_player,#timeshift_bar_player,[id^="poster_"],[id^="logo_"],',
    '[id^="player_resolution"],[id^="timeshift_"],[id^="epg_"],[id^="date_"],[id^="program_"],',
    '[id^="control_"],[id^="contextmenu_"]{display:none !important;visibility:hidden !important;',
    'opacity:0 !important;pointer-events:none !important;}',
    'video{width:100% !important;height:100% !important;object-fit:contain !important;}'
  ].join('');

  function ensureHideStyle() {
    if (document.getElementById(HIDE_STYLE_ID)) return;
    var root = document.head || document.documentElement;
    if (!root) return;
    var style = document.createElement('style');
    style.id = HIDE_STYLE_ID;
    style.textContent = HIDE_CSS;
    root.appendChild(style);
  }

  function setImportantStyle(el, prop, value) {
    if (!el || !el.style) return;
    if (el.style.getPropertyValue(prop) === value && el.style.getPropertyPriority(prop) === 'important') return;
    el.style.setProperty(prop, value, 'important');
  }

  function hideElement(el) {
    if (!el || !el.style) return;
    setImportantStyle(el, 'display', 'none');
    setImportantStyle(el, 'visibility', 'hidden');
    setImportantStyle(el, 'opacity', '0');
    setImportantStyle(el, 'pointer-events', 'none');
  }

  function markFirstFrame() {
    if (window.__tvboxFrameReady) return;
    window.__tvboxFrameReady = true;
    try { crop(); } catch (e) {}
  }

  function watchFirstFrame(v) {
    if (!v || v.__tvboxFrameWatched) return;
    v.__tvboxFrameWatched = true;
    try {
      if (typeof v.requestVideoFrameCallback === 'function') {
        v.requestVideoFrameCallback(function () { markFirstFrame(); });
      }
    } catch (e) {}
  }

  function prepareVideo(v) {
    if (!v || !v.style) return;
    try {
      if (v.hasAttribute && v.hasAttribute('controls')) v.removeAttribute('controls');
      if (v.setAttribute) {
        if (v.getAttribute('playsinline') === null) v.setAttribute('playsinline', '');
        if (v.getAttribute('webkit-playsinline') !== 'true') v.setAttribute('webkit-playsinline', 'true');
        if (v.getAttribute('x5-playsinline') !== 'true') v.setAttribute('x5-playsinline', 'true');
        if (v.getAttribute('disablepictureinpicture') === null) v.setAttribute('disablepictureinpicture', '');
      }
      if (!v.disablePictureInPicture) v.disablePictureInPicture = true;
    } catch (e) {}
    setImportantStyle(v, 'width', '100%');
    setImportantStyle(v, 'height', '100%');
    setImportantStyle(v, 'object-fit', 'contain');
    watchFirstFrame(v);
  }

  function crop() {
    ensureHideStyle();
    var player = document.getElementById('player');
    if (!player) return;
    window.__tvboxCropped = true;

    var node = player;
    while (node && node.parentElement && node !== document.body) {
      var parent = node.parentElement;
      var kids = Array.prototype.slice.call(parent.children);
      for (var i = 0; i < kids.length; i++) {
        if (kids[i] !== node) {
          setImportantStyle(kids[i], 'display', 'none');
        }
      }
      node = parent;
    }

    var n = player;
    while (n && n !== document.documentElement) {
      if (n.style) {
        setImportantStyle(n, 'position', 'fixed');
        setImportantStyle(n, 'left', '0');
        setImportantStyle(n, 'top', '0');
        setImportantStyle(n, 'right', '0');
        setImportantStyle(n, 'bottom', '0');
        setImportantStyle(n, 'width', '100vw');
        setImportantStyle(n, 'height', '100vh');
        setImportantStyle(n, 'min-width', '0');
        setImportantStyle(n, 'min-height', '0');
        setImportantStyle(n, 'max-width', 'none');
        setImportantStyle(n, 'max-height', 'none');
        setImportantStyle(n, 'margin', '0');
        setImportantStyle(n, 'padding', '0');
        setImportantStyle(n, 'border', '0');
        setImportantStyle(n, 'background-color', 'rgb(0, 0, 0)');
        setImportantStyle(n, 'background-image', 'none');
        setImportantStyle(n, 'overflow', 'hidden');
        setImportantStyle(n, 'z-index', '2147483647');
        setImportantStyle(n, 'transform', 'none');
        setImportantStyle(n, 'opacity', '1');
        setImportantStyle(n, 'visibility', 'visible');
        setImportantStyle(n, 'display', 'block');
      }
      n = n.parentElement;
    }

    setImportantStyle(document.documentElement, 'overflow', 'hidden');
    setImportantStyle(document.documentElement, 'background-color', 'rgb(0, 0, 0)');
    setImportantStyle(document.documentElement, 'background-image', 'none');
    setImportantStyle(document.body, 'overflow', 'hidden');
    setImportantStyle(document.body, 'background-color', 'rgb(0, 0, 0)');
    setImportantStyle(document.body, 'background-image', 'none');

    var hideExactIds = [
      'logo_player',
      'control_bar_player',
      'loading_player',
      'pic_in_pic_player',
      'contextmenu_player',
      'player_resolution_bar_player',
      'timeshift_bar_player'
    ];
    for (var j = 0; j < hideExactIds.length; j++) {
      hideElement(document.getElementById(hideExactIds[j]));
    }

    var prefixSelectors = [
      '[id^="poster_"]',
      '[id^="logo_"]',
      '[id^="player_resolution"]',
      '[id^="timeshift_"]',
      '[id^="epg_"]',
      '[id^="date_"]',
      '[id^="program_"]',
      '[id^="control_"]',
      '[id^="contextmenu_"]'
    ];
    var hideNodes = document.querySelectorAll(prefixSelectors.join(','));
    for (var k = 0; k < hideNodes.length; k++) {
      hideElement(hideNodes[k]);
    }

    // 只保留视频与官网错误提示，其余播放器浮层一律隐藏。
    var playerChildren = player.children;
    for (var c = 0; c < playerChildren.length; c++) {
      var child = playerChildren[c];
      if (!child || child.tagName === 'VIDEO' || child.tagName === 'SOURCE') continue;
      var childId = child.id || '';
      if (childId.toLowerCase().indexOf('error') !== -1) continue;
      hideElement(child);
    }

    var videos = document.querySelectorAll('#player video, video');
    for (var m = 0; m < videos.length; m++) {
      prepareVideo(videos[m]);
    }
  }

  var cropScheduled = false;
  function scheduleCrop() {
    if (cropScheduled) return;
    cropScheduled = true;
    var run = function () {
      cropScheduled = false;
      try { ensureHideStyle(); crop(); } catch (e) {}
    };
    if (typeof window.requestAnimationFrame === 'function') {
      window.requestAnimationFrame(run);
    } else {
      window.setTimeout(run, 0);
    }
  }

  function attachPlayerObserver() {
    var player = document.getElementById('player');
    if (!player || player.__tvboxObserved) return;
    player.__tvboxObserved = true;
    try {
      var playerObserver = new MutationObserver(function () { scheduleCrop(); });
      playerObserver.observe(player, {
        attributes: true,
        attributeFilter: ['style', 'class'],
        childList: true,
        subtree: true
      });
    } catch (e) {}
    scheduleCrop();
  }

  function installObservers() {
    if (typeof MutationObserver === 'undefined') return;
    if (!window.__tvboxDocumentObserver) {
      try {
        var documentObserver = new MutationObserver(function (mutations) {
          ensureHideStyle();
          if (!window.__tvboxCropped) {
            scheduleCrop();
          } else {
            for (var i = 0; i < mutations.length; i++) {
              var added = mutations[i].addedNodes;
              for (var j = 0; j < added.length; j++) {
                var node = added[j];
                if (node.nodeType !== 1) continue;
                if (node.tagName === 'VIDEO' || node.id === 'player'
                    || (node.querySelector && node.querySelector('video, #player'))) {
                  scheduleCrop();
                  break;
                }
              }
            }
          }
          attachPlayerObserver();
        });
        documentObserver.observe(document, { childList: true, subtree: true });
        window.__tvboxDocumentObserver = documentObserver;
      } catch (e) {}
    }
    attachPlayerObserver();
  }

  function parseResolutionValue(value) {
    if (value === null || typeof value === 'undefined') return 0;
    var match = /(\d+)/.exec(String(value));
    if (!match) return 0;
    var number = parseInt(match[1], 10);
    return isNaN(number) ? 0 : number;
  }

  function forceMaxResolution() {
    var p = window.livePlayerObjs && window.livePlayerObjs['player'];
    if (!p) return;
    var best = 0;
    var arr = p.resolutionArr || [];
    for (var i = 0; i < arr.length; i++) {
      var candidate = parseResolutionValue(arr[i]);
      if (candidate > best) best = candidate;
    }
    if (best === 0) {
      var items = document.querySelectorAll('#player [id^="resolution_item_"]');
      for (var k = 0; k < items.length; k++) {
        var match = /^resolution_item_([^_]+)_player$/.exec(items[k].id);
        if (match) {
          var itemValue = parseResolutionValue(match[1]);
          if (itemValue > best) best = itemValue;
        }
      }
    }
    if (best <= 0) return;
    window.__tvboxMaxRes = String(best);
    if (String(p.resolution) === String(best)) {
      window.__tvboxMaxLocked = true;
      window.__tvboxLastResClickAt = 0;
      return;
    }
    window.__tvboxMaxLocked = false;
    var target = document.getElementById('resolution_item_' + best + '_player');
    if (target) {
      var now = Date.now();
      // 切清晰度会重新加载流，给播放器留出缓冲时间，避免连续重复点击造成反复起播。
      if (!window.__tvboxLastResClickAt || now - window.__tvboxLastResClickAt > 1500) {
        window.__tvboxLastResClickAt = now;
        try { target.click(); } catch (e) {}
      }
    }
  }

  function syncVideo() {
    var videos = document.querySelectorAll('#player video, video');
    if (!videos || videos.length === 0) return;
    for (var i = 0; i < videos.length; i++) {
      var v = videos[i];
      var desired = Number(window.__tvboxVolume);
      if (!isNaN(desired)) {
        if (desired < 0) desired = 0;
        if (desired > 1) desired = 1;
        if (Math.abs(v.volume - desired) > 0.005) {
          try { v.volume = desired; } catch (e) {}
        }
      }
      if (v.muted) {
        try { v.muted = false; } catch (e) {}
      }
      if (!window.__tvboxUserPaused && v.paused) {
        try {
          var promise = v.play();
          if (promise && promise.catch) promise.catch(function () {});
        } catch (e) {}
      }
    }
  }

  function state() {
    var p = window.livePlayerObjs && window.livePlayerObjs['player'];
    var v = document.querySelector('#player video') || document.querySelector('video');
    var frameReady = window.__tvboxFrameReady === true
      || !!(v && v.readyState >= 2 && !v.paused && v.videoWidth > 0 && v.currentTime > 0.05);
    var notice = '';
    try {
      var noticeEl = document.getElementById('error_msg_player')
        || document.querySelector('#player [id*="error"], #player [id*="Error"]');
      if (noticeEl) {
        notice = String(noticeEl.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 120);
      }
    } catch (e) {}
    return {
      url: location.href,
      hasPlayer: !!p,
      hasVideo: !!v,
      readyState: v ? v.readyState : 0,
      paused: v ? v.paused : true,
      width: v ? (v.videoWidth || 0) : 0,
      height: v ? (v.videoHeight || 0) : 0,
      currentTime: v ? (v.currentTime || 0) : 0,
      cropped: window.__tvboxCropped === true,
      frameReady: frameReady,
      notice: notice,
      resolution: p ? String(p.resolution || '') : '',
      maxResolution: window.__tvboxMaxRes || '',
      lockedMax: window.__tvboxMaxLocked === true,
      errorCode: v && v.error ? v.error.code : 0,
      lastError: p ? String(p.lastErrorMsg || '') : '',
      userPaused: window.__tvboxUserPaused === true
    };
  }

  window.__tvboxSetVolume = function (value) {
    var normalized = Number(value);
    if (isNaN(normalized)) normalized = 0.8;
    normalized = Math.max(0, Math.min(1, normalized));
    window.__tvboxVolume = normalized;
    syncVideo();
    return true;
  };

  window.__tvboxSetPaused = function (paused) {
    window.__tvboxUserPaused = !!paused;
    var videos = document.querySelectorAll('#player video, video');
    for (var i = 0; i < videos.length; i++) {
      var v = videos[i];
      try {
        if (paused) {
          v.pause();
        } else {
          var promise = v.play();
          if (promise && promise.catch) promise.catch(function () {});
        }
      } catch (e) {}
    }
    return !!paused;
  };

  var resolutionTimer = null;
  var resolutionWatchStart = 0;
  var resolutionLockedTicks = 0;

  function stopResolutionWatch() {
    if (resolutionTimer) {
      window.clearInterval(resolutionTimer);
      resolutionTimer = null;
    }
  }

  function startResolutionWatch() {
    if (resolutionTimer) return;
    resolutionWatchStart = Date.now();
    resolutionLockedTicks = 0;
    resolutionTimer = window.setInterval(function () {
      if (window.__tvboxUserPaused) return;
      var p = window.livePlayerObjs && window.livePlayerObjs['player'];
      if (p) {
        try { forceMaxResolution(); } catch (e) {}
        try { syncVideo(); } catch (e) {}
        if (window.__tvboxMaxLocked) {
          resolutionLockedTicks++;
        } else {
          resolutionLockedTicks = 0;
        }
      }
      var elapsed = Date.now() - resolutionWatchStart;
      if (resolutionLockedTicks >= 4 || elapsed > 25000) {
        stopResolutionWatch();
      }
    }, 300);
  }

  var cropPassesScheduled = false;
  function scheduleCropPasses() {
    if (cropPassesScheduled) return;
    cropPassesScheduled = true;
    var delays = [0, 300, 800, 1600, 3000, 5000, 8000];
    for (var i = 0; i < delays.length; i++) {
      (function (delay) {
        window.setTimeout(function () {
          try { crop(); } catch (e) {}
        }, delay);
      })(delays[i]);
    }
  }

  function initPageHooks() {
    if (window.__tvboxHooksInstalled) return;
    window.__tvboxHooksInstalled = true;
    try { ensureHideStyle(); } catch (e) {}
    try { installObservers(); } catch (e) {}
    var syncAndCrop = function () {
      try { syncVideo(); } catch (e) {}
      try { crop(); } catch (e) {}
      if (!window.__tvboxMaxLocked) startResolutionWatch();
    };
    document.addEventListener('loadedmetadata', syncAndCrop, true);
    document.addEventListener('canplay', syncAndCrop, true);
    document.addEventListener('playing', syncAndCrop, true);
    window.addEventListener('resize', function () {
      try { crop(); } catch (e) {}
    });
    scheduleCropPasses();
    startResolutionWatch();
  }

  window.__tvboxState = state;
  window.__tvboxTick = function () {
    try { ensureHideStyle(); } catch (e) {}
    try { installObservers(); } catch (e) {}
    try { crop(); } catch (e) {}
    try { forceMaxResolution(); } catch (e) {}
    try { syncVideo(); } catch (e) {}
    if (!window.__tvboxMaxLocked) startResolutionWatch();
    if (document.readyState !== 'loading') {
      initPageHooks();
    }
  };

  try { window.__tvboxTick(); } catch (e) {}
  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initPageHooks, { once: true });
  } else {
    initPageHooks();
  }
  window.addEventListener('load', function () {
    try { crop(); } catch (e) {}
    try { syncVideo(); } catch (e) {}
    scheduleCropPasses();
    if (!resolutionTimer && !window.__tvboxMaxLocked) startResolutionWatch();
  }, { once: true });
  // 低频兜底：仅在清晰度被页面重置时才重新启动短时强制流程，平时不做任何样式写入。
  window.setInterval(function () {
    if (window.__tvboxUserPaused) return;
    var p = window.livePlayerObjs && window.livePlayerObjs['player'];
    if (!p) return;
    if (window.__tvboxMaxRes && String(p.resolution) !== String(window.__tvboxMaxRes)) {
      startResolutionWatch();
    }
  }, 5000);
})();
