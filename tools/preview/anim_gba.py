"""Film the GBA insert exactly as the app times it (InsertView, kind BACK), with the app's tick and clunk."""
import math, sys, os, subprocess, numpy as np, cairocffi as cairo
sys.path.insert(0, '/tmp/preview')
import gba_back13 as gb
from styles2 import W, H, rgb, rr
import gba_back3 as g3

S = 2                                   # render at 1040 x 900 (the Retroid is 1240 x 1080, same shape)
FPS = 30
T_LAND, T_HOLD = 380, 900
T_INSERT = T_HOLD + 380
T_FADE0, T_FADE1, T_END = 2700, 3020, 3300   # the overlay fades into the game (black here)
OUT = '/tmp/preview/anim_frames'

def ease_out_back(x):
    c1 = 1.70158; c3 = c1 + 1; p = x - 1
    return 1 + c3 * p ** 3 + c1 * p ** 2

def clamp01(x): return max(0.0, min(1.0, x))

def background(cr):
    g = cairo.LinearGradient(0, 0, 0, H); g.add_color_stop_rgb(0, *rgb(0xFF1C1E2C)); g.add_color_stop_rgb(1, *rgb(0xFF09090D)); cr.set_source(g); cr.paint()
    g = cairo.RadialGradient(W / 2, H * .72, 0, W / 2, H * .72, W * .45); g.add_color_stop_rgba(0, .184, .357, 1, .2); g.add_color_stop_rgba(1, .184, .357, 1, 0); cr.set_source(g); cr.paint()

def main():
    os.makedirs(OUT, exist_ok=True)
    for f in os.listdir(OUT): os.remove(os.path.join(OUT, f))
    art = gb.hero_plain()
    u = min(W * .92 / gb.BW, H * .0043); cx = W / 2; y0 = H * gb.TOP_Y
    # the body is static: draw it once on a transparent layer
    body = cairo.ImageSurface(cairo.FORMAT_ARGB32, W * S, H * S); bc = cairo.Context(body); bc.scale(S, S)
    ys = gb.body(bc, cx, y0, u)
    cw = gb.CART_W * u; mh = cw * gb.st['h'] / gb.st['w']
    rest = ys + 3 * u - mh; final = ys - gb.STICK_OUT * u
    n = int(T_END / 1000 * FPS)
    for i in range(n + 1):
        t = i * 1000 / FPS
        if t < T_LAND: top = (-mh - 10) + (rest - (-mh - 10)) * ease_out_back(clamp01(t / T_LAND))
        elif t < T_HOLD: top = rest + math.sin((t - T_LAND) / 140) * mh * .008
        else: top = rest
        p = 0 if t < T_HOLD else clamp01((t - T_HOLD) / (T_INSERT - T_HOLD))
        tp = top + (final - top) * p ** 3 if t >= T_HOLD else top
        shake = 0
        if T_INSERT <= t < T_INSERT + 200:
            k = 1 - (t - T_INSERT) / 200; shake = math.sin((t - T_INSERT) / 9) * H * .006 * k
        glint = (t - T_INSERT) / 450 if T_INSERT <= t < T_INSERT + 450 else -1
        s = cairo.ImageSurface(cairo.FORMAT_RGB24, W * S, H * S); cr = cairo.Context(s); cr.scale(S, S)
        background(cr)
        cr.save(); cr.translate(0, shake)
        cr.save(); cr.identity_matrix(); cr.translate(0, shake * S); cr.set_source_surface(body, 0, 0); cr.paint(); cr.restore()
        near = clamp01((tp + mh - (ys - 12 * u)) / (12 * u)); sa = near * (.65 + .35 * p)
        if sa > .01:
            rx = cw / 2 + 2 * u; ry = 5 * u
            cr.save(); cr.translate(cx + u, y0 + .8 * u); cr.scale(rx / ry, 1)
            g = cairo.RadialGradient(0, 0, 0, 0, 0, ry); g.add_color_stop_rgba(0, 0, 0, 0, .55 * sa); g.add_color_stop_rgba(.65, 0, 0, 0, .40 * sa); g.add_color_stop_rgba(1, 0, 0, 0, 0)
            cr.arc(0, 0, ry, 0, 2 * math.pi); cr.set_source(g); cr.fill(); cr.restore()
        gb.cart(cr, cx, ys, u, tp, art, glint)
        cr.restore()
        if t > T_FADE0:
            cr.set_source_rgba(0, 0, 0, clamp01((t - T_FADE0) / (T_FADE1 - T_FADE0))); cr.paint()
        s.write_to_png(f'{OUT}/f{i:04d}.png')
    # the app's sounds: tick when the cart lands, clunk when it goes in
    rate = 22050; total = np.zeros(int(rate * (T_END / 1000 + .3)), np.float32)
    rnd = np.random.default_rng(7)
    tt = np.arange(int(rate * .030)) / rate
    tick = (0.55 * np.sin(2 * np.pi * 1900 * tt) + 0.35 * rnd.uniform(-1, 1, tt.size)) * np.exp(-tt / .006) * .45
    tt = np.arange(int(rate * .220)) / rate
    freq = 60 + 90 * np.exp(-tt / .03); phase = np.cumsum(2 * np.pi * freq / rate)
    rnd = np.random.default_rng(11)
    clunk = .9 * np.sin(phase) * np.exp(-tt / .05) + .5 * rnd.uniform(-1, 1, tt.size) * np.exp(-tt / .003)
    tl = tt - .075; clunk += np.where(tl > 0, rnd.uniform(-1, 1, tt.size) * .35 * np.exp(-np.maximum(tl, 0) / .004), 0)
    clunk = np.clip(clunk, -1, 1) * .8
    for snd, at in ((tick, T_LAND), (clunk, T_INSERT)):
        a = int(rate * at / 1000); total[a:a + snd.size] += snd
    pcm = (np.clip(total, -1, 1) * 32767).astype('<i2')
    import wave
    with wave.open('/tmp/preview/anim_sound.wav', 'wb') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(rate); w.writeframes(pcm.tobytes())
    out = '/home/claude/apk/GBA insert animation.mp4'
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-framerate', str(FPS), '-i', f'{OUT}/f%04d.png',
                    '-i', '/tmp/preview/anim_sound.wav', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '18',
                    '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '128k', '-shortest', out], check=True)
    print('frames', n + 1, out)

if __name__ == '__main__':
    main()
