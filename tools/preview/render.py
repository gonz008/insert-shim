"""Preview of InsertView: a straight port of its timing and geometry to cairo."""
import math, subprocess, sys, os
import cairocffi as cairo

W, H = 620, 540          # Retroid Classic is ~1240x1080; half size
FPS = 30
T_LAND, T_HOLD, T_INSERT, T_FADE, T_END = 380, 900, 1250, 1450, 1750

def argb(c):
    return ((c >> 16) & 255) / 255, ((c >> 8) & 255) / 255, (c & 255) / 255, ((c >> 24) & 255) / 255

STYLES = {
    "nes": dict(media="cart", body=0xFF8E8E92, accent=0xFF5E5E64, label=0xFFEDE6D6, w=120, h=136, corner=0.04,
                lab=(0.12, 0.16, 0.88, 0.74), ridges=6, roundTop=False, pixel=False),
    "snes": dict(media="cart", body=0xFFB9B9C1, accent=0xFF8A8A94, label=0xFFEDE6D6, w=140, h=104, corner=0.06,
                 lab=(0.13, 0.09, 0.87, 0.58), ridges=0, roundTop=True, pixel=False,
                 ctop=0xFFD3D3D9, cbot=0xFF9C9CA4, cacc=0xFF7C6CB4, buttons=2, grips=True, well=True),
    "psx": dict(media="disc", body=0xFF141416, accent=0xFF2A2A30, label=0xFFF4F4F4, w=120, h=120),
}

def clamp01(x): return max(0.0, min(1.0, x))
def ease_out_back(x):
    c1 = 1.70158; c3 = c1 + 1; p = x - 1
    return 1 + c3 * p ** 3 + c1 * p ** 2
def lerp(a, b, t): return a + (b - a) * t

def rrect(cr, x0, y0, x1, y1, rtl, rtr, rbr, rbl):
    cr.new_path()
    cr.move_to(x0 + rtl, y0)
    cr.line_to(x1 - rtr, y0); cr.arc(x1 - rtr, y0 + rtr, rtr, -math.pi / 2, 0)
    cr.line_to(x1, y1 - rbr); cr.arc(x1 - rbr, y1 - rbr, rbr, 0, math.pi / 2)
    cr.line_to(x0 + rbl, y1); cr.arc(x0 + rbl, y1 - rbl, rbl, math.pi / 2, math.pi)
    cr.line_to(x0, y0 + rtl); cr.arc(x0 + rtl, y0 + rtl, rtl, math.pi, 1.5 * math.pi)
    cr.close_path()

