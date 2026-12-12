// Vertical histogram with 10 dashed threshold levels (replaces the C ASCII '*' chart).
import { esc, fmt } from './util.js';

const LEVELS = 10;

export function renderChart(el, items) {
  if (!items.length) {
    el.innerHTML = '<p class="empty">No incidents on file. Log one from the left panel.</p>';
    return;
  }
  const max = Math.max(...items.map((i) => i.count));
  const axisMax = Math.max(LEVELS, Math.ceil(max / LEVELS) * LEVELS);

  const lines = Array.from({ length: LEVELS }, (_, k) => {
    const level = k + 1;
    return `<div class="gridline" style="bottom:${level * 10}%"><span>${fmt((axisMax * level) / LEVELS)}</span></div>`;
  }).join('');

  const bars = items.map((i) => `
    <div class="bar-col" data-tip="${esc(i.name)}: ${fmt(i.count)} incidents (${i.percentage}%)">
      <div class="bar" style="height:${(i.count / axisMax) * 100}%"><em>${fmt(i.count)}</em></div>
    </div>`).join('');

  const labels = items.map((i) => `<span title="${esc(i.name)}">${esc(i.name)}</span>`).join('');
  const width = Math.max(items.length * 48, 320);

  el.innerHTML = `
    <div class="chart__scroll">
      <div class="chart__inner" style="min-width:${width + 44}px">
        <div class="plot">${lines}<div class="bars">${bars}</div></div>
        <div class="labels">${labels}</div>
      </div>
    </div>`;
}
