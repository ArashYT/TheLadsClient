"""Registers the VALORANT Mobile kill banners (art cut from gameplay footage, already in the assets).

No original Mobile kill sounds were found, so each set plays a PC skin's sounds as a stand-in: change the PC skin in
SETS to swap them. Appends only, so saved Style choices keep their indexes. Run once.
"""
import colorsys
import json
import re
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
ASSETS = ROOT / 'TheLadsCore/common/src/main/resources/assets/theladscore'
JAVA = ROOT / 'TheLadsCore/common/src/main/java/com/thelads/core/client/killbanner/KillBannerStyle.java'
SCHEMA = ROOT / 'LadsClientAPI/common/src/main/resources/ladsapi-schema.json'
# id: (name, variants, pip ring radius in art pixels, PC skin whose kill sounds it plays)
SETS = {
    'sandgod': ('SAND GOD', 3, 82, 'sovereign'),
    'celadondragon': ('CELADON DRAGON', 1, 82, 'elderflame'),
    'crystaloath': ('CRYSTAL OATH', 1, 90, 'cryostasis'),
    'crimson': ('CRIMSON', 1, 94, 'ruination'),
    'blazingscale': ('BLAZING SCALE', 1, 82, 'imperium'),
    'ninetailedfox': ('NINE-TAILED FOX', 3, 108, 'ayakashi'),
    'inkstrike': ('INKSTRIKE', 4, 100, 'oni'),
    'underworlddecree': ('UNDERWORLD DECREE', 2, 96, 'forsaken'),
    'blazingwing': ('BLAZING WING', 1, 102, 'solarstride'),
    'overdrivebeyond': ('OVERDRIVE BEYOND', 1, 70, 'overdrive'),
    'liondance': ('LION DANCE', 1, 82, 'valianthero'),
    'celestialradiance': ('CELESTIAL RADIANCE', 1, 86, 'sentinelsoflight'),
}


def accent(path):
    """The pip's typical colour: the saturation-weighted mean of its opaque pixels."""
    total, weight = [0.0, 0.0, 0.0], 0.0
    for r, g, b, a in Image.open(path).convert('RGBA').get_flattened_data():
        if a > 128:
            w = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)[1] + 0.02
            total = [t + c * w for t, c in zip(total, (r, g, b))]
            weight += w
    return ''.join(f'{round(t / weight):02X}' for t in total)


def variants(n):
    return ['DEFAULT'] + [f'VARIANT {v}' for v in range(1, n)]


manifest_path = HERE / 'banners.json'
manifest = json.loads(manifest_path.read_text(encoding='utf-8'))
sounds_path = ASSETS / 'sounds.json'
sounds = json.loads(sounds_path.read_text(encoding='utf-8'))
accents, constants = [], []
for bid, (name, n, radius, src) in SETS.items():
    assert bid not in manifest, bid + ' already registered'
    count = sum(f'{src}_kill_{k}' in sounds for k in range(1, 6))
    manifest[bid] = {'id': bid, 'name': name, 'type': 'Default', 'radius': float(radius), 'headshotX': 0.0, 'headshotY': -20.0,
                     'variants': variants(n), 'hasFrame': True, 'hasRing': True, 'hasEmblem': True, 'hasPip': True, 'soundCount': count}
    for k in range(1, count + 1):
        sounds[f'{bid}_kill_{k}'] = json.loads(json.dumps(sounds[f'{src}_kill_{k}']))
    accents.append(f'{bid}=' + ','.join(accent(ASSETS / 'killbanner' / bid / ('pip.png' if v == 0 else f'pip_v{v}.png')) for v in range(n)))
    names = ', '.join(f'"{v}"' for v in variants(n))
    constants.append(f'    {bid.upper()}("{bid}", "{name}", Type.COMPOSITE, 0f, 0f, {radius:.1f}f, -20.0f, 38f, {radius + 12:.1f}f, '
                     f'false, true, true, true, true, {count}, 0, 0, null, new String[] {{{names}}}, null)')


def write(path, text, crlf):
    path.write_bytes((text.replace('\r\n', '\n').replace('\n', '\r\n') if crlf else text.replace('\r\n', '\n')).encode('utf-8'))


def read(path):
    raw = path.read_bytes()
    return raw.decode('utf-8'), b'\r\n' in raw


for path, data in ((manifest_path, manifest), (sounds_path, sounds)):
    old, crlf = read(path)
    write(path, json.dumps(data, indent=2, ensure_ascii='\\u' in old) + ('\n' if old.endswith('\n') else ''), crlf)
text, crlf = read(ASSETS / 'killbanner/accent.properties')
write(ASSETS / 'killbanner/accent.properties', text.rstrip('\r\n') + '\n' + '\n'.join(accents) + '\n', crlf)
text, crlf = read(JAVA)
text = text.replace('\r\n', '\n')
head, tail = text.split('\n\n    public enum Type {', 1)
assert head.rstrip().endswith(';')
write(JAVA, head.rstrip()[:-1] + ',\n' + ',\n'.join(constants) + ';\n\n    public enum Type {' + tail, crlf)
text, crlf = read(SCHEMA)
extra = ''.join(f',\\g<1>"{name}"' for name, *_ in SETS.values())
text, hits = re.subn(r'(\r?\n[ \t]*)"PRIME, V26"', lambda m: m.group(0) + ''.join(f',{m.group(1)}"{s[0]}"' for s in SETS.values()), text)
write(SCHEMA, text, crlf)
print(f'{len(SETS)} skins added, {hits} schema lists')
