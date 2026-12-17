"""GBA back, pass 3, from the user's description: a wide pebble (2.5:1) seen from behind and a little above,
thick grips on the outer quarters around a recessed centre panel, a thin cart half-sunk in a snug top slot."""
import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,rgb,dk,rr,S,standin
from hand2 import lt
import anim
from gba_back import tri_wing
K=0.5523
st=dict(S['gba']); st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92, lab=(0.05,0.07,0.95,0.93), corner=0.05)

BW,BH = 250.0, 100.0        # body, in units (2.5 : 1)
RT, RB = 34.0, 48.0         # broad top and bottom corner radii: a soft pebble
BAND = 4.0                  # top surface seen from slightly above
GRIP_X = 62.5               # the grips fill the outer quarters
CART_W = 100.0              # 40% of the body
TOP_Y, FILL_W, FILL_H = .69, .92, .43

def outline(cr,x0,y0,u,dy=0.0):
    x1=x0+BW*u; y1=y0+BH*u; rt=RT*u; rb=RB*u; y0+=dy; y1+=dy
    cr.new_path(); cr.move_to(x0+rt,y0); cr.line_to(x1-rt,y0)
    cr.curve_to(x1-rt+rt*K,y0,x1,y0+rt-rt*K,x1,y0+rt); cr.line_to(x1,y1-rb)
    cr.curve_to(x1,y1-rb+rb*K,x1-rb+rb*K,y1,x1-rb,y1); cr.line_to(x0+rb,y1)
    cr.curve_to(x0+rb-rb*K,y1,x0,y1-rb+rb*K,x0,y1-rb); cr.line_to(x0,y0+rt)
    cr.curve_to(x0,y0+rt-rt*K,x0+rt-rt*K,y0,x0+rt,y0); cr.close_path()

def crease(cr,x0,y0,u,side,start=True):
    """The inner edge of a grip: a soft ')' (left) or '(' (right) from the top edge downward."""
    cx=x0+BW*u/2; s=-1 if side<0 else 1
    X=lambda a: cx+s*(BW/2-a)*u
    if start: cr.move_to(X(GRIP_X),y0)
    else: cr.line_to(X(GRIP_X),y0)
    cr.curve_to(X(GRIP_X+7),y0+30*u, X(GRIP_X+7),y0+75*u, X(GRIP_X+1),y0+(BH+10)*u)

def grip_region(cr,x0,y0,u,side):
    cx=x0+BW*u/2; far=x0-20*u if side<0 else x0+BW*u+20*u
    cr.new_path(); cr.move_to(far,y0-20*u); cr.line_to(cx-(BW/2-GRIP_X)*u if side<0 else cx+(BW/2-GRIP_X)*u,y0-20*u)
    crease(cr,x0,y0,u,side,start=False); cr.line_to(far,y0+(BH+10)*u); cr.close_path()

def shoulder(cr,x0,y0,u,side):
    """Narrow grey button wrapping a top corner, about a sixth of the width."""
    rt=RT*u; x1=x0+BW*u; span=BW/6*u
    ccx=x0+rt if side<0 else x1-rt; ccy=y0+rt-BAND*u*.5
    ro,ri=rt+BAND*u*.5+.6*u, rt-3.2*u
    a0,a1=(math.radians(200),math.radians(270)) if side<0 else (math.radians(270),math.radians(340))
    cr.new_path()
    if side<0:
        cr.arc(ccx,ccy,ro,a0,a1); cr.line_to(x0+span,ccy-ro); cr.line_to(x0+span,ccy-ri); cr.arc_negative(ccx,ccy,ri,a1,a0)
    else:
        cr.move_to(x1-span,ccy-ro); cr.arc(ccx,ccy,ro,a0,a1); cr.arc_negative(ccx,ccy,ri,a1,a0); cr.line_to(x1-span,ccy-ri)
    cr.close_path()
    g=cairo.LinearGradient(0,ccy-ro,0,ccy-ri+6*u); g.add_color_stop_rgb(0,*rgb(0xFFDCDCE4)); g.add_color_stop_rgb(1,*rgb(0xFF8E8E9C))
    cr.set_source(g); cr.fill_preserve(); cr.set_source_rgba(0,0,0,.30); cr.set_line_width(1.0); cr.stroke()

