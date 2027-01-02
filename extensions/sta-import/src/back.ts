// The way back: from what stands on a sheet to a character of the creator (its code: ISC, B.C. Holmes and Christoffer Lundberg).
// The creator keeps the steps of the lifepath, a sheet has only their sum. For such characters the creator has a mode with fixed values ("legacyMode", switched on by the list "focuses").
import { marshaller } from 'creator/helpers/marshaller';
import { FoundryVttExporter } from 'creator/vtt/foundryVttExporter';
import { FoundryPluginType } from 'creator/vtt/foundryPluginType';
import { CharacterType, CharacterTypeModel } from 'creator/common/characterType';
import { SpeciesHelper } from 'creator/helpers/species';
import { Species } from 'creator/helpers/speciesEnum';
import { RanksHelper, Rank } from 'creator/helpers/ranks';
import { RolesHelper, Role } from 'creator/helpers/roles';
import { EnvironmentsHelper, Environment } from 'creator/helpers/environments';
import { UpbringingsHelper, EarlyOutlook } from 'creator/helpers/upbringings';
import { CareersHelper } from 'creator/helpers/careers';
import { Career } from 'creator/helpers/careerEnum';
import { CareerEventsHelper } from 'creator/helpers/careerEvents';
import { TracksHelper } from 'creator/helpers/tracks';
import { Track } from 'creator/helpers/trackEnum';
import { TalentsHelper } from 'creator/helpers/talents';
import { BorgImplants, BorgImplantType } from 'creator/helpers/borgImplant';
import { SpeciesAbilityList } from 'creator/helpers/speciesAbility';
import { Base64 } from 'js-base64';
import { deflate, Inflate } from 'pako';
import i18next from 'i18next';

export async function start(english: Record<string, string>) { await i18next.init({ lng: 'en', fallbackLng: 'en', keySeparator: false, resources: { en: { translation: english } }, interpolation: { escapeValue: false } } as any); }
/** The data inside "view?s=…". Bounded, so that a small link cannot fill the memory. */
export function unpack(s: string): any {
  if (!s || s.length > 1_000_000) throw Error('link');
  const inflater = new Inflate(); const chunks: Uint8Array[] = []; let length = 0;
  (inflater as any).onData = (c: Uint8Array) => { length += c.length; if (length > 4_000_000) throw Error('link'); chunks.push(c); };
  inflater.push(Base64.toUint8Array(s), true); if (inflater.err) throw Error('link');
  const all = new Uint8Array(length); let at = 0; for (const c of chunks) { all.set(c, at); at += c.length; }
  return JSON.parse(new TextDecoder().decode(all));
}
export const pack = (data: any) => Base64.fromUint8Array(deflate(new TextEncoder().encode(JSON.stringify(data))), true);
/** What the creator itself puts on a sheet for this character. */
export const sheetOf = (data: any): any => FoundryVttExporter.instance.exportCharacter(marshaller.decodeCharacter(data), FoundryPluginType.Standard);

