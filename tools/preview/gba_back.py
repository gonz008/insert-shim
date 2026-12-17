"""GBA seen from the back: the cart goes into the open bay at the top with its label facing us (as on the real unit)."""
import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin
from hand2 import lt
import anim
from gba6 import outline, shoulder, BW, BH, K
st=S['gba']; st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92)

BAY_W, BAY_D = 61.0, 27.0           # open cart bay at the top centre, mm
CART_W = 57.5
SLOT, DH = .52, .56                 # bigger, and low enough that the bottom runs off the screen

def tri_wing(cr,x,y,m):
    """A tri-wing screw head: recessed ring, metal head, three slots."""
    cr.arc(x,y,2.4*m,0,2*math.pi); cr.set_source_rgba(0,0,0,.30); cr.fill()
    g=cairo.RadialGradient(x-.6*m,y-.7*m,.2*m,x,y,1.7*m); g.add_color_stop_rgb(0,.80,.80,.84); g.add_color_stop_rgb(1,.42,.42,.48)
    cr.arc(x,y,1.7*m,0,2*math.pi); cr.set_source(g); cr.fill()
    cr.set_source_rgba(0,0,0,.65); cr.set_line_width(.42*m)
    for a in (-90,30,150):
        r=math.radians(a); cr.move_to(x,y); cr.line_to(x+math.cos(r)*1.25*m,y+math.sin(r)*1.25*m); cr.stroke()

