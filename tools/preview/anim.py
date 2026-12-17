import math, sys, os, subprocess, cairocffi as cairo
sys.path.insert(0,'/tmp/preview')
from styles2 import *
def clamp01(x): return max(0.0,min(1.0,x))
def ease_out_back(x):
    c1=1.70158; c3=c1+1; p=x-1; return 1+c3*p**3+c1*p**2
def ease_in_out(x): return x*x*(3-2*x)
def lerp(a,b,t): return a+(b-a)*t

def kind(st):
    if st['layout'] in (PORTRAIT,LANDSCAPE): return 'flip'
    if st['layout']==DISC: return 'lid'
    return 'top'

def timeline(st):
    k=kind(st); T={'land':380}
    T['hold']=1000 if k=='flip' else 900
    T['flipEnd']=T['hold']+280 if k=='flip' else T['hold']
    dur={'flip':330,'top':350,'front':480,'lid':520}[k]
    T['insert']=T['flipEnd']+dur
    T['fade']=T['insert']+200; T['end']=T['insert']+500
    return T

def cart_shape(cr,st,x0,y0,x1,y1,w,h,corner):
    if st['notch']:
        cut=min(w,h)*.16; cr.new_path(); cr.move_to(x0+corner,y0); cr.line_to(x1-cut,y0); cr.line_to(x1,y0+cut); cr.line_to(x1,y1-corner); cr.line_to(x1-corner,y1); cr.line_to(x0+corner,y1); cr.line_to(x0,y1-corner); cr.line_to(x0,y0+corner); cr.close_path()
    else:
        tr=min(w,h)*.22 if st['roundTop'] else corner; rr(cr,x0,y0,x1,y1,tr,tr,corner,corner)

def draw_cart_face(cr,st,x0,y0,x1,y1,art,back):
    w,h=x1-x0,y1-y0; corner=st['corner']*min(w,h)*2
    cart_shape(cr,st,x0,y0,x1,y1,w,h,corner)
    cr.set_source_rgba(*argb(st['body'])); cr.fill_preserve()
    g=cairo.LinearGradient(x0,0,x1,0); g.add_color_stop_rgba(0,1,1,1,.19); g.add_color_stop_rgba(.5,1,1,1,0); g.add_color_stop_rgba(1,0,0,0,.16); cr.set_source(g); cr.fill_preserve()
    cr.set_source_rgba(*argb(st['acc'])); cr.set_line_width(max(2,w*.015)); cr.stroke()
    if back:
        # back of the cart: a recessed panel, a screw, grip lines
        rr(cr,x0+w*.16,y0+h*.14,x1-w*.16,y1-h*.30,min(w,h)*.03); cr.set_source_rgb(*dk(st['body'],.12)); cr.fill()
        cr.arc((x0+x1)/2,y0+h*.78,min(w,h)*.035,0,2*math.pi); cr.set_source_rgb(*dk(st['body'],.35)); cr.fill()
        cr.set_source_rgba(*argb(st['acc'])); cr.set_line_width(max(1.5,h*.008))
        for i in range(3): yy=y1-h*(.10+i*.035); cr.move_to(x0+w*.30,yy); cr.line_to(x1-w*.30,yy); cr.stroke()
        return
    l,t,r,b=st['lab']
    if st['ridges']:
        ya=y0+h*(b+.06); yb=y1-h*.06; gap=(yb-ya)/(st['ridges']+1); cr.set_line_width(max(2,h*.012))
        for i in range(1,st['ridges']+1): cr.move_to(x0+w*.18,ya+gap*i); cr.line_to(x1-w*.18,ya+gap*i); cr.stroke()
    if st['grips']:
        cr.set_line_width(max(2,w*.012)); gy0=y0+h*(b+.08); gy1=y1-h*.08
        for i in range(4):
            for gx in (x0+w*(.05+i*.025),x1-w*(.05+i*.025)): cr.move_to(gx,gy0); cr.line_to(gx,gy1); cr.stroke()
    lx0,ly0,lx1,ly1=x0+w*l,y0+h*t,x0+w*r,y0+h*b
    if st['well']:
        ins=min(w,h)*.035; wr=min(w,h)*.05; rr(cr,lx0-ins,ly0-ins,lx1+ins,ly1+ins,wr); cr.set_source_rgba(*argb(st['acc'])); cr.fill()
    lr=0.01 if st['pixel'] else min(w,h)*.03
    cr.save(); rr(cr,lx0,ly0,lx1,ly1,lr); cr.clip()
    aw,ah=art.get_width(),art.get_height(); sc=max((lx1-lx0)/aw,(ly1-ly0)/ah); cr.translate((lx0+lx1)/2,(ly0+ly1)/2); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()