const same = (s: any) => String(s ?? '').replace(/[’‘`]/g, "'").replace(/\s+/g, ' ').trim().toLowerCase();
const numbers = (e: any) => Object.keys(e).filter((k) => !isNaN(Number(k))).map(Number);
const ATTRIBUTES = ['Control', 'Daring', 'Fitness', 'Insight', 'Presence', 'Reason'], DEPARTMENTS = ['Command', 'Conn', 'Engineering', 'Security', 'Medicine', 'Science'];
const value = (x: any) => parseInt(x?.value ?? x, 10);

function species(text: string, version: number) {
  const find = (s: string) => { const k = same(s); if (!k) return undefined; const all = numbers(Species).filter((n) => { const m = SpeciesHelper.getSpeciesByType(n); return m && n !== Species.Custom && (same(m.name) === k || same(m.localizedName) === k); });
    const second = (n: number) => /_2E$/i.test(Species[n]); const able = (n: number) => !!SpeciesAbilityList.instance.getBySpecies(n); return (version > 1 ? all.find((n) => second(n) && able(n)) ?? all.find(able) ?? all.find(second) : all.find((n) => !second(n))) ?? all[0]; };
  let m = /^(.+?)\s*\((?:originally|once)\s+(.+?)\)$/i.exec(text.trim()); const original = m && find(m[2]); if (m) text = m[1];
  const whole = find(text); const parts = whole === undefined ? text.split(/\s*\/\s*/) : [text]; const first = whole ?? find(parts[0]); const mixed = parts[1] ? find(parts[1]) : undefined;
  if (first === undefined) return text.trim() ? { primary: 'Custom', customName: text.trim() } : undefined;
  return { primary: Species[first], ...(mixed !== undefined ? { mixed: Species[mixed] } : {}), ...(original !== undefined && original !== null ? { original: Species[original as number] } : {}) };
}
/** A talent as it is written on a sheet: "Bold: Command", "Tough [x2]", "Advisor". Null: the creator does not know it. */
function talents(name: string): any[] | null {
  let s = name.trim(); let times = 1; let m = /\s*\[?[x×]\s*(\d)\]?$/i.exec(s); if (m) { times = +m[1]; s = s.slice(0, m.index).trim(); }
  const extra: any = {}; const models = (TalentsHelper as any).getTalents(); const known = (x: string) => { const k = same(x); return models.find((t: any) => same(t.name) === k) ?? models.find((t: any) => same(t.localizedDisplayName) === k || same(t.localizedName) === k); };
  let found = known(s);
  if (!found && (m = /^(.+?)\s*\[([^\]]+)\]$/.exec(s))) { found = known(m[1]); if (found) extra.additionalInformation = m[2]; }
  if (!found && (m = /^(.+?)\s*(?::\s*|\()([^()]+?)\)?$/.exec(s))) { const which = m[2]; const base = known(m[1]); if (base) { const a = ATTRIBUTES.find((x) => same(x) === same(which)), d = DEPARTMENTS.find((x) => same(x) === same(which));
    if (a) extra.attribute = a; else if (d) extra.department = d; else if (/^(melee|ranged)$/i.test(which)) extra.selection = which[0].toUpperCase() + which.slice(1).toLowerCase(); else extra.additionalInformation = which; found = base; } }
  return found ? Array.from({ length: times }, () => ({ name: found.name, ...extra })) : null;
}
const plain = (h: any) => String(h ?? '').replace(/<\/p>\s*<p>/g, '\n').replace(/<[^>]*>/g, '').replace(/&nbsp;/g, ' ').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&#0?39;/g, "'").replace(/&amp;/g, '&').trim();

/** [a]: a character of Foundry or of a PDF sheet, its names already in English. [left]: what the creator cannot hold. */
export function back(a: any, version: number, other = (s: string) => s) {
  const s = a.system; const items = (a.items ?? []).filter((i: any) => i && typeof i.name === 'string'); const of = (...t: string[]) => items.filter((i: any) => t.includes(i.type)); const left: string[] = [];
  const path = String(s.careerpath ?? '').split(' / '); const type = CharacterTypeModel.getAllTypes().find((t) => same(t.localizedName) === same(path[0]) || same(t.name) === same(path[0]))?.type ?? CharacterType.Starfleet;
  const data: any = { stereotype: 'mainCharacter', type: CharacterType[type], era: 'NextGeneration', name: String(a.name ?? '').trim(), version, age: 'Adult', focuses: of('focus').map((i: any) => i.name.trim()).filter(Boolean) };
  data.attributes = Object.fromEntries(ATTRIBUTES.map((k) => [k, value(s.attributes?.[k.toLowerCase()])])); data.disciplines = Object.fromEntries(DEPARTMENTS.map((k) => [k, value((s.departments ?? s.disciplines)?.[k.toLowerCase()])]));
  if (Object.values(data.attributes).some((n: any) => !(n >= 0 && n <= 30)) || Object.values(data.disciplines).some((n: any) => !(n >= 0 && n <= 30))) throw Error('numbers');
  const kind = species(String(s.species ?? ''), version); if (kind) data.species = kind;
  const rank = String(s.rank ?? '').trim(); if (rank) { const r = numbers(Rank).map((n) => RanksHelper.instance().getRank(n)).find((x: any) => x && (same(x.name) === same(rank) || same(x.localizedName) === same(rank))); data.rank = r ? { name: r.name, id: r.id } : { name: rank }; }
  const job = String(s.characterrole ?? '').trim(); const roles = job.split(/\s*\/\s*/).map((x) => numbers(Role).map((n) => RolesHelper.instance.getRole(n, type)).find((r: any) => r && (same(r.name) === same(x) || same(r.localizedName) === same(x))));
  if (job && roles[0]) { data.role = { id: Role[roles[0].id] }; if (roles[1]) data.role.secondaryId = Role[roles[1].id]; } else if (job) data.jobAssignment = job;
  if (String(s.assignment ?? '').trim()) data.assignedShip = s.assignment.trim(); if (String(s.pronouns ?? '').trim()) data.pronouns = s.pronouns.trim(); if (s.house) data.house = s.house;
  const past = String(s.pastimes ?? '').split(/\s*[,;]\s*/).filter(Boolean); if (past.length) data.pastime = past;
  const world = String(s.environment ?? '').trim(); if (world) { const all = numbers(Environment).map((n) => EnvironmentsHelper.getEnvironment(n, { type, version } as any)).filter(Boolean); const e = all.find((x: any) => same(x.localizedName) === same(world)) ?? (/\(/.test(world) ? all.find((x: any) => same(world).startsWith(same(x.localizedName))) : undefined);
    if (e) { data.environment = { id: Environment[(e as any).id] }; const o = /\(([^()]+)\)\s*$/.exec(world); const k = o && species(o[1], version); if (k && k.primary !== 'Custom') data.environment.otherSpecies = k.primary; } else left.push(world); }
  const up = /^(.+?)(?:\s*\((A|R|Accepted|Rebelled)\))?$/i.exec(String(s.upbringing ?? '').trim()); if (up) { const u = numbers(EarlyOutlook).map((n) => UpbringingsHelper.getUpbringing(n)).find((x: any) => x && (same(x.name) === same(up[1]) || same(x.localizedName) === same(up[1]))); if (u) data.upbringing = { id: EarlyOutlook[u.id], accepted: !/^r/i.test(up[2] ?? '') }; else left.push(up[1]); }
  const length = String(s.experience ?? '').trim(); if (length) { const c = numbers(Career).find((n) => { const x = CareersHelper.instance.getCareerByTypeName(Career[n], type, version); return x && (same(x.localizedName) === same(length) || same(x.localizedName).startsWith(same(length) + ' ') || same(length).startsWith(same(x.localizedName) + ' ')); }); if (c !== undefined) data.career = { length: Career[c] }; else left.push(length); }
  const events = String(s.careerevents ?? '').trim(); if (events) { let rest = same(events); const ids: number[] = []; const all: any[] = []; for (let n = 1; n < 400; n++) { const e = CareerEventsHelper.getCareerEvent(n, type, version); if (e) all.push(e); }
    // Names of events may contain commas themselves: the longest first.
    all.sort((x, y) => y.localizedName.length - x.localizedName.length); const hits: [number, number][] = []; for (const e of all) { const k = same(e.localizedName); for (let at = rest.indexOf(k); k && at >= 0; at = rest.indexOf(k)) { hits.push([at, e.roll]); rest = rest.slice(0, at) + '\u0000'.repeat(k.length) + rest.slice(at + k.length); } }
    ids.push(...hits.sort((x, y) => x[0] - y[0]).map((h) => h[1])); if (ids.length) data.careerEvents = ids.map((id) => ({ id })); const unknown = rest.split(/[\u0000,]+/).map((x) => x.trim()).filter(Boolean); left.push(...unknown); }
  const track = path[1] && numbers(Track).find((n) => { const x = TracksHelper.instance.getTrack(n, type, version); return x && (same(x.localizedName) === same(path[1]) || same(x.localizedName2e) === same(path[1]) || same((x as any).name) === same(path[1])); }); if (typeof track === 'number') data.training = { track: Track[track] };
  const implants = BorgImplants.instance.implants.filter((x: any) => of('item').some((i: any) => same(i.name) === same(x.name) || same(i.name) === same(x.localizedName))); if (implants.length && data.species && version > 1) data.species.abilityOptions = { implants: implants.map((x: any) => BorgImplantType[x.type]) };

  // The places that the lifepath has for values and talents come first, the rest becomes an advancement.
  const more: any[] = []; const values = of('value').map((i: any) => i.name.trim()).filter(Boolean); data.career ??= {}; data.finish = { attributes: [], disciplines: [] };
  const rooms = [data.environment, data.training, data.career, data.finish].filter(Boolean); values.forEach((v: string, i: number) => i < rooms.length ? rooms[i].value = v : more.push({ type: 'advancement', choice: 'Value', value: v }));
  const ability = /\s*\((?:Species Ability)\)\s*$/i; const gifts: any[] = []; for (const i of of('talent')) { if (ability.test(i.name)) continue; if (!talents(i.name) && roles.some((r: any) => r && (same(r.name) === same(i.name) || same(r.localizedName) === same(i.name)))) continue; if (/^species$/i.test(i.system?.talenttype?.typeenum ?? '') && version > 1 && kind && kind.primary !== 'Custom' && !talents(i.name)) continue;
    const t = talents(i.name); gifts.push(...(t ?? [{ name: 'Custom Talent', customTalentName: i.name.trim(), customTalentDescription: plain(i.system?.description) }])); }
  const seats = [data.upbringing, data.training, data.career, data.finish].filter(Boolean); gifts.forEach((t, i) => i < seats.length ? seats[i].talent = t : more.push({ type: 'advancement', choice: 'Talent', value: t }));
  if (more.length) data.improvements = more; if (!Object.keys(data.career).length) delete data.career;

  // What the sheet has beyond what the creator derives: traits are kept, things and weapons cannot be.
  let now = sheetOf(data); const traits = (Array.isArray(s.traits) ? s.traits : String(s.traits ?? '').split(/\s*,\s*/)).concat(of('trait').map((i: any) => i.name)).map((x: any) => String(x).trim()).filter(Boolean); const has = new Set(String(marshaller.decodeCharacter(data).getAllTraits()).split(/\s*,\s*/).map(same)); const extra = [...new Map(traits.map((x: string) => [same(x), x])).entries()].filter(([k]) => !has.has(k as string)).map(([, x]) => x).filter((x: any) => !/\((?:originally|once)|^.+ \/ .+$/i.test(x)); if (extra.length) { data.traits = extra; now = sheetOf(data); }
  const there = new Set(now.items.filter((i: any) => !['talent', 'value', 'focus', 'trait'].includes(i.type)).map((i: any) => same(i.name))); for (const i of of('item', 'armor', 'characterweapon', 'characterweapon2e')) if (!there.has(same(i.name)) && !implants.some((x: any) => same(x.name) === same(i.name))) left.push(i.name.trim());
  return { data, left: [...new Set(left)].map(other) };
}
