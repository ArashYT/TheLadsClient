# the menu's own small glyphs come from the shipped Flaticon atlas
import re,sys
from PIL import Image
j=open(sys.argv[1]).read(); a=Image.open(sys.argv[2]); cell=dict((m[0],int(m[1])) for m in re.findall(r'"([a-z0-9-]+)", (\d+)',j))
col=int(re.search(r'COLUMNS = (\d+)',j)[1])
for out,n in dict(search='search',dots='menu-dots',move='resize',right='angle-right',down='angle-small-down').items():
    c=cell[n]; x,y=c%col*34+1,c//col*34+1; t=a.crop((x,y,x+32,y+32)); t=t.crop(t.getbbox()); s=Image.new('RGBA',(max(t.size),)*2,(255,255,255,0)); s.paste(t,((s.width-t.width)//2,(s.height-t.height)//2)); s.save(f'ui_{out}.png')
