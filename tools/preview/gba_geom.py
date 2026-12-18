"""GBA outline, built like a real part: a trapezoid top (flat across the middle, then 15-degree slopes), sides that
flare out slightly to their widest point two-thirds of the way down, and crisp squircle bottom corners (about 19%
of the height) into a bottom that is flat across 75% of the width. Units: body 250 x 143.
Produces the left half as a dense polyline (top centre -> bottom centre), plus the shoulder cap's seam and
outer edge, so the Android code can use exactly the same numbers."""
import math

BW, BH = 250.0, 143.0
FLAT = 0.50            # flat part of the top, fraction of the width
SLOPE = 15.0           # degrees
R_TOP, R_CORNER = 44.0, 18.0   # soft ease into the slope, soft turn into the side
SIDE_IN = 104.0                # side heading just under the shoulder: leaning out a little
WIDE_Y = BH * 2 / 3            # the widest point, two-thirds of the way down
CORNER = 0.19 * BH             # bottom corner height (about 27 units, ~105 px at the preview size)
FLAT_BOTTOM = 0.75             # the bottom is flat across the middle 75%
SQUIRCLE_K = 0.90              # corner handle length: 0.55 would be a circular arc, 0.9 a crisp squircle (n ~ 4)

def walk(L2, R1, step=0.9):
    """Turtle from the top centre, heading left (180 deg; y is down). Returns the points and the widest point's y.
    The side is one gentle arc R1 from SIDE_IN, through straight down (the widest point), on until the corner
    starts; the corner is a squircle-like cubic into the flat bottom."""
    pts = [(BW / 2, 0.0)]
    x, y, h = BW / 2, 0.0, 180.0
    def fwd(d):
        nonlocal x, y
        n = max(1, int(d / 3))
        for i in range(n):
            x += math.cos(math.radians(h)) * d / n; y += math.sin(math.radians(h)) * d / n; pts.append((x, y))
    def arc(r, to, stop_y=None):
        nonlocal x, y, h
        turn = to - h; n = max(2, int(abs(math.radians(turn)) * r / step))
        for i in range(n):
            dh = turn / n
            mid = h + dh / 2; ch = 2 * r * math.sin(math.radians(abs(dh)) / 2)
            nx, ny = x + math.cos(math.radians(mid)) * ch, y + math.sin(math.radians(mid)) * ch
            if stop_y is not None and ny >= stop_y:
                f = (stop_y - y) / (ny - y)
                x, y, h = x + (nx - x) * f, stop_y, h + dh * f
                pts.append((x, y)); return
            x, y, h = nx, ny, h + dh
            pts.append((x, y))
    flat_end = BW / 2 - BW * FLAT / 2                 # where the flat would meet the slope, unfilleted
    t1 = R_TOP * math.tan(math.radians(SLOPE / 2))
    fwd(BW / 2 - flat_end - t1)
    arc(R_TOP, 180 - SLOPE)
    fwd(L2)
    arc(R_CORNER, SIDE_IN)
    arc(R1, 90.0)
    wide_y, wide_x = y, x
    arc(R1, 60.0, stop_y=BH - CORNER)                 # the slight flare back in, down to where the corner starts
    # the corner: a cubic from the side (along its heading) to the flat bottom, handles at SQUIRCLE_K of its size
    p0 = (x, y); p3 = (wide_x + BW * (1 - FLAT_BOTTOM) / 2, BH)
    a, b = p3[0] - p0[0], p3[1] - p0[1]
    d = (math.cos(math.radians(h)), math.sin(math.radians(h)))
    p1 = (p0[0] + d[0] * SQUIRCLE_K * b / d[1], p0[1] + SQUIRCLE_K * b)
    p2 = (p3[0] - SQUIRCLE_K * a, p3[1])
    for i in range(1, 41):
        t = i / 40; mt = 1 - t
        pts.append((mt ** 3 * p0[0] + 3 * mt * mt * t * p1[0] + 3 * mt * t * t * p2[0] + t ** 3 * p3[0],
                    mt ** 3 * p0[1] + 3 * mt * mt * t * p1[1] + 3 * mt * t * t * p2[1] + t ** 3 * p3[1]))
    x, y = p3
    fwd_pts = max(1, int((BW / 2 - x) / 3))
    for i in range(1, fwd_pts + 1):
        pts.append((x + (BW / 2 - x) * i / fwd_pts, BH))
    return pts, wide_y, (a, b)

