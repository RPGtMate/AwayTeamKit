/** Reads the filled PDF sheets of the creator. [fields]: name → text of the form; [runs]: the printed text, in the order in which it was written. */
import { split, escape } from './text.mjs';
const STATS = ['Control', 'Daring', 'Fitness', 'Insight', 'Presence', 'Reason'], SKILLS = ['Command', 'Conn', 'Engineering', 'Medicine', 'Science', 'Security'];
const ICONS = 'systems/sta/assets/compendia/icons/';
const clean = (s) => String(s ?? '').replace(/\s+/g, ' ').trim();
const same = (s) => clean(s).toLowerCase();

/** A talent: its name in the heading font with a colon, and behind it on the same line the text in another font. */
export function talents(runs) {
  const count = {}; for (const r of runs) count[r.font] = (count[r.font] ?? 0) + r.str.length;
  const starts = (i) => i === 0 || Math.abs(runs[i - 1].y - runs[i].y) > 1 || runs[i - 1].x > runs[i].x;
  const head = (i) => { if (!starts(i)) return null; let n = ''; let j = i; for (; j < runs.length && runs[j].font === runs[i].font && Math.abs(runs[j].size - runs[i].size) < .2 && Math.abs(runs[j].y - runs[i].y) < runs[i].size * 2 && j - i < 4; j++) { n = (n + ' ' + runs[j].str).trim(); if (/[:：]$/.test(n)) break; } const next = runs[j + 1];
    return j < runs.length && /[:：]$/.test(n) && next && next.font !== runs[i].font && Math.abs(next.y - runs[j].y) < 1 && Math.abs(next.size - runs[j].size) < .2 && /\p{L}/u.test(n) ? { name: n.slice(0, -1).trim(), next: j + 1, font: runs[i].font, size: runs[i].size } : null; };
  const out = []; let i = 0; let first = null;
  while (i < runs.length) {
    const h = head(i); if (!h || first && h.font !== first.font) { i++; continue; } first ??= h;
    let html = ''; let j = h.next; let last = runs[j]; const body = mostly(runs.slice(h.next, h.next + 12).filter((r) => r.font !== h.font));
    for (; j < runs.length; j++) { const r = runs[j]; if (Math.abs(r.size - h.size) > .2 || j > h.next && starts(j) && head(j)?.font === h.font) break;
      const down = last.y - r.y; if (down > h.size * 1.35) html += '</p><p>'; else if (j > h.next) html += ' ';
      html += r.font === body ? escape(r.str) : r.font === h.font ? `<strong>${escape(r.str)}</strong>` : `<em>${escape(r.str)}</em>`; last = r; }
    out.push({ name: h.name, html: '<p>' + html.replace(/\s+/g, ' ').replace(/ ([.,;:!?)”])/g, '$1').replace(/<\/p><p> /g, '</p><p>').trim() + '</p>' }); i = j;
  }
  return out;
}
const mostly = (rs) => { const c = {}; for (const r of rs) c[r.font] = (c[r.font] ?? 0) + r.str.length; return Object.entries(c).sort((a, b) => b[1] - a[1])[0]?.[0]; };

/** [words]: what the creator calls weapons, qualities and equipment in its languages. */
export function weapon(name, says, dice, words) {
  const parts = clean(says).split(/\s*,\s*/).filter(Boolean); const q = {}; let damage = parseInt(dice, 10); let range = null; let hands = 1; let second = false; let first = false; const unknown = [];
  for (let p of parts) {
    let m = /(\d+)\s*(?:\[CD\]|▲|🅰)?\s*$/u.exec(p); const rank = m ? parseInt(m[1], 10) : 0; const bare = same(p.replace(/\s*\d+\s*(\[.*\]|▲)?\s*$/u, ''));
    const size = /(\d)\s*H$/i.exec(p); if (size) { hands = +size[1]; continue; }
    if (words.range[same(p)]) { range = words.range[same(p)]; continue; }
    const injury = words.injury[bare] ?? words.injury[same(p)]; if (injury) { second = true; q.stun = injury !== 'deadly'; q.deadly = injury !== 'stun'; if (m && !Number.isFinite(damage)) damage = rank; continue; }
    const k = words.quality[bare] ?? words.quality[same(p)]; if (k) { q[k] = /x$/.test(k) ? rank || 1 : true; if (k === 'piercingx') q.piercing = true; if (k === 'viciousx' || k === 'nonlethal' || k === 'knockdown') first = true; continue; }
    if (m && /^\d/.test(p)) { if (!Number.isFinite(damage)) damage = rank; first = true; continue; }
    unknown.push(p);
  }
  const known = words.weapon[same(name)]; range ??= known?.range ?? (q.charge ? 'ranged' : 'melee');
  return { name: clean(name), range, hands, damage: Number.isFinite(damage) ? damage : 0, qualities: q, unknown, edition: second ? 2 : first ? 1 : null, img: ICONS + (known?.icon ?? 'items-core/placeholder.webp') };
}

