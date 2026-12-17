import math, cairocffi as cairo
W,H=520,450
def argb(c): return ((c>>16)&255)/255,((c>>8)&255)/255,(c&255)/255,((c>>24)&255)/255
def rgb(c): return argb(c)[:3]
def dk(c,k): r,g,b=rgb(c); return (r*(1-k),g*(1-k),b*(1-k))
def mix(a,b,t): A,B=rgb(a),rgb(b); return tuple(A[i]+(B[i]-A[i])*t for i in range(3))
def rr(cr,x0,y0,x1,y1,a,b=None,c=None,d=None):
    b=a if b is None else b; c=a if c is None else c; d=a if d is None else d
    cr.new_path(); cr.move_to(x0+a,y0); cr.line_to(x1-b,y0); cr.arc(x1-b,y0+b,b,-math.pi/2,0); cr.line_to(x1,y1-c); cr.arc(x1-c,y1-c,c,0,math.pi/2); cr.line_to(x0+d,y1); cr.arc(x0+d,y1-d,d,math.pi/2,math.pi); cr.line_to(x0,y0+a); cr.arc(x0+a,y0+a,a,math.pi,1.5*math.pi); cr.close_path()
PILL,RECT,ROUND=0,1,2
FRONT,FLANK,RIGHT,DISC,LEFT,PORTRAIT,LANDSCAPE=range(7)
RED,GREEN,ORANGE=0xFFFF3B30,0xFF3BD16F,0xFFFF8A1E
def cart(body,acc,w,h,corner,l,t,r,b,ridges,roundTop,**k):
    d=dict(media='cart',body=body,acc=acc,label=0xFFEDE6D6,w=w,h=h,corner=corner,lab=(l,t,r,b),ridges=ridges,roundTop=roundTop,pixel=False,
           ctop=0xFF3A3B44,cbot=0xFF1A1B20,cacc=0xFF55555E,shape=PILL,band=0,led=RED,notch=False,grips=False,well=True,layout=LEFT,
           bezel=0xFF2A2A30,soff=0xFF2C3320,son=0xFFB8C8A0); d.update(k); return d
def disc(body,acc,**k):
    d=dict(media='disc',body=body,acc=acc,label=0xFFF4F4F4,w=120,h=120,ctop=0xFF3A3B44,cbot=0xFF1A1B20,cacc=0xFF55555E,shape=ROUND,band=0,led=RED,layout=DISC); d.update(k); return d
