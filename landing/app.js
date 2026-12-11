(function () {
  'use strict';

  var RELEASES_URL = 'https://github.com/dezzy-music/dezzy-drop/releases/latest';
  var reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  var steps = Array.prototype.slice.call(document.querySelectorAll('.step[data-target]'));
  var layers = Array.prototype.slice.call(document.querySelectorAll('.screen-layer[data-screen]'));
  var captionEl = document.getElementById('phone-caption');
  var currentScreen = '01-inicio';

  function loadVideoSources(layer) {
    var video = layer.querySelector('video');
    if (!video || video.dataset.loaded === 'true') {
      return video;
    }

    var webmSrc = video.getAttribute('data-src-webm');
    var mp4Src = video.getAttribute('data-src-mp4');

    if (webmSrc) {
      var sWebm = document.createElement('source');
      sWebm.src = webmSrc;
      sWebm.type = 'video/webm';
      video.appendChild(sWebm);
    }

    if (mp4Src) {
      var sMp4 = document.createElement('source');
      sMp4.src = mp4Src;
      sMp4.type = 'video/mp4';
      video.appendChild(sMp4);
    }

    video.dataset.loaded = 'true';
    video.load();
    return video;
  }

  function syncVideoPlayback(layer, shouldPlay) {
    var video = layer.querySelector('video');
    if (!video) {
      return;
    }

    if (reducedMotion.matches || !shouldPlay) {
      video.pause();
      return;
    }

    loadVideoSources(layer);
    var playPromise = video.play();
    if (playPromise && typeof playPromise.catch === 'function') {
      playPromise.catch(function () {
        /* Ignora bloqueos de reproducción automática si el navegador aún no permite reproducir */
      });
    }
  }

  function activateScreen(targetName, captionText) {
    if (targetName === currentScreen) {
      if (captionEl && captionText) {
        captionEl.textContent = captionText;
      }
      return;
    }

    currentScreen = targetName;

    layers.forEach(function (layer) {
      var isMatch = layer.getAttribute('data-screen') === targetName;
      layer.classList.toggle('is-active', isMatch);
      syncVideoPlayback(layer, isMatch);
    });

    if (captionEl && captionText) {
      captionEl.textContent = captionText;
    }
  }

  function initScrollObserver() {
    if (!('IntersectionObserver' in window)) {
      return;
    }

    /* Precarga suave cuando la sección se acerca */
    var preloadObserver = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (!entry.isIntersecting) {
            return;
          }
          var target = entry.target.getAttribute('data-target');
          var layer = document.querySelector('.screen-layer[data-screen="' + target + '"]');
          if (layer && !reducedMotion.matches) {
            loadVideoSources(layer);
          }
          preloadObserver.unobserve(entry.target);
        });
      },
      { rootMargin: '400px 0px' }
    );

    /* Cambio de pantalla al centrar la sección */
    var activeObserver = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (!entry.isIntersecting) {
            return;
          }

          steps.forEach(function (step) {
            step.classList.toggle('is-current', step === entry.target);
          });

          var target = entry.target.getAttribute('data-target');
          var caption = entry.target.getAttribute('data-caption');
          activateScreen(target, caption);
        });
      },
      {
        rootMargin: '-32% 0px -42% 0px',
        threshold: 0.05
      }
    );

    steps.forEach(function (step) {
      preloadObserver.observe(step);
      activeObserver.observe(step);
    });
  }

  function initQrCode() {
    var container = document.getElementById('qr-container');
    if (!container || typeof window.qrcode !== 'function') {
      return;
    }

    var qr = window.qrcode(0, 'M');
    qr.addData(RELEASES_URL);
    qr.make();
    container.innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
  }

  function initCopyButton() {
    var btn = document.getElementById('copy-link-btn');
    var status = document.getElementById('copy-status');
    if (!btn || !status) {
      return;
    }

    btn.addEventListener('click', function () {
      var url = btn.getAttribute('data-url') || RELEASES_URL;
      btn.classList.remove('is-done', 'is-error');
      btn.classList.add('is-loading');
      btn.disabled = true;

      if (!navigator.clipboard || typeof navigator.clipboard.writeText !== 'function') {
        btn.classList.remove('is-loading');
        btn.classList.add('is-error');
        btn.disabled = false;
        status.textContent = 'No se pudo copiar automáticamente. Usa el botón de descarga.';
        return;
      }

      navigator.clipboard.writeText(url).then(
        function () {
          btn.classList.remove('is-loading');
          btn.classList.add('is-done');
          btn.disabled = false;
          status.textContent = 'Enlace copiado al portapapeles.';
        },
        function () {
          btn.classList.remove('is-loading');
          btn.classList.add('is-error');
          btn.disabled = false;
          status.textContent = 'No se pudo copiar el enlace.';
        }
      );
    });
  }

  function handleMotionChange() {
    layers.forEach(function (layer) {
      var isActive = layer.classList.contains('is-active');
      syncVideoPlayback(layer, isActive);
    });
  }

  if (typeof reducedMotion.addEventListener === 'function') {
    reducedMotion.addEventListener('change', handleMotionChange);
  }

  /* Arranca el primer video si no hay movimiento reducido */
  var firstLayer = document.querySelector('.screen-layer[data-screen="01-inicio"]');
  if (firstLayer) {
    syncVideoPlayback(firstLayer, true);
  }

  initScrollObserver();
  initQrCode();
  initCopyButton();
})();
