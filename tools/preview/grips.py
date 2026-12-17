"""Four single-ledge style grip options for the GBA cart's top handle: the full cart, and the seated close-up."""
import math, sys, cairocffi as cairo
sys.path.insert(0, '/tmp/preview')
import gba_back13 as gb, anim
from styles2 import W, H, rgb, rr

st = gb.st

def grip(cr, cx, top, cw, ch, kind):
    hx0, hx1 = cx - cw / 2, cx + cw / 2
    lab_t = top + ch * st['lab'][1]
    if kind == 'A':          # a single straight ledge: the handle band stands a little proud of the label area
        y = top + ch * .135
        cr.rectangle(hx0 + cw * .03, top + ch * .02, cw * .94, y - top - ch * .02); cr.set_source_rgba(1, 1, 1, .08); cr.fill()
        cr.move_to(hx0 + cw * .04, y); cr.line_to(hx1 - cw * .04, y); cr.set_source_rgba(0, 0, 0, .38); cr.set_line_width(max(1, ch * .022)); cr.stroke()
        cr.move_to(hx0 + cw * .04, y - ch * .02); cr.line_to(hx1 - cw * .04, y - ch * .02); cr.set_source_rgba(1, 1, 1, .45); cr.set_line_width(max(1, ch * .014)); cr.stroke()
    elif kind == 'B':        # a single ledge that rises in a gentle arc in the middle: a finger rest
        y = top + ch * .145; rise = ch * .05
        for dy, col, lw in ((0, (0, 0, 0, .38), .022), (-ch * .02, (1, 1, 1, .45), .014)):
            cr.move_to(hx0 + cw * .04, y + dy); cr.curve_to(cx - cw * .2, y + dy, cx - cw * .15, y - rise + dy, cx, y - rise + dy)
            cr.curve_to(cx + cw * .15, y - rise + dy, cx + cw * .2, y + dy, hx1 - cw * .04, y + dy)
            cr.set_source_rgba(*col); cr.set_line_width(max(1, ch * lw)); cr.stroke()
    elif kind == 'C':        # a single raised bar with rounded ends across the handle
        y0, y1 = top + ch * .045, top + ch * .125; x0, x1 = cx - cw * .30, cx + cw * .30
        rr(cr, x0, y0 + ch * .012, x1, y1 + ch * .012, (y1 - y0) / 2); cr.set_source_rgba(0, 0, 0, .30); cr.fill()
        rr(cr, x0, y0, x1, y1, (y1 - y0) / 2)
        g = cairo.LinearGradient(0, y0, 0, y1); g.add_color_stop_rgb(0, *rgb(0xFFD6D6DC)); g.add_color_stop_rgb(1, *rgb(0xFF9E9EA8)); cr.set_source(g); cr.fill()
    elif kind == 'D':        # a single shallow scoop for a fingertip
        y0, y1 = top + ch * .035, top + ch * .155; x0, x1 = cx - cw * .22, cx + cw * .22
        cr.save(); cr.translate(cx, (y0 + y1) / 2); cr.scale((x1 - x0) / 2, (y1 - y0) / 2); cr.arc(0, 0, 1, 0, 2 * math.pi); cr.restore()
        g = cairo.LinearGradient(0, y0, 0, y1); g.add_color_stop_rgba(0, 0, 0, 0, .30); g.add_color_stop_rgba(.6, 0, 0, 0, .06); g.add_color_stop_rgba(1, 1, 1, 1, .10); cr.set_source(g); cr.fill()
        cr.save(); cr.translate(cx, (y0 + y1) / 2); cr.scale((x1 - x0) / 2, (y1 - y0) / 2); cr.arc(0, 0, 1, math.pi * .1, math.pi * .9); cr.restore()
        cr.set_source_rgba(1, 1, 1, .40); cr.set_line_width(max(1, ch * .012)); cr.stroke()

def cart(cr, cx, top, cw, ch, art, kind, clip_y=None):
    cr.save()
    if clip_y is not None: cr.rectangle(0, 0, 10000, clip_y); cr.clip()
    anim.draw_cart_face(cr, st, cx - cw / 2, top, cx + cw / 2, top + ch, art, False)
    l, t_, r_, b_ = st['lab']; ly0, ly1 = top + ch * t_, top + ch * b_
    cr.select_font_face("DejaVu Sans", cairo.FONT_SLANT_ITALIC, cairo.FONT_WEIGHT_BOLD); cr.set_font_size((ly1 - ly0) * .30)
    e = cr.text_extents("QUEST"); cr.move_to(cx - e[4] / 2, (ly0 + ly1) / 2 + e[3] * .36); cr.text_path("QUEST"); cr.set_source_rgb(1, .85, .25); cr.fill()
    grip(cr, cx, top, cw, ch, kind)
    cr.move_to(cx - cw / 2 + cw * .04, top + ch * .01); cr.line_to(cx + cw / 2 - cw * .04, top + ch * .01); cr.set_source_rgba(1, 1, 1, .30); cr.set_line_width(max(1, ch * .008)); cr.stroke()
    cr.restore()

if __name__ == '__main__':
    art = gb.hero_plain()
    CW, CH = 440, 520
    sheet = cairo.ImageSurface(cairo.FORMAT_RGB24, CW * 4, CH); sc = cairo.Context(sheet)
    sc.set_source_rgb(.07, .07, .10); sc.paint()
    # the seated state, from the real frame, once: then crop around the cart for each option
    u = min(W * .92 / gb.BW, H * .0043); cx = W / 2; y0 = H * gb.TOP_Y
    for i, kind in enumerate('ABCD'):
        ox = i * CW
        sc.save(); sc.translate(ox, 0); sc.rectangle(0, 0, CW, CH); sc.clip()
        g = cairo.LinearGradient(0, 0, 0, CH); g.add_color_stop_rgb(0, *rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1, *rgb(0xFF09090D)); sc.set_source(g); sc.paint()
        # full cart, large
        cw = 300; ch = cw * st['h'] / st['w']
        cart(sc, CW / 2, 40, cw, ch, art, kind)
        # seated close-up: render the on-screen frame at 3x and crop around the slot
        S = 2
        fs = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * S, H * S); fc = cairo.Context(fs); fc.scale(S, S)
        g2 = cairo.LinearGradient(0, 0, 0, H); g2.add_color_stop_rgb(0, *rgb(0xFF1C1E2C)); g2.add_color_stop_rgb(1, *rgb(0xFF09090D)); fc.set_source(g2); fc.paint()
        ys = gb.body(fc, cx, y0, u)
        cwu = gb.CART_W * u; chu = cwu * st['h'] / st['w']
        cart(fc, cx, ys - gb.STICK_OUT * u, cwu, chu, art, kind, clip_y=ys)
        crop_w, crop_h = 420, 150
        sx = (cx * S) - crop_w / 2; sy = (ys * S) - 75
        sc.set_source_surface(fs, CW / 2 - crop_w / 2 - sx, 300 - sy)
        sc.rectangle(CW / 2 - crop_w / 2, 300, crop_w, crop_h); sc.fill()
        sc.select_font_face("DejaVu Sans", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD); sc.set_font_size(28); sc.set_source_rgb(.92, .92, .96)
        e = sc.text_extents(kind); sc.move_to(CW / 2 - e[4] / 2, CH - 22); sc.show_text(kind)
        sc.restore()
    sheet.write_to_png('/tmp/preview/grip_options.png'); print('ok')
