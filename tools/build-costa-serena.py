"""Build the fictional Mediterranean "Costa Serena" workout world.

The closed, level road follows a harbour promenade, two capes, a beach and a
bridged cove before returning through olive groves and vineyards.
"""

from functools import cache
from math import atan2, cos, exp, floor, hypot, pi, sin, sqrt
from pathlib import Path
from random import Random

from workout_world import Course, Mesh, clamp, mix, normalize, road_mesh, shade, smooth, write_world


ROOT = Path(__file__).resolve().parents[1]
DESTINATION = ROOT / "app/src/main/assets/workout-costa-serena"
RNG = Random(41187)
SEA = -5.0
# x points east, z points south. The sun stands over the sea in the south-east.
CONTROL = [
    (-405, 98), (-320, 104), (-240, 102), (-165, 124), (-108, 164), (-45, 172), (12, 136),
    (52, 88), (112, 60), (190, 62), (255, 100), (310, 148), (380, 158), (430, 115), (446, 45),
    (466, -30), (452, -110), (388, -160), (300, -166), (210, -134), (120, -142), (40, -176),
    (-50, -182), (-140, -152), (-220, -132), (-310, -142), (-400, -127), (-468, -75),
    (-490, 0), (-462, 66),
]
COAST = [
    (-3600, -700), (-2300, -560), (-1500, -430), (-1000, -330), (-760, -250), (-580, -175), (-500, -95),
    (-506, -25), (-507, 28), (-481, 82), (-440, 113), (-400, 115), (-320, 120), (-240, 119), (-196, 133),
    (-138, 168), (-92, 197), (-28, 192), (26, 156), (62, 122), (100, 107), (150, 103), (200, 109),
    (240, 128), (280, 161), (330, 199), (392, 185), (446, 136), (466, 92), (470, 50), (456, 30),
    (424, 20), (398, 7), (424, -8), (466, -12), (489, -42), (477, -118), (505, -205), (640, -275),
    (850, -340), (1200, -430), (1900, -520), (3600, -700),
]
COURSE = Course(CONTROL)
TRACK = COURSE.track
point = COURSE.point


def nearest_index(x, z):
    return min(range(len(TRACK)), key=lambda i: (TRACK[i][0]-x)**2 + (TRACK[i][1]-z)**2)


def section(begin, end):
    a, b = nearest_index(*begin), nearest_index(*end)
    return range(a, b if b > a else b + len(TRACK))


BRIDGE = section((452, 29), (459, -14))
GROUND_SAMPLES = [TRACK[i] for i in range(0, len(TRACK), 4) if i not in BRIDGE]


def coast_line():
    points = []
    for i in range(len(COAST) - 1):
        q, r = COAST[i], COAST[i+1]
        p, s = COAST[max(0, i-1)], COAST[min(len(COAST)-1, i+2)]
        steps = max(4, min(10, round(hypot(r[0]-q[0], r[1]-q[1]) / 8)))
        for k in range(steps):
            t = k / steps
            points.append(tuple(.5*(2*b + (c-a)*t + (2*a-5*b+4*c-d)*t*t + (3*b-a-3*c+d)*t*t*t)
                                for a, b, c, d in zip(p, q, r, s)))
    return points + [COAST[-1]]


SHORE = coast_line()
SEGMENTS = [(x, z, u-x, v-z, 1/((u-x)**2 + (v-z)**2)) for (x, z), (u, v) in zip(SHORE, SHORE[1:])]


CELL = 50


@cache
def coast_candidates(i, j):
    """Segments that can be nearest to a point in this cell."""
    x, z, ranked = (i+.5)*CELL, (j+.5)*CELL, []
    for segment in SEGMENTS:
        a, b, dx, dz, inverse = segment
        t = clamp(((x-a)*dx + (z-b)*dz) * inverse)
        ranked.append((hypot(x-a-t*dx, z-b-t*dz), segment))
    reach = min(d for d, _ in ranked) + CELL*1.4143
    return [segment for d, segment in ranked if d <= reach]


@cache
def coast_crossings(i):
    return [s for s in SEGMENTS if min(s[0], s[0]+s[2]) <= (i+1)*CELL and max(s[0], s[0]+s[2]) >= i*CELL]


@cache
def coast(x, z):
    """Signed distance to the waterline, positive on land."""
    i, best, inside = floor(x/CELL), 1e18, False
    for a, b, dx, dz, inverse in coast_candidates(i, floor(z/CELL)):
        px, pz = x-a, z-b
        t = (px*dx + pz*dz) * inverse
        t = 0 if t < 0 else 1 if t > 1 else t
        ex, ez = px - t*dx, pz - t*dz
        best = min(best, ex*ex + ez*ez)
    for a, b, dx, dz, _ in coast_crossings(i):
        if (a <= x) != (a+dx <= x) and z < b + (x-a)/dx*dz:
            inside = not inside
    return sqrt(best) if inside else -sqrt(best)


@cache
def road_candidates(i, j):
    x, z = (i+.5)*CELL, (j+.5)*CELL
    reach = min(hypot(x-u, z-v) for u, v in GROUND_SAMPLES) + CELL*1.4143
    return [(u, v) for u, v in GROUND_SAMPLES if hypot(x-u, z-v) <= reach]


def road_distance(x, z):
    return sqrt(min((x-u)**2 + (z-v)**2 for u, v in road_candidates(floor(x/CELL), floor(z/CELL))))


def wave(x, z):
    return sin(x*.031 + z*.022) * cos(z*.027 - x*.014)


def beachness(x, z):
    return smooth((x-38)/32) * smooth((250-x)/32) * smooth((z-20)/40)


def harbour(x, z):
    return smooth((x+455)/25) * smooth((-205-x)/25) * smooth((z-40)/30)


HILLS = [(-330, -12, 27, 78, 52), (-70, 10, 31, 92, 62), (165, -38, 23, 95, 48), (350, 0, 25, 48, 66)]
PEAKS = [
    (-1180, -760, 330, 300, 250), (-800, -900, 270, 250, 260), (-430, -1120, 400, 330, 300),
    (0, -950, 290, 260, 220), (330, -1210, 450, 330, 320), (760, -930, 330, 260, 270),
    (1180, -780, 370, 320, 230), (-1700, -900, 300, 320, 300), (1650, -1000, 400, 340, 330),
]
ISLANDS = [(-660, 1180, 105, 260, 120), (260, 1750, 180, 420, 170), (1180, 760, 120, 210, 130)]


