/** Puts everything that the creator itself has written into one language: names of ranks, talents, focuses, weapons …, whatever language they are in now. English where the creator has no translation; what somebody wrote themselves stays. */
export const plain = (s) => String(s ?? '').replace(/<[^>]*>/g, ' ').replace(/&\w+;/g, ' ').toLowerCase().replace(/[^\p{L}\p{N}]+/gu, '');
const LENGTH = 48;
/** For the build: every name and every beginning of a rules text, in every language, with its key. */
export function index(all, extra = {}) {
  const names = {}; const rules = {}; const add = (to, v, k) => { if (v && !(to[v] ??= []).includes(k)) to[v].push(k); };
  const NAME = /^(Species\.[^.]+\.name|SpeciesAbility\.[^.]+(\.choice\d)?|Talent\.[^.]+|Role\.(klingon\.)?[^.]+|Focus\.[^.]+|Rank\..+\.name|Environment\..+\.name|Upbringing\..+\.name|EarlyOutlook\.[^.]+|CareerEvent\..+\.name|CareerType\..+\.name|Track\.[^.]+\.[^.]+|CharacterType\.name\..+|AlliedMilitaryType\.name\..+|GovernmentType\.name\..+|Specialization\.[^.]+|Weapon\.(personal|starship)\..+\.name|Equipment\.[^.]+|Implant\.[^.]+(\.2e)?|Spaceframe\.[^.]+|StationFrame\.[^.]+|MissionProfile\.[^.]+\.[^.]+|ServiceRecord\.[^.]+|MissionPod\.[^.]+|Construct\.other\.speciesAbility)$/;
  const RULE = /^(Talent|Role|SpeciesAbility|Implant|ServiceRecord)\..+\.(description|description2e|ability|ability2e)$/;
  for (const texts of Object.values(all)) for (const [k, v] of Object.entries(texts)) { if (NAME.test(k)) add(names, v.trim().toLowerCase(), k); else if (RULE.test(k)) { const p = plain(v.replace(/[*_]/g, ' ')); if (p.length > 15) add(rules, p.slice(0, LENGTH), k); } }
  for (const [name, k] of Object.entries(extra)) add(names, name.toLowerCase(), k);
  return { names, rules };
}
const html = (s) => s.replace(/\u{1F7C6}|\[D\]/gu, 'CD').split('\n').filter((x) => x.trim()).map((p) => '<p>' + p.trim().replace(/\*\*(.+?)\*\*/g, '<b>$1</b>').replace(/(^|[^\p{L}\p{N}])[_*](.+?)[_*](?![\p{L}\p{N}])/gu, '$1<i>$2</i>') + '</p>').join('');
const IN = { rank: ['Rank', 'Specialization'], species: ['Species'], traits: ['Species'], environment: ['Environment', 'Species'], upbringing: ['Upbringing', 'EarlyOutlook'], careerpath: ['Track', 'CharacterType', 'AlliedMilitaryType', 'GovernmentType'], experience: ['CareerType'], careerevents: ['CareerEvent'], characterrole: ['Role', 'Specialization'], spaceframe: ['Spaceframe', 'StationFrame'], missionprofile: ['MissionProfile'], servicerecord: ['ServiceRecord'],
  talent: ['Talent', 'Role', 'SpeciesAbility', 'ServiceRecord', 'MissionPod', 'Implant'], focus: ['Focus'], trait: ['Species'], item: ['Equipment', 'Implant'], armor: ['Equipment'], characterweapon: ['Weapon'], characterweapon2e: ['Weapon'], starshipweapon: ['Weapon'], starshipweapon2e: ['Weapon'] };
const LABEL = { characterrole: 'characterRole', careerpath: 'careerPath', careerevents: 'careerEvents', pastimes: 'pastimes', experience: 'experience', pronouns: 'pronouns', traits: 'traits', environment: 'environment', upbringing: 'upbringing', species: 'species', rank: 'rank', protection: 'protection', spaceframe: 'spaceFrame', missionprofile: 'missionProfile', servicerecord: 'serviceRecord' };