def solve():
    """Slope length so the widest point is at x=0, and the side's radius so it sits two-thirds down."""
    from scipy.optimize import least_squares
    def res(v):
        pts, wy, _ = walk(*v)
        return [min(p[0] for p in pts), (wy - WIDE_Y) / 2]
    r = least_squares(res, [40.0, 300.0], bounds=([5, 30], [120, 3000]), diff_step=1e-3)
    pts, wy, corner = walk(*r.x)
    minx = min(p[0] for p in pts); pts = [(px - minx, py) for px, py in pts]
    return pts, tuple(r.x) + corner, wy

def cap(pts, t_in=3.5, t_out=3.0, band=4.0, start_frac=0.06, end_y=25.0):
    """Shoulder cap from 35% along the slope (covering about 65% of it), round the corner and down the side to
    end_y. Its inner edge is the shell edge moved inward by t_in, its outer edge the shell edge moved outward
    by t_out, so the two are concentric, it sits on the shell and sticks out a little past the outline.
    Even along its length, tapering at both ends. Returns (inner, outer) on the top surface's edge."""
    s = [0.0]
    for a, b in zip(pts, pts[1:]): s.append(s[-1] + math.hypot(b[0] - a[0], b[1] - a[1]))
    def heading(i):
        a, b = pts[max(0, i - 1)], pts[min(len(pts) - 1, i + 1)]
        return math.degrees(math.atan2(b[1] - a[1], b[0] - a[0])) % 360
    slope_idx = [i for i in range(len(pts)) if abs(heading(i) - (180 - SLOPE)) < 0.5]
    i0, i1 = slope_idx[0], slope_idx[-1]
    start = s[i0] + (s[i1] - s[i0]) * start_frac
    sel = [i for i in range(len(pts)) if s[i] >= start and pts[i][1] <= end_y and pts[i][0] < BW / 2]
    inner, outer = [], []
    n = len(sel)
    for k, i in enumerate(sel):
        a, b = pts[max(0, i - 1)], pts[min(len(pts) - 1, i + 1)]
        tx, ty = b[0] - a[0], b[1] - a[1]; L = math.hypot(tx, ty) or 1
        nx, ny = -ty / L, tx / L                    # outward normal for this walk direction
        f = k / (n - 1)
        w = (0.45 + 0.55 * min(1, f / 0.10)) * (1 - 0.5 * max(0, (f - 0.85) / 0.15))
        px, py = pts[i][0], pts[i][1] - band
        inner.append((px - nx * t_in * w, py - ny * t_in * w)); outer.append((px + nx * t_out * w, py + ny * t_out * w))
    return inner, outer

def java(name, pts, per_line=8):
    flat = [v for p in pts for v in p]
    lines = []
    for i in range(0, len(flat), per_line * 2):
        lines.append('            ' + ', '.join('%.2ff' % v for v in flat[i:i + per_line * 2]))
    return '    private static final float[] %s = {\n%s\n    };' % (name, ',\n'.join(lines))

if __name__ == '__main__':
    import sys
    pts, params, wy = solve()
    seam, outer = cap(pts, band=0.0)   # InsertView lifts the cap onto the top surface itself (GBA_BAND)
    print('points', len(pts), 'L2 %.2f R1 %.1f corner %.1f x %.1f' % params, 'widest y %.1f' % wy)
    ys = [p[1] for p in pts]; print('bottom', round(max(ys), 2), 'min x', round(min(p[0] for p in pts), 3))
    flat = [p for p in pts if abs(p[1] - BH) < 0.01]; print('flat bottom from x', round(min(p[0] for p in flat), 2))
    print('cap points', len(seam), 'seam from', [round(v, 1) for v in seam[0]], 'to', [round(v, 1) for v in seam[-1]])
    if len(sys.argv) > 1:
        open(sys.argv[1], 'w').write('\n\n'.join([java('GBA_HALF', pts), java('GBA_SEAM', seam), java('GBA_OUTER', outer)]) + '\n')