def text_block(cr, title, x0, y0, x1, y1, color, size):
    cr.select_font_face("DejaVu Sans", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
    cr.set_font_size(size)
    words, lines, cur = title.split(), [], ""
    maxw = (x1 - x0) * 0.84
    for wd in words:
        t = (cur + " " + wd).strip()
        if cr.text_extents(t)[4] > maxw and cur:
            lines.append(cur); cur = wd
        else:
            cur = t
    if cur: lines.append(cur)
    lines = lines[:3]
    lh = size * 1.2
    ty = (y0 + y1) / 2 - lh * len(lines) / 2 + size * 0.9
    cr.set_source_rgba(*argb(color))
    for i, ln in enumerate(lines):
        e = cr.text_extents(ln)
        cr.move_to((x0 + x1) / 2 - e[4] / 2, ty + i * lh)
        cr.show_text(ln)

def draw_cart(cr, st, x0, y0, x1, y1, title, art=None, logo=None):
    w, h = x1 - x0, y1 - y0
    corner = st["corner"] * min(w, h) * 2
    top = min(w, h) * 0.22 if st["roundTop"] else corner
    # shadow
    rrect(cr, x0 + w * .03, y0 + h * .03, x1 + w * .03, y1 + h * .03, corner, corner, corner, corner)
    cr.set_source_rgba(0, 0, 0, 0x55 / 255); cr.fill()
    rrect(cr, x0, y0, x1, y1, top, top, corner, corner)
    cr.set_source_rgba(*argb(st["body"])); cr.fill_preserve()
    g = cairo.LinearGradient(x0, 0, x1, 0)
    g.add_color_stop_rgba(0, 1, 1, 1, 0x30 / 255); g.add_color_stop_rgba(.5, 1, 1, 1, 0); g.add_color_stop_rgba(1, 0, 0, 0, 0x28 / 255)
    cr.set_source(g); cr.fill_preserve()
    cr.set_source_rgba(*argb(st["accent"])); cr.set_line_width(max(2, w * .015)); cr.stroke()
    l, t, r, b = st["lab"]
    if st["ridges"]:
        ya = y0 + h * (b + .06); yb = y1 - h * .06; gap = (yb - ya) / (st["ridges"] + 1)
        cr.set_line_width(max(2, h * .012)); cr.set_source_rgba(*argb(st["accent"]))
        for i in range(1, st["ridges"] + 1):
            cr.move_to(x0 + w * .18, ya + gap * i); cr.line_to(x1 - w * .18, ya + gap * i); cr.stroke()
    if st.get("grips"):
        cr.set_source_rgba(*argb(st["accent"])); cr.set_line_width(max(2, w * .012))
        gy0 = y0 + h * (b + .08); gy1 = y1 - h * .08
        for i in range(4):
            for gx in (x0 + w * (.05 + i * .025), x1 - w * (.05 + i * .025)):
                cr.move_to(gx, gy0); cr.line_to(gx, gy1); cr.stroke()
    lx0, ly0, lx1, ly1 = x0 + w * l, y0 + h * t, x0 + w * r, y0 + h * b
    if st.get("well"):
        ins = min(w, h) * .035; wr = min(w, h) * .05
        rrect(cr, lx0 - ins, ly0 - ins, lx1 + ins, ly1 + ins, wr, wr, wr, wr)
        cr.set_source_rgba(*argb(st["accent"])); cr.fill()
    lr = min(w, h) * .03
    rrect(cr, lx0, ly0, lx1, ly1, lr, lr, lr, lr)
    cr.set_source_rgba(*argb(st["label"])); cr.fill()
    if art is not None:
        cr.save(); rrect(cr, lx0, ly0, lx1, ly1, lr, lr, lr, lr); cr.clip()
        aw, ah = art.get_width(), art.get_height(); sc = max((lx1-lx0)/aw, (ly1-ly0)/ah)
        cr.translate((lx0+lx1)/2, (ly0+ly1)/2); cr.scale(sc, sc); cr.set_source_surface(art, -aw/2, -ah/2); cr.paint()
        cr.restore()
        if logo is not None:
            cr.save(); rrect(cr, lx0, ly0, lx1, ly1, lr, lr, lr, lr); cr.clip()
            mw_, mh_ = (lx1-lx0)*.82, (ly1-ly0)*.62
            lw_, lh_ = logo.get_width(), logo.get_height(); sc = min(mw_/lw_, mh_/lh_)
            cxl, cyl = (lx0+lx1)/2, (ly0+ly1)/2
            g = cairo.RadialGradient(cxl, cyl, 0, cxl, cyl, max(lw_*sc, lh_*sc)*.7); g.add_color_stop_rgba(0,0,0,0,.53); g.add_color_stop_rgba(1,0,0,0,0)
            cr.rectangle(lx0, ly0, lx1-lx0, ly1-ly0); cr.set_source(g); cr.fill()
            cr.translate(cxl, cyl); cr.scale(sc, sc); cr.set_source_surface(logo, -lw_/2, -lh_/2); cr.paint()
            cr.restore()
    else:
        size = max(10, min((ly1 - ly0) * .20, (lx1 - lx0) * .13))
        text_block(cr, title, lx0, ly0, lx1, ly1, 0xFF1A1A1E, size)

def draw_disc(cr, st, cx, cy, R, spin, title):
    cr.arc(cx + R * .05, cy + R * .06, R, 0, 2 * math.pi); cr.set_source_rgba(0, 0, 0, 0x55 / 255); cr.fill()
    cr.arc(cx, cy, R, 0, 2 * math.pi); cr.set_source_rgba(*argb(st["body"])); cr.fill()
    cr.save(); cr.translate(cx, cy); cr.rotate(math.radians(spin)); cr.translate(-cx, -cy)
    lr = R * .94
    cr.save()
    cr.set_fill_rule(cairo.FILL_RULE_EVEN_ODD)
    cr.arc(cx, cy, lr, 0, 2 * math.pi); cr.new_sub_path(); cr.arc(cx, cy, R * .30, 0, 2 * math.pi)
    cr.clip()
    cr.rectangle(cx - lr, cy - lr, 2 * lr, 2 * lr); cr.set_source_rgba(*argb(st["label"])); cr.fill()
    text_block(cr, title, cx - lr * .8, cy - lr * .95, cx + lr * .8, cy - R * .34, 0xFF1A1A1E, max(10, (lr * .61) * .2))
    cr.restore()
    # sheen approximation (cairo has no sweep gradient): faint coloured wedges
    cols = [(0.33, 0.88, 1.0), (1.0, 0.4, 0.8), (1.0, 0.88, 0.4)]
    for i, c in enumerate(cols):
        a0 = i * 2 * math.pi / 3
        cr.move_to(cx, cy); cr.arc(cx, cy, R, a0, a0 + 0.7); cr.close_path()
        cr.set_source_rgba(*c, 0.13); cr.fill()
    cr.restore()
    cr.arc(cx, cy, R * .30, 0, 2 * math.pi); cr.set_source_rgba(*argb(0x66BFC3CC)); cr.fill()
    cr.arc(cx, cy, R * .11, 0, 2 * math.pi); cr.set_source_rgba(*argb(0xFF0C0C10)); cr.fill()

def frame(cr, key, title, t, art=None, logo=None):
    st = STYLES[key]
    g = cairo.LinearGradient(0, 0, 0, H); g.add_color_stop_rgb(0, *argb(0xFF1C1E2C)[:3]); g.add_color_stop_rgb(1, *argb(0xFF09090D)[:3])
    cr.set_source(g); cr.paint()
    rg = cairo.RadialGradient(W / 2, H * .72, 0, W / 2, H * .72, W * .45)
    rg.add_color_stop_rgba(0, 0x2F / 255, 0x5B / 255, 1, 0x33 / 255); rg.add_color_stop_rgba(1, 0x2F / 255, 0x5B / 255, 1, 0)
    cr.set_source(rg); cr.paint()

    unit = (H * .46) / max(st["h"], st["w"] * .75)
    mw, mh = st["w"] * unit, st["h"] * unit
    slotY = H * .70; cx = W / 2
    rest = slotY + mh * .10 - mh; inn = slotY - mh * .14
    if t < T_LAND: top = lerp(-mh - 20, rest, ease_out_back(clamp01(t / T_LAND)))
    elif t < T_HOLD: top = rest + math.sin((t - T_LAND) / 140) * mh * .008
    elif t < T_INSERT: top = lerp(rest, inn, clamp01((t - T_HOLD) / (T_INSERT - T_HOLD)) ** 3)
    else: top = inn
    shake = 0
    if T_INSERT <= t < T_INSERT + 200:
        shake = math.sin((t - T_INSERT) / 9) * H * .006 * (1 - (t - T_INSERT) / 200)
    cr.save(); cr.translate(0, shake)
    cr.save(); cr.rectangle(0, 0, W, slotY); cr.clip()
    if st["media"] == "disc": draw_disc(cr, st, cx, top + mh / 2, mh / 2, 0.0012 * max(0, t - T_HOLD) ** 2, title)
    else: draw_cart(cr, st, cx - mw / 2, top, cx + mw / 2, top + mh, title, art, logo)
    cr.restore()
    # console
    left, right, r = W * .10, W * .90, H * .03
    rrect(cr, left, slotY, right, H * 1.05, r, r, r, r)
    ctop, cbot = st.get("ctop", 0xFF3A3B44), st.get("cbot", 0xFF1A1B20)
    cg = cairo.LinearGradient(0, slotY, 0, H); cg.add_color_stop_rgb(0, *argb(ctop)[:3]); cg.add_color_stop_rgb(1, *argb(cbot)[:3])
    cr.set_source(cg); cr.fill()
    def dk(c, k): r_,g_,b_,_ = argb(c); return (r_*(1-k), g_*(1-k), b_*(1-k))
    dw, dh = mw * 1.45, H * .07
    rrect(cr, W/2 - dw/2, slotY + H*.006, W/2 + dw/2, slotY + dh, dh*.3, dh*.3, dh*.3, dh*.3); cr.set_source_rgb(*dk(ctop,.12)); cr.fill()
    cr.rectangle(left + r, slotY + H*.135, right-left-2*r, max(2, H*.004)); cr.set_source_rgb(*dk(cbot,.25)); cr.fill()
    for i in range(st.get("buttons", 0)):
        bw, bh = W*.075, H*.026; bx = left + W*.07 + i*(bw + W*.035); by = slotY + H*.07; e = H*.006
        rrect(cr, bx-e, by-e, bx+bw+e, by+bh+e, bh, bh, bh, bh); cr.set_source_rgb(*dk(ctop,.30)); cr.fill()
        rrect(cr, bx, by, bx+bw, by+bh, bh/2, bh/2, bh/2, bh/2); cr.set_source_rgba(*argb(st["cacc"])); cr.fill()
        cr.rectangle(bx+bw*.15, by+bh*.2, bw*.7, bh*.15); cr.set_source_rgba(1,1,1,.2); cr.fill()
    cr.rectangle(left + r, slotY, right - left - 2 * r, max(2, H * .004)); cr.set_source_rgba(1, 1, 1, .25); cr.fill()
    sw, sh = mw * 1.10, H * .022
    rrect(cr, W / 2 - sw / 2, slotY - sh * .15, W / 2 + sw / 2, slotY + sh, sh * .4, sh * .4, sh * .4, sh * .4)
    cr.set_source_rgba(*argb(0xFF050507)); cr.fill()
    led = 0 if t < T_INSERT else clamp01((t - T_INSERT) / 160)
    lx, ly, lr = right - W * .07, slotY + H * .08, H * .012
    if led > 0:
        gg = cairo.RadialGradient(lx, ly, 0, lx, ly, lr * 6); gg.add_color_stop_rgba(0, 1, 60 / 255, 48 / 255, 120 / 255 * led); gg.add_color_stop_rgba(1, 1, 60 / 255, 48 / 255, 0)
        cr.arc(lx, ly, lr * 6, 0, 2 * math.pi); cr.set_source(gg); cr.fill()
    off, on = argb(0xFF3A1212), argb(0xFFFF3B30)
    cr.arc(lx, ly, lr, 0, 2 * math.pi); cr.set_source_rgb(*[off[i] + (on[i] - off[i]) * led for i in range(3)]); cr.fill()
    cr.restore()
    ca = clamp01(t / 300) if t < T_HOLD else 1 - clamp01((t - T_HOLD) / 300)
    if ca > 0:
        cr.select_font_face("DejaVu Sans"); cr.set_font_size(H * .045)
        e = cr.text_extents(title); cr.move_to(cx - e[4] / 2, H * .10)
        cr.set_source_rgba(1, 1, 1, ca * 220 / 255); cr.show_text(title)
    if t > T_FADE:
        cr.set_source_rgba(0, 0, 0, clamp01((t - T_FADE) / (T_END - T_FADE))); cr.paint()

def standin_art():
    a = cairo.ImageSurface(cairo.FORMAT_ARGB32, 960, 310); c = cairo.Context(a)
    g = cairo.LinearGradient(0,0,0,310); g.add_color_stop_rgb(0,.10,.22,.55); g.add_color_stop_rgb(.6,.45,.30,.65); g.add_color_stop_rgb(1,.95,.55,.35); c.set_source(g); c.paint()
    c.set_source_rgb(.12,.10,.22)
    c.move_to(0,310); 
    for x in range(0,961,60): c.line_to(x, 230 - 60*abs(math.sin(x/170.0)))
    c.line_to(960,310); c.close_path(); c.fill()
    c.arc(720,110,46,0,2*math.pi); c.set_source_rgba(1,.95,.8,.9); c.fill()
    l = cairo.ImageSurface(cairo.FORMAT_ARGB32, 600, 160); c = cairo.Context(l)
    c.select_font_face("DejaVu Sans", cairo.FONT_SLANT_ITALIC, cairo.FONT_WEIGHT_BOLD); c.set_font_size(86)
    e = c.text_extents("SKY QUEST"); c.move_to(300-e[4]/2, 112)
    c.text_path("SKY QUEST"); c.set_source_rgb(1,.85,.25); c.fill_preserve(); c.set_line_width(5); c.set_source_rgb(.45,.12,.08); c.stroke()
    return a, l

out = sys.argv[1]
os.makedirs("/tmp/preview/frames", exist_ok=True)
ART, LOGO = standin_art()
clips = [("snes", "Sky Quest", ART, LOGO), ("snes", "Sample SNES Game", None, None)]
n = 0
surf = cairo.ImageSurface(cairo.FORMAT_RGB24, W, H)
for key, title, art, logo in clips:
    for f in range(int((T_END + 350) / 1000 * FPS)):
        t = f * 1000 / FPS
        cr = cairo.Context(surf)
        if t <= T_END: frame(cr, key, title, t, art, logo)
        else: cr.set_source_rgb(0, 0, 0); cr.paint()
        surf.write_to_png(f"/tmp/preview/frames/{n:04d}.png"); n += 1
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", "/tmp/preview/frames/%04d.png",
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p", out], check=True)
print("frames", n)
