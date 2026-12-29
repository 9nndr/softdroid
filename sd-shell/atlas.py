from PIL import Image,ImageDraw,ImageFont
f=ImageFont.truetype('/usr/share/fonts/opentype/inter/Inter-Medium.otf',15)
o=b''
for c in range(32,127):
    i=Image.new('L',(20,22));ImageDraw.Draw(i).text((0,2),chr(c),255,f)
    o+=bytes([min(20,round(f.getlength(chr(c))))])+i.tobytes()
open('src/inter.bin','wb').write(o)
