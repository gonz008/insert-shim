import math, cairocffi as cairo, sys
sys.path.insert(0,'/tmp/preview')
W,H=520,450
def argb(c): return ((c>>16)&255)/255,((c>>8)&255)/255,(c&255)/255,((c>>24)&255)/255
def dk(c,k): r,g,b,_=argb(c); return (r*(1-k),g*(1-k),b*(1-k))
def rr(cr,x0,y0,x1,y1,a,b,c,d):
    cr.new_path(); cr.move_to(x0+a,y0); cr.line_to(x1-b,y0); cr.arc(x1-b,y0+b,b,-math.pi/2,0); cr.line_to(x1,y1-c); cr.arc(x1-c,y1-c,c,0,math.pi/2); cr.line_to(x0+d,y1); cr.arc(x0+d,y1-d,d,math.pi/2,math.pi); cr.line_to(x0,y0+a); cr.arc(x0+a,y0+a,a,math.pi,1.5*math.pi); cr.close_path()
RECT,ROUND,PILL=1,2,0
RED,GREEN,ORANGE=0xFFFF3B30,0xFF3BD16F,0xFFFF8A1E
def cart(body,acc,w,h,corner,l,t,r,b,ridges,roundTop,**k):
    d=dict(media='cart',body=body,acc=acc,label=0xFFEDE6D6,w=w,h=h,corner=corner,lab=(l,t,r,b),ridges=ridges,roundTop=roundTop,pixel=False,
           ctop=0xFF3A3B44,cbot=0xFF1A1B20,cacc=0xFF55555E,buttons=0,shape=PILL,band=0,led=RED,notch=False,grips=False,well=False); d.update(k); return d
def disc(body,acc,**k):
    d=dict(media='disc',body=body,acc=acc,label=0xFFF4F4F4,w=120,h=120,ctop=0xFF3A3B44,cbot=0xFF1A1B20,cacc=0xFF55555E,buttons=0,shape=PILL,band=0,led=RED); d.update(k); return d
