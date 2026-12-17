"""GBA back, pass 7: the rounded ends ARE the grips (shading only, no oval shapes), D-shaped ends with a tighter
top corner and a bowed side, shoulder caps that sit on the top edge, real openings for the port and switch,
a smaller, lower battery door and a couple of moulded lines. Smooth shading is computed in float and dithered."""
import math, sys, numpy as np, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,rgb,dk,rr,S
from hand2 import lt
import anim, gba_back3 as g3
from gba_back import tri_wing
st=g3.st
st.update(body=0xFFB0B0B8, acc=0xFF8E8E98, lab=(0.035,0.05,0.965,0.95), well=False)
BW,BH=250.0,143.0
# left end, units from the left end / from the top: top straight from x=34, a tighter top corner that runs
# into a bowed side (widest 57% down), then a big round bottom corner into a bottom straight from x=58
END_A=((24,0),(9,0),(0,30),(0,80))
END_B=((0,80),(0,118),(20,143),(56,143))
BAND=4.0; CART_W=100.0; TOP_Y=.575

def P(x0,y0,u,pt,side=-1,dy=0.0):
    x,y=pt
    return (x0+x*u if side<0 else x0+(BW-x)*u, y0+y*u+dy)

def outline(cr,x0,y0,u,dy=0.0):
    p=lambda pt,s=-1: P(x0,y0,u,pt,s,dy)
    cr.new_path(); cr.move_to(*p(END_A[0])); cr.line_to(*p(END_A[0],1))
    cr.curve_to(*p(END_A[1],1),*p(END_A[2],1),*p(END_A[3],1)); cr.curve_to(*p(END_B[1],1),*p(END_B[2],1),*p(END_B[3],1))
    cr.line_to(*p(END_B[3])); cr.curve_to(*p(END_B[2]),*p(END_B[1]),*p(END_B[0])); cr.curve_to(*p(END_A[2]),*p(END_A[1]),*p(END_A[0]))
    cr.close_path()

def bez(seg,t):
    (a,b,c,d)=seg; m=1-t
    return (m**3*a[0]+3*m*m*t*b[0]+3*m*t*t*c[0]+t**3*d[0], m**3*a[1]+3*m*m*t*b[1]+3*m*t*t*c[1]+t**3*d[1])

def seam_pts(n=48):
    """The shell's top edge under a shoulder cap (units, left side): from x=46 on the top straight, round the
    corner, down the side to y=16."""
    pts=[(44-i*(20/10),0.0) for i in range(10)]               # straight part 44 -> 24
    ts=[i/n for i in range(n+1)]
    for t in ts:
        x,y=bez(END_A,t)
        if y>20: break
        pts.append((x,y))
    return pts

def cap(cr,x0,y0,u,side,inner_only=False,lift=4.5):
    """Shoulder cap: the shell's top edge (shifted up by the top surface) offset outward by `lift` units,
    tapering to nothing at the lower end; the bottom of the cap is the seam along the shell."""
    sp=seam_pts(); n=len(sp)
    seam=[]; outer=[]
    for i,(x,y) in enumerate(sp):
        # outward normal of the seam polyline
        a=sp[max(0,i-1)]; b=sp[min(n-1,i+1)]; tx,ty=b[0]-a[0],b[1]-a[1]; L=math.hypot(tx,ty) or 1
        nx,ny=-ty/L,tx/L                       # outward normal: up on the top, out at the corner
        f=i/(n-1); t=lift*(1 if f<.72 else max(0,1-(f-.72)/.28)**.7)
        seam.append((x,y-BAND)); outer.append((x+nx*t,y-BAND+ny*t))
    q=lambda pt: P(x0,y0,u,pt,side)
    cr.new_path()
    if inner_only:
        cr.move_to(*q(seam[0]))
        for pt in seam[1:]: cr.line_to(*q(pt))
        return
    # rounded inner end
    cr.move_to(*q(seam[0])); cr.line_to(*q((seam[0][0]+.6,seam[0][1]-.4)))
    cr.line_to(*q((outer[0][0]+.6,outer[0][1]+.6)))
    for pt in outer: cr.line_to(*q(pt))
    for pt in reversed(seam): cr.line_to(*q(pt))
    cr.close_path()

