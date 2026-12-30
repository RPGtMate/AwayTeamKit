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

synth()
