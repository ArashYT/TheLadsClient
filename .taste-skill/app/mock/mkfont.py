# Minecraft's ascii.png -> TTF, one square contour per pixel run, so the mock-up text is what the game draws.
import sys
from PIL import Image
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
im=Image.open(sys.argv[1]).convert('RGBA'); n=im.width//16; U=100
order=['.notdef']; cmap={}; gl={}; met={}
def empty():
    return TTGlyphPen(None).glyph()
gl['.notdef']=empty(); met['.notdef']=(600,0)
for c in range(32,127):
    x0,y0=(c%16)*n,(c//16)*n; pen=TTGlyphPen(None); w=0
    for y in range(n):
        x=0
        while x<n:
            if im.getpixel((x0+x,y0+y))[3]>0:
                s=x
                while x<n and im.getpixel((x0+x,y0+y))[3]>0: x+=1
                w=max(w,x); t=(7-y)*U
                pen.moveTo((s*U,t-0)); pen.lineTo((x*U,t)); pen.lineTo((x*U,t-U)); pen.lineTo((s*U,t-U)); pen.closePath()
            else: x+=1
    name='c%d'%c; order.append(name); cmap[c]=name; gl[name]=pen.glyph(); met[name]=((w+1)*U if c!=32 else 400,0)
fb=FontBuilder(800,isTTF=True); fb.setupGlyphOrder(order); fb.setupCharacterMap(cmap); fb.setupGlyf(gl); fb.setupHorizontalMetrics(met)
fb.setupHorizontalHeader(ascent=700,descent=-100); fb.setupNameTable({'familyName':'MC','styleName':'Regular'}); fb.setupOS2(sTypoAscender=700,sTypoDescender=-100,usWinAscent=700,usWinDescent=100); fb.setupPost(); fb.save('mc.ttf')
