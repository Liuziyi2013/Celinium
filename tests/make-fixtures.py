from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

out = Path(__file__).resolve().parents[1] / "test-output"
out.mkdir(parents=True, exist_ok=True)
def font(size, bold=False):
    for name in (["msyhbd.ttc","simhei.ttf"] if bold else ["msyh.ttc","simsun.ttc"]):
        try:
            return ImageFont.truetype("C:/Windows/Fonts/" + name, size)
        except OSError:
            pass
    return ImageFont.load_default()

# A second subject: enough distinct content to verify inbox import, search and deletion.
im = Image.new("RGB", (1100, 700), "#f5fbff")
d = ImageDraw.Draw(im)
d.text((58, 42), "物理练习  /  浮力", font=font(28), fill="#346c89")
d.text((58, 112), "一个体积为 200 cm³ 的木块漂浮在水面上，排开水的体积为 120 cm³。", font=font(32, True), fill="#173b4c")
d.text((58, 170), "求木块受到的浮力。（ρ水 = 1.0 × 10³ kg/m³，g 取 10 N/kg）", font=font(31, True), fill="#173b4c")
d.rectangle((80, 306, 83, 600), fill="#a5cbdb")
d.line((83, 350, 67, 374, 83, 396), fill="#5595b4", width=4)
d.rounded_rectangle((230, 304, 560, 463), radius=26, fill="#e2b67d", outline="#805b34", width=6)
d.text((320, 360), "木块", font=font(37, True), fill="#65431e")
d.polygon([(646, 340), (671, 351), (646, 362)], fill="#2a6585")
d.text((546, 310), "F浮 = ?", font=font(34, True), fill="#276789")
d.text((680, 357), "解", font=font(34, True), fill="#bd3d35")
for i, line in enumerate(["F浮 = ρ水 g V排", "= 1.0 × 10³ × 10 × 120 × 10⁻⁶", "= 1.2 N"]):
    d.text((660, 413 + i * 70), line, font=font(38, True), fill="#bd3d35")
d.line((668, 558, 890, 558), fill="#bd3d35", width=4)
im.save(out / "物理-浮力.png")

im2 = Image.new("RGB", (900, 900), "#fff9f2")
d = ImageDraw.Draw(im2)
d.text((65, 60), "英语 · 语法小测", font=font(34), fill="#81613c")
d.text((65, 145), "Choose the correct answer.", font=font(45, True), fill="#4d3525")
d.text((65, 255), "She ____ to school by bike every day.", font=font(40, True), fill="#4d3525")
for i, s in enumerate(["A. go", "B. goes", "C. going", "D. went"]):
    d.text((95, 355 + i * 91), s, font=font(42), fill="#4d3525" if i else "#4d3525")
d.text((585, 520), "B. goes", font=font(55, True), fill="#237352")
im2.save(out / "IMG_2481.jpg", quality=90)
# Distinct pixels used for the real OS clipboard paste test.
Image.open(out / "IMG_2481.jpg").rotate(90, expand=True).save(out / "剪贴板-新题.png")
Image.open(out / "IMG_2481.jpg").rotate(90, expand=True).save(out / "clipboard-new.png")
