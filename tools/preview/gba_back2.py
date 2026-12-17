"""GBA back, pass 2: one-colour shell (no puzzle pieces), shallower bay so the cart sits high, straighter sides, lower on screen."""
import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin
from hand2 import lt
import anim, gba6
gba6.RT, gba6.SIDE, gba6.RX = 14.0, 40.0, 40.0      # tighter top corners, straight sides further down
from gba6 import outline, shoulder, BW, BH
from gba_back import tri_wing
st=S['gba']; st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92)

BAY_W, BAY_D, CART_W = 61.0, 21.0, 57.5
STICK_OUT = 15.0                                   # mm of cart above the top edge once it's in
SLOT, DH = .68, .58

def bay_path(cr,l,t,r,b,rad):
    cr.new_path(); cr.move_to(l,t); cr.line_to(l,b-rad); cr.arc_negative(l+rad,b-rad,rad,math.pi,math.pi/2)
    cr.line_to(r-rad,b); cr.arc_negative(r-rad,b-rad,rad,math.pi/2,0); cr.line_to(r,t); cr.close_path()

def body_back(cr,slotY,dh):
    m=dh/BH; dw=BW*m; cx=W/2; x0=cx-dw/2; x1=x0+dw; y0=slotY; y1=y0+dh
    P=lambda x,y:(x0+x*m,y0+y*m)
    for sx in (-1,1): shoulder(cr,x0,y0,m,sx)
    cr.save(); cr.translate(0,2.0*m); outline(cr,x0,y0,m); cr.restore(); cr.set_source_rgb(*dk(st['cbot'],.40)); cr.fill()
    # one shell colour: lit from above, and darker toward both ends so it reads as curved, not as separate pieces
    outline(cr,x0,y0,m)
    g=cairo.LinearGradient(0,y0,0,y0+60*m); g.add_color_stop_rgb(0,*lt(st['ctop'],.06)); g.add_color_stop_rgb(.35,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    outline(cr,x0,y0,m)
    g=cairo.LinearGradient(x0,0,x1,0); g.add_color_stop_rgba(0,0,0,0,.18); g.add_color_stop_rgba(.22,0,0,0,0); g.add_color_stop_rgba(.78,0,0,0,0); g.add_color_stop_rgba(1,0,0,0,.18); cr.set_source(g); cr.fill()
    cr.save(); outline(cr,x0,y0,m); cr.clip(); outline(cr,x0,y0,m); cr.set_source_rgba(0,0,0,.16); cr.set_line_width(5*m); cr.stroke(); cr.restore()
    outline(cr,x0,y0,m); cr.set_source_rgba(1,1,1,.13); cr.set_line_width(1.6); cr.stroke()
    g=cairo.LinearGradient(0,y0,0,y0+8*m); g.add_color_stop_rgba(0,1,1,1,.16); g.add_color_stop_rgba(1,1,1,1,0); outline(cr,x0,y0,m); cr.set_source(g); cr.fill()

    # cart bay: a recess in the same plastic, a little darker, with an inner shadow; no contrasting frame
    bx0,bx1=cx-BAY_W/2*m,cx+BAY_W/2*m; by1=y0+BAY_D*m; br=3*m
    bay_path(cr,bx0,y0,bx1,by1,br)
    g=cairo.LinearGradient(0,y0,0,by1); g.add_color_stop_rgb(0,*dk(st['cbot'],.38)); g.add_color_stop_rgb(1,*dk(st['cbot'],.22)); cr.set_source(g); cr.fill()
    for sx in (-1,1):   # walls in shadow
        wx=bx0 if sx<0 else bx1
        g=cairo.LinearGradient(wx,0,wx-sx*3.5*m,0); g.add_color_stop_rgba(0,0,0,0,.30); g.add_color_stop_rgba(1,0,0,0,0)
        bay_path(cr,bx0,y0,bx1,by1,br); cr.set_source(g); cr.fill()
    # contact slot at the bottom of the bay
    rr(cr,cx-24*m,by1-3.0*m,cx+24*m,by1-1.4*m,.6*m); cr.set_source_rgb(*dk(st['cbot'],.70)); cr.fill()
    # rim: shadowed upper edges, light catching the bottom lip
    bay_path(cr,bx0,y0,bx1,by1,br); cr.set_source_rgba(0,0,0,.25); cr.set_line_width(1.0); cr.stroke()
    cr.new_path(); cr.move_to(bx0+br*.3,by1+.5*m); cr.curve_to(bx0+br,by1+.6*m,bx0+br,by1+.6*m,bx0+br*1.5,by1+.6*m)
    cr.line_to(bx1-br*1.5,by1+.6*m); cr.curve_to(bx1-br,by1+.6*m,bx1-br,by1+.6*m,bx1-br*.3,by1+.5*m)
    cr.set_source_rgba(1,1,1,.14); cr.set_line_width(1.0); cr.stroke()

    for (sxm,sym) in ((14,11),(BW-14,11),(13,37),(BW-13,37)): tri_wing(cr,*P(sxm,sym),m)
    return m

def cart_in_bay(cr,slotY,m,top,art,glint=-1):
    cx=W/2; mw=CART_W*m; mh=mw*st['h']/st['w']; by1=slotY+BAY_D*m
    cr.save(); cr.rectangle(0,0,W,by1); cr.clip()
    anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False)
    if glint>=0:
        cr.save(); rr(cr,cx-mw/2,top,cx+mw/2,top+mh,mw*.03); cr.clip()
        gx=cx-mw*.9+glint*mw*1.8
        g=cairo.LinearGradient(gx-mw*.25,top,gx+mw*.25,top+mh); g.add_color_stop_rgba(0,1,1,1,0); g.add_color_stop_rgba(.5,1,1,1,.22); g.add_color_stop_rgba(1,1,1,1,0)
        cr.set_source(g); cr.paint(); cr.restore()
    for sx in (-1,1):
        wx=cx+sx*BAY_W/2*m
        g=cairo.LinearGradient(wx,0,wx-sx*4.5*m,0); g.add_color_stop_rgba(0,0,0,0,.40); g.add_color_stop_rgba(1,0,0,0,0)
        cr.rectangle(min(wx,wx-sx*4.5*m),slotY,4.5*m,BAY_D*m); cr.set_source(g); cr.fill()
    g=cairo.LinearGradient(0,by1,0,by1-3*m); g.add_color_stop_rgba(0,0,0,0,.40); g.add_color_stop_rgba(1,0,0,0,0)
    cr.rectangle(cx-BAY_W/2*m,by1-3*m,BAY_W*m,3*m); cr.set_source(g); cr.fill()
    cr.restore()

def frame(cr,art,p,glint=-1):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*SLOT; dh=H*DH
    m=body_back(cr,slotY,dh)
    mw=CART_W*m; mh=mw*st['h']/st['w']
    rest=slotY+4*m-mh; final=slotY-STICK_OUT*m
    cart_in_bay(cr,slotY,m,rest+(final-rest)*p,art,glint)

if __name__=='__main__':
    art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.5,-1),(1,.45))):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); frame(c,art,p,gl); sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba_back2.png'); print('ok')
