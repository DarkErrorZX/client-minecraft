"""Interfata MayaCraft pentru meniurile jocului. Butoanele sunt cele din make_assets.py (ruleaza-l intai), restul e desenat
in aceeasi paleta. Folosire: python3 -I tools/make_ui_pack.py"""
import os, json, random
from PIL import Image, ImageDraw
root = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/resourcepacks/mayacraft_ui')
gui = root + '/assets/minecraft/textures/gui'
INK=(10,12,20,255); GOLD=(255,206,110,255); JADE=(40,168,122,255); JADE_D=(20,92,70,255); JADE_L=(134,232,184,255)
NIGHT=(20,24,36,255); NIGHT_L=(64,78,98,255); NIGHT_D=(8,10,16,255)
STEEL=(160,168,184); STEEL_L=(200,208,222); STEEL_D=(112,120,138); SLATE=(44,52,74)
def c(t,k=1,a=255): return tuple(min(255,round(v*k)) for v in t[:3])+(a,)
def new(w,h): im=Image.new('RGBA',(w,h)); return im,ImageDraw.Draw(im)
def save(im,name,border=None):
    p=f'{gui}/{name}.png'; os.makedirs(os.path.dirname(p),exist_ok=True); im.save(p)
    if border is not None:
        json.dump({'gui':{'scaling':{'type':'nine_slice','width':im.width,'height':im.height,'border':border}}},open(p+'.mcmeta','w'))
def planks(d,x0,y0,x1,y1,k,seed=1): d.rectangle((x0,y0,x1,y1),fill=c(STEEL,k))
def button(name,source):
    im=Image.open(os.path.join(root,f'../../assets/mayacraft/textures/gui/{source}.png')); save(im,'sprites/widget/'+name,4)
button('button','button'); button('button_highlighted','button_hover'); button('button_disabled','button_off')
def field(name,edge,fill=NIGHT_D):
    im,d=new(200,20); d.rectangle((0,0,199,19),fill=edge); d.rectangle((1,1,198,18),fill=fill); save(im,'sprites/widget/'+name,1)
field('text_field',NIGHT_L); field('text_field_highlighted',GOLD)
field('slider',NIGHT_L,(20,24,36,230)); field('slider_highlighted',GOLD,(30,34,48,240))
for n,a,b,e in(('slider_handle',(242,150,60,255),(255,206,130,255),INK),('slider_handle_highlighted',(255,190,98,255),(255,214,150,255),GOLD)):
    im,d=new(8,20); d.rectangle((0,0,7,19),fill=e); d.rectangle((1,1,6,18),fill=a); d.line((1,1,6,1),fill=b); d.rectangle((1,17,6,18),fill=(176,88,28,255))
    save(im,'sprites/widget/'+n,{'left':2,'top':2,'right':2,'bottom':3})
for n,k,e,sel in(('tab',.62,INK,0),('tab_highlighted',.75,GOLD,0),('tab_selected',1,INK,1),('tab_selected_highlighted',1.12,GOLD,1)):
    im,d=new(130,24); t=0 if sel else 3
    d.rectangle((0,t,129,23),fill=e); d.rectangle((1,t+1,128,23),fill=c(SLATE,k)); d.line((1,t+1,128,t+1),fill=GOLD if sel else c(SLATE,k*1.35))
    save(im,'sprites/widget/'+n,{'left':2,'top':2,'right':2,'bottom':0} if sel else {'left':2,'top':5,'right':2,'bottom':0})
for sel in(0,1):
    for hi in(0,1):
        im,d=new(20,20); d.rectangle((0,0,19,19),fill=GOLD if hi else INK); d.rectangle((1,1,18,18),fill=c(SLATE)); d.rectangle((3,3,16,16),fill=NIGHT_D)
        if sel:
            for i,(x,y) in enumerate([(5,9),(6,10),(7,11),(8,12),(9,11),(10,10),(11,9),(12,8),(13,7),(14,6)]): d.rectangle((x-1,y,x+1,y+2),fill=JADE_L if y<9 else JADE)
        save(im,'sprites/widget/checkbox'+('_selected' if sel else '')+('_highlighted' if hi else ''))
im,d=new(6,32); d.rectangle((0,0,5,31),fill=c(STEEL_D)); d.rectangle((0,0,4,30),fill=c(STEEL)); d.line((0,0,4,0),fill=c(STEEL_L)); save(im,'sprites/widget/scroller',1)
im,d=new(6,32); d.rectangle((0,0,5,31),fill=NIGHT_D); save(im,'sprites/widget/scroller_background',1)
# fundaluri de meniu: lasa sa se vada jungla animata din spate
for n,a in(('menu_background',84),('menu_list_background',120),('inworld_menu_background',150),('inworld_menu_list_background',120)):
    im,d=new(16,16); d.rectangle((0,0,15,15),fill=(12,16,26,a)); save(im,n)
