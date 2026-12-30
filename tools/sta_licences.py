#!/usr/bin/env python3
"""Licence texts of the libraries inside the packed character creator: sta_licences.py <WebTools folder with node_modules>"""
import collections, json, pathlib, re, sys
web = pathlib.Path(sys.argv[1]); out = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/assets/legal/7 Libraries of the creator.txt'
lock = json.loads((web / 'package-lock.json').read_text())['packages']; groups = collections.defaultdict(list); bare = []
for path, p in sorted(lock.items()):
    if not path.startswith('node_modules') or p.get('dev') or p.get('devOptional') or p.get('optional'): continue
    d = web / path
    if not d.is_dir(): continue
    info = json.loads((d / 'package.json').read_text()); name = f"{info['name']} {info['version']}"
    files = sorted(f for f in d.iterdir() if f.is_file() and re.match(r'(licen[cs]e|copying|notice)', f.name, re.I))
    kind = info.get('license') or info.get('licenses') or '?'
    if not files: a = info.get('author'); bare.append(f"{name}: {kind if isinstance(kind, str) else json.dumps(kind)}, {re.sub(r'\s*[<(].*', '', (a.get('name') if isinstance(a, dict) else a) or '') or info['name'] + ' contributors'}"); continue
    groups['\n\n'.join(re.sub(r'\r\n?', '\n', f.read_text(errors='replace')).strip() for f in files)].append(name)
text = 'The character creator contains these libraries. Each stays under its own licence.\n'
for t, names in sorted(groups.items(), key=lambda g: g[1][0].lower()): text += f"\n----------\n\n{', '.join(names)}\n\n{t}\n"
text += '\n----------\n\nNo licence file in the package, only this statement:\n\n' + '\n'.join(bare) + '\n'
out.write_text(text); print(len(groups), 'texts,', sum(map(len, groups.values())), 'packages,', len(bare), 'without a text,', len(text), 'characters')
