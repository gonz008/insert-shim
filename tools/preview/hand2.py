import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin,led,PORTRAIT,LANDSCAPE
def lt(c,k): r,g,b=rgb(c); return (r+(1-r)*k,g+(1-g)*k,b+(1-b)*k)
def body_grad(cr,st,y0,y1):
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.10)); g.add_color_stop_rgb(.25,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); return g
def capsule(cr,cx,cy,len_,r,ang):
    cr.save(); cr.translate(cx,cy); cr.rotate(ang); rr(cr,-len_/2,-r,len_/2,r,r*.999); cr.restore()
def button(cr,x,y,r,col,recess):
    cr.arc(x,y,r*1.18,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
    g=cairo.RadialGradient(x-r*.35,y-r*.4,r*.1,x,y,r); g.add_color_stop_rgb(0,*lt(col,.30)); g.add_color_stop_rgb(1,*rgb(col)); cr.arc(x,y,r,0,2*math.pi); cr.set_source(g); cr.fill()
def dpad(cr,cx,cy,s,col,recess=None):
    if recess: cr.arc(cx,cy,s*.72,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
    t=s*.34; r=t*.18
    rr(cr,cx-t/2,cy-s/2,cx+t/2,cy+s/2,r); cr.set_source_rgb(*col); cr.fill()
    rr(cr,cx-s/2,cy-t/2,cx+s/2,cy+t/2,r); cr.set_source_rgb(*col); cr.fill()
    cr.rectangle(cx-t/2+1,cy-s/2+1,t-2,s*.18); cr.set_source_rgba(1,1,1,.10); cr.fill()
    cr.arc(cx,cy,t*.26,0,2*math.pi); cr.set_source_rgba(0,0,0,.25); cr.fill()
def screen(cr,st,x0,y0,x1,y1,on,rad):
    rr(cr,x0,y0,x1,y1,rad); cr.set_source_rgb(*mix(st['soff'],st['son'],on)); cr.fill()
    g=cairo.LinearGradient(x0,y0,x1,y1); g.add_color_stop_rgba(0,1,1,1,.06+.14*on); g.add_color_stop_rgba(.45,1,1,1,0); rr(cr,x0,y0,x1,y1,rad); cr.set_source(g); cr.fill()
    # inner shadow at the top
    g=cairo.LinearGradient(0,y0,0,y0+(y1-y0)*.12); g.add_color_stop_rgba(0,0,0,0,.35); g.add_color_stop_rgba(1,0,0,0,0); rr(cr,x0,y0,x1,y1,rad); cr.set_source(g); cr.fill()
def slot(cr,cx,slotY,mw):
    sw,sh=mw*1.10,H*.022; rr(cr,cx-sw/2,slotY-sh*.15,cx+sw/2,slotY+sh*.55,sh*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()

def handheld2(cr,st,key,slotY,mw,on):
    cx=W/2; dark=dk(st['ctop'],.62); recess=dk(st['ctop'],.18)
    if key in ('gb','gbc'):
        bw=H*.74; x0,x1=cx-bw/2,cx+bw/2; y0=slotY
        rr(cr,x0,y0,x1,H*1.3,H*.03,H*.03,H*.03,H*.03); cr.set_source(body_grad(cr,st,y0,H)); cr.fill()
        # edge highlight
        rr(cr,x0,y0,x1,H*1.3,H*.03); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(2); cr.stroke()
        # top ridges either side of the slot
        for sx in (-1,1):
            for i in range(3):
                xx=cx+sx*(mw*.65+i*H*.012); cr.rectangle(xx,y0+H*.004,H*.004,H*.02); cr.set_source_rgba(0,0,0,.18); cr.fill()
        # bezel
        bx0,by0,bx1,by1=x0+bw*.08,y0+H*.055,x1-bw*.08,y0+H*.30
        brad=H*.022
        rr(cr,bx0,by0,bx1,by1,brad,brad,H*.07 if key=='gb' else brad,brad); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
        g=cairo.LinearGradient(0,by0,0,by1); g.add_color_stop_rgba(0,1,1,1,.06); g.add_color_stop_rgba(1,0,0,0,.10)
        rr(cr,bx0,by0,bx1,by1,brad,brad,H*.07 if key=='gb' else brad,brad); cr.set_source(g); cr.fill()
        if key=='gb':
            for i,c in enumerate((0xFF8A2C5A,0xFF2C3C7A)):
                cr.rectangle(bx0+bw*.04,by0+H*.014+i*H*.007,(bx1-bx0)-bw*.08,H*.003); cr.set_source_rgb(*rgb(c)); cr.fill()
        sx0,sy0,sx1,sy1=bx0+bw*.19,by0+H*.035,bx1-bw*.11,by1-H*.03
        screen(cr,st,sx0,sy0,sx1,sy1,on,H*.006)
        led(cr,st,bx0+bw*.075,by0+(by1-by0)*.45,on)
        # controls
        dpad(cr,x0+bw*.23,y0+H*.395,H*.095,dark,recess)
        ang=-math.radians(25)
        capsule(cr,x1-bw*.25,y0+H*.385,bw*.30,H*.040,ang); cr.set_source_rgb(*recess); cr.fill()
        for i in (-1,1):
            bxx=x1-bw*.25+i*bw*.075*math.cos(ang); byy=y0+H*.385+i*bw*.075*math.sin(ang)
            button(cr,bxx,byy,H*.028,st['cacc'],recess)
        for i in (-1,1):
            capsule(cr,cx+i*bw*.07,y0+H*.475,bw*.10,H*.011,ang); cr.set_source_rgb(*recess); cr.fill()
            capsule(cr,cx+i*bw*.07,y0+H*.475,bw*.085,H*.007,ang); cr.set_source_rgb(*dk(st['ctop'],.40)); cr.fill()
        # speaker grille
        for i in range(6):
            capsule(cr,x1-bw*.12+i*bw*.032,y0+H*.47+i*0,bw*.12,H*.006,-math.radians(60)); cr.set_source_rgba(0,0,0,.28); cr.fill()
    elif key=='gba':
        bw=W*.90; x0,x1=cx-bw/2,cx+bw/2; y0=slotY+H*.02
        R=bw*.27   # capsule ends: the body is a wide pill
        # curved shoulder buttons hugging the top corners
        for sx in (-1,1):
            cr.save(); cr.new_path()
            ccx=x0+R if sx<0 else x1-R
            a0,a1=(math.pi*1.08,math.pi*1.42) if sx<0 else (math.pi*1.58,math.pi*1.92)
            cr.arc(ccx,y0+R,R+H*.018,a0,a1); cr.set_line_width(H*.034); cr.set_line_cap(cairo.LINE_CAP_ROUND)
            cr.set_source_rgb(*lt(st['ctop'],.40)); cr.stroke(); cr.restore()
        rr(cr,x0,y0,x1,H*1.3,R); cr.set_source(body_grad(cr,st,y0,H)); cr.fill()
        rr(cr,x0,y0,x1,H*1.3,R); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(2); cr.stroke()
        sw=bw*.42; sx0,sx1=cx-sw/2,cx+sw/2; sy0,sy1=y0+H*.075,y0+H*.335
        rr(cr,sx0-bw*.035,sy0-H*.03,sx1+bw*.035,sy1+H*.035,H*.03); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
        screen(cr,st,sx0,sy0,sx1,sy1,on,H*.006)
        dpad(cr,x0+bw*.17,y0+H*.24,H*.10,dark,recess)
        led(cr,st,x0+bw*.24,y0+H*.11,on)
        ang=-math.radians(20)
        for i in (-1,1):
            bxx=x1-bw*.17+i*bw*.045*math.cos(ang); byy=y0+H*.24+i*bw*.045*math.sin(ang)
            button(cr,bxx,byy,H*.030,st['cacc'],recess)
        for i in (0,1):
            cr.arc(x0+bw*.13+i*bw*.05,y0+H*.36,H*.011,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
        for r_ in range(3):
            for c_ in range(3):
                cr.arc(x1-bw*.20+c_*H*.022,y0+H*.34+r_*H*.022,H*.005,0,2*math.pi); cr.set_source_rgba(0,0,0,.35); cr.fill()
    elif key=='gg':
        bw=W*.94; x0,x1=cx-bw/2,cx+bw/2; y0=slotY
        R=H*.08
        rr(cr,x0,y0,x1,H*1.3,R); cr.set_source(body_grad(cr,st,y0,H)); cr.fill()
        sw=bw*.40; sx0,sx1=cx-sw/2,cx+sw/2; sy0,sy1=y0+H*.075,y0+H*.33
        rr(cr,sx0-bw*.06,sy0-H*.04,sx1+bw*.06,sy1+H*.05,H*.025); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
        screen(cr,st,sx0,sy0,sx1,sy1,on,H*.004)
        dpad(cr,x0+bw*.14,y0+H*.22,H*.10,dk(st['ctop'],.35),dk(st['ctop'],.10))
        led(cr,st,x0+bw*.14,y0+H*.085,on)
        for i in range(2):
            button(cr,x1-bw*.20+i*bw*.075,y0+H*.235-i*H*.02,H*.032,st['cacc'],dk(st['ctop'],.12))
        button(cr,x1-bw*.14,y0+H*.11,H*.014,st['cacc'],dk(st['ctop'],.12))
        for i in range(4):
            capsule(cr,x0+bw*.09,y0+H*.36+i*H*.022,bw*.06,H*.005,0); cr.set_source_rgba(0,0,0,.4); cr.fill()
    elif key=='nds':
        # Closed clamshell seen from above: the card goes into Slot 1 on the back edge,
        # between the hinge knuckles; you open the lid afterwards.
        bw=W*.80; x0,x1=cx-bw/2,cx+bw/2; y0=slotY+H*.012
        R=H*.06
        rr(cr,x0,y0,x1,H*1.3,R); cr.set_source(body_grad(cr,st,y0,H)); cr.fill()
        # lid seam and inset panel
        rr(cr,x0+bw*.03,y0+H*.07,x1-bw*.03,H*1.3,R*.8); cr.set_source_rgba(0,0,0,.10); cr.set_line_width(2); cr.stroke()
        g=cairo.LinearGradient(x0,y0,x1,H); g.add_color_stop_rgba(0,1,1,1,.22); g.add_color_stop_rgba(.35,1,1,1,0); g.add_color_stop_rgba(.7,1,1,1,.08); g.add_color_stop_rgba(1,1,1,1,0)
        rr(cr,x0+bw*.03,y0+H*.07,x1-bw*.03,H*1.3,R*.8); cr.set_source(g); cr.fill()
        # hinge knuckles at the back corners
        for sx in (-1,1):
            hx0=x0+bw*.04 if sx<0 else x1-bw*.04-bw*.22
            rr(cr,hx0,y0-H*.02,hx0+bw*.22,y0+H*.05,H*.03)
            g=cairo.LinearGradient(0,y0-H*.02,0,y0+H*.05); g.add_color_stop_rgb(0,*lt(st['ctop'],.30)); g.add_color_stop_rgb(.5,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*dk(st['ctop'],.25)); cr.set_source(g); cr.fill()
        # power light on the right knuckle
        led(cr,st,x1-bw*.07,y0+H*.015,on)
        # a soft emboss in the middle of the lid
        cr.save(); cr.translate(cx,y0+H*.25); cr.scale(bw*.16,H*.06); cr.arc(0,0,1,0,2*math.pi); cr.restore()
        cr.set_source_rgba(0,0,0,.05); cr.fill()
    slot(cr,cx,slotY,mw)

S['gba'].update(ctop=0xFF5A57B8,cbot=0xFF46449E,cacc=0xFFA9A4D8)
S['gb'].update(cacc=0xFF9C2456)
S['gbc'].update(cacc=0xFF2A2A33)
S['nds'].update(cacc=0xFF5A5D66)

def draw_static(cr,key,art,on):
    from anim import draw_cart_face
    st=S[key]
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*.50; unit=(H*.40)/max(st['h'],st['w']*.75); mw,mh=st['w']*unit,st['h']*unit; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip(); draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False); cr.restore()
    handheld2(cr,st,key,slotY,mw,on)
if __name__=='__main__':
    art=standin(); keys=['gb','gbc','gba','gg','nds']
    sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*3,H*2); sc=cairo.Context(sheet)
    for i,k in enumerate(keys):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw_static(c,k,art,1.0 if i%2==0 else 0.0)
        c.set_source_rgb(1,1,1); c.set_font_size(20); c.move_to(10,24); c.show_text(k)
        sc.set_source_surface(s,(i%3)*W,(i//3)*H); sc.paint()
    sheet.write_to_png('/tmp/preview/hand2.png'); print('ok')
