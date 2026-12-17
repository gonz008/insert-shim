"""GBA pass 6: proportions and layout taken from the real 144.5 x 82 mm unit (all positions in mm, scaled)."""
import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin,led
from hand2 import lt, button, dpad
import anim
st=S['gba']; st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92,cacc=0xFF9D96D6,bezel=0xFF24232C)
K=0.5523
BW,BH=144.5,82.0          # real body, mm
RT=19.0                   # top corner radius (L/R buttons sit here)
SIDE=31.0                 # sides run straight down to here, then the grips round off
RX=44.0                   # bottom corners: elliptical, RX wide and (BH-SIDE) tall, flat bottom between

def outline(cr,x0,y0,m):
    """Flat top, tight top corners, straight sides, then one smooth curve per side into a gently rounded bottom."""
    x1=x0+BW*m; y1=y0+BH*m; rt=RT*m; ys=y0+SIDE*m; rx=RX*m; ry=y1-ys
    cr.new_path()
    cr.move_to(x0+rt,y0); cr.line_to(x1-rt,y0)
    cr.curve_to(x1-rt+rt*K,y0, x1,y0+rt-rt*K, x1,y0+rt)
    cr.line_to(x1,ys)
    cr.curve_to(x1,ys+ry*K, x1-rx+rx*K,y1, x1-rx,y1)
    cr.line_to(x0+rx,y1)
    cr.curve_to(x0+rx-rx*K,y1, x0,ys+ry*K, x0,ys)
    cr.line_to(x0,y0+rt)
    cr.curve_to(x0,y0+rt-rt*K, x0+rt-rt*K,y0, x0+rt,y0)
    cr.close_path()

def shoulder(cr,x0,y0,m,sx):
    """Grey L/R button wrapping a top corner."""
    x1=x0+BW*m; rt=RT*m; t=2.6*m; ext=16*m
    cx_=x0+rt if sx<0 else x1-rt; cy_=y0+rt
    cr.new_path()
    if sx<0:
        cr.arc(cx_,cy_,rt+t,math.pi*1.0,math.pi*1.5); cr.line_to(x0+rt+ext,y0-t)
        cr.line_to(x0+rt+ext,y0+t*.4); cr.line_to(x0+rt,y0+t*.4); cr.arc_negative(cx_,cy_,rt-t*.4,math.pi*1.5,math.pi*1.0)
    else:
        cr.move_to(x1-rt-ext,y0-t); cr.line_to(x1-rt,y0-t); cr.arc(cx_,cy_,rt+t,math.pi*1.5,math.pi*2.0)
        cr.arc_negative(cx_,cy_,rt-t*.4,math.pi*2.0,math.pi*1.5); cr.line_to(x1-rt-ext,y0+t*.4)
    cr.close_path()
    g=cairo.LinearGradient(0,y0-t,0,y0+rt); g.add_color_stop_rgb(0,*rgb(0xFFD6D6DE)); g.add_color_stop_rgb(1,*rgb(0xFF8A8A98))
    cr.set_source(g); cr.fill_preserve(); cr.set_source_rgba(0,0,0,.28); cr.set_line_width(1.1); cr.stroke()
    # gap line where the button meets the shell
    cr.new_path()
    if sx<0: cr.arc(cx_,cy_,rt-t*.4,math.pi*1.0,math.pi*1.5); cr.line_to(x0+rt+ext,y0+t*.4)
    else: cr.move_to(x1-rt-ext,y0+t*.4); cr.arc(cx_,cy_,rt-t*.4,math.pi*1.5,math.pi*2.0)
    cr.set_source_rgba(0,0,0,.35); cr.set_line_width(1.0); cr.stroke()

