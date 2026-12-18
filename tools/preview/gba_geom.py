"""GBA outline, built like a real part: a trapezoid top (flat across the middle, then 15-degree slopes), sides that
bow out gradually to their widest point two-thirds of the way down, broad soft bottom corners (radius 20% of the
height) and a bottom that is flat only across the middle 57%. Units: body 250 x 143.
Produces the left half as a dense polyline (top centre -> bottom centre), plus the shoulder cap's seam and
outer edge, so the Android code can use exactly the same numbers."""
import math

BW, BH = 250.0, 143.0
FLAT = 0.50            # flat part of the top, fraction of the width
SLOPE = 15.0           # degrees
R_TOP, R_CORNER = 44.0, 18.0   # soft ease into the slope, soft turn into the side
R_BOTTOM = 0.20 * BH           # the bottom corner where it leaves the side; it widens into the flat bottom
SIDE_IN = 104.0                # side heading just under the shoulder: leaning out, so it bows out gradually
WIDE_Y = BH * 2 / 3            # the widest point, two-thirds of the way down
FLAT_BOTTOM = 0.57             # the bottom is flat only across the middle 57% (about the screen panel)

def walk(L2, R1, R3, th1, step=0.9):
    """Turtle from the top centre, heading left (180 deg; y is down). Returns the points, the end state and the
    widest point's y. Sides: R1 from SIDE_IN to straight down (the widest point); then the bottom corner, which
    leaves the side at R_BOTTOM and opens out to R3 as it eases into the flat bottom. (With the widest point
    two-thirds down and the bottom flat across only 57%, a single 20% radius can't reach; this is the broad,
    soft corner that does.)"""
    pts = [(BW / 2, 0.0)]
    x, y, h = BW / 2, 0.0, 180.0
    wide = [0.0]
    def fwd(d):
        nonlocal x, y
        n = max(1, int(d / 3))
        for i in range(n):
            x += math.cos(math.radians(h)) * d / n; y += math.sin(math.radians(h)) * d / n; pts.append((x, y))
    def arc(r, to):
        nonlocal x, y, h
        turn = to - h; n = max(2, int(abs(math.radians(turn)) * r / step))
        for i in range(n):
            dh = turn / n
            mid = h + dh / 2; ch = 2 * r * math.sin(math.radians(abs(dh)) / 2)
            x += math.cos(math.radians(mid)) * ch; y += math.sin(math.radians(mid)) * ch; h += dh
            pts.append((x, y))
    flat_end = BW / 2 - BW * FLAT / 2                 # where the flat would meet the slope, unfilleted
    t1 = R_TOP * math.tan(math.radians(SLOPE / 2))
    fwd(BW / 2 - flat_end - t1)
    arc(R_TOP, 180 - SLOPE)
    fwd(L2)
    arc(R_CORNER, SIDE_IN)
    arc(R1, 90.0)
    wide[0] = y
    arc(R_BOTTOM, th1)
    arc(R3, 0.0)
    return pts, (x, y, h), wide[0]

def solve():
    """Slope length so the widest point is at x=0; R1 so it sits two-thirds down; R3 so the bottom lands on y=BH;
    th1 so the flat bottom starts where it should."""
    from scipy.optimize import least_squares
    flat_x = BW * (1 - FLAT_BOTTOM) / 2
    def res(v):
        L2, R1, R3, th1 = v
        pts, end, wy = walk(L2, R1, R3, th1)
        minx = min(p[0] for p in pts)
        return [minx, (wy - WIDE_Y) / 2, (end[1] - BH) / 2, (end[0] - minx - flat_x) / 2]
    r = least_squares(res, [40.0, 300.0, 55.0, 75.0], bounds=([5, 30, 20, 1], [120, 3000, 400, 89]), diff_step=1e-3)
    L2, R1, R3, th1 = r.x
    pts, end, wy = walk(L2, R1, R3, th1)
    pts.append((BW / 2, end[1]))
    minx = min(p[0] for p in pts); pts = [(px - minx, py * BH / end[1]) for px, py in pts]
    return pts, (L2, R1, R3, th1), wy * BH / end[1]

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
    print('points', len(pts), 'L2 %.2f R1 %.1f R3 %.1f th1 %.1f' % params, 'widest y %.1f' % wy)
    ys = [p[1] for p in pts]; print('bottom', round(max(ys), 2), 'min x', round(min(p[0] for p in pts), 3))
    flat = [p for p in pts if abs(p[1] - BH) < 0.01]; print('flat bottom from x', round(min(p[0] for p in flat), 2))
    print('cap points', len(seam), 'seam from', [round(v, 1) for v in seam[0]], 'to', [round(v, 1) for v in seam[-1]])
    if len(sys.argv) > 1:
        open(sys.argv[1], 'w').write('\n\n'.join([java('GBA_HALF', pts), java('GBA_SEAM', seam), java('GBA_OUTER', outer)]) + '\n')