def elevation(x, z, shore=None, road=None):
    d = coast(x, z) if shore is None else shore
    if d < 0:
        return SEA + max(-4.5, d * (.10 if beachness(x, z) > .4 else .42))
    sandy = beachness(x, z)
    cliff = SEA + 4.5*smooth(d/8) + 1.1*smooth((d-4)/24)*(1+wave(x*2.1, z*2.1))
    ground = mix((cliff,), (SEA + min(4.4, d*.115),), sandy)[0]
    inland = smooth((d-22)/60)
    ground += inland * (1.1 + 1.5*wave(x, z) + .5*sin(x*.09 - z*.07))
    for cx, cz, height, sx, sz in HILLS:
        ground += inland * height * exp(-((x-cx)/sx)**2 - ((z-cz)/sz)**2)
    north = smooth((-z-195)/420) * smooth(d/190)
    if north:
        ridge = sum(peak*exp(-1.3*((abs(x-cx)/sx)**1.35 + (abs(z-cz)/sz)**1.5)) for cx, cz, peak, sx, sz in PEAKS)
        rough = sin(x*.021 + z*.011)*cos(z*.018) + .45*cos(x*.057 - z*.071) + .2*sin(x*.13+z*.11)
        ground += north * (26 + 16*wave(x*.5, z*.5) + ridge + rough*min(30, 3+ridge*.16))
    near = road if road is not None else road_distance(x, z)
    if near < 40:
        # The seaward shoulder is short, the land side opens up gradually.
        width = 9 if ground < -.23 else 32
        ground = -.25 + (ground+.25)*smooth((near-6)/width)
    return ground


def smooth_triangle(mesh, a, b, c):
    """Wind a triangle to match its stored vertex normals."""
    p, q, r = (mesh.pos[3*i:3*i+3] for i in (a, b, c))
    u, v = [q[i]-p[i] for i in range(3)], [r[i]-p[i] for i in range(3)]
    n = [sum(mesh.normals[3*i+k] for i in (a, b, c)) for k in range(3)]
    facing = (u[1]*v[2]-u[2]*v[1])*n[0] + (u[2]*v[0]-u[0]*v[2])*n[1] + (u[0]*v[1]-u[1]*v[0])*n[2]
    mesh.indices.extend((a, b, c) if facing >= 0 else (a, c, b))


def rings(mesh, levels, color, segments=7, shadow=.68, jitter=0.0):
    """Closed surface through (x, y, z, radius) rings with soft normals."""
    start = len(mesh.pos)//3
    spin = RNG.random()*pi
    low, high = levels[0][1], levels[-1][1]
    for k, (x, y, z, radius) in enumerate(levels):
        before, after = levels[max(0, k-1)], levels[min(len(levels)-1, k+1)]
        slope = (before[3]-after[3]) / max(.01, after[1]-before[1])
        tone = shadow + (1.10-shadow)*(y-low)/max(.01, high-low)
        for s in range(segments):
            angle = spin + 2*pi*s/segments
            r = radius * (1 + RNG.uniform(-jitter, jitter))
            mesh.vertex((x+r*cos(angle), y, z+r*sin(angle)), normalize(cos(angle), slope, sin(angle)),
                        shade(color, tone*(1+RNG.uniform(-jitter, jitter)*.6)))
    for k in range(len(levels)-1):
        for s in range(segments):
            a, b = start+k*segments+s, start+k*segments+(s+1) % segments
            smooth_triangle(mesh, a, b, a+segments)
            smooth_triangle(mesh, b, b+segments, a+segments)


def blob(mesh, x, y, z, radius, height, color, segments=7):
    rings(mesh, [(x, y-height*.5, z, radius*.25), (x, y-height*.28, z, radius*.88), (x, y+height*.1, z, radius),
                 (x, y+height*.38, z, radius*.66), (x, y+height*.5, z, .02)], color, segments, .62, .13)


def block(mesh, x, y, z, w, h, d, angle, color, top=None):
    """Box standing at y, rotated around its vertical axis."""
    c, s = cos(angle), sin(angle)
    corner = [(x+u*c-v*s, z+u*s+v*c) for u, v in [(-w/2, -d/2), (w/2, -d/2), (w/2, d/2), (-w/2, d/2)]]
    for i, tone in enumerate((.93, 1, 1.04, .97)):
        (a, b), (e, f) = corner[i], corner[(i+1) % 4]
        mesh.face([(a, y, b), (e, y, f), (e, y+h, f), (a, y+h, b)], shade(color, tone))
    mesh.face([(a, y+h, b) for a, b in corner], top or shade(color, 1.06))


# --- Ground, sea and road -------------------------------------------------

def axis(near_low, near_high, step, far):
    low, high, values, grow = near_low, near_high, list(range(near_low, near_high+1, step)), step
    before, after = [], []
    while low > -far or high < far:
        grow *= 1.17
        if low > -far:
            low -= grow
            before.append(low)
        if high < far:
            high += grow
            after.append(high)
    return before[::-1] + values + after


def grid(mesh, xs, zs, vertex, keep):
    """Write only vertices used by visible cells."""
    used = {}

    def index(i, j):
        if (i, j) not in used:
            used[i, j] = vertex(i, j)
        return used[i, j]

    for j in range(len(zs)-1):
        for i in range(len(xs)-1):
            if keep(i, j):
                a, b, c, d = index(i, j), index(i, j+1), index(i+1, j), index(i+1, j+1)
                mesh.indices.extend((a, b, c, c, b, d))


def terrain_mesh(mesh):
    xs, zs = axis(-560, 560, 4, 2300), [z for z in axis(-240, 248, 4, 2000) if z < 330]
    shore = [[coast(x, z) for x in xs] for z in zs]
    heights = [[elevation(x, z, shore[j][i]) for i, x in enumerate(xs)] for j, z in enumerate(zs)]

    def vertex(i, j):
        x, z, y, d = xs[i], zs[j], heights[j][i], shore[j][i]
        i0, i1, j0, j1 = max(0, i-1), min(len(xs)-1, i+1), max(0, j-1), min(len(zs)-1, j+1)
        normal = normalize(-(heights[j][i1]-heights[j][i0])/(xs[i1]-xs[i0]), 1,
                           -(heights[j1][i]-heights[j0][i])/(zs[j1]-zs[j0]))
        v = clamp(.5 + .3*wave(x*1.7, z*1.7) + .14*sin(x*.13+z*.09) + RNG.uniform(-.13, .13))
        color = mix((128, 127, 72), (196, 174, 112), v)
        sand = beachness(x, z) * smooth((-.5-y)/.9)
        rock = mix((186, 164, 130), (214, 197, 166), v)
        if y > 30:
            color = mix(color, (104, 124, 82), smooth((y-30)/70)*.8)
        steep = smooth((.90-normal[1])/.16) if y < 30 else smooth((.80-normal[1])/.22 + (y-210)/260)
        if d < 30 and y < -1:
            steep = max(steep, smooth((-1-y)/1.6))
        color = mix(mix(color, rock, steep), (233, 213, 168), sand)
        if y < SEA+.45:
            color = mix(shade(color, .74), color, smooth((y-SEA+.2)/.6))
        return mesh.vertex((x, y, z), normal, color, (x/5, z/5))

    grid(mesh, xs, zs, vertex, lambda i, j: max(heights[j][i], heights[j+1][i],
                                                heights[j][i+1], heights[j+1][i+1]) > SEA-1.4)
    for cx, cz, height, sx, sz in ISLANDS:
        levels = [(cx, SEA-2, cz, 1.05), (cx, height*.16, cz, .93), (cx+9, height*.52, cz, .66),
                  (cx+14, height*.82, cz, .35), (cx+16, height, cz, .03)]
        start = len(mesh.pos)//3
        for k, (x, y, z, scale) in enumerate(levels):
            for s in range(30):
                angle = 2*pi*s/30
                r = scale*(1+.11*sin(3*angle+cx)+.07*sin(7*angle+k))
                color = mix((188, 168, 136), (112, 128, 88), smooth((k-.3)/1.5))
                mesh.vertex((x+sx*r*cos(angle), y*(1+.13*sin(angle*4+k)), z+sz*r*sin(angle)),
                            normalize(cos(angle), 1.1, sin(angle)), shade(color, RNG.uniform(.9, 1.08)))
        for k in range(len(levels)-1):
            for s in range(30):
                a, b = start+k*30+s, start+k*30+(s+1) % 30
                smooth_triangle(mesh, a, b, a+30)
                smooth_triangle(mesh, b, b+30, a+30)


