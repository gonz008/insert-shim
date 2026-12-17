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
BW,BH=250.0,100.0
R=50.0            # end radius: ends are near-semicircles; the straight top is the middle 60%
KE=0.60           # a touch fuller than a circle (0.5523): puffy ends
SAG=2.5           # the bottom edge curves gently up toward the ends
BAND=4.0
CART_W=100.0
TOP_Y,FILL_W,FILL_H=.69,.92,.43

def outline(cr,x0,y0,u,dy=0.0):
    r=R*u; x1=x0+BW*u; t=y0+dy; b=t+BH*u; yb=b-SAG*u; k=r*KE; cx=(x0+x1)/2
    cr.new_path(); cr.move_to(x0+r,t); cr.line_to(x1-r,t)
    cr.curve_to(x1-r+k,t, x1,t+r-k, x1,t+r)
    cr.curve_to(x1,t+r+k, x1-r+k,yb-.111*k, x1-r,yb)               # lower end, into the bottom (tangent matches the bow)
    cr.curve_to(x1-r-30*u,yb+3.33*u, cx+30*u,b, cx,b)            # bottom bows down a little in the middle
    cr.curve_to(cx-30*u,b, x0+r+30*u,yb+3.33*u, x0+r,yb)
    cr.curve_to(x0+r-k,yb-.111*k, x0,t+r+k, x0,t+r)
    cr.curve_to(x0,t+r-k, x0+r-k,t, x0+r,t); cr.close_path()

def egg(cr,x0,y0,u,side):
    """Grip: an egg, ~0.28W wide (outer end to inner bulge), widest ~60% down, narrow tip tucked under the
    shoulder. Its outer half lies beyond the body, so the body's outline becomes the grip's outer edge."""
    cx=x0+BW*u/2
    X=lambda a: cx+side*(a-BW/2)*u if side>0 else cx-(BW/2-a)*u
    # coordinates written for the left grip (a = units from the left end); mirrored for the right
    def P(a,b):
        return (x0+a*u, y0+b*u) if side<0 else (x0+(BW-a)*u, y0+b*u)
    cr.new_path(); cr.move_to(*P(32,12))
    cr.curve_to(*P(42,11),*P(72,34),*P(72,60))
    cr.curve_to(*P(72,82),*P(56,93),*P(38,93))
    cr.curve_to(*P(22,93),*P(8,80),*P(5,60))
    cr.curve_to(*P(5,34),*P(22,11),*P(32,12)); cr.close_path()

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

