"""Makes app/src/main/res/font/cyrillic.ttf and cyrillic_bold.ttf from Roboto Flex (SIL OFL): narrow, square shouldered, the letters the app needs, as tall as those of Antonio.
uv run --no-project --with fonttools python tools/cyrillic_font.py RobotoFlex.ttf"""
import sys
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

for name, width, weight in (('cyrillic', 40, 465), ('cyrillic_bold', 36, 570)):
    f = TTFont(sys.argv[1])
    place = {a.axisTag: a.defaultValue for a in f['fvar'].axes} | {'opsz': 144, 'wdth': width, 'wght': weight, 'YTLC': 570}
    f = instancer.instantiateVariableFont(f, place)
    o = subset.Options(layout_features=['kern', 'mark', 'mkmk', 'ccmp'], name_IDs=['*'], notdef_outline=True)
    s = subset.Subsetter(o); s.populate(unicodes=[*range(0x20, 0x250), *range(0x400, 0x530), *range(0x2000, 0x2070), 0x20ac, 0x2116, 0x2122, 0x2212, 0x25be]); s.subset(f)
    cap = f['glyf'][f.getBestCmap()[ord('H')]].yMax
    em = round(cap / (1760 / 2048))  # the capitals of Antonio are 1760 of 2048 high
    air = round(.014 * em)  # Antonio is set a little wider
    for g, (w, left) in f['hmtx'].metrics.items():
        if w: f['hmtx'][g] = w + air, left
    f['head'].unitsPerEm = em
    up, down = round(1.1548 * em), -round(.1392 * em)
    f['hhea'].ascent, f['hhea'].descent, f['hhea'].lineGap = up, down, 0
    f['OS/2'].sTypoAscender, f['OS/2'].sTypoDescender, f['OS/2'].sTypoLineGap, f['OS/2'].usWinAscent, f['OS/2'].usWinDescent = up, down, 0, up, -down
    f.save(f'app/src/main/res/font/{name}.ttf'); print(name, em, len(f.getBestCmap()))
