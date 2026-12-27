"""Draw the setup artwork and make the installer's private ChordWeave face."""
from pathlib import Path
import ctypes as ct
from math import cos, sin, tau
import struct
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
FONT = ROOT / 'ui/fonts/Chordweave-VF.ttf'


def static_face():
    # Keep the default glyphs and metrics for Windows GDI. WebView2 still gets
    # the unmodified variable font. No fonts are registered system-wide.
    font = FONT.read_bytes()
    tables = []
    for i in range(struct.unpack_from('>H', font, 4)[0]):
        tag, checksum, start, size = struct.unpack_from('>4sIII', font, 12+i*16)
        if tag not in (b'fvar', b'gvar', b'HVAR', b'STAT'):
            tables.append((tag, checksum, font[start:start+size]))
    count = len(tables)
    exponent = count.bit_length()-1
    search = 16 << exponent
    out = bytearray(struct.pack('>I4H', 65536, count, search, exponent, 16*count-search))
    out.extend(bytes(16*count))
    for i, (tag, checksum, body) in enumerate(tables):
        struct.pack_into('>4sIII', out, 12+i*16, tag, checksum, len(out), len(body))
        if tag == b'head':
            adjust = len(out)+8
        out.extend(body)
        out.extend(bytes(-len(body) % 4))
    struct.pack_into('>I', out, adjust, 0)
    checksum = sum(struct.unpack(f'>{len(out)//4}I', out))
    struct.pack_into('>I', out, adjust, (0xb1b0afba-checksum) & 0xffffffff)
    return bytes(out)


def installer_font(folder, nsis):
    # Use the Windows font subsetter on the installer text, including NSIS UI strings.
    source = static_face()
    language = nsis / 'Contrib/Language files'
    files = [Path(__file__).with_name('installer.nsi'), language / 'SimpChinese.nlf', language / 'SimpChinese.nsh']
    text = ''.join(p.read_text(encoding='utf-8-sig') for p in files)
    chars = sorted(set(range(32, 127)) | {ord(c) for c in text if c.isprintable() and ord(c) <= 65535})
    codes = (ct.c_ushort * len(chars))(*chars)
    output, allocated, size = ct.c_void_p(), ct.c_ulong(), ct.c_ulong()
    crt = ct.CDLL('msvcrt.dll')
    crt.free.argtypes = [ct.c_void_p]
    make = ct.CDLL('fontsub.dll').CreateFontPackage
    make.argtypes = [ct.c_char_p, ct.c_ulong, ct.POINTER(ct.c_void_p), ct.POINTER(ct.c_ulong),
                     ct.POINTER(ct.c_ulong)] + [ct.c_ushort]*6 + [ct.POINTER(ct.c_ushort), ct.c_ushort] + [ct.c_void_p]*4
    result = make(source, len(source), ct.byref(output), ct.byref(allocated), ct.byref(size),
                  1, 0, 0, 0, 3, 1, codes, len(chars), crt.malloc, crt.realloc, crt.free, None)
    try:
        if result or not output or not size.value:
            raise RuntimeError(f'Windows font subsetter returned {result}')
        target = folder / 'ChordWeave-Setup.ttf'
        target.write_bytes(ct.string_at(output, size.value))
    finally:
        if output:
            crt.free(output)
    face = ImageFont.truetype(str(target), 34)
    original = ImageFont.truetype(str(FONT), 34)
    if face.getname()[0].lower() != 'chordweave':
        raise ValueError('Unexpected setup font family')
    # Subsetting changes FreeType's auto-hinting. Compare advances and ink
    # coverage instead of expecting pixel-identical antialiasing at small sizes.
    for c in map(chr, chars):
        ink, expected = sum(face.getmask(c)), sum(original.getmask(c))
        if abs(face.getlength(c) - original.getlength(c)) > 1 or abs(ink-expected) > max(255,expected*.18):
            raise ValueError(f'Setup font shape mismatch: U+{ord(c):04X}')
    print(f'Setup font: {target.stat().st_size:,} bytes, {len(chars)} requested codepoints')


def draw(folder):
    # The MUI welcome and finish artwork is 164 x 314 logical pixels.
    scale = 5
    lavender, purple, ink, paper, lime = '#cab8fc', '#6442d6', '#211743', '#fefbff', '#e6fd88'
    im = Image.new('RGB', (164*scale, 314*scale), lavender)
    d = ImageDraw.Draw(im)

    def pts(values):
        return [round(n*scale) for n in values]

    def tile(bounds, r, fill):
        d.rounded_rectangle(pts(bounds), round(r*scale), fill=fill)

    def label(x, y, text, sz, fill, weight=640):
        face = ImageFont.truetype(str(FONT), round(sz*scale))
        face.set_variation_by_axes([weight])
        d.text(pts((x, y)), text, font=face, fill=fill, anchor='mm')

    def star(x, y, radius, fill):
        shape = [pts((x+radius*cos(tau*i/90)**3,y+radius*sin(tau*i/90)**3)) for i in range(90)]
        d.polygon([tuple(pair) for pair in shape], fill=fill)

    def flower(x, y, radius, n, fill):
        shape = []
        for i in range(360):
            t = tau*i/360
            k = radius*(.94+.06*cos(t*n))
            shape.append(tuple(pts((x+k*cos(t),y+k*sin(t)))))
        d.polygon(shape, fill=fill)

    tile((-21,-29,91,60), 15, '#0c2e44')
    d.line([tuple(pts((i, 26+11*sin(i/10)))) for i in range(0,81)], '#70e9c7', 2*scale)
    star(70, 39, 9, lime)
    tile((98,-28,199,60), 15, '#ffd7eb')
    flower(135, 21, 29, 9, '#fd9062')
    label(135, 20, 'Aa', 25, ink)
    tile((11,67,153,230), 19, purple)
    tile((22,78,74,95), 9, lime)
    label(48,86,'几何练习',8,ink)
    star(134, 86, 10, paper)
    flower(82, 144, 47, 12, '#ffb596')
    triangle = [(51,121),(59,170),(117,157)]
    xy = [tuple(pts(p)) for p in triangle]
    d.polygon(xy, '#fff9d6')
    d.line(xy+[xy[0]], ink, 2*scale, joint='curve')
    d.line(pts((57,161,66,159,68,168)), ink, 1*scale)
    label(47,146,'a',10,ink)
    label(90,173,'b',10,ink)
    label(87,131,'c',10,ink)
    label(82,207,'a² + b² = c²',18,lime)
    tile((-36,237,73,370), 15, '#ffdaed')
    tile((80,237,195,326), 15, '#ddedff')
    for i,h in enumerate((28,55,39,45)):
        tile((92+i*17,302-h,105+i*17,302), 7, purple if i!=1 else '#ef73a8')
    flower(29,280,33,9,'#873268')
    star(29,280,20,'#ffefa5')
    im.resize((328,628), Image.Resampling.LANCZOS).save(folder / 'welcome.bmp')
    header = Image.new('RGB', (450,171), paper)
    icon = Image.open(ROOT / 'src-tauri/icons/icon.png').convert('RGBA').resize((120,120), Image.Resampling.LANCZOS)
    header.paste(icon,(294,26),icon)
    header.save(folder / 'header.bmp')


def build_assets(folder, nsis):
    folder.mkdir(exist_ok=True, parents=True)
    installer_font(folder, nsis)
    draw(folder)