def shoulder(cr,x0,y0,u,side,pts=40):
    """Tapered crescent on the corner arc: spans a sixth of W, thickest in the middle, pointed at both ends."""
    r=R*u; ccx=x0+r if side<0 else x0+BW*u-r; ccy=y0+r-BAND*u*.6
    a1,a2=(200,264) if side<0 else (276,340)
    tmax=5.0*u; ro=r+.3*u
    outer=[]; inner=[]
    for i in range(pts+1):
        f=i/pts; a=math.radians(a1+(a2-a1)*f); t=tmax*math.sin(math.pi*f)**.85
        outer.append((ccx+math.cos(a)*ro,ccy+math.sin(a)*ro)); inner.append((ccx+math.cos(a)*(ro-t),ccy+math.sin(a)*(ro-t)))
    cr.new_path(); cr.move_to(*outer[0])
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
    g=cairo.LinearGradient(0,y0,0,y0+72*u); g.add_color_stop_rgb(0,*dk(ctop,.10)); g.add_color_stop_rgb(1,*dk(cbot,.16)); cr.set_source(g); cr.fill()
    # each grip throws a soft shadow onto the panel at its inner edge
    def shadow(c):
        for side in (-1,1):
            egg(c,x0,y0,u,side); c.set_source_rgba(0,0,0,.30); c.fill()
            c.save(); c.translate(3*u,2.5*u); egg(c,x0,y0,u,side); c.restore(); c.set_source_rgba(0,0,0,.28); c.fill()
    layer(cr,shadow,6*u,clip_body)
    # grips: lighter hills, highlight on the outer upper area fading toward the panel; soft edges only
    def grips(c):
        for side in (-1,1):
            hx=x0+(22*u if side<0 else 196*u); hy=y0+32*u          # both lit from the upper left
            egg(c,x0,y0,u,side)
            g=cairo.RadialGradient(hx,hy,0,hx+12*u,hy+18*u,60*u)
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
        g=cairo.LinearGradient(0,y0-BAND*u,0,y0+38*u); g.add_color_stop_rgb(0,*rgb(0xFFCFCFD8)); g.add_color_stop_rgb(1,*rgb(0xFF84849A)); cr.set_source(g); cr.fill()
        # light along its outer edge
        a1,a2=(200,264) if side<0 else (276,340); ro=R*u+.3*u
        cr.new_path(); cr.arc(ccx,ccy,ro-.7*u,math.radians(a1+8),math.radians(a2-8)); cr.set_source_rgba(1,1,1,.35); cr.set_line_width(.7*u); cr.stroke()

    kx0,ky0,kx1,ky1=cx-17*u,y0+40*u,cx+17*u,y0+51*u
    rr(cr,kx0,ky0,kx1,ky1,1.2*u); g=cairo.LinearGradient(kx0,ky0,kx1,ky1); g.add_color_stop_rgb(0,*lt(ctop,.36)); g.add_color_stop_rgb(1,*lt(ctop,.24)); cr.set_source(g); cr.fill()
    for i,ww in enumerate((20,26,16)):
        cr.rectangle(kx0+2.6*u,ky0+2.3*u+i*2.3*u,ww*u,.7*u); cr.set_source_rgba(0,0,0,.14); cr.fill()
    for (dx,dy) in ((-44,14),(44,14),(-44,54),(44,54)): tri_wing(cr,cx+dx*u,y0+dy*u,u*.85)
    bx0,bx1,by0=cx-57*u,cx+57*u,y0+66*u
    for off,col,lw in ((0,(0,0,0,.30),1.2),(1,(1,1,1,.08),1.0)):
        cr.new_path(); cr.move_to(bx0,y0+BH*u+off); cr.line_to(bx0,by0+3*u+off); cr.arc(bx0+3*u,by0+3*u+off,3*u,math.pi,1.5*math.pi)
        cr.line_to(bx1-3*u,by0+off); cr.arc(bx1-3*u,by0+3*u+off,3*u,1.5*math.pi,2*math.pi); cr.line_to(bx1,y0+BH*u+off)
        cr.set_source_rgba(*col); cr.set_line_width(lw); cr.stroke()
    rr(cr,cx-7*u,by0+1.6*u,cx+7*u,by0+4.4*u,1.2*u); cr.set_source_rgba(0,0,0,.16); cr.fill()
    return ys

def frame(cr,art,p,glint=-1,full=False):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    u=min(W*FILL_W/BW,H*FILL_H/BH); cx=W/2; y0=H*(0.30 if full else TOP_Y)
    ys=body(cr,cx,y0,u)
    ch=CART_W*u*st['h']/st['w']
    rest=ys+3*u-ch; final=ys-ch/2; tp=rest+(final-rest)*p
    a=.65+.35*p; rx=CART_W*u/2+5*u; ry=6*u
    cr.save(); cr.translate(cx+u,y0+.8*u); cr.scale(rx/ry,1)
    g=cairo.RadialGradient(0,0,0,0,0,ry); g.add_color_stop_rgba(0,0,0,0,.55*a); g.add_color_stop_rgba(.65,0,0,0,.40*a); g.add_color_stop_rgba(1,0,0,0,0)
    cr.arc(0,0,ry,0,2*math.pi); cr.set_source(g); cr.fill(); cr.restore()
    g3.cart(cr,cx,ys,u,tp,art,glint)

if __name__=='__main__':
    art=g3.hero_standin()
    sheet=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.5,-1),(1,.45))):
        sc.save(); sc.translate(i*W,0); sc.rectangle(0,0,W,H); sc.clip(); frame(sc,art,p,gl); sc.restore()
    sheet.write_to_png('/tmp/preview/gba_back5.png')
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1); s.write_to_png('/tmp/preview/gba_back5_big.png')
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1,full=True); s.write_to_png('/tmp/preview/gba_back5_whole.png'); print('ok')