im,d=new(16,16); d.rectangle((0,0,15,15),fill=(12,16,26,190)); save(im,'tab_header_background')
for n in('header_separator','inworld_header_separator','footer_separator','inworld_footer_separator'):
    im,d=new(32,2); top='header' in n
    d.line((0,0 if top else 1,31,0 if top else 1),fill=GOLD[:3]+(200,)); d.line((0,1 if top else 0,31,1 if top else 0),fill=(0,0,0,150)); save(im,n)
# hotbar
def slot(d,x,y,s=18):
    d.rectangle((x,y,x+s-1,y+s-1),fill=c(STEEL,.72)); d.line((x,y,x+s-2,y),fill=c(STEEL_D,.55)); d.line((x,y,x,y+s-2),fill=c(STEEL_D,.55))
    d.line((x+1,y+s-1,x+s-1,y+s-1),fill=c(STEEL_L)); d.line((x+s-1,y+1,x+s-1,y+s-1),fill=c(STEEL_L))
im,d=new(182,22); d.rectangle((0,0,181,21),fill=INK); d.rectangle((1,1,180,20),fill=c(SLATE))
for i in range(9): d.rectangle((3+i*20,3,18+i*20,18),fill=(28,24,26,190)); d.rectangle((2+i*20,2,19+i*20,19),outline=c(SLATE,.7))
save(im,'sprites/hud/hotbar')
im,d=new(24,23)
for i,col in enumerate((INK,GOLD,(240,156,60,255))): d.rectangle((i,i,23-i,23-i),outline=col)
save(im,'sprites/hud/hotbar_selection')
for n,x in(('left',0),('right',7)):
    im,d=new(29,24); d.rectangle((x,1,x+21,22),fill=INK); d.rectangle((x+1,2,x+20,21),fill=c(SLATE)); d.rectangle((x+3,4,x+18,19),fill=(28,24,26,190)); save(im,'sprites/hud/hotbar_offhand_'+n)
# containere 176 x h; pozitiile sloturilor sunt cele ale jocului
def box(h):
    im,d=new(256,256); d.rectangle((2,0,173,h-1),fill=INK); d.rectangle((0,2,175,h-3),fill=INK); d.rectangle((1,1,174,h-2),fill=INK)
    planks(d,2,2,173,h-3,1,h); d.rectangle((2,2,173,3),fill=c(STEEL_L,1.08)); d.rectangle((2,2,3,h-3),fill=c(STEEL_L,1.08))
    d.rectangle((2,h-4,173,h-3),fill=c(STEEL_D)); d.rectangle((172,2,173,h-3),fill=c(STEEL_D))
    for x,y in((1,1),(172,1),(1,h-4),(172,h-4)): d.rectangle((x,y,x+2,y+2),fill=GOLD)
    return im,d
def grid(d,x,y,w,h):
    for j in range(h):
        for i in range(w): slot(d,x-1+i*18,y-1+j*18)
def player(d,y): grid(d,8,y,9,3); grid(d,8,y+58,9,1)
def arrow(d,x,y):
    d.rectangle((x,y+6,x+14,y+9),fill=c(STEEL_D,.8))
    for i in range(8): d.line((x+14+i,y+i,x+14+i,y+15-i),fill=c(STEEL_D,.8))
im,d=box(166); grid(d,8,8,1,4); grid(d,77,62,1,1); grid(d,98,18,2,2); grid(d,154,28,1,1);
d.rectangle((25,7,75,78),fill=INK); d.rectangle((26,8,74,77),fill=NIGHT)
d.rectangle((135,33,143,36),fill=c(STEEL_D,.8))
for i in range(5): d.line((144+i,30+i,144+i,39-i),fill=c(STEEL_D,.8))
player(d,84); save(im,'container/inventory')
im,d=box(222); grid(d,8,18,9,6); player(d,140); save(im,'container/generic_54')
im,d=box(166); grid(d,30,17,3,3); slot(d,119,30,26); arrow(d,90,35); player(d,84); save(im,'container/crafting_table')
im,d=box(166); grid(d,56,17,1,1); grid(d,56,53,1,1); slot(d,111,30,26); arrow(d,79,34)
for x,y,w in((58,46,10),(59,43,3),(63,40,3),(66,43,2)): d.rectangle((x,y,x+w-1,49),fill=c(STEEL_D,.8))
player(d,84); save(im,'container/furnace')
json.dump({'pack':{'description':'Interfata MayaCraft','min_format':104,'max_format':104}},open(root+'/pack.mcmeta','w'))
Image.open(os.path.join(root,'../../assets/mayacraft/icon.png')).save(root+'/pack.png')
