// Dezzy landing boceto: the crossfader, the night behind the hero, the feature switcher, the QR.
(() => {
  document.documentElement.classList.add('js');
  const calm = matchMedia('(prefers-reduced-motion: reduce)');

  // CrossMix fader: moves the two levels and the hero's colour
  const hero = document.querySelector('.hero');
  const fader = document.getElementById('xfade');
  const la = document.querySelector('[data-level-a]');
  const lb = document.querySelector('[data-level-b]');
  if (hero && fader) {
    const set = () => {
      const v = Number(fader.value);
      // equal-power curve, like a real crossfader
      const a = Math.round(Math.cos((v / 100) * Math.PI / 2) * 100);
      const b = Math.round(Math.sin((v / 100) * Math.PI / 2) * 100);
      la.textContent = a;
      lb.textContent = b;
      hero.style.setProperty('--mix', (v / 100).toFixed(2));
      fader.setAttribute('aria-valuetext',
        v < 15 ? 'Suena Amazing Grace' : v > 85 ? 'Suena Maple Leaf Rag' : `Mezclando: ${a} y ${b}`);
    };
    fader.addEventListener('input', set);
    set();
  }

  // The night: slow streaks of light that lean from teal to amber with the fader
  const cv = document.querySelector('[data-night]');
  if (cv && hero) {
    const ctx = cv.getContext('2d');
    const css = getComputedStyle(document.documentElement);
    const teal = css.getPropertyValue('--color-accent').trim();
    const amber = css.getPropertyValue('--color-amber').trim();
    let w = 0, h = 0, raf = 0, visible = true;
    const streaks = Array.from({ length: 14 }, (_, i) => ({
      y: Math.random(), x: Math.random(), len: 0.15 + Math.random() * 0.35,
      speed: 0.00025 + Math.random() * 0.0006, side: i % 2,
    }));
    const size = () => {
      const r = devicePixelRatio || 1;
      w = cv.clientWidth; h = cv.clientHeight;
      cv.width = w * r; cv.height = h * r;
      ctx.setTransform(r, 0, 0, r, 0, 0);
    };
    const draw = () => {
      ctx.clearRect(0, 0, w, h);
      const mix = Number(getComputedStyle(hero).getPropertyValue('--mix')) || 0;
      for (const s of streaks) {
        const x = s.x * w, y = s.y * h, len = s.len * w;
        const g = ctx.createLinearGradient(x - len, y, x, y);
        ctx.globalAlpha = 0.18 * (s.side ? mix : 1 - mix) + 0.03;
        g.addColorStop(0, 'transparent');
        g.addColorStop(1, s.side ? amber : teal);
        ctx.strokeStyle = g;
        ctx.lineWidth = 1.5;
        ctx.beginPath(); ctx.moveTo(x - len, y); ctx.lineTo(x, y); ctx.stroke();
      }
      ctx.globalAlpha = 1;
    };
    const tick = () => {
      for (const s of streaks) { s.x += s.speed; if (s.x - s.len > 1) { s.x = 0; s.y = Math.random(); } }
      draw();
      raf = requestAnimationFrame(tick);
    };
    const run = () => {
      cancelAnimationFrame(raf);
      if (visible && !calm.matches) raf = requestAnimationFrame(tick); else draw();
    };
    new ResizeObserver(() => { size(); draw(); }).observe(cv);
    new IntersectionObserver(([e]) => { visible = e.isIntersecting; run(); }).observe(hero);
    calm.addEventListener('change', run);
    fader && fader.addEventListener('input', () => { if (calm.matches || !visible) draw(); });
    size(); run();
  }

  // Feature switcher: tabs with arrow keys
  const sw = document.querySelector('[data-switcher]');
  if (sw) {
    const tabs = [...sw.querySelectorAll('[role="tab"]')];
    const pick = (t, focus) => {
      for (const o of tabs) {
        const on = o === t;
        o.setAttribute('aria-selected', on);
        o.tabIndex = on ? 0 : -1;
        document.getElementById(o.getAttribute('aria-controls')).hidden = !on;
      }
      if (focus) t.focus();
    };
    tabs.forEach((t, i) => {
      t.addEventListener('click', () => pick(t));
      t.addEventListener('keydown', (e) => {
        const n = { ArrowDown: 1, ArrowRight: 1, ArrowUp: -1, ArrowLeft: -1 }[e.key];
        if (e.key === 'Home') { e.preventDefault(); pick(tabs[0], true); }
        else if (e.key === 'End') { e.preventDefault(); pick(tabs[tabs.length - 1], true); }
        else if (n) { e.preventDefault(); pick(tabs[(i + n + tabs.length) % tabs.length], true); }
      });
    });
    pick(tabs.find((t) => t.getAttribute('aria-selected') === 'true') || tabs[0]);
  }

  // QR to the latest release, drawn here, no outside service
  const box = document.querySelector('[data-qr]');
  if (box && window.qrcode) {
    const q = qrcode(0, 'M');
    q.addData('https://github.com/dezzy-music/dezzy-drop/releases/latest');
    q.make();
    box.innerHTML = q.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
  }
})();
