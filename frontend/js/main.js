// Application controller: owns state, wires events, calls api.js, renders with chart.js & effects.js.
import { api } from './api.js';
import { renderChart } from './chart.js';
import { animateCount, initSpotlight } from './effects.js';
import { $, esc, fmt, toast } from './util.js';

const state = {
  records: [],
  states: [],
  view: 'movie',                       // 'movie' | 'state' | 'compare'
  sort: { key: null, order: 'asc' },
  selected: new Set(),
};

const TITLES = { movie: 'Incidents by movie', state: 'Incidents by state', compare: 'State comparison' };
const previousCounts = new Map();

/* ===== Data Loading ===== */

async function loadStats() {
  try {
    const s = await api.stats();
    animateCount($('#capacity'), s.totalRecords, { format: fmt, suffix: `/${s.capacity}` });
    animateCount($('#incidents'), s.totalIncidents, { format: fmt });
    setSync(true);
  } catch (e) {
    setSync(false);
    toast(e.message, true);
  }
}

async function loadRecords() {
  try {
    state.records = await api.records(state.sort.key, state.sort.order);
  } catch (e) {
    toast(e.message, true);
  }
  renderTable();
}

async function loadChart() {
  $('#chart-title').textContent = TITLES[state.view];
  try {
    let items = [];
    if (state.view === 'compare') {
      if (state.selected.size) items = (await api.compare([...state.selected])).summary;
    } else {
      items = await api.analysis(state.view);
    }
    if (state.view === 'compare' && !state.selected.size) {
      $('#chart').innerHTML = '<p class="empty">Tick one or more states in the left panel to compare them.</p>';
    } else {
      renderChart($('#chart'), items);
    }
  } catch (e) {
    toast(e.message, true);
  }
}

const refreshAll = () => Promise.all([loadStats(), loadRecords(), loadChart()]);

function setSync(ok) {
  $('#sync-dot').className = 'dot ' + (ok ? 'dot--ok' : 'dot--bad');
  $('#sync-label').textContent = ok ? 'CSV synced' : 'Backend offline';
}

/* ===== Rendering ===== */

function renderTable(skipCountAnimationForId = null) {
  $('#rows').innerHTML = state.records.length
    ? state.records.map((r) => `
      <tr data-id="${r.id}">
        <td>${esc(r.movie)}</td>
        <td>${esc(r.state)}</td>
        <td class="num count">${fmt(r.count)}</td>
        <td class="actions">
          <button class="btn btn--sm" data-act="decrease" aria-label="Decrease count" ${r.count === 0 ? 'disabled' : ''}>−</button>
          <button class="btn btn--sm" data-act="increase" aria-label="Increase count">+</button>
          <button class="btn btn--sm btn--danger" data-act="delete">Expunge</button>
        </td>
      </tr>`).join('')
    : '<tr><td colspan="4" class="empty">No records yet.</td></tr>';

  // Count-up table cells from their prior values (skipping optimistic +/- rows so they snap + glow).
  state.records.forEach((r) => {
    const cell = document.querySelector(`tr[data-id="${r.id}"] .count`);
    if (!cell) return;
    const prev = previousCounts.has(r.id) ? previousCounts.get(r.id) : 0;
    cell.dataset.value = String(skipCountAnimationForId === r.id ? r.count : prev);
    animateCount(cell, r.count, { format: fmt });
    previousCounts.set(r.id, r.count);
  });

  document.querySelectorAll('.sort').forEach((b) => {
    const active = b.dataset.key === state.sort.key;
    b.classList.toggle('is-active', active);
    b.dataset.dir = active ? (state.sort.order === 'asc' ? '↑' : '↓') : '';
  });
}

function renderStateList() {
  const q = $('#state-filter').value.trim().toLowerCase();
  $('#state-list').innerHTML = state.states
    .filter((s) => s.toLowerCase().includes(q))
    .map((s) => `<label class="check"><input type="checkbox" value="${esc(s)}" ${state.selected.has(s) ? 'checked' : ''}>${esc(s)}</label>`)
    .join('');
}