S={
'nes':cart(0xFF8C8C90,0xFF5C5C62,120,136,0.03,0.12,0.14,0.88,0.66,6,False,ctop=0xFFCBCAC6,cbot=0xFFB4B3AE,cacc=0xFF2C2C30,buttons=2,band=0xFF2E2E33,shape=RECT,well=True,led=RED),
'snes':cart(0xFFB9B9C1,0xFF8A8A94,140,104,0.06,0.13,0.09,0.87,0.58,0,True,ctop=0xFFD3D3D9,cbot=0xFF9C9CA4,cacc=0xFF7C6CB4,buttons=2,grips=True,well=True),
'gb':cart(0xFF8E8E94,0xFF65656C,74,82,0.05,0.12,0.20,0.88,0.70,3,False,notch=True,well=True,ctop=0xFFD2CFC6,cbot=0xFFB9B5AA,cacc=0xFF9C2456,buttons=2,shape=ROUND),
'gbc':cart(0xFF34343C,0xFF1F1F25,74,82,0.05,0.12,0.20,0.88,0.70,3,False,notch=True,well=True,ctop=0xFF7A5CC0,cbot=0xFF553C93,cacc=0xFF2A2A33,buttons=2,shape=ROUND),
'gba':cart(0xFF7C7C84,0xFF55555D,88,58,0.08,0.10,0.10,0.90,0.62,0,False,well=True,ctop=0xFF4F4DA6,cbot=0xFF33327A,cacc=0xFF8E8EA6,buttons=2,shape=ROUND,led=GREEN),
'genesis':cart(0xFF1D1D20,0xFF3A3A41,122,138,0.05,0.09,0.08,0.91,0.68,5,False,well=True,ctop=0xFF2C2C31,cbot=0xFF101012,cacc=0xFF3C3C44,buttons=2,shape=RECT),
'sms':cart(0xFF1D1D20,0xFF3A3A41,120,100,0.05,0.10,0.12,0.90,0.68,3,False,well=True,ctop=0xFF26262B,cbot=0xFF0F0F11,cacc=0xFFC8282E,buttons=2,shape=RECT),
'gg':cart(0xFF1D1D20,0xFF3A3A41,82,66,0.06,0.10,0.12,0.90,0.68,0,False,well=True,ctop=0xFF2A2A30,cbot=0xFF121215,cacc=0xFF2F5BC8,buttons=2,shape=ROUND,led=GREEN),
'neogeo':cart(0xFF141416,0xFF33333A,120,172,0.03,0.08,0.06,0.92,0.56,8,False,grips=True,well=True,ctop=0xFF232327,cbot=0xFF0D0D0F,cacc=0xFFC9A23C,buttons=2,shape=RECT),
'n64':cart(0xFF85858D,0xFF5B5B63,132,104,0.08,0.14,0.10,0.86,0.56,0,True,grips=True,well=True,ctop=0xFF3E3E45,cbot=0xFF1C1C21,cacc=0xFF7C7C86,buttons=2),
'nds':cart(0xFF3B3B42,0xFF26262B,62,54,0.08,0.10,0.10,0.90,0.70,0,False,well=True,ctop=0xFFC4C7CD,cbot=0xFF9A9DA4,cacc=0xFF4A4A52,buttons=2,shape=ROUND,led=GREEN),
'pico8':cart(0xFFC8283A,0xFF7E1426,104,112,0.0,0.12,0.12,0.88,0.70,4,False,label=0xFF1D2B53,pixel=True,ctop=0xFF1D2B53,cbot=0xFF111A33,cacc=0xFFFF77A8,buttons=2,shape=RECT,led=GREEN),
'psx':disc(0xFF141416,0xFF2A2A30,ctop=0xFFC8C8CA,cbot=0xFFA2A2A6,cacc=0xFF8A8A90,buttons=2,shape=ROUND,led=GREEN),
'dreamcast':disc(0xFFC9CCD2,0xFF9DA1AA,ctop=0xFFEAEAEC,cbot=0xFFC4C4C8,cacc=0xFFB0B0B6,buttons=2,shape=ROUND,led=ORANGE),
}
def draw(cr,st,art):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*argb(0xFF1C1E2C)[:3]); g.add_color_stop_rgb(1,*argb(0xFF09090D)[:3]); cr.set_source(g); cr.paint()
    unit=(H*.46)/max(st['h'],st['w']*.75); mw,mh=st['w']*unit,st['h']*unit; slotY=H*.70; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip()
    if st['media']=='disc':
        R=mh/2; cy=top+R
        cr.arc(cx,cy,R,0,2*math.pi); cr.set_source_rgba(*argb(st['body'])); cr.fill()
        cr.save(); cr.set_fill_rule(cairo.FILL_RULE_EVEN_ODD); cr.arc(cx,cy,R*.94,0,2*math.pi); cr.new_sub_path(); cr.arc(cx,cy,R*.30,0,2*math.pi); cr.clip()
        aw,ah=art.get_width(),art.get_height(); sc=max(2*R/aw,2*R/ah); cr.translate(cx,cy); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
        cr.arc(cx,cy,R*.30,0,2*math.pi); cr.set_source_rgba(*argb(0x66BFC3CC)); cr.fill(); cr.arc(cx,cy,R*.11,0,2*math.pi); cr.set_source_rgb(.05,.05,.06); cr.fill()
    else:
        x0,y0,x1,y1=cx-mw/2,top,cx+mw/2,top+mh; w,h=mw,mh; corner=st['corner']*min(w,h)*2
        if st['notch']:
            cut=min(w,h)*.16; cr.new_path(); cr.move_to(x0+corner,y0); cr.line_to(x1-cut,y0); cr.line_to(x1,y0+cut); cr.line_to(x1,y1-corner); cr.line_to(x1-corner,y1); cr.line_to(x0+corner,y1); cr.line_to(x0,y1-corner); cr.line_to(x0,y0+corner); cr.close_path()
        else:
            tr=min(w,h)*.22 if st['roundTop'] else corner; rr(cr,x0,y0,x1,y1,tr,tr,corner,corner)
        cr.set_source_rgba(*argb(st['body'])); cr.fill_preserve()
        g=cairo.LinearGradient(x0,0,x1,0); g.add_color_stop_rgba(0,1,1,1,.19); g.add_color_stop_rgba(.5,1,1,1,0); g.add_color_stop_rgba(1,0,0,0,.16); cr.set_source(g); cr.fill_preserve()
        cr.set_source_rgba(*argb(st['acc'])); cr.set_line_width(max(2,w*.015)); cr.stroke()
        l,t,r,b=st['lab']
        if st['ridges']:
            ya=y0+h*(b+.06); yb=y1-h*.06; gap=(yb-ya)/(st['ridges']+1); cr.set_line_width(max(2,h*.012))
            for i in range(1,st['ridges']+1): cr.move_to(x0+w*.18,ya+gap*i); cr.line_to(x1-w*.18,ya+gap*i); cr.stroke()
        if st['grips']:
            cr.set_line_width(max(2,w*.012)); gy0=y0+h*(b+.08); gy1=y1-h*.08
            for i in range(4):
                for gx in (x0+w*(.05+i*.025),x1-w*(.05+i*.025)): cr.move_to(gx,gy0); cr.line_to(gx,gy1); cr.stroke()
        lx0,ly0,lx1,ly1=x0+w*l,y0+h*t,x0+w*r,y0+h*b
        if st['well']:
            ins=min(w,h)*.035; wr=min(w,h)*.05; rr(cr,lx0-ins,ly0-ins,lx1+ins,ly1+ins,wr,wr,wr,wr); cr.set_source_rgba(*argb(st['acc'])); cr.fill()
        lr=0 if st['pixel'] else min(w,h)*.03
        cr.save(); rr(cr,lx0,ly0,lx1,ly1,lr,lr,lr,lr) if lr else cr.rectangle(lx0,ly0,lx1-lx0,ly1-ly0); cr.clip()
        aw,ah=art.get_width(),art.get_height(); sc=max((lx1-lx0)/aw,(ly1-ly0)/ah); cr.translate((lx0+lx1)/2,(ly0+ly1)/2); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
    cr.restore()
    left,right,r=W*.10,W*.90,H*.03
    rr(cr,left,slotY,right,H*1.05,r,r,r,r); g=cairo.LinearGradient(0,slotY,0,H); g.add_color_stop_rgb(0,*argb(st['ctop'])[:3]); g.add_color_stop_rgb(1,*argb(st['cbot'])[:3]); cr.set_source(g); cr.fill()
    dw,dh=mw*1.45,H*.07; rr(cr,W/2-dw/2,slotY+H*.006,W/2+dw/2,slotY+dh,dh*.3,dh*.3,dh*.3,dh*.3); cr.set_source_rgb(*dk(st['ctop'],.12)); cr.fill()
    if st['band']: cr.rectangle(left,slotY+H*.16,right-left,H); cr.set_source_rgba(*argb(st['band'])); cr.fill()
    cr.rectangle(left+r,slotY+H*.135,right-left-2*r,max(2,H*.004)); cr.set_source_rgb(*dk(st['cbot'],.25)); cr.fill()
    for i in range(st['buttons']):
        if st['shape']==ROUND:
            br=H*.024; bx=left+W*.09+i*br*3; by=slotY+H*.085-i*br*.9
            cr.arc(bx,by,br*1.22,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.3)); cr.fill()
            cr.arc(bx,by,br,0,2*math.pi); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
        else:
            keys=st['shape']==RECT; bw=W*(.065 if keys else .075); bh=H*(.034 if keys else .026); bx=left+W*.07+i*(bw+W*.035); by=slotY+H*(.06 if keys else .07); q=bh*.18 if keys else bh; e=H*.006
            rr(cr,bx-e,by-e,bx+bw+e,by+bh+e,q,q,q,q); cr.set_source_rgb(*dk(st['ctop'],.3)); cr.fill()
            q2=q if keys else bh/2; rr(cr,bx,by,bx+bw,by+bh,q2,q2,q2,q2); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
    sw,sh=mw*1.10,H*.022; rr(cr,W/2-sw/2,slotY-sh*.15,W/2+sw/2,slotY+sh,sh*.4,sh*.4,sh*.4,sh*.4); cr.set_source_rgb(.02,.02,.03); cr.fill()
    lx,ly,lr=right-W*.07,slotY+H*.08,H*.012; lc=argb(st['led'])
    gg=cairo.RadialGradient(lx,ly,0,lx,ly,lr*6); gg.add_color_stop_rgba(0,lc[0],lc[1],lc[2],.47); gg.add_color_stop_rgba(1,lc[0],lc[1],lc[2],0); cr.arc(lx,ly,lr*6,0,2*math.pi); cr.set_source(gg); cr.fill()
    cr.arc(lx,ly,lr,0,2*math.pi); cr.set_source_rgb(*lc[:3]); cr.fill()
