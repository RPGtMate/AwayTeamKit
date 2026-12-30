"""Asks every address in CommunityList.kt whether the recording is still there. Exit 1: a sound has no source left. Exit 0 with lines NOT AVAILABLE: a backup is needed."""
import pathlib, re, sys, time, urllib.error, urllib.parse, urllib.request
SRC = pathlib.Path(__file__).resolve().parent.parent / 'app/src/main/kotlin/tricorder'
sites = {k: (n, u) for k, n, u in re.findall(r"'(\w)' to Source\(\"([^\"]+)\", \"([^\"]+)\"", (SRC / 'Sounds.kt').read_text())}
cues = {}
for l in re.search(r'"""(.*?)"""', (SRC / 'CommunityList.kt').read_text(), re.S)[1].splitlines():
    l = l.split('//')[0].strip()
    if l: a, b = l.split('=', 1); cues[a.strip().lstrip('~')] = [sites[x.strip()[0]][1] + urllib.parse.quote(x.strip()[2:].split('#')[0]) for x in b.split(',')]
def there(u):
    for wait in (0, 5, 20):
        time.sleep(wait)
        try:
            with urllib.request.urlopen(urllib.request.Request(u, method='HEAD', headers={'User-Agent': 'AwayTeamKit'}), timeout=40) as r: return not r.headers.get('content-type', '').startswith('text/')
        except urllib.error.HTTPError as e:
            if e.code < 500: return False
        except OSError: pass
    return False
every = sorted({u for v in cues.values() for u in v}); bad = {u for u in every if not there(u)}
for u in sorted(bad): print('NOT AVAILABLE', u, 'for', ', '.join(c for c, v in cues.items() if u in v))
none = [c for c, v in cues.items() if all(u in bad for u in v)]; one = sum(len({u.split('/')[2] for u in v}) == 1 for v in cues.values())
print(f'{len(cues)} sounds, {len(every)} addresses, {len(bad)} not available, {len(none)} sounds without any source, {one} with one site only'); sys.exit(bool(none))