def body(cr,cx,y0,u):
    x0=cx-BW*u/2; x1=x0+BW*u; ctop,cbot=st['ctop'],st['cbot']
    # top surface, seen from slightly above: a lit crescent along the top edge
    outline(cr,x0,y0,u,-BAND*u)
    g=cairo.LinearGradient(0,y0-BAND*u,0,y0+2*u); g.add_color_stop_rgb(0,*lt(ctop,.30)); g.add_color_stop_rgb(1,*lt(ctop,.12)); cr.set_source(g); cr.fill()
    # recessed centre panel colour for the whole face
    outline(cr,x0,y0,u)
    g=cairo.LinearGradient(0,y0,0,y0+75*u); g.add_color_stop_rgb(0,*dk(ctop,.06)); g.add_color_stop_rgb(1,*dk(cbot,.10)); cr.set_source(g); cr.fill()
    # the panel sits in the shade of the grips along both creases
    cr.save(); outline(cr,x0,y0,u); cr.clip()
    for side in (-1,1):
        ex=cx+side*(BW/2-GRIP_X-4)*u
        g=cairo.LinearGradient(ex,0,ex-side*12*u,0); g.add_color_stop_rgba(0,0,0,0,.30); g.add_color_stop_rgba(1,0,0,0,0)
        cr.rectangle(min(ex,ex-side*12*u)-1,y0-BAND*u,12*u+2,BH*u+BAND*u); cr.set_source(g); cr.fill()
    # grips: raised hills, lit on top, rolling off toward the crease and the outer edge
    for side in (-1,1):
        gx=cx+side*(BW/2-GRIP_X/2-2)*u
        grip_region(cr,x0,y0,u,side)
        g=cairo.RadialGradient(gx-side*2*u,y0+22*u,2*u,gx,y0+40*u,48*u)
        g.add_color_stop_rgb(0,*lt(ctop,.20)); g.add_color_stop_rgb(.55,*rgb(ctop)); g.add_color_stop_rgb(1,*dk(cbot,.05))
        cr.set_source(g); cr.fill()
        # crease: dark on the panel side, a light catch on the grip side
        cr.new_path(); crease(cr,x0,y0,u,side); cr.set_source_rgba(0,0,0,.24); cr.set_line_width(1.0*u); cr.stroke()
        cr.save(); cr.translate(side*1.3*u,0); cr.new_path(); crease(cr,x0,y0,u,side); cr.set_source_rgba(1,1,1,.13); cr.set_line_width(.8*u); cr.stroke(); cr.restore()
    cr.restore()
    # rim: the shell rolls away at the outer edge; thin light line where top surface meets the back
    cr.save(); outline(cr,x0,y0,u); cr.clip(); outline(cr,x0,y0,u); cr.set_source_rgba(0,0,0,.18); cr.set_line_width(5*u); cr.stroke(); cr.restore()
    cr.new_path(); cr.move_to(x0+RT*u*.6,y0+RT*u*.12); cr.curve_to(x0+RT*u*.8,y0+.3*u,x0+RT*u,y0,x0+RT*u*1.3,y0)
    cr.line_to(x1-RT*u*1.3,y0); cr.curve_to(x1-RT*u,y0,x1-RT*u*.8,y0+.3*u,x1-RT*u*.6,y0+RT*u*.12)
    cr.set_source_rgba(1,1,1,.22); cr.set_line_width(1.0); cr.stroke()

    # snug slot in the top surface, near the back
    ys=y0-1.4*u; cw=CART_W*u
    rr(cr,cx-cw/2-1.8*u,ys-1.6*u,cx+cw/2+1.8*u,ys+.5*u,.8*u); cr.set_source_rgb(*dk(cbot,.75)); cr.fill()
    # link port on the top edge beside the cart
    px0,px1=cx+cw/2+9*u,cx+cw/2+25*u
    rr(cr,px0,y0-2.6*u,px1,y0+2.2*u,1.0*u); cr.set_source_rgb(*dk(cbot,.70)); cr.fill()
    rr(cr,px0+2*u,y0-1.4*u,px1-2*u,y0+.6*u,.4*u); cr.set_source_rgb(*dk(cbot,.35)); cr.fill()
    rr(cr,px0,y0-2.6*u,px1,y0+2.2*u,1.0*u); cr.set_source_rgba(1,1,1,.12); cr.set_line_width(1.0); cr.stroke()
    # tiny slider switch near the top-left corner
    sx0,sx1=x0+BW/6*u+5*u,x0+BW/6*u+19*u
    rr(cr,sx0,y0-2.2*u,sx1,y0+1.6*u,1.0*u); cr.set_source_rgb(*dk(cbot,.65)); cr.fill()
    kx=sx0+3.5*u; g=cairo.LinearGradient(0,y0-2.6*u,0,y0+2*u); g.add_color_stop_rgb(0,*rgb(0xFFD0D0D8)); g.add_color_stop_rgb(1,*rgb(0xFF80808E))
    rr(cr,kx-2.4*u,y0-2.8*u,kx+2.4*u,y0+1.4*u,.8*u); cr.set_source(g); cr.fill()

    for side in (-1,1): shoulder(cr,x0,y0,u,side)

    # small sticker and a few tiny screws on the centre panel
    kx0,ky0,kx1,ky1=cx-17*u,y0+40*u,cx+17*u,y0+51*u
    rr(cr,kx0,ky0,kx1,ky1,1.2*u); g=cairo.LinearGradient(kx0,ky0,kx1,ky1); g.add_color_stop_rgb(0,*lt(ctop,.42)); g.add_color_stop_rgb(1,*lt(ctop,.28)); cr.set_source(g); cr.fill()
    for i,ww in enumerate((20,26,16)):
        cr.rectangle(kx0+2.6*u,ky0+2.3*u+i*2.3*u,ww*u,.7*u); cr.set_source_rgba(0,0,0,.14); cr.fill()
    for (dx,dy) in ((-52,14),(52,14),(-40,52),(40,52)): tri_wing(cr,cx+dx*u,y0+dy*u,u*.85)
    # top edge of the battery door, half the body's width, at the bottom of the view
    bx0,bx1,by0=cx-BW/4*u,cx+BW/4*u,y0+66*u
    cr.new_path(); cr.move_to(bx0,y0+BH*u); cr.line_to(bx0,by0+3*u); cr.arc(bx0+3*u,by0+3*u,3*u,math.pi,1.5*math.pi)
    cr.line_to(bx1-3*u,by0); cr.arc(bx1-3*u,by0+3*u,3*u,1.5*math.pi,2*math.pi); cr.line_to(bx1,y0+BH*u)
    cr.set_source_rgba(0,0,0,.35); cr.set_line_width(1.2); cr.stroke_preserve()
    cr.save(); cr.translate(0,1.0); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(1.0); cr.stroke(); cr.restore()
    rr(cr,cx-7*u,by0+1.6*u,cx+7*u,by0+4.4*u,1.2*u); cr.set_source_rgba(0,0,0,.18); cr.fill()
    return ys

