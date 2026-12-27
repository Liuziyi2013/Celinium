from PIL import Image,ImageDraw
from pathlib import Path
root=Path(__file__).resolve().parents[1]/'src-tauri/icons'
root.mkdir(parents=True,exist_ok=True)
im=Image.new('RGBA',(512,512))
d=ImageDraw.Draw(im)
purple='#6442d6'
d.rounded_rectangle((12,12,500,500),134,fill=purple)
d.rounded_rectangle((82,80,342,363),50,fill='#cebaff')
d.rounded_rectangle((132,130,402,423),50,fill='#fefbff',outline=purple,width=14)
for end,y in [(332,216),(270,271)]:
    d.rounded_rectangle((197,y-13,end,y+13),13,fill=purple)
from math import cos,sin,pi
points=[(371+100*cos(i*pi/96)**3,352+100*sin(i*pi/96)**3) for i in range(192)]
d.polygon(points,fill='#e3fc83')
d.line(points+[points[0]],fill=purple,width=14,joint='curve')
im.save(root/'icon.ico',sizes=[(s,s) for s in (16,24,32,48,64,128,256)])
im.resize((256,256),Image.Resampling.LANCZOS).save(root/'icon.png')
