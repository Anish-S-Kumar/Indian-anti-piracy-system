// Visual micro-effects: panel cursor spotlight (--mx / --my) and number count-up animation.

const reducedMotion = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;

/* ===== Cursor Spotlight ===== */

/**
 * Tracks pointer movement across glass panels and updates CSS variables
 * --mx and --my relative to each hovered panel's bounding box.
 */
export function initSpotlight() {
  if (reducedMotion()) return;

  const panels = document.querySelectorAll('.panel');
  if (!panels.length) return;

  let frame = 0;
  let lastEvent = null;

  const update = () => {
    frame = 0;
    if (!lastEvent) return;
    const { clientX, clientY } = lastEvent;

    panels.forEach((panel) => {
      const rect = panel.getBoundingClientRect();
      panel.style.setProperty('--mx', `${clientX - rect.left}px`);
      panel.style.setProperty('--my', `${clientY - rect.top}px`);
    });
  };

  window.addEventListener('pointermove', (event) => {
    lastEvent = event;
    if (!frame) {
      frame = requestAnimationFrame(update);
    }
  }, { passive: true });
}

/* ===== Count-Up Numbers ===== */

const activeFrames = new WeakMap();

/**
 * Animates a numeric element from its previous value to the target integer,
 * preserving Indian locale formatting and an optional trailing suffix (e.g. "/500").
 */
export function animateCount(el, target, { format = (n) => String(n), suffix = '', duration = 420 } = {}) {
  if (!el) return;
  const end = Number(target);
  if (!Number.isFinite(end)) {
    el.textContent = `${target}${suffix}`;
    return;
  }

  const prevFrame = activeFrames.get(el);
  if (prevFrame) cancelAnimationFrame(prevFrame);

  const start = Number(el.dataset.value);
  el.dataset.value = String(end);

  if (reducedMotion() || !Number.isFinite(start) || start === end) {
    el.textContent = `${format(end)}${suffix}`;
    return;
  }

  const t0 = performance.now();
  const step = (now) => {
    const p = Math.min(1, (now - t0) / duration);
    // Ease-out cubic for a crisp, restrained settle.
    const eased = 1 - Math.pow(1 - p, 3);
    const current = Math.round(start + (end - start) * eased);
    el.textContent = `${format(current)}${suffix}`;
    if (p < 1) {
      activeFrames.set(el, requestAnimationFrame(step));
    } else {
      activeFrames.delete(el);
    }
  };

  activeFrames.set(el, requestAnimationFrame(step));
}