/* ===== Actions ===== */

async function adjust(id, action) {
  const rec = state.records.find((r) => r.id === id);
  if (!rec) return;
  const previous = rec.count;
  rec.count += action === 'increase' ? 1 : -1;      // optimistic update
  renderTable(id);
  flash(id);
  try {
    await api.adjust(id, action, 1);
    loadStats();
    loadChart();
  } catch (e) {
    rec.count = previous;                            // roll back
    renderTable(id);
    toast(e.message, true);
  }
}

function flash(id) {
  const el = document.querySelector(`tr[data-id="${id}"] .count`);
  if (!el) return;
  el.classList.remove('flash');
  void el.offsetWidth;
  el.classList.add('flash');
}

async function remove(id, button) {
  if (button.dataset.armed !== 'true') {             // two-step confirm, no browser dialogs
    button.dataset.armed = 'true';
    button.textContent = 'Confirm?';
    setTimeout(() => { if (button.isConnected) { button.dataset.armed = ''; button.textContent = 'Expunge'; } }, 3000);
    return;
  }
  try {
    await api.remove(id);
    previousCounts.delete(id);
    toast('Record expunged.');
    refreshAll();
  } catch (e) {
    toast(e.message, true);
  }
}

async function submitForm(event) {
  event.preventDefault();
  const movie = $('#movie').value.trim();
  const stateName = $('#state').value;
  const count = Number($('#count').value);
  if (!movie || movie.includes(',')) return showMovieError();
  if (!stateName) return toast('Select a state or union territory.', true);
  if (!Number.isInteger(count) || count < 1) return toast('Incidents must be 1 or more.', true);

  try {
    await api.add({ movie, state: stateName, count });
    toast(`Logged ${fmt(count)} incident${count === 1 ? '' : 's'} for ${movie}.`);
    $('#add-form').reset();
    await refreshAll();
  } catch (e) {
    toast(e.message, true);
  }
}

function showMovieError() {
  const v = $('#movie').value;
  $('#movie-error').textContent = !v.trim() ? 'Movie title is required.' : v.includes(',') ? 'Commas are not allowed in titles.' : '';
}

/* ===== Event Wiring & Init ===== */

function bindEvents() {
  $('#add-form').addEventListener('submit', submitForm);
  $('#movie').addEventListener('input', showMovieError);

  $('#rows').addEventListener('click', (e) => {
    const btn = e.target.closest('button[data-act]');
    if (!btn) return;
    const id = btn.closest('tr').dataset.id;
    btn.dataset.act === 'delete' ? remove(id, btn) : adjust(id, btn.dataset.act);
  });

  document.querySelectorAll('.sort').forEach((b) => b.addEventListener('click', () => {
    const key = b.dataset.key;
    state.sort = { key, order: state.sort.key === key && state.sort.order === 'asc' ? 'desc' : 'asc' };
    loadRecords();
  }));

  document.querySelectorAll('.tab').forEach((t) => t.addEventListener('click', () => setView(t.dataset.view)));

  $('#state-list').addEventListener('change', (e) => {
    e.target.checked ? state.selected.add(e.target.value) : state.selected.delete(e.target.value);
    setView('compare');
  });
  $('#state-filter').addEventListener('input', renderStateList);
  $('#clear-compare').addEventListener('click', () => { state.selected.clear(); renderStateList(); loadChart(); });
}

function setView(view) {
  state.view = view;
  document.querySelectorAll('.tab').forEach((t) => t.classList.toggle('is-active', t.dataset.view === view));
  loadChart();
}

async function init() {
  bindEvents();
  initSpotlight();
  try {
    state.states = await api.states();
    $('#state').insertAdjacentHTML('beforeend', state.states.map((s) => `<option>${esc(s)}</option>`).join(''));
    renderStateList();
  } catch (e) {
    toast(e.message, true);
  }
  refreshAll();
}

init();
