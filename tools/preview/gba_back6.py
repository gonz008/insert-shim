"""GBA back, pass 4, per the user's spec: capsule with puffy near-semicircular ends, egg-shaped grips defined
only by shading (no seam lines), recessed centre panel, tapered shoulder crescents sitting on the shell."""
import math, sys, numpy as np, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,rgb,dk,rr,S
from hand2 import lt
import gba_back3 as g3
from gba_back import tri_wing
st=g3.st
st.update(body=0xFFB0B0B8, acc=0xFF8E8E98, lab=(0.035,0.05,0.965,0.95), well=False)   # thin, flat, light grey plastic border
BW,BH=250.0,143.0   # 1.75 : 1, like the real unit
R=50.0            # ends: half-ellipses 50 wide, 71.5 tall; top and bottom straight across the middle 60%
KE=0.5523         # true elliptical ends, so the shoulders can follow them exactly
BAND=4.0
CART_W=100.0
TOP_Y,FILL_W,U_MAX=.575,.92,.0043     # face top edge at 57.5% of the screen; unit capped by height

def outline(cr,x0,y0,u,dy=0.0):
    rx=R*u; ry=BH*u/2; x1=x0+BW*u; t=y0+dy; b=t+BH*u; kx=rx*KE; ky=ry*KE; my=t+ry
    cr.new_path(); cr.move_to(x0+rx,t); cr.line_to(x1-rx,t)
    cr.curve_to(x1-rx+kx,t, x1,my-ky, x1,my)
    cr.curve_to(x1,my+ky, x1-rx+kx,b, x1-rx,b)
    cr.line_to(x0+rx,b)
    cr.curve_to(x0+rx-kx,b, x0,my+ky, x0,my)
    cr.curve_to(x0,my-ky, x0+rx-kx,t, x0+rx,t); cr.close_path()

def egg(cr,x0,y0,u,side):
    """Grip: an egg, ~0.28W wide (outer end to inner bulge), widest ~60% down, narrow tip tucked under the
    shoulder. Its outer half lies beyond the body, so the body's outline becomes the grip's outer edge."""
    cx=x0+BW*u/2
    X=lambda a: cx+side*(a-BW/2)*u if side>0 else cx-(BW/2-a)*u
    # coordinates written for the left grip (a = units from the left end); mirrored for the right
    def P(a,b):
        return (x0+a*u, y0+b*u) if side<0 else (x0+(BW-a)*u, y0+b*u)
    cr.new_path(); cr.move_to(*P(32,17))
    cr.curve_to(*P(44,15),*P(72,52),*P(72,86))
    cr.curve_to(*P(72,114),*P(56,130),*P(38,130))
    cr.curve_to(*P(25,130),*P(10,116),*P(8,86))
    cr.curve_to(*P(7,50),*P(20,15),*P(32,17)); cr.close_path()

def blur_np(a,r):
    """Approximate Gaussian: three box blurs, on premultiplied ARGB (all channels alike is correct)."""
    a=a.astype(np.float32); r=max(1,int(r))
    for _ in range(3):
        for ax in (0,1):
            c=np.cumsum(np.pad(a,[(r+1,r) if i==ax else (0,0) for i in range(3)],mode='edge'),axis=ax)
            hi=[slice(None)]*3; lo=[slice(None)]*3
            hi[ax]=slice(2*r+1,None); lo[ax]=slice(0,-2*r-1)
            a=(c[tuple(hi)]-c[tuple(lo)])/(2*r+1)
    return np.clip(a,0,255).astype(np.uint8)

