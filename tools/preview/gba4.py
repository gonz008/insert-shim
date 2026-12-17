import math, sys, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import W,H,argb,rgb,dk,mix,rr,S,standin,led
from hand2 import lt, button, dpad, screen
import anim
st=S['gba']; st.update(ctop=0xFF5452B4,cbot=0xFF3E3C92,cacc=0xFFB4AEE0,bezel=0xFF24232E)

def body_path(cr,x0,y0,x1,y1,R): rr(cr,x0,y0,x1,y1,R)

def corner_caps(cr,x0,y0,x1,R,col,width,inset,span=(1.10,1.40)):
    """Shoulder buttons: thick arcs that follow the top corners."""
    for sx in (-1,1):
        cx_=x0+R if sx<0 else x1-R
        a0,a1=(math.pi*span[0],math.pi*span[1]) if sx<0 else (math.pi*(3-span[1]),math.pi*(3-span[0]))
        cr.new_path(); cr.arc(cx_,y0+R,R-inset,a0,a1); cr.set_line_width(width); cr.set_line_cap(cairo.LINE_CAP_ROUND)
        cr.set_source_rgb(*col); cr.stroke()

def face(cr,cx,x0,x1,y0,dw,dh,on,panel_w=.44,panel_h=.70,deep=False):
    pw,ph=dw*panel_w,dh*panel_h; px0,py0=cx-pw/2,y0+dh*(1-panel_h)/2-dh*.02
    rr(cr,px0,py0,px0+pw,py0+ph,dh*.08); cr.set_source_rgba(*argb(st['bezel'])); cr.fill()
    if deep:
        g=cairo.LinearGradient(0,py0,0,py0+ph*.15); g.add_color_stop_rgba(0,0,0,0,.45); g.add_color_stop_rgba(1,0,0,0,0)
        rr(cr,px0,py0,px0+pw,py0+ph,dh*.08); cr.set_source(g); cr.fill()
        rr(cr,px0,py0,px0+pw,py0+ph,dh*.08); cr.set_source_rgba(1,1,1,.10); cr.set_line_width(1.5); cr.stroke()
    else:
        g=cairo.LinearGradient(0,py0,0,py0+ph); g.add_color_stop_rgba(0,1,1,1,.08); g.add_color_stop_rgba(.5,1,1,1,0); rr(cr,px0,py0,px0+pw,py0+ph,dh*.08); cr.set_source(g); cr.fill()
    sw=pw*.80; shh=min(sw/1.5,ph*.78); sw=shh*1.5; sx0=cx-sw/2; sy0=py0+(ph-shh)/2
    screen(cr,st,sx0,sy0,sx0+sw,sy0+shh,on,H*.004)
    recess=dk(st['ctop'],.20 if deep else .16); dark=dk(st['ctop'],.62)
    led(cr,st,x0+dw*.135,y0+dh*.25,on)
    dpad(cr,x0+dw*.155,y0+dh*.52,dh*.24,dark,recess)
    for i in range(2):
        bx=x0+dw*.11+i*dw*.07; by=y0+dh*.84
        cr.arc(bx,by,dh*.032,0,2*math.pi); cr.set_source_rgb(*recess); cr.fill()
        cr.arc(bx,by,dh*.022,0,2*math.pi); cr.set_source_rgb(*dk(st['ctop'],.45)); cr.fill()
    ang=-math.radians(22); bcx,bcy=x1-dw*.15,y0+dh*.47
    for i in (-1,1): button(cr,bcx+i*dw*.045*math.cos(ang),bcy+i*dw*.045*math.sin(ang),dh*.070,st['cacc'],recess)
    # speaker: six holes on a diagonal, like the original
    for i in range(6):
        r_,c_=divmod(i,3)
        cr.arc(x1-dw*.19+c_*dh*.05+r_*dh*.025,y0+dh*.76+r_*dh*.05,dh*.011,0,2*math.pi); cr.set_source_rgba(0,0,0,.45); cr.fill()

