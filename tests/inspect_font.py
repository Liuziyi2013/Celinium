"""Inspect the actual bundled font without consulting installed system fonts."""
import struct, pathlib, hashlib

ui = pathlib.Path(__file__).resolve().parents[1] / 'ui'
font = ui / 'fonts' / 'Chordweave-VF.ttf'
b = font.read_bytes()
print(font.name, len(b), hashlib.sha256(b).hexdigest())
num = struct.unpack_from(">H", b, 4)[0]
tables = {}
for i in range(num):
    tag, cs, off, n = struct.unpack_from(">4sIII", b, 12 + 16 * i)
    tables[tag.decode()] = (off, n)
print("tables", " ".join(sorted(tables)))
off, n = tables["fvar"]
maj, minr, axesOff, res, axisCount, axisSize, instCount, instSize = struct.unpack_from(">HHHHHHHH", b, off)
print("fvar", maj, minr, axisCount, instCount)
for i in range(axisCount):
    tag, mn, df, mx, flags, nameid = struct.unpack_from(">4sIIIHH", b, off + axesOff + i * axisSize)
    print("axis", tag.decode(), mn / 65536, df / 65536, mx / 65536, "flags", flags, "nameid", nameid)
instances = []
for i in range(instCount):
    base = off + axesOff + axisCount * axisSize + i * instSize
    nameid = struct.unpack_from(">H", b, base)[0]
    coords = struct.unpack_from(">" + "i" * axisCount, b, base + 4)
    instances.append((nameid, [c / 65536 for c in coords]))
no, nn = tables["name"]
count, stroff = struct.unpack_from(">HH", b, no + 2)
names = {}
wanted = {1, 2, 4, 6, 16, 17, 25} | {x[0] for x in instances}
for i in range(count):
    plat, enc, lang, nid, length, offset = struct.unpack_from(">HHHHHH", b, no + 6 + i * 12)
    if nid in wanted:
        raw = b[no + stroff + offset:no + stroff + offset + length]
        try:
            text = raw.decode("utf-16-be" if plat in (0, 3) else "latin1")
        except Exception:
            continue
        if nid not in names or plat == 3:
            names[nid] = text
print("names", names)
print("instances", [(names.get(nid, nid), coords) for nid, coords in instances[:40]])
for tag in ["OS/2", "STAT", "avar", "gvar", "HVAR", "MVAR", "COLR", "CPAL", "SVG "]:
    if tag in tables:
        print(tag, "present", tables[tag][1])
mo, mn = tables["maxp"]
print("glyphs", struct.unpack_from(">H", b, mo + 4)[0])
co, cn = tables["cmap"]
record_count = struct.unpack_from(">H", b, co + 2)[0]
covered = set()
for i in range(record_count):
    platform, encoding, relative = struct.unpack_from(">HHI", b, co + 4 + i * 8)
    sub = co + relative
    fmt = struct.unpack_from(">H", b, sub)[0]
    if fmt == 12:
        group_count = struct.unpack_from(">I", b, sub + 12)[0]
        for g in range(group_count):
            start, end, glyph = struct.unpack_from(">III", b, sub + 16 + g * 12)
            covered.update(range(start, end + 1))
print("cmap codepoints", len(covered))
sources = [p for p in ui.rglob('*') if p.suffix in {'.html', '.css', '.js'}]
sources += [p for p in (ui.parent / 'src-tauri' / 'src').rglob('*.rs') if p.name != 'tests.rs']
sources += [p for p in (ui.parent / 'sync-core' / 'src').rglob('*.rs') if p.name != 'tests.rs']
android = ui.parent / 'android' / 'app' / 'src' / 'main'
sources += [p for variant in ('main', 'phone', 'wrist') for p in (android.parent / variant).rglob('*.kt')]
sources += list(android.glob('assets/art.xml'))
used = {ord(ch) for p in sources for ch in p.read_text(encoding='utf-8-sig') if ch.isprintable()}
missing = sorted(used - covered)
print('App sources', len(sources), 'distinct characters', len(used), 'missing', len(missing))
if missing:
    raise SystemExit('Missing ChordWeave glyphs: ' + ', '.join(f'U+{n:04X}' for n in missing))