def layer(cr,draw,radius,clip):
    """Draw into a scratch layer, blur it, and lay it down clipped to `clip`."""
    sw,sh=cr.get_target().get_width(),cr.get_target().get_height()
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,sw,sh); c=cairo.Context(s); c.set_matrix(cr.get_matrix()); draw(c)
    s.flush(); buf=np.ndarray((sh,s.get_stride()//4,4),np.uint8,s.get_data())
    buf[:]=blur_np(buf.copy(),radius); s.mark_dirty()
    cr.save(); cr.identity_matrix(); m=cr.get_matrix(); cr.restore()
    cr.save(); clip(cr); cr.clip(); cr.save(); cr.identity_matrix(); cr.set_source_surface(s,0,0); cr.paint(); cr.restore(); cr.restore()

def shoulder(cr,x0,y0,u,side,pts=40,inner_only=False):
    """Tapered crescent on the elliptical corner: about a sixth of W, thickest in the middle, pointed ends."""
    rx=R*u; ry=BH*u/2; ccx=x0+rx if side<0 else x0+BW*u-rx; ccy=y0+ry-BAND*u   # outer edge = top surface's edge
    a1,a2=(212,266) if side<0 else (274,328)
    tmax=BAND*u+3.2*u; o=0
    outer=[]; inner=[]
    for i in range(pts+1):
        f=i/pts; a=math.radians(a1+(a2-a1)*f); t=tmax*math.sin(math.pi*f)**.85
        ca,sa=math.cos(a),math.sin(a)
        outer.append((ccx+ca*(rx+o),ccy+sa*(ry+o))); inner.append((ccx+ca*(rx+o-t),ccy+sa*(ry+o-t)))
    cr.new_path()
    if inner_only:
        cr.move_to(*inner[0])
        for p in inner[1:]: cr.line_to(*p)
        return ccx,ccy
    cr.move_to(*outer[0])
    for p in outer[1:]: cr.line_to(*p)
    for p in reversed(inner): cr.line_to(*p)
    cr.close_path()
    return ccx,ccy

def body(cr,cx,y0,u):
    x0=cx-BW*u/2; x1=x0+BW*u; ctop,cbot=st['ctop'],st['cbot']
    clip_body=lambda c: outline(c,x0,y0,u)
    # top surface seen from slightly above
    outline(cr,x0,y0,u,-BAND*u)
    g=cairo.LinearGradient(0,y0-BAND*u,0,y0); g.add_color_stop_rgb(0,*lt(ctop,.42)); g.add_color_stop_rgb(.55,*lt(ctop,.12)); g.add_color_stop_rgb(1,*dk(ctop,.22)); cr.set_source(g); cr.fill()
    # recessed centre panel: the face's base, a little darker and flat
    outline(cr,x0,y0,u)
    g=cairo.LinearGradient(0,y0,0,y0+103*u); g.add_color_stop_rgb(0,*dk(ctop,.10)); g.add_color_stop_rgb(1,*dk(cbot,.16)); cr.set_source(g); cr.fill()
    # each grip throws a soft shadow onto the panel at its inner edge
    def shadow(c):
        for side in (-1,1):
            egg(c,x0,y0,u,side); c.set_source_rgba(0,0,0,.30); c.fill()
            c.save(); c.translate(3*u,2.5*u); egg(c,x0,y0,u,side); c.restore(); c.set_source_rgba(0,0,0,.28); c.fill()
    layer(cr,shadow,6*u,clip_body)
    # grips: lighter hills, highlight on the outer upper area fading toward the panel; soft edges only
    def grips(c):
        for side in (-1,1):
            hx=x0+(22*u if side<0 else 196*u); hy=y0+46*u          # both lit from the upper left
            egg(c,x0,y0,u,side)
            g=cairo.RadialGradient(hx,hy,0,hx+12*u,hy+24*u,72*u)
            g.add_color_stop_rgb(0,*lt(ctop,.26)); g.add_color_stop_rgb(.45,*lt(ctop,.06)); g.add_color_stop_rgb(1,*dk(ctop,.04))
            c.set_source(g); c.fill()
    layer(cr,grips,3.2*u,clip_body)
    # one light from the upper left: the whole shell a touch brighter on the left, darker on the right
    cr.save(); clip_body(cr); cr.clip()
    g=cairo.LinearGradient(x0,0,x1,0); g.add_color_stop_rgba(0,1,1,1,.06); g.add_color_stop_rgba(.5,1,1,1,0); g.add_color_stop_rgba(1,0,0,0,.08)
    cr.rectangle(x0,y0-BAND*u,BW*u,BH*u+BAND*u); cr.set_source(g); cr.fill(); cr.restore()
    # the shell rolls away at the very ends, and a light rim where the top surface meets the back
    cr.save(); clip_body(cr); cr.clip(); outline(cr,x0,y0,u); cr.set_source_rgba(0,0,0,.20); cr.set_line_width(4.5*u); cr.stroke(); cr.restore()
    outline(cr,x0,y0,u); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(1.0); cr.stroke()

    ys=y0-1.4*u; cw=CART_W*u
    rr(cr,cx-cw/2-1.8*u,ys-1.6*u,cx+cw/2+1.8*u,ys+.5*u,.8*u); cr.set_source_rgb(*dk(cbot,.75)); cr.fill()
    px0,px1=cx+cw/2+9*u,cx+cw/2+23*u
    rr(cr,px0,y0-2.6*u,px1,y0+2.2*u,1.0*u); cr.set_source_rgb(*dk(cbot,.70)); cr.fill()
    rr(cr,px0+2*u,y0-1.4*u,px1-2*u,y0+.6*u,.4*u); cr.set_source_rgb(*dk(cbot,.35)); cr.fill()
    sx0,sx1=x0+53*u,x0+66*u; kx=sx0+3.5*u
    rr(cr,sx0,y0-2.2*u,sx1,y0+1.6*u,1.0*u); cr.set_source_rgb(*dk(cbot,.65)); cr.fill()
    g=cairo.LinearGradient(0,y0-2.6*u,0,y0+2*u); g.add_color_stop_rgb(0,*rgb(0xFFD0D0D8)); g.add_color_stop_rgb(1,*rgb(0xFF80808E))
    rr(cr,kx-2.4*u,y0-2.8*u,kx+2.4*u,y0+1.4*u,.8*u); cr.set_source(g); cr.fill()

    # shoulders: soft shadow under the inner edge, then the grey crescent
    def sh_shadow(c):
        for side in (-1,1):
            c.save(); c.translate(-side*.8*u,1.6*u); shoulder(c,x0,y0,u,side); c.restore(); c.set_source_rgba(0,0,0,.45); c.fill()
    layer(cr,sh_shadow,2.2*u,clip_body)
    for side in (-1,1):
        ccx,ccy=shoulder(cr,x0,y0,u,side)
        g=cairo.LinearGradient(0,y0-BAND*u,0,y0+34*u); g.add_color_stop_rgb(0,*rgb(0xFFD4D4DC)); g.add_color_stop_rgb(1,*rgb(0xFF9A9AA8)); cr.set_source(g); cr.fill()
        # darker underside along the edge that meets the shell
        cr.save(); shoulder(cr,x0,y0,u,side); cr.clip()
        shoulder(cr,x0,y0,u,side,inner_only=True); cr.set_source_rgba(.16,.16,.22,.50); cr.set_line_width(4.2*u); cr.stroke(); cr.restore()
        # seam where it meets the shell, and a fine dark edge against the background
        shoulder(cr,x0,y0,u,side,inner_only=True); cr.set_source_rgba(0,0,0,.65); cr.set_line_width(max(1,.5*u)); cr.stroke()
        shoulder(cr,x0,y0,u,side); cr.set_source_rgba(0,0,0,.30); cr.set_line_width(max(1,.35*u)); cr.stroke()
        # thin light catch on its top face
        a1,a2=(212,266) if side<0 else (274,328); rx,ry=R*u-.9*u,BH*u/2-.9*u
        cr.new_path()
        for i in range(31):
            a=math.radians(a1+10+(a2-a1-20)*i/30); p=(ccx+math.cos(a)*rx,ccy+math.sin(a)*ry)
            cr.line_to(*p) if i else cr.move_to(*p)
        cr.set_source_rgba(1,1,1,.38); cr.set_line_width(.6*u); cr.stroke()

    kx0,ky0,kx1,ky1=cx-17*u,y0+60*u,cx+17*u,y0+71*u
    rr(cr,kx0,ky0,kx1,ky1,1.2*u); g=cairo.LinearGradient(kx0,ky0,kx1,ky1); g.add_color_stop_rgb(0,*lt(ctop,.36)); g.add_color_stop_rgb(1,*lt(ctop,.24)); cr.set_source(g); cr.fill()
    for i,ww in enumerate((20,26,16)):
        cr.rectangle(kx0+2.6*u,ky0+2.3*u+i*2.3*u,ww*u,.7*u); cr.set_source_rgba(0,0,0,.14); cr.fill()
    for (dx,dy) in ((-44,20),(44,20),(-44,80),(44,80)): tri_wing(cr,cx+dx*u,y0+dy*u,u*.85)
    # battery door: inside the shell, half the width, rounded corners, its bottom a little above the body's
    bx0,bx1,by0,by1,br=cx-60*u,cx+60*u,y0+97*u,y0+135*u,5*u
    for off,col,lw in ((0,(0,0,0,.32),1.2),(1,(1,1,1,.08),1.0)):
        rr(cr,bx0,by0+off,bx1,by1+off,br); cr.set_source_rgba(*col); cr.set_line_width(lw); cr.stroke()
    rr(cr,cx-7*u,by0+1.6*u,cx+7*u,by0+4.4*u,1.2*u); cr.set_source_rgba(0,0,0,.16); cr.fill()
    return ys

def frame(cr,art,p,glint=-1,full=False):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    u=min(W*FILL_W/BW,H*U_MAX) if not full else min(W*FILL_W/BW,H*.82/BH); cx=W/2; y0=(H-BH*u)/2+6 if full else H*TOP_Y
    ys=body(cr,cx,y0,u)
    ch=CART_W*u*st['h']/st['w']
    rest=ys+3*u-ch; final=ys-ch/2; tp=rest+(final-rest)*p
    a=.65+.35*p; rx=CART_W*u/2+5*u; ry=6*u
    cr.save(); cr.translate(cx+u,y0+.8*u); cr.scale(rx/ry,1)
    g=cairo.RadialGradient(0,0,0,0,0,ry); g.add_color_stop_rgba(0,0,0,0,.55*a); g.add_color_stop_rgba(.65,0,0,0,.40*a); g.add_color_stop_rgba(1,0,0,0,0)
    cr.arc(0,0,ry,0,2*math.pi); cr.set_source(g); cr.fill(); cr.restore()
    g3.cart(cr,cx,ys,u,tp,art,glint)

def noisy(path):
    import numpy as _np
    from PIL import Image
    im=_np.asarray(Image.open(path).convert('RGB')).astype(_np.float32)
    im+=_np.random.default_rng(7).normal(0,1.3,im.shape)
    Image.fromarray(_np.clip(im,0,255).astype(_np.uint8)).save(path)

if __name__=='__main__':
    art=g3.hero_standin()
    sheet=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.5,-1),(1,.45))):
        sc.save(); sc.translate(i*W,0); sc.rectangle(0,0,W,H); sc.clip(); frame(sc,art,p,gl); sc.restore()
    sheet.write_to_png('/tmp/preview/gba_back6.png')
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1); s.write_to_png('/tmp/preview/gba_back6_big.png')
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1,full=True); s.write_to_png('/tmp/preview/gba_back6_whole.png')
    for f in ('gba_back6.png','gba_back6_big.png','gba_back6_whole.png'): noisy('/tmp/preview/'+f)
    print('ok')
