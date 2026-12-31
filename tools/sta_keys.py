#!/usr/bin/env python3
"""Which entry of the translation spreadsheet a text of the packed creator is: sta_keys.py <WebTools folder of the same build>
Writes app/src/main/assets/keys/<language>.json: {"text": {shown text: key or [keys]}, "form": [[pattern, key]]}. Used by the translator mode (translator.js)."""
import json, pathlib, re, sys
web = pathlib.Path(sys.argv[1]) / 'src/i18n/locales'; out = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/assets/keys'; out.mkdir(exist_ok=True)
def flat(o, p=''):
    for k, v in o.items():
        if isinstance(v, dict): yield from flat(v, p + k + '.')
        elif isinstance(v, str): yield p + k, v
# As the page shows it: without the marks of Markdown, one space between words.
def shown(s): return re.sub(r'\s+', ' ', re.sub(r'(?<![\w])[_*]+|[_*]+(?![\w])', '', re.sub(r'\[([^\]]*)\]\([^)]*\)', r'\1', s))).strip()
for f in sorted(web.glob('*/translations.json')):
    text, form = {}, []
    for k, v in flat(json.loads(f.read_text())):
        s = shown(v)
        if not s or s == '(NOT YET TRANSLATED)': continue
        if '{{' in s:
            parts = re.split(r'\{\{[^}]*\}\}', s)
            if len(re.sub(r'\W', '', ''.join(parts))) > 2: form.append(['.{0,80}?'.join(re.escape(p) for p in parts), k])
        else: text.setdefault(s, []).append(k)
    o = out / (f.parent.name + '.json'); o.write_text(json.dumps({'text': {s: k[0] if len(k) == 1 else k for s, k in text.items()}, 'form': form}, ensure_ascii=False, separators=(',', ':'))); print(o.name, len(text), len(form), o.stat().st_size)