def cart(cr,cx,ys,u,top,art,glint=-1):
    cw=CART_W*u; ch=cw*st['h']/st['w']
    cr.save(); cr.rectangle(0,0,W,ys); cr.clip()
    # thin top face of the plate, lit
    rr(cr,cx-cw/2+.4*u,top-1.3*u,cx+cw/2-.4*u,top+2*u,1.6*u); cr.set_source_rgb(*rgb(0xFFBBBBC3)); cr.fill()
    # label: art and logo fill its top half (about 3:1, hero-art shaped), a dark printed band fills the rest
    band=cairo.ImageSurface(cairo.FORMAT_RGB24,1,1); bc=cairo.Context(band); bc.set_source_rgb(*rgb(0xFF24242C)); bc.paint()
    anim.draw_cart_face(cr,st,cx-cw/2,top,cx+cw/2,top+ch,band,False)
    l,t_,r_,b_=st['lab']; ax0,ay0,ax1,ay1=cx-cw/2+cw*l,top+ch*t_,cx-cw/2+cw*r_,top+ch*.49
    cr.save(); lr=min(cw,ch)*.03
    cr.new_path(); cr.move_to(ax0,ay1); cr.line_to(ax0,ay0+lr); cr.arc(ax0+lr,ay0+lr,lr,math.pi,1.5*math.pi); cr.line_to(ax1-lr,ay0); cr.arc(ax1-lr,ay0+lr,lr,1.5*math.pi,2*math.pi); cr.line_to(ax1,ay1); cr.close_path(); cr.clip()
    aw,ah=art.get_width(),art.get_height(); sc=max((ax1-ax0)/aw,(ay1-ay0)/ah); cr.translate((ax0+ax1)/2,(ay0+ay1)/2); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
    cr.move_to(ax0,ay1+ch*.04); cr.line_to(ax1,ay1+ch*.04); cr.set_source_rgba(1,1,1,.15); cr.set_line_width(max(1,ch*.006)); cr.stroke()
    if glint>=0:
        cr.save(); rr(cr,cx-cw/2,top,cx+cw/2,top+ch,cw*.03); cr.clip()
        gx=cx-cw*.9+glint*cw*1.8
        g=cairo.LinearGradient(gx-cw*.25,top,gx+cw*.25,top+ch); g.add_color_stop_rgba(0,1,1,1,0); g.add_color_stop_rgba(.5,1,1,1,.22); g.add_color_stop_rgba(1,1,1,1,0)
        cr.set_source(g); cr.paint(); cr.restore()
    # shade where it enters the slot
    g=cairo.LinearGradient(0,ys,0,ys-3*u); g.add_color_stop_rgba(0,0,0,0,.45); g.add_color_stop_rgba(1,0,0,0,0)
    cr.rectangle(cx-cw/2,ys-3*u,cw,3*u); cr.set_source(g); cr.fill()
    cr.restore()

