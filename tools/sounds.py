#!/usr/bin/env python3
"""Makes the sounds of the app as 44.1 kHz mono WAV, all computed here. `Pcm` in Sounds.kt treats loaded recordings the same way."""
import array, math, pathlib, random, wave
ROOT = pathlib.Path(__file__).resolve().parent.parent
RATE = 44100

def save(path, x):
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
        w.writeframes(array.array('h', (int(max(-1, min(1, v)) * 32000) for v in x)).tobytes())

def level(x, rms=0.16, peak=0.9):
    """Same loudness for all; the loudest moments are rounded instead of cut."""
    floor = 0.05 * max(map(abs, x))
    loud = [v for v in x if abs(v) > floor]
    gain = rms / math.sqrt(sum(v * v for v in loud) / len(loud))
    return [peak * math.tanh(v * gain / peak) for v in x]

def edges(x, ms=4):
    n = int(RATE * ms / 1000); x = x[:]
    for i in range(n): x[i] *= i / n; x[-1 - i] *= i / n
    return x

def tone(seconds, f, a=lambda t: 1.0):
    phase, x = 0.0, []
    for i in range(int(seconds * RATE)):
        t = i / RATE; phase += 2 * math.pi * f(t) / RATE; x.append(math.sin(phase) * a(t))
    return x

def synth():
    out = ROOT / 'app/src/main/assets/sounds/synth'; rnd = random.Random(580)
    fall = lambda s: (lambda t: math.exp(-t * s))
    save(out / 'key.wav', edges(level(tone(.07, lambda t: 1900, fall(30)))))
    save(out / 'padd.wav', edges(level(tone(.06, lambda t: 1250, fall(20)) + tone(.09, lambda t: 1680, fall(25)))))
    save(out / 'open.wav', edges(level([rnd.uniform(-1, 1) * math.exp(-i / 200) for i in range(3000)] + tone(.35, lambda t: 700 + 2600 * t, lambda t: 1 - t / .35))))
    save(out / 'close.wav', edges(level([rnd.uniform(-1, 1) * math.exp(-i / 300) for i in range(4000)] + [rnd.uniform(-1, 1) * math.exp(-i / 160) for i in range(4000)])))
    save(out / 'result.wav', edges(level(tone(.12, lambda t: 1400) + [0] * 2000 + tone(.2, lambda t: 2100, fall(12)))))
    save(out / 'alert.wav', edges(level(sum((tone(.16, lambda t: 880) + [0] * 3500 for _ in range(3)), []))))
    # Every rate fits a whole number of times into the length: no seam.
    warble = lambda s, base, wide, slow, fast: tone(s, lambda t: base + wide * math.sin(2 * math.pi * slow * t), lambda t: .55 + .45 * math.sin(2 * math.pi * fast * t))
    save(out / 'scan.wav', level(warble(2, 2300, 500, 3, 12), .12))
    save(out / 'deep.wav', level(warble(2, 1100, 420, 2, 7), .14))
    save(out / 'medical.wav', level(warble(1, 3100, 250, 9, 18), .1))

