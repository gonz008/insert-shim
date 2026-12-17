import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin,led
from hand2 import lt, button, dpad, screen, capsule
import anim
def gba_device(cr,st,slotY,on):
    cx=W/2; dh=H*.50; dw=dh*1.76; x0,x1=cx-dw/2,cx+dw/2; y0=slotY; y1=y0+dh
    R=dh*.40
    shoulder=lt(st['ctop'],.42)
    # shoulder buttons behind the top corners
    for sx in (-1,1):
        bx0=x0+dw*.03 if sx<0 else x1-dw*.03-dw*.22
        rr(cr,bx0,y0-H*.016,bx0+dw*.22,y0+H*.05,H*.022); cr.set_source_rgb(*shoulder); cr.fill()
        rr(cr,bx0,y0-H*.016,bx0+dw*.22,y0+H*.05,H*.022); cr.set_source_rgba(0,0,0,.18); cr.set_line_width(1.5); cr.stroke()
    # soft shadow under the device
    cr.save(); cr.translate(cx,y1+H*.012); cr.scale(dw*.48,H*.018); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.35); cr.fill()
    # body
    rr(cr,x0,y0,x1,y1,R)
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.12)); g.add_color_stop_rgb(.3,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot'])); cr.set_source(g); cr.fill()
    rr(cr,x0,y0,x1,y1,R); cr.set_source_rgba(1,1,1,.12); cr.set_line_width(2); cr.stroke()
    # gentle wing highlights
    for sx in (-1,1):
        wx=cx+sx*dw*.36
        g=cairo.RadialGradient(wx,y0+dh*.35,0,wx,y0+dh*.35,dh*.45); g.add_color_stop_rgba(0,1,1,1,.07); g.add_color_stop_rgba(1,1,1,1,0)
        rr(cr,x0,y0,x1,y1,R); cr.set_source(g); cr.fill()
    # dark screen panel and 3:2 screen
    pw,ph=dw*.44,dh*.70; px0,py0=cx-pw/2,y0+dh*.12
    rr(cr,px0,py0,px0+pw,py0+ph,dh*.07); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
    g=cairo.LinearGradient(0,py0,0,py0+ph); g.add_color_stop_rgba(0,1,1,1,.08); g.add_color_stop_rgba(.5,1,1,1,0); rr(cr,px0,py0,px0+pw,py0+ph,dh*.07); cr.set_source(g); cr.fill()
    sw=pw*.80; shh=sw/1.5; sx0=cx-sw/2; sy0=py0+(ph-shh)/2-dh*.01
    screen(cr,st,sx0,sy0,sx0+sw,sy0+shh,on,H*.004)
    recess=dk(st['ctop'],.16); dark=dk(st['ctop'],.62)
    # left wing: light, D-pad, start/select
    led(cr,st,x0+dw*.135,y0+dh*.24,on)
    dpad(cr,x0+dw*.15,y0+dh*.50,dh*.24,dark,recess)
    for i in range(2):
        bx=x0+dw*.10+i*dw*.075; by=y0+dh*.83
        cr.arc(bx,by,dh*.035,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
        cr.arc(bx,by,dh*.024,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.45)); cr.fill()
    # right wing: A/B slanted, speaker
    ang=-math.radians(22); bcx,bcy=x1-dw*.15,y0+dh*.46
    for i in (-1,1):
        button(cr,bcx+i*dw*.045*math.cos(ang),bcy+i*dw*.045*math.sin(ang),dh*.072,st['cacc'],recess)
    for r_ in range(3):
        for c_ in range(4):
            cr.arc(x1-dw*.20+c_*dh*.045,y0+dh*.74+r_*dh*.045,dh*.010,0,2*math.pi); cr.set_source_rgba(0,0,0,.40); cr.fill()
    # cart slot at the top centre
    return dw
def draw(cr,key,art,on,t=None):
    st=S[key]
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*.44; dh=H*.50; dw=dh*1.76
    mw=dw*.40; mh=mw*st['h']/st['w']; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip(); anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False); cr.restore()
    gba_device(cr,st,slotY,on)
    sw,sh=mw*1.10,H*.02; rr(cr,cx-sw/2,slotY-sh*.15,cx+sw/2,slotY+sh*.5,sh*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()
S['gba'].update(ctop=0xFF5452B4,cbot=0xFF3E3C92,cacc=0xFFB4AEE0,bezel=0xFF24232E)
if __name__=='__main__':
    art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*2,H); sc=cairo.Context(sheet)
    for i,on in enumerate((0.0,1.0)):
        s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,'gba',art,on)
        sc.set_source_surface(s,i*W,0); sc.paint()
    sheet.write_to_png('/tmp/preview/gba3.png'); print('ok')