def draw_disc_at(cr,st,cx,cy,R,sx,sy,spin,art):
    cr.save(); cr.translate(cx,cy); cr.scale(sx,sy); cr.rotate(math.radians(spin))
    cr.arc(0,0,R,0,2*math.pi); cr.set_source_rgba(*argb(st['body'])); cr.fill()
    cr.save(); cr.set_fill_rule(cairo.FILL_RULE_EVEN_ODD); cr.arc(0,0,R*.94,0,2*math.pi); cr.new_sub_path(); cr.arc(0,0,R*.30,0,2*math.pi); cr.clip()
    aw,ah=art.get_width(),art.get_height(); sc=max(2*R/aw,2*R/ah); cr.scale(sc,sc); cr.set_source_surface(art,-aw/2,-ah/2); cr.paint(); cr.restore()
    cr.arc(0,0,R*.30,0,2*math.pi); cr.set_source_rgba(*argb(0x66BFC3CC)); cr.fill(); cr.arc(0,0,R*.11,0,2*math.pi); cr.set_source_rgb(.05,.05,.06); cr.fill()
    cr.restore()

def frame(cr,st,art,t,key=None):
    T=timeline(st); k=kind(st)
    g=cairo.LinearGradient(0,0,0,H); g.add_color_stop_rgb(0,*rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1,*rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    hh=k=='flip'; slotY=H*(.50 if hh else .70)
    unit=(H*(.40 if hh else .46))/max(st['h'],st['w']*.75); mw,mh=st['w']*unit,st['h']*unit; cx=W/2
    restTop=slotY+mh*.10-mh
    if k=='front': restTop=slotY-mh-H*.02   # held just above the console
    if k=='lid': restTop=slotY-mh*0.95
    if t<T['land']: top=lerp(-mh-20,restTop,ease_out_back(clamp01(t/T['land'])))
    elif t<T['hold']: top=restTop+math.sin((t-T['land'])/140)*mh*.008
    else: top=restTop
    on=0 if t<T['insert'] else clamp01((t-T['insert'])/160)
    shake=0
    if T['insert']<=t<T['insert']+200: shake=math.sin((t-T['insert'])/9)*H*.006*(1-(t-T['insert'])/200)
    cr.save(); cr.translate(0,shake)
    p_ins=clamp01((t-T['flipEnd'])/(T['insert']-T['flipEnd'])) if t>=T['flipEnd'] else 0
    if k in ('top','flip'):
        flipx=1.0; back=False
        if k=='flip' and t>=T['hold']:
            pf=clamp01((t-T['hold'])/(T['flipEnd']-T['hold'])); flipx=math.cos(math.pi*ease_in_out(pf)); back=flipx<0
        inTop=slotY-mh*.14
        tp=lerp(top,inTop,p_ins**3) if t>=T['flipEnd'] else top
        cr.save(); cr.rectangle(0,0,W,slotY); cr.clip()
        cr.save(); cr.translate(cx,0); cr.scale(abs(flipx) if abs(flipx)>0.02 else 0.02,1); cr.translate(-cx,0)
        if back:  # mirror so the notch swaps sides
            cr.translate(cx,0); cr.scale(-1,1); cr.translate(-cx,0)
        draw_cart_face(cr,st,cx-mw/2,tp,cx+mw/2,tp+mh,art,back)
        cr.restore(); cr.restore()
        if hh:
            import hand2; hand2.handheld2(cr,st,key,slotY,mw,on)
        else:
            console(cr,st,slotY,mw,on)
            sw,sh=mw*1.10,H*.022; rr(cr,W/2-sw/2,slotY-sh*.15,W/2+sw/2,slotY+sh,sh*.4); cr.set_source_rgb(.02,.02,.03); cr.fill()
    elif k=='front':
        console_front(cr,st,slotY,mw,on,t,T)
        # slides back into the front door: moves down to it while shrinking, then disappears inside
        e=ease_in_out(p_ins); s=lerp(1,.34,e)
        doorY=slotY+H*.085
        ccy=lerp(top+mh/2,doorY,e)
        cr.save()
        if p_ins>.55: rr(cr,*door_rect(slotY,mw),H*.006); cr.clip()
        a=1 if p_ins<.7 else 1-(p_ins-.7)/.3
        cr.push_group(); cr.translate(cx,ccy); cr.scale(s,s); cr.translate(-cx,-(top+mh/2))
        draw_cart_face(cr,st,cx-mw/2,top,cx+mw/2,top+mh,art,False)
        cr.pop_group_to_source(); cr.paint_with_alpha(max(0,a)); cr.restore()
    elif k=='lid':
        console(cr,st,slotY,mw,on)
        R=mh/2; e=ease_in_out(p_ins)
        lidCY=slotY+H*.075*.55; lw=mw*1.25
        ccy=lerp(top+R,lidCY,e); sx=lerp(1,(lw*.80)/(2*R),e); sy=lerp(1,(H*.075*.80)/(2*R),e)
        spin=0.0012*max(0,t-T['hold'])**2
        draw_disc_at(cr,st,cx,ccy,R,sx,sy,spin,art)
        if p_ins>.75 or t>=T['insert']:
            a=clamp01((p_ins-.75)/.25) if t<T['insert'] else 1
            cr.save(); cr.translate(cx,lidCY); cr.scale(lw/2,H*.075/2); cr.arc(0,0,1,0,2*math.pi); cr.restore()
            r_,g_,b_=dk(st['ctop'],.04); cr.set_source_rgba(r_,g_,b_,a); cr.fill()
    cr.restore()
    if t>T['fade']: cr.set_source_rgba(0,0,0,clamp01((t-T['fade'])/(T['end']-T['fade']))); cr.paint()

def door_rect(slotY,mw):
    dw=mw*.95; return (W/2-dw/2,slotY+H*.045,W/2+dw/2,slotY+H*.125)

def console_front(cr,st,slotY,mw,on,t,T):
    console(cr,st,slotY,mw,on)
    # cover the top deck (front-loader has no top slot) and add the front door
    left,right=W*.10,W*.90
    x0,y0,x1,y1=door_rect(slotY,mw)
    rr(cr,x0-H*.008,y0-H*.008,x1+H*.008,y1+H*.008,H*.01); cr.set_source_rgb(*dk(st['ctop'],.25)); cr.fill()
    rr(cr,x0,y0,x1,y1,H*.006); cr.set_source_rgb(.04,.04,.05); cr.fill()

if __name__=='__main__':
    art=standin(); keys=sys.argv[1].split(',')
    os.makedirs('/tmp/preview/af',exist_ok=True)
    for f in os.listdir('/tmp/preview/af'): os.remove('/tmp/preview/af/'+f)
    n=0
    for k in keys:
        st=S[k]; T=timeline(st)
        for i in range(int((T['end']+300)/1000*30)):
            t=i*1000/30; s=cairo.ImageSurface(cairo.FORMAT_RGB24,W,H); c=cairo.Context(s)
            frame(c,st,art,min(t,T['end']),k)
            c.select_font_face("DejaVu Sans"); c.set_font_size(18); c.set_source_rgb(.6,.6,.7); c.move_to(12,26); c.show_text(k)
            s.write_to_png('/tmp/preview/af/%04d.png'%n); n+=1
    subprocess.run(['ffmpeg','-y','-loglevel','error','-framerate','30','-i','/tmp/preview/af/%04d.png','-c:v','libx264','-preset','veryfast','-crf','20','-pix_fmt','yuv420p',sys.argv[2]],check=True)
    print('frames',n)
