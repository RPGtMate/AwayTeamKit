"""extension.py NAME: signs extensions/NAME/made with private/extensions.pem and writes dist/NAME-VERSION.zip. What the extension says of itself stands in extensions/NAME/about.json."""
import base64, hashlib, json, pathlib, subprocess, sys, zipfile
W = pathlib.Path(__file__).resolve().parent.parent; N = sys.argv[1]; D = W / 'extensions' / N; M = D / 'made'; about = json.loads((D / 'about.json').read_text())
assert about['id'] == N and 'en' in about['title'] and set(about['title']) == set(about['text'])
files = {str(f.relative_to(M)): f.read_bytes() for f in sorted(M.rglob('*')) if f.is_file() and f.name != '.DS_Store'}; assert 'index.html' in files
said = json.dumps({**about, 'files': {k: hashlib.sha256(v).hexdigest() for k, v in files.items()}}, ensure_ascii=False, indent=1).encode()
sign = subprocess.run(['openssl', 'dgst', '-sha256', '-sign', W / 'private/extensions.pem'], input=said, capture_output=True, check=True).stdout
(W / 'dist').mkdir(exist_ok=True); to = W / 'dist' / f"{N}-{about['version']}.zip"
with zipfile.ZipFile(to, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for k, v in {'extension.json': said, 'signature': base64.b64encode(sign), **files}.items(): z.writestr(zipfile.ZipInfo(k, (2027, 1, 1, 0, 0, 0)), v, zipfile.ZIP_DEFLATED)
print(to, to.stat().st_size)