def sea_mesh(water, foam):
    xs, zs = axis(-620, 620, 6, 3400), axis(-160, 380, 6, 3400)
    depth = {}

    def offshore(i, j):
        if (i, j) not in depth:
            depth[i, j] = -coast(xs[i], zs[j])
        return depth[i, j]

    def vertex(i, j):
        x, z, d = xs[i], zs[j], offshore(i, j)
        shallow = .55 + .45*beachness(x, z)
        color = (150, 217, 203)
        for reach, tone in [(14, (86, 196, 192)), (48, (34, 153, 181)), (130, (20, 111, 163)), (480, (20, 84, 141))]:
            color = mix(color, tone, smooth(d/(reach*shallow)))
        meadow = smooth((wave(x*2.3+40, z*2.3)-.38)*4) * smooth((d-16)/20) * (1-smooth((d-130)/120))
        color = shade(mix(color, (17, 96, 128), meadow*.55), 1+.05*wave(x*2, z*3)+RNG.uniform(-.03, .03))
        swell = .045 if d < 500 else .025
        return water.vertex((x, SEA, z), normalize(RNG.uniform(-swell, swell), 1, RNG.uniform(-swell, swell)), color)

    grid(water, xs, zs, vertex, lambda i, j: max(offshore(i, j), offshore(i+1, j),
                                                 offshore(i, j+1), offshore(i+1, j+1)) > -9)
    for line, (offset, width, chance) in enumerate([(.1, 1.0, 1), (4.5, .55, .72), (10, .4, .45)]):
        previous, phase = None, 0
        for (x, z), (u, v) in zip(SHORE, SHORE[1:]):
            if not -700 < x < 680:
                continue
            span = hypot(u-x, v-z)
            nx, nz = -(v-z)/span, (u-x)/span
            for k in range(max(1, round(span/2.2))):
                t = k/max(1, round(span/2.2))
                phase += 1
                px, pz = x+(u-x)*t, z+(v-z)*t
                out = offset*(1+.6*beachness(px, pz)) + .6*sin(phase*.31) + .3*sin(phase*.83+line)
                size = width*(.55+.45*sin(phase*.47+line*2))*(1+.7*beachness(px, pz))
                edge = [(px+nx*(out+s*size), SEA+.035, pz+nz*(out+s*size)) for s in (-1, 1)]
                visible = line == 0 or sin(phase*.21+line*1.7) < chance*2-1
                if previous and visible:
                    foam.face([previous[0], edge[0], edge[1], previous[1]], (236, 246, 240) if line == 0 else (190, 230, 224))
                previous = edge if visible else None
    for _ in range(620):
        x, z = RNG.uniform(-650, 760), RNG.uniform(130, 620)
        if coast(x, z) > -14:
            continue
        w = RNG.uniform(.6, 3.4)
        foam.face([(x-w, SEA+.03, z), (x, SEA+.03, z+.14), (x+w, SEA+.03, z), (x, SEA+.03, z-.12)], (146, 204, 212))


def curb_run(mesh, indices, lateral, width, bottom, top, color, cap=None, step=2):
    """Continuous low wall parallel to the road."""
    indices = list(indices)[::step]
    for n, (i, k) in enumerate(zip(indices, indices[1:])):
        a, b = lateral-width/2, lateral+width/2
        tone = shade(color, 1+.05*sin(n*2.3))
        mesh.face([point(i, a, bottom), point(k, a, bottom), point(k, a, top), point(i, a, top)], tone)
        mesh.face([point(i, b, bottom), point(k, b, bottom), point(k, b, top), point(i, b, top)], shade(tone, .94))
        mesh.face([point(i, a, top), point(k, a, top), point(k, b, top), point(i, b, top)], cap or shade(tone, 1.1))


def paving(mesh, indices, left, right, y, color):
    indices = list(indices)[::2]
    for n, (i, k) in enumerate(zip(indices, indices[1:])):
        for cell in range(3):
            a, b = left+(right-left)*cell/3, left+(right-left)*(cell+1)/3
            mesh.face([point(i, a, y), point(k, a, y), point(k, b, y), point(i, b, y)],
                      shade(color, .95 if (n+cell) % 2 else 1.03))


# --- Plants ---------------------------------------------------------------

def trunk(mesh, x, y, z, top_x, top_y, top_z, radius, color=(122, 99, 76)):
    rings(mesh, [(x, y-.4, z, radius*1.3), ((x+top_x)/2+radius, (y+top_y)/2, (z+top_z)/2, radius*.9),
                 (top_x, top_y, top_z, radius*.6)], color, 5, .85)


def cypress(leaves, wood, x, y, z, height):
    tint = RNG.choice([(44, 78, 50), (51, 87, 56), (39, 70, 48)])
    r = height*RNG.uniform(.085, .11)
    trunk(wood, x, y, z, x, y+1.2, z, .16)
    rings(leaves, [(x, y+.5, z, r*.35), (x, y+height*.14, z, r*.95), (x, y+height*.38, z, r),
                   (x, y+height*.7, z, r*.66), (x, y+height, z, .03)], tint, 7, .74, .10)


def stone_pine(leaves, wood, x, y, z, height, detail=True):
    tint = RNG.choice([(66, 104, 56), (74, 113, 60), (58, 95, 55)])
    lean = RNG.uniform(-.1, .1)*height
    tx, tz, ty = x+lean, z+RNG.uniform(-.06, .06)*height, y+height*.76
    trunk(wood, x, y, z, tx, ty, tz, height*.026, (138, 101, 76))
    spread = height*RNG.uniform(.34, .42)
    if not detail:
        return blob(leaves, tx, ty+height*.08, tz, spread*1.15, height*.27, tint, 6)
    for k in range(4):
        angle = k*pi/2+RNG.random()
        blob(leaves, tx+spread*.52*cos(angle), ty+height*RNG.uniform(.03, .08), tz+spread*.52*sin(angle),
             spread*.66, height*.2, shade(tint, RNG.uniform(.9, 1.08)))
    blob(leaves, tx, ty+height*.13, tz, spread*.72, height*.22, shade(tint, 1.08))


def olive(leaves, wood, x, y, z, size, detail=True):
    tint = RNG.choice([(125, 141, 104), (136, 150, 112), (114, 132, 97)])
    trunk(wood, x, y, z, x+RNG.uniform(-.3, .3), y+size*.5, z+RNG.uniform(-.3, .3), size*.075, (128, 114, 95))
    if not detail:
        return blob(leaves, x, y+size*.68, z, size*.48, size*.66, tint, 6)
    for k in range(3):
        angle = k*2.1+RNG.random()
        blob(leaves, x+size*.22*cos(angle), y+size*RNG.uniform(.6, .78), z+size*.22*sin(angle),
             size*.34, size*.5, shade(tint, RNG.uniform(.9, 1.1)))


