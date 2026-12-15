// Vertical histogram with 10 dashed threshold levels, capped centered bars, and glass hover tooltips.
import { esc, fmt } from './util.js';

const LEVELS = 10;

/* ===== Histogram Renderer ===== */

/**
 * Renders an animated vertical bar chart inside `el` for the given `{ name, count, percentage }[]` items.
 */
export function renderChart(el, items) {
  if (!items.length) {
    el.innerHTML = '<p class="empty">No incidents on file. Log one from the left panel.</p>';
    return;
  }

  const max = Math.max(...items.map((i) => i.count));
  const axisMax = Math.max(LEVELS, Math.ceil(max / LEVELS) * LEVELS);

  // Dashed horizontal threshold gridlines (10 levels).
  const lines = Array.from({ length: LEVELS }, (_, k) => {
    const level = k + 1;
    return `<div class="gridline" style="bottom:${level * 10}%"><span>${fmt((axisMax * level) / LEVELS)}</span></div>`;
  }).join('');

  // Bars animate from 0 to --bar-h; the top-ranked bar(s) receive the gold highlight.
  const bars = items.map((i) => {
    const heightPct = (i.count / axisMax) * 100;
    const isTop = max > 0 && i.count === max;
    const tip = `${esc(i.name)}: ${fmt(i.count)} incident${i.count === 1 ? '' : 's'} (${i.percentage}%)`;

    return `
      <div class="bar-col" tabindex="0">
        <div class="bar${isTop ? ' bar--top' : ''}" style="--bar-h:${heightPct}%">
          <em>${fmt(i.count)}</em>
          <span class="bar__tip" role="tooltip">${tip}</span>
        </div>
      </div>`;
  }).join('');

  // Keep x-axis labels horizontal for <= 6 bars and rotated only for denser charts.
  const labelMode = items.length <= 6 ? 'is-horizontal' : 'is-rotated';
  const labels = items.map((i) => `<span title="${esc(i.name)}">${esc(i.name)}</span>`).join('');
  const minWidth = items.length <= 6 ? '100%' : `${items.length * 56 + 60}px`;

  el.innerHTML = `
    <div class="chart__scroll">
      <div class="chart__inner" style="min-width:${minWidth}">
        <div class="plot">${lines}<div class="bars">${bars}</div></div>
        <div class="labels ${labelMode}">${labels}</div>
      </div>
    </div>`;
}