S={
'nes':cart(0xFF8C8C90,0xFF5C5C62,120,136,0.03,0.12,0.14,0.88,0.66,6,False,ctop=0xFFCBCAC6,cbot=0xFFB4B3AE,cacc=0xFF2C2C30,band=0xFF2E2E33,shape=RECT,layout=FRONT),
'snes':cart(0xFFB9B9C1,0xFF8A8A94,140,104,0.06,0.13,0.09,0.87,0.58,0,True,ctop=0xFFD3D3D9,cbot=0xFF9C9CA4,cacc=0xFF7C6CB4,grips=True,layout=FLANK),
'n64':cart(0xFF85858D,0xFF5B5B63,132,104,0.08,0.14,0.10,0.86,0.56,0,True,grips=True,ctop=0xFF3E3E45,cbot=0xFF1C1C21,cacc=0xFF7C7C86,layout=FLANK),
'genesis':cart(0xFF1D1D20,0xFF3A3A41,122,138,0.05,0.09,0.08,0.91,0.68,5,False,ctop=0xFF2C2C31,cbot=0xFF101012,cacc=0xFF3C3C44,shape=RECT,layout=RIGHT),
'sms':cart(0xFF1D1D20,0xFF3A3A41,120,100,0.05,0.10,0.12,0.90,0.68,3,False,ctop=0xFF26262B,cbot=0xFF0F0F11,cacc=0xFFC8282E,shape=RECT,layout=RIGHT),
'neogeo':cart(0xFF141416,0xFF33333A,120,172,0.03,0.08,0.06,0.92,0.56,8,False,grips=True,ctop=0xFF232327,cbot=0xFF0D0D0F,cacc=0xFFC9A23C,shape=RECT,layout=RIGHT),
'gb':cart(0xFF8E8E94,0xFF65656C,74,82,0.05,0.12,0.20,0.88,0.70,3,False,notch=True,ctop=0xFFD2CFC6,cbot=0xFFC2BEB3,cacc=0xFF9C2456,layout=PORTRAIT,bezel=0xFF545868,soff=0xFF3E4A22,son=0xFF9BBC0F),
'gbc':cart(0xFF34343C,0xFF1F1F25,74,82,0.05,0.12,0.20,0.88,0.70,3,False,notch=True,ctop=0xFF7A5CC0,cbot=0xFF6A4DAE,cacc=0xFF2A2A33,layout=PORTRAIT,bezel=0xFF1E1E24,soff=0xFF23262A,son=0xFFD8ECF2),
'gba':cart(0xFF7C7C84,0xFF55555D,88,58,0.08,0.10,0.10,0.90,0.62,0,False,ctop=0xFF4F4DA6,cbot=0xFF44429A,cacc=0xFF8E8EA6,layout=LANDSCAPE,bezel=0xFF1E1E26,soff=0xFF22252B,son=0xFFDCE6F0,led=GREEN),
'gg':cart(0xFF1D1D20,0xFF3A3A41,82,66,0.06,0.10,0.12,0.90,0.68,0,False,ctop=0xFF2A2A30,cbot=0xFF222228,cacc=0xFF2F5BC8,layout=LANDSCAPE,bezel=0xFF101013,soff=0xFF1C2024,son=0xFFDDE8EE,led=GREEN),
'nds':cart(0xFF3B3B42,0xFF26262B,62,54,0.08,0.10,0.10,0.90,0.70,0,False,ctop=0xFFC4C7CD,cbot=0xFFB6B9C0,cacc=0xFF4A4A52,layout=LANDSCAPE,bezel=0xFF2A2C33,soff=0xFF22252B,son=0xFFE6EEF6,led=GREEN),
'pico8':cart(0xFFC8283A,0xFF7E1426,104,112,0.0,0.12,0.12,0.88,0.70,4,False,label=0xFF1D2B53,pixel=True,ctop=0xFF1D2B53,cbot=0xFF111A33,cacc=0xFFFF77A8,shape=RECT,layout=LEFT,led=GREEN),
'psx':disc(0xFF141416,0xFF2A2A30,ctop=0xFFC8C8CA,cbot=0xFFA2A2A6,cacc=0xFF8A8A90,led=GREEN),
'dreamcast':disc(0xFFC9CCD2,0xFF9DA1AA,ctop=0xFFEAEAEC,cbot=0xFFC4C4C8,cacc=0xFFB0B0B6,led=ORANGE),
}
def handheld(st): return st['layout'] in (PORTRAIT,LANDSCAPE)

def key(cr,st,x,y,w,h,shape):
    e=H*.006
    if shape==ROUND:
        r=h; cr.arc(x,y,r*1.22,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.3)); cr.fill()
        cr.arc(x,y,r,0,2*math.pi); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
        cr.arc(x-r*.3,y-r*.35,r*.35,0,2*math.pi); cr.set_source_rgba(1,1,1,.25); cr.fill(); return
    q=h*.18 if shape==RECT else h/2
    rr(cr,x-e,y-e,x+w+e,y+h+e,q+e); cr.set_source_rgb(*dk(st['ctop'],.3)); cr.fill()
    rr(cr,x,y,x+w,y+h,q); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
    cr.rectangle(x+w*.15,y+h*.2,w*.7,h*.15); cr.set_source_rgba(1,1,1,.2); cr.fill()

def led(cr,st,x,y,on):
    lr=H*.012; lc=rgb(st['led'])
    if on>0:
        g=cairo.RadialGradient(x,y,0,x,y,lr*6); g.add_color_stop_rgba(0,*lc,.47*on); g.add_color_stop_rgba(1,*lc,0); cr.arc(x,y,lr*6,0,2*math.pi); cr.set_source(g); cr.fill()
    cr.arc(x,y,lr,0,2*math.pi); cr.set_source_rgb(*mix(st['led'],0xFF000000,.78*(1-on)) if on<1 else lc); cr.fill()

def dpad(cr,cx,cy,s,col):
    t=s*.36
    cr.rectangle(cx-t/2,cy-s/2,t,s); cr.rectangle(cx-s/2,cy-t/2,s,t); cr.set_source_rgb(*col); cr.fill()
    cr.arc(cx,cy,t*.28,0,2*math.pi); cr.set_source_rgba(1,1,1,.08); cr.fill()