def body_back(cr,slotY,dh):
    m=dh/BH; dw=BW*m; cx=W/2; x0=cx-dw/2; x1=x0+dw; y0=slotY; y1=y0+dh
    P=lambda x,y:(x0+x*m,y0+y*m)
    cr.save(); cr.translate(cx,y1+H*.024); cr.scale(dw*.44,H*.015); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.35); cr.fill()
    for sx in (-1,1): shoulder(cr,x0,y0,m,sx)
    cr.save(); cr.translate(0,2.0*m); outline(cr,x0,y0,m); cr.restore(); cr.set_source_rgb(*dk(st['cbot'],.40)); cr.fill()
    outline(cr,x0,y0,m)
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.06)); g.add_color_stop_rgb(.4,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    # finger rests: a raised pad on each end, lit from above
    for sx in (-1,1):
        cr.save()
        px=cx+sx*dw*.385
        cr.translate(px,y0+dh*.50); cr.scale(dw*.105,dh*.40); cr.arc(0,0,1,0,2*math.pi); cr.restore()
        g=cairo.LinearGradient(0,y0+dh*.10,0,y0+dh*.90); g.add_color_stop_rgba(0,1,1,1,.10); g.add_color_stop_rgba(.5,1,1,1,.03); g.add_color_stop_rgba(1,0,0,0,.12)
        cr.set_source(g); cr.fill_preserve(); cr.set_source_rgba(0,0,0,.09); cr.set_line_width(1.0); cr.stroke()
    # shell edge: darker as it rolls away, thin light rim
    cr.save(); outline(cr,x0,y0,m); cr.clip(); outline(cr,x0,y0,m); cr.set_source_rgba(0,0,0,.16); cr.set_line_width(5*m); cr.stroke(); cr.restore()
    outline(cr,x0,y0,m); cr.set_source_rgba(1,1,1,.13); cr.set_line_width(1.6); cr.stroke()
    g=cairo.LinearGradient(0,y0,0,y0+8*m); g.add_color_stop_rgba(0,1,1,1,.16); g.add_color_stop_rgba(1,1,1,1,0); outline(cr,x0,y0,m); cr.set_source(g); cr.fill()

    # cart bay: open at the top edge, dark inside, rounded at the bottom
    bx0,bx1=cx-BAY_W/2*m,cx+BAY_W/2*m; by1=y0+BAY_D*m; br=3*m
    # raised frame around the bay
    cr.new_path(); cr.move_to(bx0-2*m,y0); cr.line_to(bx0-2*m,by1-br); cr.arc_negative(bx0-2*m+br+2*m,by1-br,br+2*m,math.pi,math.pi/2)
    cr.line_to(bx1-br,by1+2*m); cr.arc_negative(bx1-br,by1-br,br+2*m,math.pi/2,0); cr.line_to(bx1+2*m,y0); cr.close_path()
    cr.set_source_rgb(*lt(st['ctop'],.05)); cr.fill()
    cr.new_path(); cr.move_to(bx0,y0); cr.line_to(bx0,by1-br); cr.arc_negative(bx0+br,by1-br,br,math.pi,math.pi/2)
    cr.line_to(bx1-br,by1); cr.arc_negative(bx1-br,by1-br,br,math.pi/2,0); cr.line_to(bx1,y0); cr.close_path()
    g=cairo.LinearGradient(0,y0,0,by1); g.add_color_stop_rgb(0,*dk(st['cbot'],.72)); g.add_color_stop_rgb(1,*dk(st['cbot'],.55)); cr.set_source(g); cr.fill()
    # contact slot at the bottom of the bay
    rr(cr,cx-24*m,by1-3.2*m,cx+24*m,by1-1.4*m,.6*m); cr.set_source_rgb(.04,.04,.06); cr.fill()
    for i in range(22):
        xx=cx-22*m+i*(44/21)*m; cr.rectangle(xx-.35*m,by1-2.9*m,.7*m,1.1*m); cr.set_source_rgba(.75,.62,.30,.55); cr.fill()
    # lip under the bay catches the light
    cr.move_to(bx0+br,by1+.4*m); cr.line_to(bx1-br,by1+.4*m); cr.set_source_rgba(1,1,1,.16); cr.set_line_width(1.0); cr.stroke()

    # model sticker below the bay: blank silver with faint lines (no text)
    sx0,sy0,sx1,sy1=cx-19*m,y0+33*m,cx+19*m,y0+45*m
    rr(cr,sx0,sy0,sx1,sy1,1.2*m); g=cairo.LinearGradient(sx0,sy0,sx1,sy1); g.add_color_stop_rgb(0,.84,.85,.88); g.add_color_stop_rgb(1,.66,.67,.72); cr.set_source(g); cr.fill()
    for i,ww in enumerate((26,32,20,28)):
        cr.rectangle(sx0+3*m,sy0+2.4*m+i*2.3*m,ww*m,.7*m); cr.set_source_rgba(0,0,0,.18); cr.fill()
    cr.rectangle(sx1-9*m,sy0+2.4*m,6*m,6*m); cr.set_source_rgba(0,0,0,.12); cr.fill()

    # battery cover: rounded panel with a seam, a latch with ridges, and an arrow moulded in
    cx0,cy0,cx1,cy1=cx-28*m,y0+51*m,cx+28*m,y0+76*m
    rr(cr,cx0-.6*m,cy0-.6*m,cx1+.6*m,cy1+.6*m,4.6*m); cr.set_source_rgba(0,0,0,.30); cr.set_line_width(1.2); cr.stroke()
    rr(cr,cx0,cy0,cx1,cy1,4*m); g=cairo.LinearGradient(0,cy0,0,cy1); g.add_color_stop_rgb(0,*lt(st['ctop'],.04)); g.add_color_stop_rgb(1,*dk(st['cbot'],.06)); cr.set_source(g); cr.fill()
    rr(cr,cx0+.8*m,cy0+.8*m,cx1-.8*m,cy1-.8*m,3.4*m); cr.set_source_rgba(1,1,1,.08); cr.set_line_width(1.0); cr.stroke()
    lx0,ly0,lx1,ly1=cx-11*m,cy0+2.5*m,cx+11*m,cy0+10*m
    rr(cr,lx0,ly0,lx1,ly1,1.5*m); cr.set_source_rgba(0,0,0,.10); cr.fill()
    for i in range(6):
        yy=ly0+1.2*m+i*1.15*m; cr.move_to(lx0+2*m,yy); cr.line_to(lx1-2*m,yy); cr.set_source_rgba(0,0,0,.22); cr.set_line_width(.5*m); cr.stroke()
        cr.move_to(lx0+2*m,yy+.45*m); cr.line_to(lx1-2*m,yy+.45*m); cr.set_source_rgba(1,1,1,.07); cr.stroke()
    ax,ay=cx,cy0+15.5*m
    cr.move_to(ax-3*m,ay); cr.line_to(ax+3*m,ay); cr.line_to(ax,ay+3.4*m); cr.close_path(); cr.set_source_rgba(0,0,0,.20); cr.fill()

    for (sxm,sym) in ((17,12),(BW-17,12),(19,66),(BW-19,66)): tri_wing(cr,*P(sxm,sym),m)
    return m

def cart_in_bay(cr,slotY,m,top,art,glint=-1):
    cx=W/2; mw=CART_W*m; mh=mw*st['h']/st['w']; by1=slotY+BAY_D*m
    cr.save(); cr.rectangle(0,0,W,by1); cr.clip()
    anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False)
    if glint>=0:   # a light sweep across the cart at the clunk
        cr.save(); rr(cr,cx-mw/2,top,cx+mw/2,top+mh,mw*.03); cr.clip()
        gx=cx-mw*.9+glint*mw*1.8
        g=cairo.LinearGradient(gx-mw*.25,top,gx+mw*.25,top+mh); g.add_color_stop_rgba(0,1,1,1,0); g.add_color_stop_rgba(.5,1,1,1,.22); g.add_color_stop_rgba(1,1,1,1,0)
        cr.set_source(g); cr.paint(); cr.restore()
    # the bay walls shade the cart's edges, and the lip shades its bottom
    for sx in (-1,1):
        wx=cx+sx*BAY_W/2*m
        g=cairo.LinearGradient(wx,0,wx-sx*4.5*m,0); g.add_color_stop_rgba(0,0,0,0,.45); g.add_color_stop_rgba(1,0,0,0,0)
        cr.rectangle(min(wx,wx-sx*4.5*m),slotY,4.5*m,BAY_D*m); cr.set_source(g); cr.fill()
    g=cairo.LinearGradient(0,by1,0,by1-3*m); g.add_color_stop_rgba(0,0,0,0,.45); g.add_color_stop_rgba(1,0,0,0,0)
    cr.rectangle(cx-BAY_W/2*m,by1-3*m,BAY_W*m,3*m); cr.set_source(g); cr.fill()
    cr.restore()

def frame(cr,art,p,glint=-1):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*SLOT; dh=H*DH
    m=body_back(cr,slotY,dh)
    mw=CART_W*m; mh=mw*st['h']/st['w']
    rest=slotY+4*m-mh; final=slotY+(BAY_D+1.9)*m-mh
    cart_in_bay(cr,slotY,m,rest+(final-rest)*p,art,glint)

if __name__=='__main__':
    art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.45,-1),(1,.45))):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); frame(c,art,p,gl); sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba_back.png'); print('ok')