def frame(cr,art,p,glint=-1):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    u=min(W*FILL_W/BW,H*FILL_H/BH); cx=W/2; y0=H*TOP_Y
    ys=body(cr,cx,y0,u)
    ch=CART_W*u*st['h']/st['w']
    rest=ys+3*u-ch; final=ys-ch/2
    cart(cr,cx,ys,u,rest+(final-rest)*p,art,glint)

def hero_standin():
    a=cairo.ImageSurface(cairo.FORMAT_ARGB32,900,300); c=cairo.Context(a)
    g=cairo.LinearGradient(0,0,0,300); g.add_color_stop_rgb(0,.15,.25,.6); g.add_color_stop_rgb(1,.9,.5,.3); c.set_source(g); c.paint()
    c.arc(700,90,45,0,2*math.pi); c.set_source_rgba(1,.95,.8,.9); c.fill()
    c.select_font_face("DejaVu Sans",cairo.FONT_SLANT_ITALIC,cairo.FONT_WEIGHT_BOLD); c.set_font_size(90); e=c.text_extents("QUEST"); c.move_to(450-e[4]/2,190); c.text_path("QUEST"); c.set_source_rgb(1,.85,.25); c.fill()
    return a

if __name__=='__main__':
    art=hero_standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.5,-1),(1,.45))):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); frame(c,art,p,gl); sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba_back3.png')
    s=cairo.ImageSurface(cairo.FORMAT_RGB24,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1); s.write_to_png('/tmp/preview/gba_back3_big.png'); print('ok')