def standin():
    a=cairo.ImageSurface(cairo.FORMAT_ARGB32,600,400); c=cairo.Context(a)
    g=cairo.LinearGradient(0,0,0,400); g.add_color_stop_rgb(0,.15,.25,.6); g.add_color_stop_rgb(1,.9,.5,.3); c.set_source(g); c.paint()
    c.arc(420,140,60,0,2*math.pi); c.set_source_rgba(1,.95,.8,.9); c.fill()
    c.select_font_face("DejaVu Sans",cairo.FONT_SLANT_ITALIC,cairo.FONT_WEIGHT_BOLD); c.set_font_size(70); e=c.text_extents("QUEST"); c.move_to(300-e[4]/2,250); c.text_path("QUEST"); c.set_source_rgb(1,.85,.25); c.fill()
    return a
art=standin(); keys=list(S)
cols=4; rows=(len(keys)+cols-1)//cols
sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*cols,H*rows); sc=cairo.Context(sheet)
for i,k in enumerate(keys):
    s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,S[k],art)
    c.select_font_face("DejaVu Sans"); c.set_font_size(22); c.set_source_rgb(1,1,1); c.move_to(14,32); c.show_text(k)
    sc.set_source_surface(s,(i%cols)*W,(i//cols)*H); sc.paint()
sheet.write_to_png('/tmp/preview/systems.png'); print('ok')