def console(cr,st,slotY,mw,on):
    left,right,r=W*.10,W*.90,H*.03
    rr(cr,left,slotY,right,H*1.05,r); g=cairo.LinearGradient(0,slotY,0,H); g.add_color_stop_rgb(0,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    if st['layout']==DISC:
        # round top-loading lid around the opening
        lw=mw*1.25; lh=H*.075; cxm=W/2
        cr.save(); cr.translate(cxm,slotY+lh*.55); cr.scale(lw/2,lh/2); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgb(*dk(st['ctop'],.10)); cr.fill()
        cr.save(); cr.translate(cxm,slotY+lh*.55); cr.scale(lw/2,lh/2); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.25); cr.set_line_width(1.5); cr.stroke()
    else:
        dw,dh=mw*1.45,H*.07; rr(cr,W/2-dw/2,slotY+H*.006,W/2+dw/2,slotY+dh,dh*.3); cr.set_source_rgb(*dk(st['ctop'],.12)); cr.fill()
    if st['band']: cr.rectangle(left,slotY+H*.16,right-left,H); cr.set_source_rgba(*argb(st['band'])); cr.fill()
    cr.rectangle(left+r,slotY+H*.135,right-left-2*r,max(2,H*.004)); cr.set_source_rgb(*dk(st['cbot'],.25)); cr.fill()
    L=st['layout']; sh=st['shape']
    if L==FRONT:  # light and two keys on the front band, left
        led(cr,st,left+W*.07,slotY+H*.215,on)
        for i in range(2): key(cr,st,left+W*.12+i*W*.10,slotY+H*.195,W*.075,H*.04,RECT)
    elif L==FLANK:  # a slider on each side of the slot, light at front left
        bw,bh=W*.075,H*.026
        key(cr,st,left+W*.045,slotY+H*.085,bw,bh,PILL)
        key(cr,st,right-W*.045-bw,slotY+H*.085,bw,bh,PILL)
        led(cr,st,left+W*.045+bw+W*.05,slotY+H*.098,on)
    elif L==RIGHT:  # keys on the right, light on the left
        for i in range(2): key(cr,st,right-W*.07-W*.065-i*W*.10,slotY+H*.06,W*.065,H*.034,RECT)
        led(cr,st,left+W*.07,slotY+H*.08,on)
    elif L==DISC:  # round buttons at front right, light beside them
        for i in range(2): key(cr,st,right-W*.08-i*W*.075,slotY+H*.10,0,H*.022,ROUND)
        led(cr,st,left+W*.07,slotY+H*.10,on)
    else:  # LEFT
        for i in range(2): key(cr,st,left+W*.07+i*W*.10,slotY+H*.06,W*.065,H*.034,sh)
        led(cr,st,right-W*.07,slotY+H*.08,on)

def screen(cr,st,x0,y0,x1,y1,on):
    rr(cr,x0,y0,x1,y1,H*.012); cr.set_source_rgb(*mix(st['soff'],st['son'],on)); cr.fill()
    if on>0:
        g=cairo.LinearGradient(x0,y0,x1,y1); g.add_color_stop_rgba(0,1,1,1,.18*on); g.add_color_stop_rgba(.5,1,1,1,0); rr(cr,x0,y0,x1,y1,H*.012); cr.set_source(g); cr.fill()