def palm(leaves, wood, x, y, z, height):
    bend, turn = RNG.uniform(.2, .8), RNG.random()*2*pi
    tx, tz = x+bend*cos(turn), z+bend*sin(turn)
    rings(wood, [(x, y-.3, z, .3), (x+bend*.2*cos(turn), y+height*.5, z+bend*.2*sin(turn), .2),
                 (tx, y+height, tz, .21)], (146, 121, 91), 6, .85)
    top = y+height
    for k in range(13):
        angle = turn+k*2*pi/13+RNG.uniform(-.12, .12)
        c, s = cos(angle), sin(angle)
        reach, lift = RNG.uniform(2.3, 3.0), RNG.uniform(.25, 1.0) if k % 2 else RNG.uniform(-.25, .25)
        tone = shade((88, 128, 62), RNG.uniform(.82, 1.14))
        spine = [(0, .05), (.36, lift*.9), (.72, lift*.55-.25), (1, -.75+lift*.4)]
        for (a, h), (b, g), wa, wb in zip(spine, spine[1:], (.08, .42, .34), (.42, .34, .03)):
            for side in (-1, 1):
                leaves.face([(tx+c*a*reach, top+h, tz+s*a*reach), (tx+c*b*reach, top+g, tz+s*b*reach),
                             (tx+c*b*reach-s*wb*side, top+g-wb*.55, tz+s*b*reach+c*wb*side),
                             (tx+c*a*reach-s*wa*side, top+h-wa*.55, tz+s*a*reach+c*wa*side)], shade(tone, 1+side*.06))


def agave(leaves, x, y, z, size):
    for k in range(9):
        angle = k*2*pi/9+RNG.uniform(-.1, .1)
        c, s, rise = cos(angle), sin(angle), RNG.uniform(.55, 1.0)
        leaves.face([(x-s*.1*size, y, z+c*.1*size), (x+c*.55*size-s*.12*size, y+rise*.6*size, z+s*.55*size+c*.12*size),
                     (x+c*size, y+rise*size, z+s*size), (x+c*.55*size+s*.12*size, y+rise*.6*size, z+s*.55*size-c*.12*size),
                     (x+s*.1*size, y, z-c*.1*size)], shade((126, 156, 128), RNG.uniform(.85, 1.1)))


def shrub(leaves, x, y, z, size, color):
    if road_distance(x, z) > 30:
        return blob(leaves, x, y+size*.38, z, size*.62, size, color, 5)
    for k in range(4):
        angle, reach = k*1.9+x, size*.42*(k > 0)
        blob(leaves, x+reach*cos(angle), y+size*(.34 if k else .48), z+reach*sin(angle), size*RNG.uniform(.3, .44),
             size*RNG.uniform(.55, .8), shade(color if k < 3 else mix(color, (92, 120, 66), .7), RNG.uniform(.85, 1.1)), 5)


def tuft(mesh, x, y, z):
    color = shade(RNG.choice([(206, 184, 118), (186, 170, 98), (150, 150, 84)]), RNG.uniform(.85, 1.1))
    for _ in range(3):
        angle, size = RNG.random()*pi, RNG.uniform(.25, .6)
        c, s = cos(angle)*size*.4, sin(angle)*size*.4
        mesh.face([(x-c*.3, y-.05, z-s*.3), (x+c*.3, y-.05, z+s*.3), (x+c*1.5, y+size, z+s*1.5)], color)


def flowers(mesh, x, y, z, color):
    for _ in range(RNG.randint(7, 13)):
        px, pz = x+RNG.uniform(-1.5, 1.5), z+RNG.uniform(-1.5, 1.5)
        if road_distance(px, pz) < 5.2:
            continue
        h, w = RNG.uniform(.25, .55), RNG.uniform(.07, .12)
        mesh.face([(px-w*.4, y-.1, pz), (px+w*.4, y-.1, pz), (px, y+h, pz)], (112, 130, 66))
        mesh.face([(px-w, y+h, pz), (px, y+h-.04, pz+w), (px+w, y+h, pz), (px, y+h+w, pz-w)], shade(color, RNG.uniform(.85, 1.1)))


# --- Buildings ------------------------------------------------------------

WALLS = [(240, 226, 198), (236, 200, 148), (231, 176, 134), (226, 160, 134), (245, 236, 218), (238, 213, 168), (222, 183, 152)]
SHUTTERS = [(64, 112, 104), (70, 101, 128), (92, 122, 82), (126, 84, 62)]
TILES = (194, 102, 68)


def house(walls, x, y, z, w, d, h, angle, color=None, roof=True, foundation=3.5, shop=False):
    """Plastered house. The front (+v) carries the door and balconies."""
    color = color or RNG.choice(WALLS)
    shutter = RNG.choice(SHUTTERS)
    c, s = cos(angle), sin(angle)

    def at(u, v, level):
        return (x+u*c-v*s, y+level, z+u*s+v*c)

    block(walls, x, y-foundation, z, w, h+foundation, d, angle, color)
    floors = max(1, int(h/2.9))
    for along, face_width, place in [
        (w, d/2, lambda u, out, level: at(u, d/2+out, level)), (w, d/2, lambda u, out, level: at(u, -d/2-out, level)),
        (d, w/2, lambda u, out, level: at(w/2+out, u, level)), (d, w/2, lambda u, out, level: at(-w/2-out, u, level)),
    ]:
        def panel(left, low, right, high, out, tone):
            walls.face([place(left, out, low), place(right, out, low), place(right, out, high), place(left, out, high)], tone)
        count = max(1, int(along/2.9))
        for floor in range(floors):
            if floor == 0 and shop:
                panel(-along/2+.5, 0, along/2-.5, 2.35, .04, (92, 75, 62))
                continue
            for k in range(count):
                u, low = (k+.5)*along/count-along/2, floor*h/floors+.95
                panel(u-.48, low, u+.48, low+1.35, .03, (54, 70, 80))
                for side in (-1, 1):
                    inner, outer = u+side*.5, u+side*.98
                    panel(min(inner, outer), low-.03, max(inner, outer), low+1.4, .06, shutter)
                panel(u-.62, low-.13, u+.62, low-.02, .1, (246, 238, 222))
    if not shop:
        walls.face([at(-.55, d/2+.07, 0), at(.55, d/2+.07, 0), at(.55, d/2+.07, 2.15), at(-.55, d/2+.07, 2.15)], (110, 76, 54))
    if not roof:
        for u, v, a, b in [(0, d/2, w, .3), (0, -d/2, w, .3), (w/2, 0, .3, d), (-w/2, 0, .3, d)]:
            px, _, pz = at(u, v, 0)
            block(walls, px, y+h, pz, a, .6, b, angle, color)
        return
    over, rise = .45, min(w, d)*.24
    tiles = shade(TILES, RNG.uniform(.88, 1.12))
    strips = max(6, round(w/.8))
    for k in range(strips):
        a, b = -w/2-over+(w+2*over)*k/strips, -w/2-over+(w+2*over)*(k+1)/strips
        for side in (-1, 1):
            walls.face([at(a, side*(d/2+over), h-.12), at(b, side*(d/2+over), h-.12), at(b, 0, h+rise), at(a, 0, h+rise)],
                       shade(tiles, 1.06 if k % 2 else .9))
    for u in (-w/2, w/2):
        walls.face([at(u, -d/2, h-.02), at(u, d/2, h-.02), at(u, 0, h+rise-.06)], shade(color, .97))


