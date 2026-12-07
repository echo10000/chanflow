export const DEFAULT_BOARDS = ['wsg', 'w', 'g', 'a', 'v', 'co', 'lit'];
const valid = id => typeof id === 'string' && /^[a-z0-9]{1,12}$/.test(id);

/** Missing storage means the defaults. An empty array means the reader removed every board. */
export function parseBoards(raw) {
  if (raw == null || raw === '') return [...DEFAULT_BOARDS];
  try {
    const list = JSON.parse(raw);
    if (!Array.isArray(list)) return [...DEFAULT_BOARDS];
    const out = [];
    for (const id of list) if (valid(id) && !out.includes(id)) out.push(id);
    return out;
  } catch { return [...DEFAULT_BOARDS]; }
}
export function addBoard(ids, id) { return !valid(id) || ids.includes(id) ? ids : [...ids, id]; }
export function removeBoard(ids, id) { return ids.filter(item => item !== id); }
export function moveBoard(ids, id, delta) {
  const from = ids.indexOf(id), to = from + delta;
  if (from < 0 || to < 0 || to >= ids.length) return ids;
  const next = ids.slice();
  const [item] = next.splice(from, 1);
  next.splice(to, 0, item);
  return next;
}