def handheld_body(cr,st,slotY,mw,on):
    cxm=W/2
    if st['layout']==PORTRAIT:
        bw=H*.78; x0=cxm-bw/2; x1=cxm+bw/2
    else:
        bw=W*.90; x0=cxm-bw/2; x1=cxm+bw/2
    rad=H*.05
    rr(cr,x0,slotY,x1,H*1.2,rad); g=cairo.LinearGradient(0,slotY,0,H); g.add_color_stop_rgb(0,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    # top edge ridge where the cart goes in
    cr.rectangle(x0+rad,slotY+H*.012,bw-2*rad,max(1.5,H*.004)); cr.set_source_rgba(0,0,0,.18); cr.fill()
    darkk=dk(st['ctop'],.55)
    if st['layout']==PORTRAIT:
        bx0,by0,bx1,by1=x0+bw*.09,slotY+H*.06,x1-bw*.09,slotY+H*.30
        rr(cr,bx0,by0,bx1,by1,H*.016); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
        sx0,sy0=bx0+bw*.17,by0+H*.025; sx1,sy1=bx1-bw*.17,by1-H*.025
        screen(cr,st,sx0,sy0,sx1,sy1,on)
        led(cr,st,bx0+bw*.07,by0+(by1-by0)*.42,on)
        dpad(cr,x0+bw*.24,slotY+H*.39,H*.085,darkk)
        for i in range(2):
            bxx=x1-bw*.30+i*bw*.13; byy=slotY+H*.40-i*H*.03
            cr.arc(bxx,byy,H*.026*1.2,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.25)); cr.fill()
            cr.arc(bxx,byy,H*.026,0,2*math.pi); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
        for i in range(2):
            px=cxm-bw*.11+i*bw*.13; py=slotY+H*.465
            rr(cr,px,py,px+bw*.09,py+H*.014,H*.007); cr.set_source_rgb(*dk(st['ctop'],.35)); cr.fill()
    else:
        sw=bw*.40; sx0,sx1=cxm-sw/2,cxm+sw/2; sy0,sy1=slotY+H*.07,slotY+H*.34
        rr(cr,sx0-bw*.035,sy0-H*.025,sx1+bw*.035,sy1+H*.025,H*.016); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
        screen(cr,st,sx0,sy0,sx1,sy1,on)
        dpad(cr,x0+bw*.14,slotY+H*.22,H*.09,darkk)
        led(cr,st,x0+bw*.14,slotY+H*.10,on)
        for i in range(2):
            bxx=x1-bw*.17+i*bw*.07; byy=slotY+H*.235-i*H*.035
            cr.arc(bxx,byy,H*.026*1.2,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.25)); cr.fill()
            cr.arc(bxx,byy,H*.026,0,2*math.pi); cr.set_source_rgba(*argb(st['cacc'])); cr.fill()
    # slot opening on the top edge
    sw2,sh2=mw*1.10,H*.022; rr(cr,cxm-sw2/2,slotY-sh2*.15,cxm+sw2/2,slotY+sh2*.55,sh2*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()

def draw(cr,st,art,on):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    hh=handheld(st)
    slotY=H*(.50 if hh else .70)
    unit=(H*(.40 if hh else .46))/max(st['h'],st['w']*.75); mw,mh=st['w']*unit,st['h']*unit; cx=W/2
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
            ins=min(w,h)*.035; wr=min(w,h)*.05; rr(cr,lx0-ins,ly0-ins,lx1+ins,ly1+ins,wr); cr.set_source_rgba(*argb(st['acc'])); cr.fill()
        lr=0.01 if st['pixel'] else min(w,h)*.03
        cr.save(); rr(cr,lx0,ly0,lx1,ly1,lr); cr.clip()
        aw,ah=art.get_width(),art.get_height(); sc=max((lx1-lx0)/aw,(ly1-ly0)/ah); cr.translate((lx0+lx1)/2,(ly0+ly1)/2); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
    cr.restore()
    if hh: handheld_body(cr,st,slotY,mw,on)
    else:
        console(cr,st,slotY,mw,on)
        if st['layout']!=DISC:
            sw,sh=mw*1.10,H*.022; rr(cr,W/2-sw/2,slotY-sh*.15,W/2+sw/2,slotY+sh,sh*.4); cr.set_source_rgb(.02,.02,.03); cr.fill()
        else:
            sw,sh=mw*1.02,H*.016; rr(cr,W/2-sw/2,slotY-sh*.15,W/2+sw/2,slotY+sh,sh*.4); cr.set_source_rgb(.02,.02,.03); cr.fill()

def standin():
    a=cairo.ImageSurface(cairo.FORMAT_ARGB32,600,400); c=cairo.Context(a)
    g=cairo.LinearGradient(0,0,0,400); g.add_color_stop_rgb(0,.15,.25,.6); g.add_color_stop_rgb(1,.9,.5,.3); c.set_source(g); c.paint()
    c.arc(420,140,60,0,2*math.pi); c.set_source_rgba(1,.95,.8,.9); c.fill()
    c.select_font_face("DejaVu Sans",cairo.FONT_SLANT_ITALIC,cairo.FONT_WEIGHT_BOLD); c.set_font_size(70); e=c.text_extents("QUEST"); c.move_to(300-e[4]/2,250); c.text_path("QUEST"); c.set_source_rgb(1,.85,.25); c.fill()
    return a
if __name__=='__main__':
    import sys
    art=standin(); keys=list(S); on=float(sys.argv[1]) if len(sys.argv)>1 else 1.0
    cols=4; rows=(len(keys)+cols-1)//cols
    sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*cols,H*rows); sc=cairo.Context(sheet)
    for i,k in enumerate(keys):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,S[k],art,on)
        c.select_font_face("DejaVu Sans"); c.set_font_size(22); c.set_source_rgb(1,1,1); c.move_to(14,32); c.show_text(k)
        sc.set_source_surface(s,(i%cols)*W,(i//cols)*H); sc.paint()
    sheet.write_to_png('/tmp/preview/systems2.png'); print('ok')
