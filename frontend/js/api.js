// The only file that talks to the backend. Every function returns parsed JSON or throws Error(message).
import { API_BASE } from './config.js';

async function request(path, options = {}) {
  let res;
  try {
    res = await fetch(API_BASE + path, { headers: { 'Content-Type': 'application/json' }, ...options });
  } catch {
    throw new Error('Cannot reach the backend. Start the Spring Boot server on port 8080.');
  }
  if (res.status === 204) return null;
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `Request failed (${res.status})`);
  return data;
}

const json = (method, body) => ({ method, body: JSON.stringify(body) });

export const api = {
  states: () => request('/states'),
  stats: () => request('/stats'),
  records: (sortBy, order) => request('/records' + (sortBy ? `?sortBy=${sortBy}&order=${order}` : '')),
  add: (record) => request('/records', json('POST', record)),
  remove: (id) => request(`/records/${id}`, { method: 'DELETE' }),
  adjust: (id, action, amount = 1) => request(`/records/${id}`, json('PATCH', { action, amount })),
  analysis: (type) => request(`/analysis/${type}`),
  compare: (states) => request('/compare', json('POST', states)),
};