export function sheet(fields, runs, words) {
  const f = (k) => clean(fields[k]); const lines = (k) => String(fields[k] ?? '').split(/\r\n|\r|\n/).map(clean).filter(Boolean);
  const many = (k) => { const l = []; for (let i = 1; i <= 20; i++) if (f(`${k} ${i}`)) l.push(f(`${k} ${i}`)); return l; };
  if (!('Name' in fields) || !STATS.every((s) => s in fields)) throw Error('pdf');
  const item = (name, type, img, system = {}) => ({ name, type, img, system });
  let focuses = [...lines('Focuses'), ...many('Focus')]; let pastimes = lines('Pastimes');
  focuses = focuses.filter((x) => { const m = words.pastimes.map((w) => same(x).startsWith(w + ':') ? w.length + 1 : 0).find(Boolean); if (m) pastimes.push(clean(x.slice(m))); return !m; });
  const gear = [...split(f('Equipment')), ...many('Equipment')];
  const arms = many('Weapon').length ? [] : lines('Attacks').map((l) => { const i = l.indexOf(':'); return i < 0 ? weapon(l, '', '', words) : weapon(l.slice(0, i), l.slice(i + 1), '', words); });
  for (let i = 1; i <= 8; i++) if (f(`Weapon ${i} name`)) arms.push(weapon(f(`Weapon ${i} name`), f(`Weapon ${i} qualities`), f(`Weapon ${i} dice`), words));
  const which = arms.find((w) => w.edition)?.edition ?? ('Character Role' in fields ? 2 : null);
  const own = 'Character Role' in fields; const fitness = parseInt(f('Fitness'), 10) || 7;
  const stress = parseInt(f('Stress'), 10) || (which === 1 ? fitness + (parseInt(f('Security'), 10) || 0) : fitness);
  const resistance = parseInt(f('Resistance'), 10) || 0;
  const a = { name: f('Name'), type: 'character', img: 'icons/svg/mystery-man.svg', system: {
    notes: resistance ? `<p><strong>${which === 1 ? 'Resistance' : 'Protection'}:</strong> ${resistance}</p>` : '', pronouns: f('Pronouns'), rank: f('Rank'), characterrole: own ? f('Character Role') : f('Assignment'), assignment: own ? f('Assignment') : f('Ship'),
    species: f('Species') || split(f('Traits'))[0] || '', traits: f('Traits'), environment: f('Environment'), upbringing: f('Upbringing'), careerpath: f('Career Path'), experience: f('Experience'),
    careerevents: [f('Career Event 1'), f('Career Event 2')].filter(Boolean).join(', '), pastimes: pastimes.join(', '), reputation: parseInt(f('Reputation'), 10) || 0, reprimand: parseInt(f('Reprimands'), 10) || 0,
    attributes: Object.fromEntries(STATS.map((s) => [s.toLowerCase(), { value: f(s) }])), disciplines: Object.fromEntries(SKILLS.map((s) => [s.toLowerCase(), { value: f(s) || 0 }])), stress: { value: stress, max: stress }, determination: { value: 1, max: 3 } },
  items: [
    ...[...lines('Values'), ...many('Value')].map((x) => item(x, 'value', ICONS + 'values-core/value-core.svg', { used: false })),
    ...focuses.map((x) => item(x, 'focus', ICONS + 'focuses-core/focus-core.svg')),
    ...gear.map((x) => item(x, 'item', ICONS + (words.gear[same(x)] ?? 'items-core/placeholder.webp'), { quantity: 1 })),
    ...talents(runs).map((x) => item(x.name, 'talent', ICONS + 'talents-core/talent-core.svg', { description: x.html, talenttype: { typeenum: /\(Species Ability\)$/.test(x.name) ? 'species' : 'general', description: '', minimum: 0 } })),
    ...arms.map((w) => item(w.name, which === 1 ? 'characterweapon' : 'characterweapon2e', w.img, { damage: w.damage, severity: w.damage, range: w.range, hands: w.hands, qualities: w.qualities, description: w.unknown.length ? `<p>${escape(w.unknown.join(', '))}</p>` : '' })) ] };
  return { actor: a, edition: which };
}

/** [pdfjs] is the library, so that the tests can use it outside of Foundry. */
export async function read(bytes, pdfjs, options = {}) {
  const doc = await pdfjs.getDocument({ data: bytes, isEvalSupported: false, verbosity: 0, ...options }).promise; const fields = {}; const runs = [];
  try { for (let n = 1; n <= Math.min(doc.numPages, 4); n++) { const page = await doc.getPage(n);
    for (const a of await page.getAnnotations()) if (a.fieldName && a.fieldType === 'Tx' && !fields[a.fieldName]) fields[a.fieldName] = Array.isArray(a.fieldValue) ? a.fieldValue.join('\n') : a.fieldValue ?? '';
    for (const i of (await page.getTextContent()).items) if (i.str?.trim()) runs.push({ str: i.str.trim(), font: i.fontName, size: Math.hypot(i.transform[2], i.transform[3]), x: i.transform[4], y: i.transform[5] }); }
  } finally { await doc.destroy(); }
  return { fields, runs };
}
