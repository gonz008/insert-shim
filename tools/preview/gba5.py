import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin,led
from hand2 import lt, button, dpad, screen
import anim
st=S['gba']; st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92,cacc=0xFF9D96D6,bezel=0xFF22212B)
K=0.5523

def gba_outline(cr,x0,y0,x1,y1):
    """GBA-like silhouette: flat top, tighter top corners, rounder lower grips, bottom edge rising between the grips."""
    dh=y1-y0; rt=dh*.30; rb=dh*.50; c=dh*.07
    cr.new_path()
    cr.move_to(x0+rt,y0); cr.line_to(x1-rt,y0)
    cr.curve_to(x1-rt+rt*K,y0, x1,y0+rt-rt*K, x1,y0+rt)
    yc=y1-c   # the grips end a little higher; the middle is the lowest point
    cr.line_to(x1,yc-rb)
    cr.curve_to(x1,yc-rb+rb*K, x1-rb+rb*K,yc, x1-rb,yc)
    span=(x1-rb)-(x0+rb)
    cr.curve_to(x1-rb-span*.30,yc, x1-rb-span*.25,y1, (x0+x1)/2,y1)
    cr.curve_to(x0+rb+span*.25,y1, x0+rb+span*.30,yc, x0+rb,yc)
    cr.curve_to(x0+rb-rb*K,yc, x0,yc-rb+rb*K, x0,yc-rb)
    cr.line_to(x0,y0+rt)
    cr.curve_to(x0,y0+rt-rt*K, x0+rt-rt*K,y0, x0+rt,y0)
    cr.close_path()

def shoulder(cr,x0,y0,x1,dh,sx):
    """Grey L/R button wrapping a top corner: a curved cap following the corner."""
    rt=dh*.30; t=dh*.060
    if sx<0:
        cx_,cy_=x0+rt,y0+rt
        a0,a1=math.pi*1.0,math.pi*1.5
        ext=(x0+rt+dh*.32)
    else:
        cx_,cy_=x1-rt,y0+rt
        a0,a1=math.pi*1.5,math.pi*2.0
    cr.new_path()
    # outer edge sits a little outside the body, inner edge on the body line
    if sx<0:
        cr.arc(cx_,cy_,rt+t*.55,math.pi*1.10,math.pi*1.5); cr.line_to(x0+rt+dh*.16,y0-t*.55)
        cr.line_to(x0+rt+dh*.16,y0+t*.25); cr.line_to(x0+rt,y0+t*.25); cr.arc_negative(cx_,cy_,rt-t*.25,math.pi*1.5,math.pi*1.10)
    else:
        cr.move_to(x1-rt-dh*.16,y0-t*.55); cr.line_to(x1-rt,y0-t*.55); cr.arc(cx_,cy_,rt+t*.55,math.pi*1.5,math.pi*1.90)
        cr.arc_negative(cx_,cy_,rt-t*.25,math.pi*1.90,math.pi*1.5); cr.line_to(x1-rt-dh*.16,y0+t*.25)
    cr.close_path()
    g=cairo.LinearGradient(0,y0-t,0,y0+t); g.add_color_stop_rgb(0,*rgb(0xFFD2D2DA)); g.add_color_stop_rgb(1,*rgb(0xFF8E8E9C))
    cr.set_source(g); cr.fill_preserve(); cr.set_source_rgba(0,0,0,.25); cr.set_line_width(1.2); cr.stroke()