def awning(walls, x, y, z, angle, width, color):
    c, s = cos(angle), sin(angle)
    for k in range(8):
        a, b = -width/2+width*k/8, -width/2+width*(k+1)/8
        walls.face([(x+a*c, y, z+a*s), (x+b*c, y, z+b*s), (x+b*c-1.7*s, y-.65, z+b*s+1.7*c), (x+a*c-1.7*s, y-.65, z+a*s+1.7*c)],
                   color if k % 2 else (247, 241, 226))


def parasol(details, wood, x, y, z, color, size=1.45):
    block(wood, x, y, z, .07, 2.2, .07, 0, (232, 222, 200))
    for k in range(8):
        a, b = k*pi/4, (k+1)*pi/4
        details.face([(x+size*cos(a), y+2.0, z+size*sin(a)), (x, y+2.55, z), (x+size*cos(b), y+2.0, z+size*sin(b))],
                     color if k % 2 else (250, 244, 230))


def round_tower(mesh, x, y, z, levels, color, segments=18):
    rings(mesh, [(x, y+h, z, r) for h, r in levels], color, segments, .96)


def church(walls, x, y, z, angle):
    cream = (244, 233, 208)
    house(walls, x, y, z, 17, 9.5, 9.5, angle, cream, foundation=6)
    c, s = cos(angle), sin(angle)
    bx, bz = x-11*c, z-11*s
    block(walls, bx, y-6, bz, 5, 25, 5, angle, cream)
    block(walls, bx, y+14.5, bz, 5.6, .5, 5.6, angle, (255, 247, 228))
    for side in range(4):
        a = angle+side*pi/2
        ca, sa = cos(a), sin(a)
        for low, high, half in [(15.5, 18.1, .8), (9, 10.6, .45)]:
            walls.face([(bx+ca*2.53-sa*u, y+v, bz+sa*2.53+ca*u) for u, v in [(-half, low), (half, low), (half, high), (-half, high)]],
                       (72, 76, 80))
    block(walls, bx, y+19, bz, 5.8, .5, 5.8, angle, (255, 247, 228))
    round_tower(walls, bx, y+19.5, bz, [(0, 2.3), (1.2, 2.25), (2.3, 1.6), (3.0, .7), (3.3, .04)], (66, 124, 148), 12)
    round_tower(walls, x+4*c, y+9, z+4*s, [(0, 3.6), (2.8, 3.6), (4.6, 2.9), (5.9, 1.5), (6.4, .05)], (66, 124, 148), 16)


def boat(mesh, x, z, angle, length, color, mast=False):
    c, s = cos(angle), sin(angle)

    def at(u, v, level):
        return (x+u*c-v*s, SEA+level, z+u*s+v*c)

    half = length*.17
    shape = [(-.5, -.8), (.1, -1), (.34, -.7), (.56, 0), (.34, .7), (.1, 1), (-.5, .8)]
    rail = [at(a*length, b*half, .75 if a < .3 else .95) for a, b in shape]
    keel = [at(a*length*.86, b*half*.6, -.2) for a, b in shape]
    for k in range(7):
        n = (k+1) % 7
        mesh.face([keel[k], keel[n], rail[n], rail[k]], color)
    mesh.face([(a, b-.14, e) for a, b, e in rail], (196, 160, 112))
    px, _, pz = at(-length*.12, 0, 0)
    block(mesh, px, SEA+.6, pz, length*.25, .95, half*1.05, angle, (247, 243, 232))
    if mast:
        px, _, pz = at(length*.08, 0, 0)
        block(mesh, px, SEA+.6, pz, .12, length*1.25, .12, angle, (238, 234, 222))
        mesh.face([at(.04*length, 0, 1.9), at(-.42*length, 0, 1.9), at(.06*length, 0, length*1.2)], (252, 249, 240))
        mesh.face([at(.12*length, 0, 1.3), at(.52*length, 0, 1.1), at(.1*length, 0, length*1.1)], (244, 240, 230))


# --- Places along the road ------------------------------------------------