def gba(cr,slotY,on,dh):
    m=dh/BH; dw=BW*m; cx=W/2; x0=cx-dw/2; x1=x0+dw; y0=slotY; y1=y0+dh
    P=lambda x,y:(x0+x*m,y0+y*m)
    # floor shadow
    cr.save(); cr.translate(cx,y1+H*.024); cr.scale(dw*.44,H*.015); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.35); cr.fill()
    for sx in (-1,1): shoulder(cr,x0,y0,m,sx)
    # thickness: the back shell shows a little under the face
    cr.save(); cr.translate(0,2.0*m); outline(cr,x0,y0,m); cr.restore(); cr.set_source_rgb(*dk(st['cbot'],.40)); cr.fill()
    # face
    outline(cr,x0,y0,m)
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.10)); g.add_color_stop_rgb(.35,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    # rounded grips catch light on their upper curve
    for sx in (-1,1):
        gx=cx+sx*dw*.36; gy=y0+dh*.42
        g=cairo.RadialGradient(gx,gy,0,gx,gy,dh*.50); g.add_color_stop_rgba(0,1,1,1,.10); g.add_color_stop_rgba(1,1,1,1,0)
        outline(cr,x0,y0,m); cr.set_source(g); cr.fill()
    # darker toward the outer edge (the shell rolls away)
    cr.save(); outline(cr,x0,y0,m); cr.clip()
    outline(cr,x0,y0,m); cr.set_source_rgba(0,0,0,.16); cr.set_line_width(5*m); cr.stroke()
    cr.restore()
    outline(cr,x0,y0,m); cr.set_source_rgba(1,1,1,.13); cr.set_line_width(1.6); cr.stroke()
    # top light catch
    g=cairo.LinearGradient(0,y0,0,y0+8*m); g.add_color_stop_rgba(0,1,1,1,.18); g.add_color_stop_rgba(1,1,1,1,0)
    outline(cr,x0,y0,m); cr.set_source(g); cr.fill()

    # screen lens: one dark rounded panel, wide band above the screen (where the real logo sits; left blank)
    lx0,ly0=P(BW/2-37.0,6.5); lx1,ly1=P(BW/2+37.0,63.5); lr=6.5*m
    rr(cr,lx0-1.0*m,ly0-1.0*m,lx1+1.0*m,ly1+1.0*m,lr+1.0*m); cr.set_source_rgb(*dk(st['ctop'],.30)); cr.fill()
    g=cairo.LinearGradient(0,ly0,0,ly1); g.add_color_stop_rgb(0,*lt(st['bezel'],.06)); g.add_color_stop_rgb(1,*rgb(st['bezel']))
    rr(cr,lx0,ly0,lx1,ly1,lr); cr.set_source(g); cr.fill()
    # lens gloss: a soft band across the top-left
    cr.save(); rr(cr,lx0,ly0,lx1,ly1,lr); cr.clip()
    cr.move_to(lx0,ly0); cr.line_to(lx0+(lx1-lx0)*.55,ly0); cr.line_to(lx0+(lx1-lx0)*.25,ly1); cr.line_to(lx0,ly1); cr.close_path()
    cr.set_source_rgba(1,1,1,.035); cr.fill(); cr.restore()
    rr(cr,lx0+.8*m,ly0+.8*m,lx1-.8*m,ly1-.8*m,lr-.8*m); cr.set_source_rgba(1,1,1,.07); cr.set_line_width(1.0); cr.stroke()
    # thin printed line framing the screen, as on the real lens
    sx0,sy0=P(BW/2-30.6,17.5); sx1,sy1=P(BW/2+30.6,58.3)
    rr(cr,sx0-2.4*m,sy0-2.4*m,sx1+2.4*m,sy1+2.4*m,2.0*m); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(1.0); cr.stroke()
    # screen
    rr(cr,sx0-.8*m,sy0-.8*m,sx1+.8*m,sy1+.8*m,1.0*m); cr.set_source_rgb(.03,.03,.04); cr.fill()
    rr(cr,sx0,sy0,sx1,sy1,.6*m); cr.set_source_rgb(*mix(0xFF2A2E33,0xFF56626A,on)); cr.fill()
    if on>0:
        scx,scy=(sx0+sx1)/2,(sy0+sy1)/2
        g=cairo.RadialGradient(scx,scy,0,scx,scy,(sx1-sx0)*.55); g.add_color_stop_rgba(0,.85,.90,.95,.20*on); g.add_color_stop_rgba(1,.85,.90,.95,0)
        rr(cr,sx0,sy0,sx1,sy1,.6*m); cr.set_source(g); cr.fill()
    g=cairo.LinearGradient(0,sy0,0,sy0+4*m); g.add_color_stop_rgba(0,0,0,0,.35); g.add_color_stop_rgba(1,0,0,0,0); rr(cr,sx0,sy0,sx1,sy1,.6*m); cr.set_source(g); cr.fill()

    recess=dk(st['ctop'],.16); dark=rgb(0xFF2A2933)
    # left grip: power light above the pad, pad, start/select stacked below and inboard
    led(cr,st,*P(23.0,14.5),on)
    cr.arc(*P(22.0,38.0),12.2*m,0,2*math.pi); cr.set_source_rgba(0,0,0,.10); cr.fill()
    dpad(cr,*P(22.0,38.0),20.5*m,dark,None)
    for yy in (58.0,67.5):
        bx,by=P(30.5,yy)
        cr.arc(bx,by,3.6*m,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
        g=cairo.RadialGradient(bx-.8*m,by-1*m,.3*m,bx,by,2.6*m); g.add_color_stop_rgb(0,*lt(0xFF5A596A,.25)); g.add_color_stop_rgb(1,*rgb(0xFF3A3946))
        cr.arc(bx,by,2.6*m,0,2*math.pi); cr.set_source(g); cr.fill()
    # right grip: A higher and outboard, B lower and inboard
    button(cr,*P(126.0,32.0),5.0*m,st['cacc'],recess)
    button(cr,*P(112.5,39.5),5.0*m,st['cacc'],recess)
    # speaker: small holes in slanted rows below the buttons
    for r_ in range(3):
        for c_ in range(3 if r_!=1 else 4):
            hx,hy=P(117.0+c_*3.4+(1-r_)*1.4-(1.7 if r_==1 else 0),57.0+r_*3.3)
            cr.arc(hx,hy,.85*m,0,2*math.pi); cr.set_source_rgba(0,0,0,.50); cr.fill()
    return dw

def draw(cr,art,on):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*.47; dh=H*.44; dw=dh*BW/BH
    mw=dw*57.5/BW; mh=mw*st['h']/st['w']; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip(); anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False); cr.restore()
    gba(cr,slotY,on,dh)
    sw,sh=mw*1.06,H*.018; rr(cr,cx-sw/2,slotY-sh*.15,cx+sw/2,slotY+sh*.45,sh*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()
if __name__=='__main__':
    art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*2,H); sc=cairo.Context(sheet)
    for i,on in enumerate((0.0,1.0)):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,art,on); sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba6.png'); print('ok')
