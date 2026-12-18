"""GBA outline. The top is built like a real part: flat across the middle, 15-degree slopes, a tight corner into the
side. The lower outline is the user's own curve, given as cubic Bezier points on the 1040-px full-body picture
(face top edge at y 96.5 px, 3.824 px per unit across, 3.8272 down; mirrored with 1040 - x for the right):
  from the point under the shoulder (70, 175), handle (62, 255)
  to the widest point (42, 471), with vertical handles (42, 400) and (42, 521)
  to (180, 575), handles in (117, 545) and out (271, 617)
  to the centre of the bottom (520, 637), horizontal handle (380, 637). The bottom is a shallow arc: nothing flat.
Units: body 250 wide. Produces the left half as a dense polyline (top centre -> bottom centre), plus the
shoulder cap's seam and outer edge, so the Android code uses exactly the same numbers."""
import math

BW = 250.0
FLAT = 0.50            # flat part of the top, fraction of the width
SLOPE = 15.0           # degrees
R_TOP = 44.0           # soft ease into the slope

PX_X0, PX_Y0, PX_UX, PX_UY = 42.0, 96.5, 478.0 / 125.0, 3.8272   # the picture's frame
def U(px, py):
    return ((px - PX_X0) / PX_UX, (py - PX_Y0) / PX_UY)
A, A1 = U(70, 175), U(62, 255)                     # under the shoulder, and its handle
B0, B, B1 = U(42, 400), U(42, 471), U(42, 521)     # the widest point and its vertical handles
C0, C, C1 = U(117, 545), U(180, 575), U(271, 617)  # the bottom corner's sweep
D0, D = U(380, 637), U(520, 637)                   # the centre of the bottom, with a horizontal handle
BH = D[1]                                          # the bottom (about 141 units)

def cubic(p0, p1, p2, p3, n=60):
    out = []
    for i in range(1, n + 1):
        t = i / n; mt = 1 - t
        out.append((mt ** 3 * p0[0] + 3 * mt * mt * t * p1[0] + 3 * mt * t * t * p2[0] + t ** 3 * p3[0],
                    mt ** 3 * p0[1] + 3 * mt * mt * t * p1[1] + 3 * mt * t * t * p2[1] + t ** 3 * p3[1]))
    return out

def walk_top(L2, r_corner, step=0.9):
    """Turtle from the top centre, heading left (180 deg; y is down), over the top and round the corner until it
    heads the way the lower curve starts (towards A1)."""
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
            mid = h + dh / 2; ch = 2 * r * math.sin(math.radians(abs(dh)) / 2)
            x += math.cos(math.radians(mid)) * ch; y += math.sin(math.radians(mid)) * ch; h += dh
            pts.append((x, y))
    flat_end = BW / 2 - BW * FLAT / 2
    t1 = R_TOP * math.tan(math.radians(SLOPE / 2))
    fwd(BW / 2 - flat_end - t1)
    arc(R_TOP, 180 - SLOPE)
    fwd(L2)
    arc(r_corner, math.degrees(math.atan2(A1[1] - A[1], A1[0] - A[0])))
    return pts

def solve():
    """Slope length and corner radius so the top lands on the point under the shoulder, heading for its handle."""
    from scipy.optimize import least_squares
    def res(v):
        e = walk_top(*v)[-1]
        return [e[0] - A[0], e[1] - A[1]]
    r = least_squares(res, [40.0, 18.0], bounds=([5, 3], [150, 120]), diff_step=1e-3)
    pts = walk_top(*r.x)
    pts[-1] = A
    pts += cubic(A, A1, B0, B) + cubic(B, B1, C0, C) + cubic(C, C1, D0, D, 90)
    pts[-1] = (BW / 2, BH)
    return pts, tuple(r.x), B[1]

def to_px(p):
    return (PX_X0 + p[0] * PX_UX, PX_Y0 + p[1] * PX_UY)

def dist_to(pts, q):
    """Closest distance (px) from a picture point to the outline."""
    best = 1e9
    for a, b in zip(pts, pts[1:]):
        a, b = to_px(a), to_px(b)
        dx, dy = b[0] - a[0], b[1] - a[1]; L = dx * dx + dy * dy or 1
        t = max(0, min(1, ((q[0] - a[0]) * dx + (q[1] - a[1]) * dy) / L))
        best = min(best, math.hypot(a[0] + t * dx - q[0], a[1] + t * dy - q[1]))
    return best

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
    print('points', len(pts), 'slope %.2f corner radius %.2f' % params, 'widest y %.1f' % wy, 'bottom %.2f' % BH)
    for q in [(91, 540), (224, 592), (295, 618), (386, 630)]:
        print('check', q, 'off by %.1f px' % dist_to(pts, q))
    print('cap points', len(seam), 'seam from', [round(float(v), 1) for v in seam[0]], 'to', [round(float(v), 1) for v in seam[-1]])
    if len(sys.argv) > 1:
        open(sys.argv[1], 'w').write('\n\n'.join([java('GBA_HALF', pts), java('GBA_SEAM', seam), java('GBA_OUTER', outer)]) + '\n')
