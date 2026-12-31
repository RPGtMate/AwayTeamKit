// Translator mode of the character creator: marks each text that is an entry of the translation spreadsheet.
// The app calls staKeys.on([index, ...]), staKeys.off() and staKeys.show(key, page); see tools/sta_keys.py for the index.
(() => {
    if (window.staKeys) return
    const tell = m => window.paddHost && paddHost.postMessage(JSON.stringify(m))
    const clean = s => s.replace(/\s+/g, ' ').trim()
    const SKIP = new Set(['SCRIPT', 'STYLE', 'NOSCRIPT', 'SVG', 'TEXTAREA', 'INPUT'])
    let texts = new Map(), small = new Map(), forms = [], layer = null, visible = false, timer = 0, found = [], menu = null
    const add = (map, s, k) => { const l = map.get(s) || []; for (const x of [].concat(k)) if (!l.includes(x)) l.push(x); map.set(s, l) }
    const load = list => { texts = new Map(); small = new Map(); forms = []
        for (const i of list) { for (const s in i.text) { add(texts, s, i.text[s]); add(small, s.toLowerCase(), i.text[s]) } for (const [p, k] of i.form) forms.push([new RegExp('^' + p + '$', 'i'), k]) } }
    const keysOf = raw => { const s = clean(raw); if (!s || s.length > 4000 || !/\p{L}/u.test(s)) return null
        const bare = s.replace(/\s*[:…]$/, ''); const hit = texts.get(s) || texts.get(bare) || small.get(s.toLowerCase()) || small.get(bare.toLowerCase()); if (hit) return hit
        if (s.length < 600) { const l = forms.filter(([p]) => p.test(s)).map(x => x[1]); if (l.length) return l } return null }
    const scan = () => { found = []
        const walk = e => { if (SKIP.has(e.tagName.toUpperCase()) || e === layer) return
            const own = [...e.childNodes].filter(n => n.nodeType === 3 && n.data.trim())
            if (own.length) { const all = keysOf(e.textContent); if (all) { found.push([e, all]); return } for (const n of own) { const k = keysOf(n.data); if (k) found.push([n, k]) } }
            for (const c of e.children) walk(c) }
        if (document.body) walk(document.body) }
    const boxes = n => { const r = document.createRange(); r.selectNodeContents(n); return [...r.getClientRects()].filter(b => b.width > 1 && b.height > 1) }
    const ICON = '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="#fff" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="m5 8 6 6M4 14l6-6 2-3M2 5h12M7 2h1M22 22l-5-10-5 10M14 18h6"/></svg>'
    const pick = (keys, x, y) => { if (keys.length === 1) return tell({ kind: 'entry', key: keys[0] })
        if (menu) menu.remove(); menu = document.createElement('div'); menu.style.cssText = `position:fixed;z-index:3;pointer-events:auto;background:#fff;color:#26322f;border-radius:8px;box-shadow:0 2px 14px #0009;max-height:50vh;overflow:auto;font:14px sans-serif;left:${Math.max(8, Math.min(x, innerWidth - 300))}px;top:${Math.max(8, Math.min(y, innerHeight - 60 - Math.min(keys.length, 5) * 40))}px;max-width:290px`
        for (const k of keys) { const b = document.createElement('div'); b.textContent = k; b.style.cssText = 'padding:11px 14px;border-bottom:1px solid #d6ddd6;overflow-wrap:anywhere;cursor:pointer'; b.onclick = () => { menu.remove(); menu = null; tell({ kind: 'entry', key: k }) }; menu.append(b) }
        layer.append(menu) }
    const draw = () => { timer = 0; if (!visible || !layer) return; scan(); const keep = menu; layer.replaceChildren(); if (keep) layer.append(keep); const used = []
        for (const [n, keys] of found) { const b = boxes(n).pop(); if (!b || b.bottom < 0 || b.top > innerHeight || b.right < 0 || b.left > innerWidth) continue
            // Something else lies over it, or it is scrolled out of its own box.
            const e = document.elementFromPoint(Math.min(Math.max(b.left + b.width / 2, 1), innerWidth - 2), Math.min(Math.max(b.top + b.height / 2, 1), innerHeight - 2)); const host = n.nodeType === 3 ? n.parentElement : n; if (e && !layer.contains(e) && !host.contains(e) && !e.contains(host)) continue
            let x = Math.min(b.right + 2, innerWidth - 24), y = b.top + b.height / 2 - 11; while (used.some(u => Math.abs(u[0] - x) < 22 && Math.abs(u[1] - y) < 20)) y += 21; used.push([x, y])
            const i = document.createElement('button'); i.type = 'button'; i.title = keys.join('\n'); i.setAttribute('aria-label', 'Translate ' + keys[0]); i.innerHTML = ICON
            i.style.cssText = `position:fixed;pointer-events:auto;left:${x}px;top:${y}px;width:22px;height:22px;min-width:0;border-radius:7px;border:1px solid #ffffffb0;background:#2d5b42e8;padding:0;margin:0;display:flex;align-items:center;justify-content:center;cursor:pointer`
            i.onclick = ev => { ev.preventDefault(); ev.stopPropagation(); pick(keys, x, y) }; layer.append(i) } }
    const soon = () => { if (visible && !timer) timer = setTimeout(draw, 120) }
    const start = () => { if (layer) return; layer = document.createElement('div'); layer.id = 'sta-translator'; layer.style.cssText = 'position:fixed;inset:0;z-index:2147483000;pointer-events:none'; document.documentElement.append(layer)
        new MutationObserver(l => { if (l.some(m => !layer.contains(m.target))) soon() }).observe(document.body, { subtree: true, childList: true, characterData: true })
        addEventListener('scroll', () => { if (menu) { menu.remove(); menu = null } soon() }, true); addEventListener('resize', soon)
        // Fonts and pictures that come later move the page without any change in it: a few texts are looked at again.
        let was = ''; setInterval(() => { if (!visible || document.hidden) return; const now = found.filter((_, i) => i % 5 === 0).map(([n]) => { const b = boxes(n).pop(); return b ? Math.round(b.right) + ',' + Math.round(b.top) : '-' }).join(); if (now !== was) { was = now; soon() } }, 700) }
    // A page of the character workflow has no address; the creator's own component is asked to show it.
    const turn = page => { let f = document.getElementById('app'); if (!f) return false; f = f[Object.keys(f).find(k => k.startsWith('__reactFiber$'))]
        while (f && !(f.stateNode && f.stateNode.state && 'activePage' in f.stateNode.state)) f = f.return
        if (!f) return false; f.stateNode.setState({ activePage: page }); return true }
    const wait = (test, ms) => new Promise(done => { const end = Date.now() + ms; const look = () => { const r = test(); if (r || Date.now() > end) done(r || null); else setTimeout(look, 150) }; look() })
    window.staKeys = {
        on(list) { load(list); visible = true; start(); draw() },
        off() { visible = false; if (menu) { menu.remove(); menu = null } if (layer) layer.replaceChildren() },
        async show(key, page) {
            if (page >= 0) { if (!await wait(() => document.getElementById('app'), 9000) || !turn(page)) return tell({ kind: 'nopage' })
                await new Promise(r => setTimeout(r, 900)); const app = document.getElementById('app'); if (!app || !app.textContent.trim()) { tell({ kind: 'nopage' }); location.replace('/'); return } }
            const hit = await wait(() => { scan(); return found.find(([, k]) => k.includes(key)) }, 7000); if (!hit) return tell({ kind: 'notext' })
            const e = hit[0].nodeType === 3 ? hit[0].parentElement : hit[0]; e.scrollIntoView({ block: 'center', behavior: 'smooth' }); const old = e.style.outline; let n = 0
            const beat = setInterval(() => { e.style.outline = n % 2 ? old : '3px solid #ffcc33'; if (++n > 9) { clearInterval(beat); e.style.outline = old } }, 350); tell({ kind: 'shown' })
        }, load }
})()