/** [found]: what [index] gave. [texts], [english]: the creator's texts in the wanted language and in English. */
export function translator(found, texts, english) {
  const say = (k) => texts[k] ?? english[k];
  /** The keys of a name, those of the first kind first. Null: no name of the creator. */
  const keys = (s, kinds) => { const all = found.names[s.trim().toLowerCase()] ?? []; const of = kinds.flatMap((g) => all.filter((k) => k.startsWith(g + '.'))); return of.length ? of : null; };
  const name = (s, kinds) => { const k = keys(s, kinds); if (!k) return null; const has = k.filter((x) => texts[x] !== undefined); return has.some((x) => texts[x] === s.trim()) ? s.trim() : has.length ? texts[has[0]] : english[k[0]]; };
  const phrase = (s, kinds) => name(s, kinds) ?? s.split(/(\s*\/\s*|,\s+|;\s+|\s*\((?:originally |once )?|\))/).map((p, i) => i % 2 || !p.trim() ? p : name(p, kinds) ?? p).join('');
  const rules = (description, edition, of) => {
    const p = plain(description); let k = found.rules[p.slice(0, LENGTH)] ?? null; if (k && of) { const near = k.filter((x) => of.some((o) => x.startsWith(o + '.'))); if (near.length) k = near; }
    if (!k && !p && of) k = of.map((o) => o + '.description'); if (!k) return null;
    const m = /^(.+)\.(description|ability)(2e)?$/.exec(k[0]); const a = `${m[1]}.${m[2]}`; const order = edition === 1 ? [a, a + '2e'] : [a + '2e', a]; const key = order.find((x) => english[x] !== undefined || texts[x] !== undefined); if (!key) return null;
    // Something may have been added to the text by hand, or the requirement of the talent stands below it.
    const body = say(key); const tail = (/(<p><strong>[^<]*<\/strong><\/p>)\s*$/.exec(description) ?? [''])[0]; const old = plain(description.slice(0, description.length - tail.length)).length; const known = Object.values({ a: texts[a], b: texts[a + '2e'], c: english[a], d: english[a + '2e'] }).filter(Boolean).map((x) => plain(x).length);
    return { text: html(body) + tail, base: m[1], sure: !p || known.some((n) => Math.abs(n - old) <= 12) || !known.length };
  };
  return {
    actor(a, edition) {
      const out = structuredClone(a); const s = out.system;
      for (const k of Object.keys(s)) if (IN[k] && typeof s[k] === 'string') s[k] = k === 'rank' ? name(s[k], IN[k]) ?? s[k] : phrase(s[k], IN[k]); else if (k === 'traits' && Array.isArray(s[k])) s[k] = s[k].map((x) => typeof x === 'string' ? phrase(x, IN.traits) : x);
      // An officer of Starfleet is only "Experienced" in the export, but the creator has the translation for "Experienced Officer".
      const grade = /^CareerType\.\w+\.(young|experienced|veteran)\.name$/; const own = keys(String(a.system.experience ?? ''), ['CareerType'])?.map((k) => grade.exec(k)?.[1]).find(Boolean); const fleet = String(a.system.careerpath ?? '').split(' / ').some((x) => keys(x, ['CharacterType'])?.includes('CharacterType.name.starfleet'));
      if (own && fleet && texts !== english) s.experience = texts[`CareerType.core.${own}.name`] ?? s.experience;
      const ability = say('Construct.other.speciesAbility');
      for (const i of out.items ?? []) { const kinds = IN[i?.type]; if (!kinds || typeof i.name !== 'string') continue;
        if (i.type === 'trait') { i.name = phrase(i.name, kinds); continue; }
        // "Brak'lul (Species Ability)", "Bold: Command", "Tough [x2]": the part in the middle is the name.
        const bracket = /^(.+?)\s*\(([^()]+)\)$/.exec(i.name); const isAbility = bracket && found.names[bracket[2].toLowerCase()]?.includes('Construct.other.speciesAbility'); const bare = isAbility ? bracket[1] : i.name; const order = isAbility ? ['SpeciesAbility', ...kinds] : kinds;
        let rest = ''; let core = bare; let k = keys(bare, order); if (!k && i.type === 'talent') { const m = /^(.+?)(\s*[:([].*|\s+[x×]\s*\d+)$/.exec(bare); if (m && keys(m[1], order)) { core = m[1]; rest = m[2]; k = keys(core, order); } }
        if (i.type === 'talent' && i.system) { const r = rules(i.system.description ?? '', edition, k); if (r) { const mine = k?.find((x) => x === r.base); if (mine) k = [mine]; if (r.sure && (mine || !k)) i.system = { ...i.system, description: r.text }; if (!k && say(r.base) && r.sure) { k = [r.base]; } } }
        if (!k) { if (isAbility) i.name = `${bare} (${ability})`; continue; }
        const now = k.length === 1 ? say(k[0]) : name(core, order); i.name = (now ?? core) + rest + (isAbility ? ` (${ability})` : ''); }
      return out;
    },
    label: (k) => LABEL[k.toLowerCase()] && say('Construct.other.' + LABEL[k.toLowerCase()]) || k,
  };
}
