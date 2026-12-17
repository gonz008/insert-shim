"""GBA back outline, built like a real part: a trapezoid top (flat across the middle 55%, then 20-degree slopes),
near-vertical slightly bowed sides, a flat bottom with rounded corners. Units: body 250 x 143.
Produces the left half as a dense polyline (top centre -> bottom centre), plus the shoulder cap's seam and
outer edge, so the Android code can use exactly the same numbers."""
import math

BW, BH = 250.0, 143.0
FLAT = 0.50            # flat part of the top, fraction of the width
SLOPE = 15.0           # degrees
R_TOP, R_CORNER, R_BOTTOM = 44.0, 18.0, 24.0   # soft ease into the slope, soft turn into the side
SIDE_IN, SIDE_OUT = 100.0, 83.0     # side heading at its top and bottom: a slight outward bow

def walk(L2, R_side, step=0.9):
    """Turtle from the top centre, heading left (180 deg; y is down). Returns the points."""
    pts = [(BW / 2, 0.0)]
    x, y, h = BW / 2, 0.0, 180.0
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
            # advance along a chord of the arc
            mid = h + dh / 2; ch = 2 * r * math.sin(math.radians(abs(dh)) / 2)
            x += math.cos(math.radians(mid)) * ch; y += math.sin(math.radians(mid)) * ch; h += dh
            pts.append((x, y))
    flat_end = BW / 2 - BW * FLAT / 2                 # where the flat would meet the slope, unfilleted
    t1 = R_TOP * math.tan(math.radians(SLOPE / 2))
    fwd(BW / 2 - flat_end - t1)
    arc(R_TOP, 180 - SLOPE)
    fwd(L2)
    arc(R_CORNER, SIDE_IN)
    arc(R_side, SIDE_OUT)
    arc(R_BOTTOM, 0.0)
    return pts, (x, y, h)

def solve():
    """Pick the slope length so the widest point is at x=0 and the side's radius so the bottom lands on y=BH."""
    L2, R = 40.0, 500.0
    for _ in range(60):
        pts, end = walk(L2, R)
        minx = min(p[0] for p in pts); L2 += minx / math.cos(math.radians(SLOPE)) * 0.9
        pts, end = walk(L2, R)
        R *= 1 + (BH - end[1]) / 400
    pts, end = walk(L2, R)
    pts.append((BW / 2, end[1]))
    # snap tiny residuals
    minx = min(p[0] for p in pts); pts = [(px - minx, py * BH / end[1]) for px, py in pts]
    return pts, L2, R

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

if __name__ == '__main__':
    pts, L2, R = solve()
    seam, outer = cap(pts)
    print('points', len(pts), 'slope length', round(L2, 2), 'side radius', round(R, 1))
    ys = [p[1] for p in pts]; print('bottom', round(max(ys), 2), 'min x', round(min(p[0] for p in pts), 3))
    # slope drop before the corner rounds
    print('cap points', len(seam), 'seam from', [round(v, 1) for v in seam[0]], 'to', [round(v, 1) for v in seam[-1]])