def shadow(cr,cx,y1,dw):
    cr.save(); cr.translate(cx,y1+H*.012); cr.scale(dw*.46,H*.018); cr.arc(0,0,1,0,2*math.pi); cr.restore(); cr.set_source_rgba(0,0,0,.35); cr.fill()

def body_fill(cr,x0,y0,x1,y1,R):
    g=cairo.LinearGradient(0,y0,0,y1); g.add_color_stop_rgb(0,*lt(st['ctop'],.12)); g.add_color_stop_rgb(.3,*rgb(st['ctop'])); g.add_color_stop_rgb(1,*rgb(st['cbot']))
    body_path(cr,x0,y0,x1,y1,R); cr.set_source(g); cr.fill()

def variant(cr,v,slotY,on):
    cx=W/2
    if v=='A':
        dh=H*.50; dw=dh*1.76; R=dh*.5
    elif v=='B':
        dh=H*.48; dw=dh*1.76; R=dh*.5
    else:
        dh=H*.42; dw=dh*2.05; R=dh*.42
    x0,x1=cx-dw/2,cx+dw/2; y0=slotY; y1=y0+dh
    shadow(cr,cx,y1+(H*.02 if v=='B' else 0),dw)
    if v=='B':
        # thickness: the side of the device shows below the face
        body_path(cr,x0,y0+H*.022,x1,y1+H*.022,R); cr.set_source_rgb(*dk(st['cbot'],.35)); cr.fill()
    if v in ('A','B'):
        # grey shoulder buttons following the top corners, sitting just on the edge
        corner_caps(cr,x0,y0,x1,R,lt(0xFF8C8AA8,.15),H*.028,-H*.004,(1.12,1.38))
    body_fill(cr,x0,y0,x1,y1,R)
    if v=='B':
        g=cairo.LinearGradient(0,y0,0,y0+dh*.12); g.add_color_stop_rgba(0,1,1,1,.22); g.add_color_stop_rgba(1,1,1,1,0)
        body_path(cr,x0,y0,x1,y1,R); cr.set_source(g); cr.fill()
    body_path(cr,x0,y0,x1,y1,R); cr.set_source_rgba(1,1,1,.12); cr.set_line_width(2); cr.stroke()
    if v=='C':
        # shoulder buttons as seams only
        corner_caps(cr,x0,y0,x1,R,dk(st['ctop'],.30),H*.004,H*.02,(1.10,1.40))
    face(cr,cx,x0,x1,y0,dw,dh,on,panel_w=(.40 if v=='C' else .44),panel_h=(.78 if v=='C' else .70),deep=(v=='B'))
    return dw

def draw(cr,v,art,on):
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    slotY=H*.44 if v!='C' else H*.47
    dh={'A':H*.50,'B':H*.48,'C':H*.42}[v]; dw=dh*(2.05 if v=='C' else 1.76)
    mw=H*.50*1.76*.40 if v!='C' else dw*.36; mh=mw*st['h']/st['w']; cx=W/2
    top=slotY+mh*.10-mh
    cr.save(); cr.rectangle(0,0,W,slotY); cr.clip(); anim.draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False); cr.restore()
    variant(cr,v,slotY,on)
    sw,sh=mw*1.10,H*.02; rr(cr,cx-sw/2,slotY-sh*.15,cx+sw/2,slotY+sh*.5,sh*.3); cr.set_source_rgb(.02,.02,.03); cr.fill()
    cr.select_font_face("DejaVu Sans",cairo.FONT_SLANT_NORMAL,cairo.FONT_WEIGHT_BOLD); cr.set_font_size(26); cr.set_source_rgb(1,1,1); cr.move_to(16,36)
    cr.show_text({'A':'A  Rounded & clean','B':'B  Solid with depth','C':'C  Slim'}[v])
art=standin(); sheet=cairo.ImageSurface(cairo.FORMAT_RGB24,W*3,H); sc=cairo.Context(sheet)
for i,v in enumerate('ABC'):
    s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s); draw(c,v,art,1.0); sc.set_source_surface(s,i*W,0); sc.paint()
sheet.write_to_png('/tmp/preview/gba_options.png'); print('ok')
