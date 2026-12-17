import sys,os,json
from PIL import Image
names=[l.split('|')[0] for l in open('list.txt',encoding='utf-8') if l.strip()]
os.makedirs('cut',exist_ok=True); warn=[]
for k in range(len(names)//16+1):
    f=f'sheet{k:02d}.png'
    if not os.path.exists(f): print('missing',f); continue
    im=Image.open(f).convert('L').resize((1024,1024)); 
    for i in range(16):
        n=16*k+i
        if n>=len(names): break
        c=im.crop((i%4*256,i//4*256,i%4*256+256,i//4*256+256)).point(lambda v:max(0,min(255,int((v-50)*255/150))))
        b=c.point(lambda v:255 if v>90 else 0).getbbox()
        if not b: warn.append((names[n],'empty')); continue
        if b[0]<4 or b[1]<4 or b[2]>252 or b[3]>252: warn.append((names[n],'touches edge',b))
        g=c.crop(b); s=224/max(g.size); g=g.resize((max(1,round(g.width*s)),max(1,round(g.height*s))),Image.LANCZOS)
        t=Image.new('L',(256,256),0); t.paste(g,((256-g.width)//2,(256-g.height)//2))
        o=Image.new('RGBA',(256,256),(255,255,255,0)); o.putalpha(t); o.save('cut/%03d.png'%n)
json.dump({n:i for i,n in enumerate(names)},open('cut/index.json','w'))
for w in warn: print(w)
# contact sheet at game size (32 px) on the menu's card colour
W=15; H=-(-len(names)//W); s=Image.new('RGB',(W*64,H*64),(27,16,21))
for n in range(len(names)):
    p='cut/%03d.png'%n
    if os.path.exists(p):
        a=Image.open(p).resize((32,32),Image.BOX); s.paste(a,(n%W*64+16,n//W*64+16),a)
s.save('contact.png')
