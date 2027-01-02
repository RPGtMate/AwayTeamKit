/** Takes a share link, an exported file of Foundry or a filled PDF sheet and gives the codes of the creator's links, which is how the PADD keeps its crew. Nothing here needs the network. */
import { start, unpack, pack, sheetOf, back } from './back'; import { translator } from './localize.mjs'; import { read, sheet } from './sheet.mjs';
import english from 'texts/en.json'; import names from 'texts/names.json'; import words from 'texts/words.json'; import focus from 'texts/focus.json';
const LINK = /[?&]s=([A-Za-z0-9_\-=+/%]{20,})/; const SHIPS = ['starship', 'simple', 'soloStarship'];
let begun = null; const ready = () => begun ??= start(english); const inEnglish = (a, v) => translator(names, english, english).actor(a, v);
/** The creator keeps a focus as plain text, everything else by its key. So a focus that it has itself is put into the wanted language here; what somebody made up stays. */
function speak(data, lang) {
  const say = (s) => { const k = typeof s === 'string' && names.names[s.trim().toLowerCase()]?.find((x) => x.startsWith('Focus.')); return k ? focus[lang]?.[k] ?? focus.en[k] ?? s : s; };
  const walk = (o) => { if (Array.isArray(o)) o.forEach(walk); else if (o && typeof o === 'object') for (const [k, v] of Object.entries(o)) if (k === 'focus') o[k] = say(v); else if (k === 'focuses' && Array.isArray(v)) o[k] = v.map(say); else if (k === 'improvements' && Array.isArray(v)) { for (const i of v) if (i?.choice === 'Focus') { i.value = say(i.value); if (i.remove) i.remove = say(i.remove); } walk(v); } else walk(v); };
  walk(data); return data;
}
/** 1 or 2: the older kind of export says it nowhere, but Stress differs. */
function edition(a) { const has = (t) => a.items.some((i) => i?.type === t); const n = (x) => parseInt(x?.value ?? x, 10) || 0; if (has('characterweapon2e') || a.items.some((i) => /\(Species Ability\)/.test(i?.name))) return 2; return has('characterweapon') && parseInt(a.system.stress?.max, 10) === n(a.system.attributes?.fitness) + n(a.system.disciplines?.security) ? 1 : 2; }
const code = (s) => decodeURIComponent(s).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const shown = (r, lang) => { const { data, ...x } = r; const old = JSON.stringify(data); speak(data, lang); return JSON.stringify(data) === old && x.code ? x : { ...x, code: pack(data) }; };
function byLink(s) { const c = code(s); const data = unpack(c); if (!data || typeof data !== 'object' || !data.stereotype) throw Error('link'); return { name: String(data.name ?? ''), ship: SHIPS.includes(data.stereotype), code: c, left: [], data }; }
const sorted = (a, t) => a.items.filter((i) => i?.type === t && typeof i.name === 'string').map((i) => i.name.replace(/\s+/g, ' ').trim().toLowerCase()).sort().join('|');
/** What counts when a character has been played in Foundry after the export. */
const gist = (a) => JSON.stringify([['attributes', 'disciplines'].map((k) => Object.entries(a.system[k] ?? (k === 'disciplines' ? a.system.departments : null) ?? {}).map(([n, v]) => n + parseInt(v?.value ?? v, 10)).sort()), ['value', 'focus', 'talent'].map((t) => sorted(a, t))]);
export function actor(a, lang) {
  if (!a || typeof a !== 'object' || !a.system || !Array.isArray(a.items)) throw Error('file'); const s = LINK.exec(typeof a.system.notes === 'string' ? a.system.notes.replace(/&amp;/g, '&') : '')?.[1];
  let made = null; if (s) try { made = byLink(s); } catch { /* a cut link: the sheet itself still says enough */ }
  if (a.type !== 'character') { if (made) return shown(made, lang); throw Error('ship'); }
  const v = made?.data.version ?? edition(a); const now = inEnglish(a, v);
  if (made?.data.stereotype === 'mainCharacter' || !made) { const r = made && gist(inEnglish(sheetOf(made.data), v)) === gist(now) ? null : back(now, v); if (!r) return shown(made, lang); const x = shown({ name: r.data.name, ship: false, left: r.left, rebuilt: true, data: r.data }, lang); return made ? { ...x, made: shown(made, lang).code } : x; }
  return shown(made, lang);
}
export async function take(bytes, lang, pdf, options) {
  await ready(); const head = new TextDecoder('latin1').decode(bytes.subarray(0, 1024));
  if (head.includes('%PDF-')) { const g = await read(bytes, pdf, options); const s = sheet(g.fields, g.runs, words); const v = s.edition ?? 2; const r = back(inEnglish(s.actor, v), v); return [shown({ name: r.data.name, ship: false, left: r.left, rebuilt: true, data: r.data }, lang)]; }
  const text = new TextDecoder().decode(bytes).trim(); if (/^[[{]/.test(text)) { const j = JSON.parse(text); return (Array.isArray(j) ? j : [j]).slice(0, 50).map((a) => actor(a, lang)); }
  const all = [...text.matchAll(new RegExp(LINK, 'g'))].slice(0, 50).map((m) => shown(byLink(m[1]), lang)); if (!all.length) throw Error('file'); return all;
}
export const api = { sheetOf, unpack, pack };