def eras():
    """The three eras before the panels and the alerts of all. In the manner of their time, but no copy: written by ear for what a switch, a lit key or a klaxon would do."""
    out = ROOT / 'app/src/main/assets/sounds/synth'; rnd = random.Random(2266); tau = 2 * math.pi
    fall = lambda s: (lambda t: math.exp(-t * s))
    quiet = lambda s: [0.0] * int(s * RATE)
    def voice(s, f, a, parts):                       # a tone with overtones: (multiple, strength)
        phase, x = 0.0, []
        for i in range(int(s * RATE)):
            t = i / RATE; phase += tau * f(t) / RATE; x.append(a(t) * sum(k * math.sin(m * phase) for m, k in parts))
        return x
    swell = lambda s, up=.03, down=.06: (lambda t: min(1, t / up, max(0, s - t) / down))
    def mix(*xs):
        n = max(map(len, xs)); return [sum(x[i] for x in xs if i < len(x)) for i in range(n)]
    click = lambda s=.012, k=260: [rnd.uniform(-1, 1) * math.exp(-i / k) for i in range(int(s * RATE))]
    def echo(x, gap, k, times):
        y = x + quiet(gap * times)
        for n in range(1, times + 1):
            d = int(gap * n * RATE)
            for i, v in enumerate(x): y[i + d] += v * k ** n
        return y
    def put(name, x, rms=.12): save(out / f'{name}.wav', edges(level(x, rms)))
    def hum(name, x, rms=.13): save(out / f'{name}.wav', level(x, rms))
    HORN = [(1, 1), (2, .6), (3, .45), (4, .25), (5, .18)]; REED = [(1, 1), (3, .5), (5, .3), (7, .2)]; BELL = [(1, 1), (2.76, .35), (5.4, .12)]; PURE = [(1, 1), (2, .12)]

    # Panels of LCARS and the station: red is two hard tones, three times; yellow one soft pair.
    put('alarm', sum((voice(.3, lambda t: 620, swell(.3), REED) + voice(.3, lambda t: 465, swell(.3), REED) + quiet(.12) for _ in range(3)), []), .16)
    put('yellow', voice(.35, lambda t: 740, swell(.35, .02, .2), PURE) + quiet(.12) + voice(.5, lambda t: 740, swell(.5, .02, .35), PURE), .13)

    # ENT 2151: plain beeps behind a switch, a low horn for the alert.
    beep = lambda f, s=.07: mix(click(), voice(s, lambda t: f, swell(s, .004, .02), [(1, 1), (3, .15)]))
    put('ent/key', beep(960)); put('ent/open', beep(780, .06) + quiet(.03) + beep(1040, .08)); put('ent/close', beep(1040, .06) + quiet(.03) + beep(780, .08))
    put('ent/on', click(.03, 500) + voice(.45, lambda t: 180 + 500 * t, swell(.45, .1, .15), REED) + beep(960, .09)); put('ent/off', beep(960, .07) + voice(.4, lambda t: 420 - 600 * t, swell(.4, .03, .25), REED))
    put('ent/ok', beep(880) + quiet(.05) + beep(880) + quiet(.05) + beep(1320, .14)); put('ent/denied', sum((voice(.16, lambda t: 210, swell(.16, .005, .02), REED) + quiet(.07) for _ in range(2)), []))
    put('ent/busy', sum((beep(f, .035) + quiet(.045) for f in (700, 700, 940, 700, 1100, 940, 700, 820, 1100, 700, 940, 820)), []))
    put('ent/alarm', sum((voice(.75, lambda t: 300 + 130 * min(1, t / .3), swell(.75, .06, .1), HORN) + quiet(.35) for _ in range(2)), []), .16)
    put('ent/yellow', voice(.6, lambda t: 330, swell(.6, .05, .25), HORN) + quiet(.1) + voice(.6, lambda t: 330, swell(.6, .05, .4), HORN), .13)

    # SNW 2259: glass that rings, and a klaxon that rises.
    ring = lambda f, s=.28: voice(s, lambda t: f, lambda t: min(1, t / .003) * math.exp(-t * 14), BELL)
    put('snw/key', ring(1480, .16)); put('snw/open', mix(ring(990), quiet(.07) + ring(1480), quiet(.14) + ring(1980))); put('snw/close', mix(ring(1980), quiet(.07) + ring(1480), quiet(.14) + ring(990)))
    put('snw/on', mix(voice(.8, lambda t: 160 + 340 * t, swell(.8, .3, .3), PURE), quiet(.45) + ring(1320, .45))); put('snw/off', mix(ring(1320), voice(.7, lambda t: 420 - 380 * t, swell(.7, .05, .5), PURE)))
    put('snw/ok', mix(ring(1320), quiet(.11) + ring(1980, .4))); put('snw/denied', mix(ring(392), quiet(.14) + ring(330, .4)))
    put('snw/busy', mix(*(quiet(.09 * n) + ring(f, .2) for n, f in enumerate((1175, 1480, 1760, 1480, 1980, 1175, 1760, 2350, 1480, 1980)))))
    put('snw/alarm', echo(sum((voice(.85, lambda t: 380 + 420 * (t / .85) ** 1.5, swell(.85, .04, .05), HORN) + quiet(.2) for _ in range(2)), []), .07, .3, 3), .16)
    put('snw/yellow', echo(voice(.9, lambda t: 440 + 90 * t, swell(.9, .1, .4), HORN), .08, .35, 4), .13)

    # TOS 2266: relays that chirp, a computer that chatters, a siren that swings.
    chirp = lambda f, wide, rate, s=.09: voice(s, lambda t: f + wide * math.sin(tau * rate * t), swell(s, .004, .02), PURE)
    put('tos/key', mix(click(), chirp(1250, 420, 34))); put('tos/open', chirp(1000, 260, 28, .11) + chirp(1500, 420, 28, .13)); put('tos/close', chirp(1500, 420, 28, .11) + chirp(950, 260, 28, .13))
    put('tos/on', click(.02) + voice(.7, lambda t: 240 + 900 * t + 60 * math.sin(tau * 14 * t), swell(.7, .08, .15), PURE)); put('tos/off', voice(.6, lambda t: 860 - 1000 * t + 60 * math.sin(tau * 14 * t), swell(.6, .02, .2), PURE) + click(.02))
    put('tos/ok', chirp(1400, 300, 40, .08) + quiet(.04) + chirp(1900, 300, 40, .16)); put('tos/denied', sum((voice(.13, lambda t: 260 + 40 * math.sin(tau * 50 * t), swell(.13, .004, .03), REED) + quiet(.05) for _ in range(3)), []))
    put('tos/busy', sum((mix(click(.02, 90), voice(.045, lambda t, f=rnd.choice((620, 780, 930, 1170, 1560)): f, swell(.045, .003, .012), [(1, 1), (2, .4)])) + quiet(rnd.choice((.012, .02, .045))) for _ in range(24)), []))
    put('tos/alarm', voice(2.2, lambda t: 780 - 300 * math.cos(tau * t / 1.1), swell(2.2, .05, .08), HORN), .16)
    put('tos/yellow', voice(1.2, lambda t: 520 - 90 * math.cos(tau * t / .6), swell(1.2, .06, .3), HORN), .13)

    # The devices. Every rate of a loop fits a whole number of times into its length: no seam.
    def loop(s, base, wide, slow, fast, parts, low=.55): return voice(s, lambda t: base + wide * math.sin(tau * slow * t), lambda t: low + (1 - low) * math.sin(tau * fast * t), parts)
    D = 'tricorder-ent/'; put(D + 'open', click(.05, 900) + voice(.18, lambda t: 300 + 500 * t, swell(.18), REED) + click(.04, 400), .16); put(D + 'close', click(.05, 900) + voice(.18, lambda t: 390 - 500 * t, swell(.18), REED) + click(.05, 500), .16)
    put(D + 'key', beep(960), .16); put(D + 'result', beep(960) + quiet(.05) + beep(1280, .16), .16); put(D + 'alert', sum((beep(620, .13) + quiet(.07) for _ in range(3)), []), .16)
    hum(D + 'scan', loop(2, 640, 60, 1, 8, PURE, .5)); hum(D + 'deep', loop(2, 420, 50, 1, 5, PURE, .5)); hum(D + 'medical', loop(2, 820, 90, 2, 6, PURE, .5))
    D = 'tricorder-snw/'; put(D + 'open', click(.04, 500) + mix(ring(990), quiet(.08) + ring(1480)), .16); put(D + 'close', mix(ring(1480), quiet(.08) + ring(990)) + click(.05, 600), .16)
    put(D + 'key', ring(1480, .16), .16); put(D + 'result', mix(ring(1480), quiet(.11) + ring(1980, .4)), .16); put(D + 'alert', sum((ring(740, .17) for _ in range(3)), []), .16)
    hum(D + 'scan', loop(2, 1500, 180, 2, 9, PURE, .6)); hum(D + 'deep', loop(2, 900, 140, 1, 6, PURE, .6)); hum(D + 'medical', loop(2, 1900, 120, 3, 10, PURE, .6))
    D = 'tricorder-tos/'; put(D + 'open', click(.04, 700) + chirp(900, 260, 28, .16), .16); put(D + 'close', chirp(900, 260, 28, .12) + click(.06, 700), .16)
    put(D + 'key', mix(click(), chirp(1250, 420, 34)), .16); put(D + 'result', chirp(1400, 300, 40, .1) + quiet(.04) + chirp(1900, 300, 40, .18), .16); put(D + 'alert', sum((chirp(700, 200, 30, .15) + quiet(.06) for _ in range(3)), []), .16)
    hum(D + 'scan', loop(2, 1750, 650, 7, 7, PURE, .7)); hum(D + 'deep', loop(2, 1000, 380, 5, 5, PURE, .7)); hum(D + 'medical', loop(2, 2100, 420, 11, 11, PURE, .7))

synth(); eras()