def gba(cr,slotY,on,dh=H*.42,ratio=1.95):
    cx=W/2; dw=dh*ratio; x0,x1=cx-dw/2,cx+dw/2; y0=slotY; y1=y0+dh
    # floor shadow
    cr.save(); cr.translate(cx,y1+H*.022); cr.scale(dw*.45,H*.016); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.35); cr.fill()
    # shoulder buttons go behind the body
    for sx in (-1,1): shoulder(cr,x0,y0,x1,dh,sx)
    # thickness below the face
    cr.save(); cr.translate(0,H*.018); gba_outline(cr,x0,y0,x1,y1); cr.restore(); cr.set_source_rgb(*dk(st['cbot'],.35)); cr.fill()
    gba_outline(cr,x0,y0,x1,y1)
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.12)); g.add_color_stop_rgb(.3,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    # grips: soft highlight on each lobe
    for sx in (-1,1):
        wx=cx+sx*dw*.37
        g=cairo.RadialGradient(wx,y0+dh*.40,0,wx,y0+dh*.40,dh*.48); g.add_color_stop_rgba(0,1,1,1,.09); g.add_color_stop_rgba(1,1,1,1,0)
        gba_outline(cr,x0,y0,x1,y1); cr.set_source(g); cr.fill()
    g=cairo.LinearGradient(0,y0,0,y0+dh*.10); g.add_color_stop_rgba(0,1,1,1,.20); g.add_color_stop_rgba(1,1,1,1,0)
    gba_outline(cr,x0,y0,x1,y1); cr.set_source(g); cr.fill()
    gba_outline(cr,x0,y0,x1,y1); cr.set_source_rgba(1,1,1,.12); cr.set_line_width(2); cr.stroke()
    # front-shell seam just inside the outline
    ins=dh*.035
    cr.save(); cr.translate(cx,(y0+y1)/2); cr.scale((dw-2*ins)/dw,(dh-2*ins)/dh); cr.translate(-cx,-(y0+y1)/2)
    gba_outline(cr,x0,y0,x1,y1); cr.restore(); cr.set_source_rgba(0,0,0,.16); cr.set_line_width(1.4); cr.stroke()
    # screen surround: dark, wide, with a thin lighter rim, sitting high on the face
    pw,ph=dw*.40,dh*.74; px0,py0=cx-pw/2,y0+dh*.09
    rr(cr,px0-dh*.012,py0-dh*.012,px0+pw+dh*.012,py0+ph+dh*.012,dh*.085); cr.set_source_rgb(*dk(st['ctop'],.25)); cr.fill()
    rr(cr,px0,py0,px0+pw,py0+ph,dh*.075); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
    g=cairo.LinearGradient(0,py0,0,py0+ph*.18); g.add_color_stop_rgba(0,0,0,0,.40); g.add_color_stop_rgba(1,0,0,0,0); rr(cr,px0,py0,px0+pw,py0+ph,dh*.075); cr.set_source(g); cr.fill()
    rr(cr,px0+dh*.018,py0+dh*.018,px0+pw-dh*.018,py0+ph-dh*.018,dh*.06); cr.set_source_rgba(1,1,1,.06); cr.set_line_width(1.2); cr.stroke()
    shh=ph*.70; sw=shh*1.5
    if sw>pw*.84: sw=pw*.84; shh=sw/1.5
    sx0=cx-sw/2; sy0=py0+(ph-shh)/2+dh*.01
    rr(cr,sx0-dh*.012,sy0-dh*.012,sx0+sw+dh*.012,sy0+shh+dh*.012,H*.006); cr.set_source_rgb(.03,.03,.04); cr.fill()
    # unlit reflective screen: dim even when on, with a faint glow and a diagonal glare
    rr(cr,sx0,sy0,sx0+sw,sy0+shh,H*.003); cr.set_source_rgb(*mix(0xFF2A2E33,0xFF56626A,on)); cr.fill()
    if on>0:
        g=cairo.RadialGradient(cx,sy0+shh*.5,0,cx,sy0+shh*.5,sw*.55); g.add_color_stop_rgba(0,.85,.90,.95,.22*on); g.add_color_stop_rgba(1,.85,.90,.95,0)
        rr(cr,sx0,sy0,sx0+sw,sy0+shh,H*.003); cr.set_source(g); cr.fill()
    cr.save(); rr(cr,sx0,sy0,sx0+sw,sy0+shh,H*.003); cr.clip()
    cr.move_to(sx0+sw*.08,sy0); cr.line_to(sx0+sw*.30,sy0); cr.line_to(sx0+sw*.10,sy0+shh); cr.line_to(sx0-sw*.12,sy0+shh); cr.close_path()
    cr.set_source_rgba(1,1,1,.06); cr.fill(); cr.restore()
    recess=dk(st['ctop'],.20); dark=rgb(0xFF23222E)
    # left grip: power light, D-pad, start/select
    led(cr,st,x0+dw*.12,y0+dh*.22,on)
    dpad(cr,x0+dw*.16,y0+dh*.48,dh*.25,dark,recess)
    for i in range(2):
        bx=x0+dw*.12+i*dw*.065; by=y0+dh*.84
        cr.arc(bx,by,dh*.034,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
        cr.arc(bx,by,dh*.023,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.50)); cr.fill()
        cr.arc(bx,by,dh*.023,math.pi*1.1,math.pi*1.9); cr.set_source_rgba(1,1,1,.18); cr.set_line_width(1.2); cr.stroke()
    # right grip: A/B on a slant, speaker holes
    ang=-math.radians(22); bcx,bcy=x1-dw*.155,y0+dh*.46
    for i in (-1,1): button(cr,bcx+i*dw*.043*math.cos(ang),bcy+i*dw*.043*math.sin(ang),dh*.074,st['cacc'],recess)
    for i in range(6):
        r_,c_=divmod(i,3)
        cr.arc(x1-dw*.19+c_*dh*.055+r_*dh*.028,y0+dh*.76+r_*dh*.055,dh*.012,0,2*math.pi); cr.set_source_rgba(0,0,0,.45); cr.fill()
    return dw

def draw(cr,art,on):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*.47; dh=H*.42; dw=dh*1.95
    mw=dw*.33; mh=mw*st['h']/st['w']; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip(); anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False); cr.restore()
    gba(cr,slotY,on)
    sw,sh=mw*1.10,H*.02; rr(cr,cx-sw/2,slotY-sh*.15,cx+sw/2,slotY+sh*.5,sh*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()
if __name__=='__main__':
    art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*2,H); sc=cairo.Context(sheet)
    for i,on in enumerate((0.0,1.0)):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,art,on); sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba5.png'); print('ok')
