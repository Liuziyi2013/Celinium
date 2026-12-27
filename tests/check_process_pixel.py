import json
from pathlib import Path
from PIL import Image

output = Path(__file__).resolve().parent.parent / 'test-output'
root = output / 'native-profile'
if (root / '过程图').resolve() != root / '过程图':
    raise ValueError('Refusing redirected test directory')
snapshot = json.loads((output / 'native-state-snapshot.json').read_text(encoding="utf-8"))
name = snapshot["sampleName"]
assert Path(name).name == name
im = Image.open(root / "过程图" / (name + ".png")).convert("RGBA")
assert im.size == (1360, 800)
assert im.getpixel((20, 20))[3] == 255
center = im.getpixel((503, 664))
assert center[3] == 255 and center[0] > 180 and center[1] < 110 and center[2] < 110, center
print("RUST_PROCESS_COMPOSITE_OK", im.size, "ink pixel", center)
