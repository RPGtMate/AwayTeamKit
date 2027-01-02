// MODULES=node_modules-of-the-creator node build.mjs PATH_OF_THE_CREATOR (its folder WebTools): makes the folder "made", which tools/extension.py signs and packs.
import fs from 'node:fs'; import path from 'node:path'; import { createRequire } from 'node:module'; import { pathToFileURL, fileURLToPath } from 'node:url'; import { index } from './src/localize.mjs';
process.chdir(path.dirname(fileURLToPath(import.meta.url))); const MODULES = path.resolve(process.env.MODULES ?? 'node_modules'); const from = (n) => [path.resolve('node_modules'), MODULES].map((d) => path.join(d, n)).find((d) => fs.existsSync(d)) ?? (() => { throw Error('not there: ' + n); })();
const { build } = createRequire(import.meta.url)(from('esbuild')); const C = path.resolve(process.argv[2]); const T = path.join(C, 'src/i18n/locales');
const all = Object.fromEntries(fs.readdirSync(T).filter((l) => fs.existsSync(path.join(T, l, 'translations.json'))).map((l) => [l, JSON.parse(fs.readFileSync(path.join(T, l, 'translations.json'), 'utf8'))]));
fs.rmSync('made', { recursive: true, force: true }); fs.mkdirSync('made', { recursive: true }); fs.mkdirSync('texts', { recursive: true }); fs.writeFileSync('texts/en.json', JSON.stringify(all.en));
const w = { range: {}, injury: {}, quality: {}, weapon: {}, gear: {}, pastimes: ['pastimes', 'pastime'] }; const same = (s) => s.replace(/\s*\{\{.*?\}\}\s*/g, '').trim().toLowerCase();
const Q = { area: 'area', charge: 'charge', cumbersome: 'cumbersome', deadly: 'deadly', debilitating: 'debilitating', hidden: 'hiddenx', intense: 'intense', knockdown: 'knockdown', nonLethal: 'nonlethal', piercing: 'piercingx', vicious: 'viciousx', accurate: 'accurate' };
const source = fs.readFileSync(path.join(C, 'src/helpers/weapons.ts'), 'utf8'); const kinds = {};
for (const m of source.matchAll(/createCharacterWeapon\(\s*i18next\.t\('([^']+)'\)([\s\S]*?)WeaponType\.(\w+)/g)) if (m[2].length < 400) kinds[m[1]] ??= m[3] === 'MELEE' ? 'melee' : 'ranged';
const icons = { 'Weapon.personal.strike.name': 'weapons-core/unarmed-strike.webp', 'Weapon.personal.phaser1.name': 'weapons-core/phaser-type-1.webp', 'Weapon.personal.phaser2.name': 'weapons-core/phaser-type-2.webp', 'Weapon.personal.batleth.name': 'weapons-core/bat-leth.webp' };
for (const t of Object.values(all)) { const put = (to, key, v) => { if (t[key]) to[same(t[key])] ??= v; };
  put(w.range, 'Weapon.common.melee', 'melee'); put(w.range, 'Weapon.common.ranged', 'ranged');
  for (const k of Object.keys(t).filter((k) => k.startsWith('InjuryType.'))) put(w.injury, k, /or/i.test(k) ? 'both' : /deadly/i.test(k) ? 'deadly' : 'stun');
  for (const [k, v] of Object.entries(Q)) put(w.quality, `Weapon.quality.${k}.name`, v);
  for (const [k, v] of Object.entries(kinds)) put(w.weapon, k, { range: v, icon: icons[k] });
  put(w.gear, 'Equipment.communicator', 'items-core/communicator.webp'); put(w.gear, 'Equipment.tricorder', 'items-core/tricorder.webp');
  for (const k of Object.keys(t).filter((k) => /pastimes?$/i.test(k))) if (!w.pastimes.includes(same(t[k]))) w.pastimes.push(same(t[k])); }
fs.writeFileSync('texts/words.json', JSON.stringify(w));
// The names of ranks as they stand in the creator's code differ from its English texts ("Lieutenant (Junior Grade)").
const ranks = {}; for (const m of fs.readFileSync(path.join(C, 'src/helpers/ranks.ts'), 'utf8').matchAll(/new RankModel\(\s*Rank\.(\w+),\s*(['"])(.+?)\2/g)) { const k = `Rank.${m[1] === m[1].toUpperCase() ? m[1].toLowerCase() : m[1][0].toLowerCase() + m[1].slice(1)}.name`; if (all.en[k]) ranks[m[3]] ??= k; }
const names = index(all, ranks); fs.writeFileSync('texts/names.json', JSON.stringify(names)); console.log(Object.keys(names.names).length, 'names', Object.keys(names.rules).length, 'rules', Object.keys(ranks).length, 'ranks');
fs.writeFileSync('texts/focus.json', JSON.stringify(Object.fromEntries(Object.entries(all).map(([l, t]) => [l, Object.fromEntries(Object.entries(t).filter(([k]) => k.startsWith('Focus.')))]))));
const plugin = { name: 'texts', setup(b) { b.onResolve({ filter: /^texts\// }, (a) => ({ path: path.resolve(a.path) })); } };
const common = { bundle: true, minify: true, platform: 'browser', define: { 'process.env.NODE_ENV': '"production"', global: 'globalThis' }, legalComments: 'none', alias: { creator: path.join(C, 'src') }, nodePaths: [path.resolve('node_modules'), MODULES], loader: { '.png': 'empty', '.svg': 'empty', '.webp': 'empty' }, plugins: [plugin], metafile: true };
// For web views before 98: a copy that keeps bytes, maps, sets, dates and errors, as the PDF reader needs them.
const CLONE = `if (!window.structuredClone) window.structuredClone = (v) => { const seen = new Map(); const copy = (x) => { if (typeof x !== 'object' || x === null) return x; if (seen.has(x)) return seen.get(x); let y;
if (x instanceof ArrayBuffer) y = x.slice(0); else if (ArrayBuffer.isView(x)) y = x instanceof DataView ? new DataView(copy(x.buffer), x.byteOffset, x.byteLength) : new x.constructor(x); else if (x instanceof Date) y = new Date(x); else if (x instanceof RegExp) y = new RegExp(x.source, x.flags);
if (y) { seen.set(x, y); return y; } if (x instanceof Map) { y = new Map(); seen.set(x, y); x.forEach((b, a) => y.set(copy(a), copy(b))); return y; } if (x instanceof Set) { y = new Set(); seen.set(x, y); x.forEach((a) => y.add(copy(a))); return y; }
if (x instanceof Error) { y = new Error(x.message); y.name = x.name; seen.set(x, y); return y; } y = Array.isArray(x) ? new Array(x.length) : {}; seen.set(x, y); for (const k of Object.keys(x)) y[k] = copy(x[k]); return y; }; return copy(v); };`;
const r = await build({ ...common, entryPoints: ['src/page.mjs'], format: 'iife', target: 'chrome90', outfile: 'made/import.js', banner: { js: CLONE } });
await build({ ...common, entryPoints: ['src/take.mjs'], format: 'esm', platform: 'node', target: 'node22', outfile: 'texts/take.mjs' });
fs.copyFileSync('page/index.html', 'made/index.html');
// Whose work is inside: every package that went into the bundle, with its licence.
const packs = new Map([['STA character creator (github.com/bcholmes/sta-char-creator)', fs.existsSync(path.join(C, 'LICENSE')) ? C : path.dirname(C)]]);
for (const f of Object.keys(r.metafile.inputs)) { const m = /^(.*node_modules\/((?:@[^/]+\/)?[^/]+))\//.exec(f); if (m) packs.set(m[2], path.resolve(m[1])); }
let legal = 'The extension itself: MIT, like AwayTeamKit. Inside are parts of these projects:\n'; for (const [n, d] of packs) { const l = fs.readdirSync(d).find((x) => /^licen[cs]e/i.test(x)); const j = fs.existsSync(path.join(d, 'package.json')) ? JSON.parse(fs.readFileSync(path.join(d, 'package.json'))) : {}; legal += `\n==== ${n} ${j.version ?? ''} ${typeof j.license === 'string' ? j.license : ''}\n${l ? fs.readFileSync(path.join(d, l), 'utf8').trim() : 'Licence as named above; ' + (typeof j.author === 'string' ? j.author : j.author?.name ?? '')}\n`; }
fs.writeFileSync('made/LICENCES.txt', legal); for (const f of fs.readdirSync('made')) console.log(f, Math.round(fs.statSync('made/' + f).size / 1024), 'KB');