def smooth(e0,e1,x):
    t=np.clip((x-e0)/(e1-e0),0,1); return t*t*(3-2*t)

def shell_shading(cr,x0,y0,u):
    """The face's soft shading in float, dithered, painted through the outline as a mask."""
    sw,sh=cr.get_target().get_width(),cr.get_target().get_height(); M=cr.get_matrix()
    ys,xs=np.mgrid[0:sh,0:sw].astype(np.float32)
    # device -> user space (the preview only scales and translates)
    X=(xs-M.x0)/M.xx; Y=(ys-M.y0)/M.yy
    ux=(X-x0)/u; uy=(Y-y0)/u                      # body units
    ctop,cbot=np.array(rgb(st['ctop']),np.float32),np.array(rgb(st['cbot']),np.float32)
    v=np.clip(uy/103,0,1)[...,None]
    col=(ctop*.94)*(1-v)+(cbot*.86)*v
    # centre panel a little darker and flatter; ends rounded
    c=smooth(.18,.36,ux/BW)*smooth(.82,.64,ux/BW)
    col*= (1-.10*c)[...,None]
    # rounded ends: light on the upper outer area of each end, falling off toward the centre and the bottom
    for hx,hy,k in ((22,46,.26),(216,46,.18)):
        d=np.hypot(ux-hx,(uy-hy)*.9)/82; h=(np.clip(1-d,0,1)**1.7*k)[...,None]
        col=col*(1-h)+1*h
    b=(smooth(.55,1.0,uy/BH)*.20)[...,None]; col=col*(1-b)
    w=(ux/BW)[...,None]; col=col+(.05*(1-w)-.07*w)*np.where(w<.5,1,1)
    col=np.clip(col*255+np.random.default_rng(3).normal(0,.7,col.shape),0,255)
    # mask from the outline, antialiased
    ms=cairo.ImageSurface(cairo.FORMAT_A8,sw,sh); mc=cairo.Context(ms); mc.set_matrix(M); outline(mc,x0,y0,u); mc.fill(); ms.flush()
    a=np.ndarray((sh,ms.get_stride()),np.uint8,ms.get_data())[:,:sw].astype(np.float32)/255
    img=np.zeros((sh,sw,4),np.uint8)
    img[...,0]=(col[...,2]*a).astype(np.uint8); img[...,1]=(col[...,1]*a).astype(np.uint8); img[...,2]=(col[...,0]*a).astype(np.uint8); img[...,3]=(a*255).astype(np.uint8)
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,sw,sh); buf=np.ndarray((sh,s.get_stride()//4,4),np.uint8,s.get_data()); buf[:,:sw]=img; s.mark_dirty()
    cr.save(); cr.identity_matrix(); cr.set_source_surface(s,0,0); cr.paint(); cr.restore()

def opening(cr,x0_,y0_,x1_,y1_,r):
    """A hole in the plastic: dark inside, shadowed under its top wall, a light lip catching the lower rim."""
    rr(cr,x0_,y0_+.8,x1_,y1_+.8,r); cr.set_source_rgba(1,1,1,.20); cr.fill()
    rr(cr,x0_,y0_,x1_,y1_,r); g=cairo.LinearGradient(0,y0_,0,y1_); g.add_color_stop_rgb(0,.02,.02,.04); g.add_color_stop_rgb(1,.10,.10,.16); cr.set_source(g); cr.fill()

def body(cr,cx,y0,u):
    x0=cx-BW*u/2; x1=x0+BW*u; ctop,cbot=st['ctop'],st['cbot']
    # top surface, seen from slightly above: light where it faces up, darker as it turns down into the back
    outline(cr,x0,y0,u,-BAND*u)
    g=cairo.LinearGradient(0,y0-BAND*u,0,y0); g.add_color_stop_rgb(0,*lt(ctop,.42)); g.add_color_stop_rgb(.55,*lt(ctop,.12)); g.add_color_stop_rgb(1,*dk(ctop,.22)); cr.set_source(g); cr.fill()
    shell_shading(cr,x0,y0,u)
    # the shell rolls away at the very edge
    cr.save(); outline(cr,x0,y0,u); cr.clip(); outline(cr,x0,y0,u); cr.set_source_rgba(0,0,0,.20); cr.set_line_width(4.5*u); cr.stroke(); cr.restore()
    outline(cr,x0,y0,u); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(1.0); cr.stroke()

    # moulded details on the centre: a soft ridge under the slot and a shallow recess around the sticker
    cr.new_path(); cr.move_to(cx-48*u,y0+28*u); cr.curve_to(cx-20*u,y0+31.5*u,cx+20*u,y0+31.5*u,cx+48*u,y0+28*u)
    cr.set_source_rgba(0,0,0,.22); cr.set_line_width(.7*u); cr.stroke()
    cr.new_path(); cr.move_to(cx-48*u,y0+29*u); cr.curve_to(cx-20*u,y0+32.5*u,cx+20*u,y0+32.5*u,cx+48*u,y0+29*u)
    cr.set_source_rgba(1,1,1,.10); cr.set_line_width(.7*u); cr.stroke()
    rx0,ry0,rx1,ry1=cx-34*u,y0+50*u,cx+34*u,y0+80*u
    rr(cr,rx0,ry0,rx1,ry1,6*u); cr.set_source_rgba(0,0,0,.05); cr.fill()
    cr.save(); rr(cr,rx0,ry0,rx1,ry1,6*u); cr.clip()
    rr(cr,rx0-1*u,ry0-1*u,rx1-1*u,ry1-1*u,6*u); cr.set_source_rgba(0,0,0,.30); cr.set_line_width(2.4*u); cr.stroke()   # shadow under top/left wall
    cr.restore()
    rr(cr,rx0,ry0,rx1,ry1,6*u); cr.set_source_rgba(1,1,1,.09); cr.set_line_width(.6*u); cr.stroke()
    kx0,ky0,kx1,ky1=cx-17*u,y0+59*u,cx+17*u,y0+71*u
    rr(cr,kx0,ky0,kx1,ky1,1.2*u); g=cairo.LinearGradient(kx0,ky0,kx1,ky1); g.add_color_stop_rgb(0,*lt(ctop,.34)); g.add_color_stop_rgb(1,*lt(ctop,.22)); cr.set_source(g); cr.fill()
    for i,ww in enumerate((20,26,16)):
        cr.rectangle(kx0+2.6*u,ky0+2.6*u+i*2.3*u,ww*u,.7*u); cr.set_source_rgba(0,0,0,.14); cr.fill()
    for (dx,dy) in ((-44,20),(44,20),(-44,96),(44,96)): tri_wing(cr,cx+dx*u,y0+dy*u,u*.85)
    # battery door: 40% of the width, low, inside the shell
    bx0,bx1,by0,by1,br=cx-50*u,cx+50*u,y0+108*u,y0+137*u,5*u
    for off,col,lw in ((0,(0,0,0,.32),1.2),(1,(1,1,1,.08),1.0)):
        rr(cr,bx0,by0+off,bx1,by1+off,br); cr.set_source_rgba(*col); cr.set_line_width(lw); cr.stroke()
    rr(cr,cx-7*u,by0+1.6*u,cx+7*u,by0+4.4*u,1.2*u); cr.set_source_rgba(0,0,0,.16); cr.fill()

    # snug slot, link port and power switch: real openings in the plastic
    ys=y0-1.4*u; cw=CART_W*u
    opening(cr,cx-cw/2-1.8*u,ys-1.6*u,cx+cw/2+1.8*u,ys+.5*u,.8*u)
    px0,px1=cx+cw/2+9*u,cx+cw/2+23*u
    opening(cr,px0,y0-2.4*u,px1,y0+1.6*u,1.0*u)
    rr(cr,px0+2.2*u,y0-1.2*u,px1-2.2*u,y0+.2*u,.4*u); g=cairo.LinearGradient(0,y0-1.2*u,0,y0+.2*u); g.add_color_stop_rgb(0,.30,.30,.36); g.add_color_stop_rgb(1,.16,.16,.20); cr.set_source(g); cr.fill()
    for i in range(5):
        cr.rectangle(px0+3.4*u+i*1.6*u,y0-.9*u,.7*u,.6*u); cr.set_source_rgba(.85,.72,.40,.55); cr.fill()
    sx0,sx1=x0+56*u,x0+70*u; kx=sx0+3.6*u
    opening(cr,sx0,y0-2.0*u,sx1,y0+1.4*u,1.0*u)
    rr(cr,kx-2.2*u+.8*u,y0-1.6*u,kx+2.2*u+1.2*u,y0+1.2*u,.7*u); cr.set_source_rgba(0,0,0,.45); cr.fill()      # knob shadow in the slot
    g=cairo.LinearGradient(0,y0-3.0*u,0,y0+1.0*u); g.add_color_stop_rgb(0,*rgb(0xFFDADAE2)); g.add_color_stop_rgb(1,*rgb(0xFF7C7C8A))
    rr(cr,kx-2.2*u,y0-3.0*u,kx+2.2*u,y0+1.0*u,.7*u); cr.set_source(g); cr.fill()
    cr.move_to(kx-1.6*u,y0-2.7*u); cr.line_to(kx+1.6*u,y0-2.7*u); cr.set_source_rgba(1,1,1,.55); cr.set_line_width(.4*u); cr.stroke()

    # shoulder caps: a soft shadow on the top surface, then the grey part sitting on the top edge
    for side in (-1,1):
        cr.save(); cr.translate(0,1.2*u); cap(cr,x0,y0,u,side); cr.restore(); cr.set_source_rgba(0,0,0,.30); cr.fill()
    for side in (-1,1):
        cap(cr,x0,y0,u,side)
        g=cairo.LinearGradient(0,y0-BAND*u-4.5*u,0,y0+14*u); g.add_color_stop_rgb(0,*rgb(0xFFDCDCE4)); g.add_color_stop_rgb(1,*rgb(0xFF9898A6)); cr.set_source(g); cr.fill_preserve()
        cr.set_source_rgba(0,0,0,.35); cr.set_line_width(max(1,.3*u)); cr.stroke()
        # darker underside along the seam
        cr.save(); cap(cr,x0,y0,u,side); cr.clip(); cap(cr,x0,y0,u,side,inner_only=True); cr.set_source_rgba(.14,.14,.20,.45); cr.set_line_width(2.6*u); cr.stroke(); cr.restore()
        cap(cr,x0,y0,u,side,inner_only=True); cr.set_source_rgba(0,0,0,.65); cr.set_line_width(max(1,.45*u)); cr.stroke()
        # light along its top
        cr.save(); cap(cr,x0,y0,u,side); cr.clip(); cr.save(); cr.translate(0,-3.0*u); cap(cr,x0,y0,u,side,inner_only=True); cr.restore()
        cr.set_source_rgba(1,1,1,.45); cr.set_line_width(.6*u); cr.stroke(); cr.restore()
    return ys

def cart(cr,cx,ys,u,top,art,glint=-1):
    cw=CART_W*u; ch=cw*st['h']/st['w']
    cr.save(); cr.rectangle(0,0,W,ys); cr.clip()
    band=cairo.ImageSurface(cairo.FORMAT_RGB24,1,1); bc=cairo.Context(band); bc.set_source_rgb(*rgb(0xFF24242C)); bc.paint()
    anim.draw_cart_face(cr,st,cx-cw/2,top,cx+cw/2,top+ch,band,False)
    l,t_,r_,b_=st['lab']; ax0,ay0,ax1,ay1=cx-cw/2+cw*l,top+ch*t_,cx-cw/2+cw*r_,top+ch*.49
    cr.save(); lr=min(cw,ch)*.03
    cr.new_path(); cr.move_to(ax0,ay1); cr.line_to(ax0,ay0+lr); cr.arc(ax0+lr,ay0+lr,lr,math.pi,1.5*math.pi); cr.line_to(ax1-lr,ay0); cr.arc(ax1-lr,ay0+lr,lr,1.5*math.pi,2*math.pi); cr.line_to(ax1,ay1); cr.close_path(); cr.clip()
    aw,ah=art.get_width(),art.get_height(); sc=max((ax1-ax0)/aw,(ay1-ay0)/ah); cr.translate((ax0+ax1)/2,(ay0+ay1)/2); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
    # a fine light catch along the top edge, in the cart's own plastic (no separate strip)
    cr.move_to(cx-cw/2+cw*.04,top+.6*u); cr.line_to(cx+cw/2-cw*.04,top+.6*u); cr.set_source_rgba(1,1,1,.30); cr.set_line_width(.5*u); cr.stroke()
    if glint>=0:
        cr.save(); rr(cr,cx-cw/2,top,cx+cw/2,top+ch,cw*.03); cr.clip()
        gx=cx-cw*.9+glint*cw*1.8
        g=cairo.LinearGradient(gx-cw*.25,top,gx+cw*.25,top+ch); g.add_color_stop_rgba(0,1,1,1,0); g.add_color_stop_rgba(.5,1,1,1,.22); g.add_color_stop_rgba(1,1,1,1,0)
        cr.set_source(g); cr.paint(); cr.restore()
    g=cairo.LinearGradient(0,ys,0,ys-3*u); g.add_color_stop_rgba(0,0,0,0,.45); g.add_color_stop_rgba(1,0,0,0,0)
    cr.rectangle(cx-cw/2,ys-3*u,cw,3*u); cr.set_source(g); cr.fill()
    cr.restore()

def frame(cr,art,p,glint=-1,full=False):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    u=min(W*.92/BW,H*.0043) if not full else min(W*.92/BW,H*.82/BH); cx=W/2; y0=(H-BH*u)/2+6 if full else H*TOP_Y
    ys=body(cr,cx,y0,u)
    ch=CART_W*u*st['h']/st['w']
    rest=ys+3*u-ch; final=ys-ch/2; tp=rest+(final-rest)*p
    a=.65+.35*p; rx=CART_W*u/2+5*u; ry=6*u
    cr.save(); cr.translate(cx+u,y0+.8*u); cr.scale(rx/ry,1)
    g=cairo.RadialGradient(0,0,0,0,0,ry); g.add_color_stop_rgba(0,0,0,0,.55*a); g.add_color_stop_rgba(.65,0,0,0,.40*a); g.add_color_stop_rgba(1,0,0,0,0)
    cr.arc(0,0,ry,0,2*math.pi); cr.set_source(g); cr.fill(); cr.restore()
    cart(cr,cx,ys,u,tp,art,glint)

if __name__=='__main__':
    art=g3.hero_standin()
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1,full=True); s.write_to_png('/tmp/preview/gba_back7_whole.png')
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*2,H*2); c=cairo.Context(s); c.scale(2,2); frame(c,art,1); s.write_to_png('/tmp/preview/gba_back7_big.png')
    sheet=cairo.ImageSurface(cairo.FORMAT_ARGB32,W*3,H); sc=cairo.Context(sheet)
    for i,(p,gl) in enumerate(((0,-1),(.5,-1),(1,.45))):
        sub=cairo.ImageSurface(cairo.FORMAT_ARGB32,W,H); c=cairo.Context(sub); frame(c,art,p,gl); sc.set_source_surface(sub,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba_back7.png'); print('ok')