def sign(walls):
    glyphs = {"C": "111100100100111", "O": "111101101101111", "S": "111100111001111", "T": "111010010010010",
              "A": "111101111101101", "E": "111100110100111", "R": "110101110101101", "N": "101111111111101"}
    i = nearest_index(-398, 99)+12
    for lateral, color, out in [(8.0, (250, 243, 226), 0)]:
        x, _, z = point(i, lateral)
        px, _, pz = point(i-1, lateral)
        dx, _, dz = normalize(x-px, 0, z-pz)
        block(walls, x, -.3, z, .4, 2.5, 4.4, atan2(dz, dx), color)
        block(walls, x, 2.2, z, .62, .16, 4.7, atan2(dz, dx), TILES)

        def panel(left, low, right, high, depth):
            return [(x-dz*u-dx*depth, v, z+dx*u-dz*depth) for u, v in [(left, low), (right, low), (right, high), (left, high)]]

        walls.face(panel(-1.95, .55, 1.95, 1.95, .22), (38, 105, 148))
        for row, word in enumerate(("COSTA", "SERENA")):
            start = -(len(word)*4-1)*.065
            for n, letter in enumerate(word):
                for cell, ink in enumerate(glyphs[letter]):
                    if ink == "1":
                        left = start+(n*4+cell % 3)*.13
                        top = 1.84-row*.62-(cell//3)*.098
                        walls.face(panel(left, top-.1, left+.131, top, .235), (253, 246, 222))


def promenade(walls, wood, leaves, details):
    quay = section((-418, 93), (-212, 109))
    paving(details, quay, 3.5, 10.2, .02, (226, 210, 184))
    paving(details, quay, -9.8, -3.5, .02, (222, 204, 176))
    for lateral in (3.5, -3.5):
        curb_run(details, quay, lateral, .22, -.2, .1, (214, 208, 196))
    curb_run(details, quay, 10.5, .5, -7.5, .12, (206, 188, 156), (232, 222, 200))
    for n, i in enumerate(quay[::2]):
        block(details, *point(i, 10.5, .1), .2, .72, .2, 0, (250, 245, 232))
    curb_run(details, quay, 10.5, .3, .8, .95, (250, 245, 232))
    for n, i in enumerate(quay[6::11]):
        x, _, z = point(i, 7.9)
        palm(leaves, wood, x, 0, z, RNG.uniform(6.2, 8.0))
        block(details, x, 0, z, 1.5, .35, 1.5, 0, (240, 230, 210))
        shrub(leaves, x, .25, z, .8, (196, 74, 122) if n % 2 else (232, 146, 92))
    for i in quay[11::22]:
        x, _, z = point(i, 9.75)
        block(details, x, 0, z, .12, 4.2, .12, 0, (52, 64, 66))
        block(details, x, 4.2, z, .42, .55, .42, 0, (250, 238, 196), (52, 64, 66))
    # Pastel house row with cafes below.
    position, n = quay[0]+2, 0
    while position < quay[-1]-4:
        width = RNG.uniform(7.2, 10.5)
        middle = position+width/3.3
        x, _, z = point(round(middle), -15)
        px, _, pz = point(round(middle)-1, -15)
        angle = atan2(z-pz, x-px)
        height = RNG.choice([6.3, 8.9, 9.2, 11.8])
        house(walls, x, 0, z, width, 9, height, angle, WALLS[(n*3+1) % len(WALLS)], shop=True)
        ax, _, az = point(round(middle), -10.4)
        awning(walls, ax, 2.85, az, angle, width-1.4, [(190, 76, 62), (52, 112, 128), (214, 158, 68), (84, 128, 88)][n % 4])
        for offset in (-1.5, 1.5):
            tx, _, tz = point(round(middle+offset), -7.4)
            block(wood, tx, .02, tz, .8, .74, .8, angle, (236, 226, 206))
            for side in (-.85, .85):
                block(wood, tx+side*cos(angle), .02, tz+side*sin(angle), .42, .46, .42, angle, (74, 116, 130))
            if offset > 0 and n % 2:
                parasol(details, wood, tx, 0, tz, (214, 158, 68))
        position += (width+(3.2 if n % 5 == 4 else .05))/1.65
        n += 1
    # Jetties, moored boats and the breakwater.
    colors = [(58, 128, 168), (204, 78, 62), (246, 240, 226), (72, 148, 128), (236, 176, 74)]
    for n, x in enumerate((-385, -345, -305, -265)):
        block(wood, x, SEA+.55, 141, 2.1, .2, 40, 0, (172, 142, 104))
        for z in range(124, 161, 6):
            for side in (-.95, .95):
                block(wood, x+side, SEA-2, z, .24, 3.3, .24, 0, (118, 96, 72))
        for k, z in enumerate(range(128, 160, 7)):
            for side in (-1, 1):
                if RNG.random() < .84:
                    sail = RNG.random() < .2 and n in (0, 3)
                    boat(details, x+side*5, z, RNG.uniform(-.08, .08)+(0 if side < 0 else pi), RNG.uniform(5.2, 7.4),
                         colors[(n+2*k+side) % 5], sail)
    mole = [(-222, 136), (-212, 168), (-222, 196), (-252, 212), (-300, 218), (-345, 216)]
    for (x, z), (u, v) in zip(mole, mole[1:]):
        block(details, (x+u)/2, SEA-3, (z+v)/2, hypot(u-x, v-z)+2.5, 5.0, 5, atan2(v-z, u-x), (212, 196, 166))
        for k in range(round(hypot(u-x, v-z)/2.3)):
            t = k*2.3/hypot(u-x, v-z)
            boulder(details, x+(u-x)*t+RNG.uniform(2.5, 4.5)*(1 if z < 190 else 0),
                    SEA-.3, z+(v-z)*t+(RNG.uniform(3, 5) if z >= 190 else 0), RNG.uniform(1.0, 1.9))
    round_tower(details, -345, SEA+2, 216, [(0, 1.3), (5.5, .95), (5.6, 1.35), (5.9, 1.35)], (212, 74, 62), 12)
    round_tower(details, -345, SEA+7.9, 216, [(0, .7), (1.3, .7), (1.9, .05)], (250, 236, 190), 10)


def boulder(mesh, x, y, z, size, color=(190, 172, 142)):
    spin = RNG.random()*6.3
    ring = [(x+size*RNG.uniform(.75, 1.15)*cos(spin+k*1.257), y-size*.35, z+size*RNG.uniform(.75, 1.15)*sin(spin+k*1.257)) for k in range(5)]
    upper = [(x+(a-x)*.62+RNG.uniform(-.1, .1)*size, y+size*RNG.uniform(.35, .7), z+(c-z)*.62) for a, _, c in ring]
    tone = shade(color, RNG.uniform(.85, 1.1))
    for k in range(5):
        n = (k+1) % 5
        mesh.face([ring[k], ring[n], upper[n], upper[k]], shade(tone, RNG.uniform(.9, 1.05)))
    mesh.face(upper, shade(tone, 1.1))


def village(walls, leaves, wood):
    church(walls, -330, elevation(-330, -14)-.4, -14, .12)
    placed = [(-330, -14, 15), (-340, -14, 13)]
    for _ in range(5200):
        x, z = RNG.uniform(-452, -205), RNG.uniform(-112, 72)
        w, d = RNG.uniform(7.5, 12), RNG.uniform(6.5, 9)
        radius = hypot(w, d)/2
        near = road_distance(x, z)
        if near < radius+(20 if z > 0 else 10) or any(hypot(x-a, z-b) < radius+r+.4 for a, b, r in placed):
            continue
        base = min(elevation(x+a, z+b) for a in (-4, 4) for b in (-4, 4))
        if coast(x, z) < 30:
            continue
        placed.append((x, z, radius))
        house(walls, x, base+.3, z, w, d, RNG.choice([5.9, 6.2, 8.8]), RNG.uniform(-.16, .16)+(pi if z < -45 else 0),
              roof=RNG.random() < .9)
        if len(placed) > 92:
            break
    for _ in range(420):
        x, z = RNG.uniform(-455, -205), RNG.uniform(-115, 70)
        if road_distance(x, z) < 8 or coast(x, z) < 18 or any(hypot(x-a, z-b) < r+1.2 for a, b, r in placed):
            continue
        y = elevation(x, z)
        if RNG.random() < .24:
            cypress(leaves, wood, x, y, z, RNG.uniform(6, 11))
        else:
            shrub(leaves, x, y, z, RNG.uniform(1, 2.2), RNG.choice([(196, 66, 128), (94, 122, 66), (110, 134, 74), (214, 92, 138)]))
    return placed


def beach(details, wood, leaves, walls):
    tones = [(222, 92, 72), (46, 132, 160), (238, 182, 76)]
    for row, off in enumerate((11, 17, 23)):
        for k, x in enumerate(range(72, 228, 7)):
            z = next((v for v in range(150, 60, -1) if coast(x, v) >= off), None)
            if z is None or road_distance(x, z) < 15 or RNG.random() < .13:
                continue
            y = elevation(x, z)
            parasol(details, wood, x, y, z, tones[(k//4+row) % 3])
            for side in (-1.05, 1.05):
                block(details, x+side, y+.12, z+.5, .62, .16, 1.85, 0, (250, 246, 234))
                block(details, x+side, y+.2, z-.25, .62, .42, .12, 0, (250, 246, 234))
    for x, z in [(99, 82), (199, 88)]:
        y = elevation(x, z)
        block(wood, x, y-.6, z, 9, .8, 6, 0, (186, 154, 112))
        block(walls, x, y+.2, z-1, 5, 2.4, 3, 0, (92, 158, 166))
        for side in (-4, 4):
            for v in (-2.6, 2.6):
                block(wood, x+side, y, z+v, .16, 3, .16, 0, (148, 120, 86))
        for s in (-1, 1):
            walls.face([(x-5, y+2.9, z+s*3.5), (x+5, y+2.9, z+s*3.5), (x+4.2, y+4.3, z), (x-4.2, y+4.3, z)], (204, 176, 116))
    for x, z in [(62, 74), (84, 63), (137, 74), (152, 73), (226, 99), (238, 110)]:
        if road_distance(x, z) > 6:
            palm(leaves, wood, x, elevation(x, z), z, RNG.uniform(5.5, 7.6))
    for k in range(5):
        boat(details, 128+k*5, 103+k*.3, pi/2+RNG.uniform(-.1, .1), 4.6, tones[k % 3])


def capes(details, walls, wood, leaves):
    # Watchtower on the western cape.
    x, z = -86, 184
    y = elevation(x, z)
    stone = (206, 182, 142)
    round_tower(details, x, y-2, z, [(0, 5.3), (6, 4.6), (13, 4.1), (13.2, 4.8), (14.4, 4.8), (14.41, .1)], stone)
    for k in range(12):
        a = k*pi/6
        block(details, x+4.55*cos(a), y+12.3, z+4.55*sin(a), .55, .95, 1.25, a, shade(stone, 1.05))
    for a in (-2.2, -1.4, -.6, 1.2):
        block(details, x+4.33*cos(a), y+6.5, z+4.33*sin(a), .35, 1.5, .7, a, (74, 66, 58))
    # Lighthouse and keeper's house on the eastern cape.
    x, z = 346, 188
    y = elevation(x, z)
    for k in range(6):
        low, high = 3.3*k, 3.3*(k+1)
        round_tower(details, x, y-.4, z, [(low, 2.7-.17*k), (high, 2.7-.17*(k+1))], (250, 246, 236) if k % 2 == 0 else (204, 70, 58), 20)
    round_tower(details, x, y+19.3, z, [(0, 1.5), (.15, 2.5), (.45, 2.5), (.46, .5)], (246, 240, 226), 20)
    for k in range(16):
        a = k*pi/8
        block(details, x+2.35*cos(a), y+19.7, z+2.35*sin(a), .07, .95, .07, a, (62, 72, 76))
    round_tower(details, x, y+19.7, z, [(0, 1.15), (2.2, 1.15)], (252, 226, 148), 12)
    round_tower(details, x, y+21.9, z, [(0, 1.6), (.9, 1.0), (1.5, .1)], (196, 66, 56), 16)
    house(walls, x-13, y, z-1, 9, 6.5, 3.6, .1, (250, 246, 236))
    for x, z, size, height in [(428, 262, 13, 31), (452, 284, 9, 20), (401, 283, 7, 13), (-132, 262, 6, 8), (566, 118, 11, 19), (-574, 62, 8, 12)]:
        ring = []
        for k in range(6):
            t = k/5
            wobble = height*.05*sin(k*2.1+x)
            ring.append((x+wobble, SEA-2+(height+2)*t, z-wobble, size*(1.08-t*.9)*(1+.14*sin(k*2.7+z))))
        rings(details, ring, (198, 176, 138), 9, .84, .15)


def bridge(details):
    stone = (214, 196, 160)
    inside = range(BRIDGE[0]-3, BRIDGE[-1]+4)
    for lateral in (-4.75, 4.75):
        curb_run(details, inside, lateral, .55, -1.5, .85, stone, (238, 228, 204), step=1)
    first, count = BRIDGE[0]-1, len(BRIDGE)+2
    spans = 3
    for side in (-4.9, 4.9):
        for k in range(count):
            def height(n):
                t = (n/count*spans) % 1 if n < count else 0
                return -7.8 if t < .09 or t > .91 else -7.8+6.1*sqrt(max(0, 1-((t-.5)/.42)**2))
            details.face([point(first+k, side, height(k)), point(first+k+1, side, height(k+1)),
                          point(first+k+1, side, -.3), point(first+k, side, -.3)], shade(stone, .95+.07*(k % 2)))
    for pier in range(spans+1):
        i = first+round(pier*count/spans)
        x, _, z = point(i)
        u, _, v = point(i+1)
        block(details, x, -9, z, 2.4, 8.2, 9.6, atan2(v-z, u-x), shade(stone, .93))


def roadside(details, leaves, wood, blooms, walls):
    wall = (212, 194, 160)
    for begin, end in [((-205, 108), (40, 101)), ((262, 105), (441, 78)), ((466, -42), (430, -140)), ((-478, -58), (-438, 82))]:
        curb_run(details, section(begin, end), 5.0, .46, -1.2, .62, wall, (234, 222, 196))
    beach_rail = section((60, 80), (246, 92))
    for i in beach_rail[::3]:
        block(details, *point(i, 4.9, -.3), .16, 1.15, .16, 0, (252, 248, 238))
    for low in (.35, .72):
        curb_run(details, beach_rail, 4.9, .08, low, low+.08, (252, 248, 238), step=3)
    # Dry stone walls between road and groves.
    for begin, end, side in [((380, -162), (225, -140), -1), ((190, -133), (30, -178), -1), ((-20, -181), (-205, -134), -1),
                             ((350, -166), (130, -141), 1), ((20, -178), (-130, -156), 1), ((-160, 126), (-5, 148), -1),
                             ((270, 114), (420, 125), -1)]:
        curb_run(details, section(begin, end), side*6.6, .6, -.6, .5, (192, 172, 138), (206, 190, 158))
    # Cypress avenue on the way back.
    for i in section((395, -157), (215, -136))[::7]:
        for side in (-1, 1):
            x, _, z = point(i, side*8.6)
            cypress(leaves, wood, x, elevation(x, z), z, RNG.uniform(8.5, 11.5))
    for _ in range(3600):
        i = RNG.randrange(len(TRACK))
        px, _, pz = point(i, RNG.choice((-1, 1))*(5.3+11*RNG.random()**1.7))
        if (i not in BRIDGE and harbour(px, pz) < .05 and coast(px, pz) > 3 and road_distance(px, pz) > 5.2
                and not (beachness(px, pz) > .4 and pz > 72)):
            tuft(blooms, px, elevation(px, pz), pz)
    for i in range(0, len(TRACK), 2):
        x, z = TRACK[i]
        if i in BRIDGE or harbour(x, z) > .05:
            continue
        for side in (-1, 1):
            lateral = side*RNG.uniform(7.6, 13)
            px, _, pz = point(i, lateral)
            d = coast(px, pz)
            if d < 5 or beachness(px, pz) > .5 and pz > z or road_distance(px, pz) < 7:
                continue
            y, pick = elevation(px, pz), RNG.random()
            if pick < .30:
                flowers(blooms, px, y, pz, RNG.choice([(214, 62, 46), (238, 196, 62), (150, 112, 190), (246, 238, 214)]))
            elif pick < .40 and z > -60:
                agave(leaves, px, y, pz, RNG.uniform(.8, 1.5))
            elif pick < .58:
                shrub(leaves, px, y, pz, RNG.uniform(.7, 1.6), RNG.choice([(112, 130, 72), (222, 104, 142), (132, 142, 88), (206, 180, 70)]))


def groves(leaves, wood, blooms, details):
    def free(x, z, road, sea=12):
        return road_distance(x, z) > road and coast(x, z) > sea

    # Olives stand in rows on both sides of the return road.
    for row in range(-36, 15):
        for column in range(-26, 52):
            x, z = column*9.0+RNG.uniform(-.9, .9), row*9.0+RNG.uniform(-.9, .9)
            if not (-20 < x < 430 and -330 < z < 20) or not free(x, z, 11):
                continue
            if wave(x*.6, z*.6) < -.25 or RNG.random() < .12:
                continue
            olive(leaves, wood, x, elevation(x, z), z, RNG.uniform(3.6, 5.2), road_distance(x, z) < 42)
    # Vineyards and lavender in the west.
    for row in range(30):
        z = -206-row*3.4
        for x in range(-262, -32, 4):
            if free(x, z, 10) and free(x+4, z, 10):
                y, u = elevation(x, z), elevation(x+4, z)
                tone = shade((98, 130, 58), RNG.uniform(.84, 1.13))
                leaves.face([(x, y, z-.35), (x+3.9, u, z-.35), (x+3.9, u+1.45, z), (x, y+1.45, z)], shade(tone, 1.05))
                leaves.face([(x, y, z+.35), (x+3.9, u, z+.35), (x+3.9, u+1.45, z), (x, y+1.45, z)], shade(tone, .9))
    for row in range(17):
        z = -125+row*2.1
        for x in range(-196, -20, 3):
            if free(x, z, 9.5) and free(x+3, z, 9.5):
                y, u = elevation(x, z), elevation(x+3, z)
                tone = shade((148, 112, 190), RNG.uniform(.84, 1.12))
                for side in (-.5, .5):
                    blooms.face([(x, y, z+side), (x+2.95, u, z+side), (x+2.95, u+.72, z), (x, y+.72, z)], shade(tone, 1+side*.2))
    # Stone pines on the capes and central hill, scrub and woodland beyond.
    for count, area, road, kind in [(190, (-175, 50, -75, 200), 10, "pine"), (80, (262, 440, -75, 205), 10, "pine"),
                                    (70, (-560, -470, -260, 60), 10, "pine"), (150, (480, 760, -330, 150), 10, "pine"),
                                    (1250, (-1000, 1000, -760, -215), 24, "wood")]:
        for _ in range(count):
            x, z = RNG.uniform(*area[:2]), RNG.uniform(*area[2:])
            if not free(x, z, road, 9) or hypot(x+86, z-184) < 9 or hypot(x-340, z-187) < 19:
                continue
            if kind == "wood" and (wave(x*.5, z*.5) < -.1 or -275 < x < -20 and z > -320 or -30 < x < 440 and z > -335):
                continue
            y, near = elevation(x, z), road_distance(x, z) < 60
            pick = RNG.random()
            if kind == "pine" and pick < .62 or kind == "wood" and pick < .5:
                stone_pine(leaves, wood, x, y, z, RNG.uniform(7, 12.5), near)
            elif pick < .78:
                cypress(leaves, wood, x, y, z, RNG.uniform(6, 11))
            else:
                shrub(leaves, x, y, z, RNG.uniform(1.4, 3.2), RNG.choice([(98, 120, 68), (116, 132, 78), (86, 110, 66)]))


def countryside(walls, leaves, wood, details):
    for x, z, angle in [(262, -212, .1), (92, -205, -.2), (-108, -112, .2), (415, -78, 1.4), (170, -30, pi), (-470, -165, .8), (560, -150, -1)]:
        y = elevation(x, z)
        house(walls, x, y+.2, z, 13, 8.5, 6.2, angle, RNG.choice(WALLS[:3]), foundation=4)
        house(walls, x+9*cos(angle), y+.2, z+9*sin(angle), 6, 7, 3.6, angle, (236, 214, 176), foundation=4)
        for k in range(4):
            px, pz = x+RNG.uniform(-16, 16), z+RNG.choice([-9, 10])
            if road_distance(px, pz) > 8:
                cypress(leaves, wood, px, elevation(px, pz), pz, RNG.uniform(8, 12))
    # White villages on the slopes beyond the bays.
    for cx, cz, count, spread in [(-860, -345, 46, 90), (720, -355, 42, 75), (40, -560, 34, 80)]:
        for _ in range(count):
            x, z = cx+RNG.gauss(0, spread), cz+RNG.gauss(0, spread*.42)
            if coast(x, z) < 12:
                continue
            w, d, h, angle = RNG.uniform(8, 14), RNG.uniform(7, 10), RNG.uniform(5, 9), RNG.uniform(-.3, .3)
            y = elevation(x, z)
            block(walls, x, y-4, z, w, h+4, d, angle, RNG.choice([(246, 240, 226), (240, 222, 190), (236, 204, 164)]))
            block(walls, x, y+h, z, w+.8, 1.1, d+.8, angle, TILES)
    for _ in range(16):
        x, z = RNG.uniform(-700, 900), RNG.uniform(300, 900)
        boat(details, x, z, RNG.uniform(-.6, .6)+RNG.choice((0, pi)), RNG.uniform(8, 13), RNG.choice([(248, 246, 238), (44, 88, 128), (190, 66, 56)]), True)
    for (x, z), (u, v) in zip(SHORE, SHORE[1:]):
        if not -640 < x < 620 or beachness(x, z) > .25 or harbour(x, z) > .5:
            continue
        span = hypot(u-x, v-z)
        for k in range(max(1, round(span/3.4))):
            t, out = k*3.4/span, RNG.uniform(-3.2, 2.2)
            px, pz = x+(u-x)*t-(v-z)/span*out, z+(v-z)*t+(u-x)/span*out
            if road_distance(px, pz) > 9 and RNG.random() < .8:
                boulder(details, px, SEA+max(0, -out)*.35, pz, RNG.uniform(.8, 2.5), (202, 182, 146))


def export_world():
    terrain, asphalt, verges, details, water, foam, leaves, wood, blooms, walls = [Mesh() for _ in range(10)]
    terrain_mesh(terrain)
    sea_mesh(water, foam)
    road_mesh(COURSE, asphalt, details, verges)
    promenade(walls, wood, leaves, details)
    village(walls, leaves, wood)
    beach(details, wood, leaves, walls)
    capes(details, walls, wood, leaves)
    bridge(details)
    roadside(details, leaves, wood, blooms, walls)
    groves(leaves, wood, blooms, details)
    countryside(walls, leaves, wood, details)
    sign(walls)
    write_world(DESTINATION, "Costa Serena", COURSE, [
        ("Küste und Berge", terrain, .95, False, "grass"), ("Asphalt", asphalt, .99, False, "asphalt"),
        ("Bankett", verges, 1, False), ("Kai, Mauern und Felsen", details, .90, True),
        ("Meer", water, .30, False), ("Brandung", foam, .85, True), ("Mittelmeervegetation", leaves, .95, True),
        ("Holz und Stämme", wood, .92, True), ("Blüten", blooms, 1, True), ("Häuser", walls, .93, True),
    ])
    for name, mesh in [("terrain", terrain), ("details", details), ("water", water), ("leaves", leaves), ("wood", wood), ("walls", walls), ("blooms", blooms)]:
        print(f"  {name}: {len(mesh.pos)//3:,}")


if __name__ == "__main__":
    export_world()
