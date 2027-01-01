"""Build the original Silbersee workout world and its closed camera path."""

from math import atan2, cos, exp, hypot, pi, sin
from pathlib import Path
from random import Random

from workout_world import Course, Mesh, box, clamp, mix, normalize, road_mesh, shade, smooth, write_world


ROOT = Path(__file__).resolve().parents[1]
DESTINATION = ROOT / "app/src/main/assets/workout-silbersee"
RNG = Random(52347)
WATER = -.89
CONTROL = [
    (88, 42), (88, -2), (82, -54), (76, -105), (52, -157),
    (1, -190), (-82, -179), (-140, -139), (-170, -74), (-150, -8),
    (-158, 59), (-152, 116), (-110, 169), (-50, 187), (12, 177), (53, 166),
    (80, 137), (79, 86),
]

COURSE = Course(CONTROL)
TRACK = COURSE.track
track_point = COURSE.point
distance_to_course = COURSE.distance


def shore(x, z):
    u, v = (x + 29) / 106, (z + 11) / 142
    angle = atan2(v, u)
    edge = 1 + .055*sin(3*angle + .4) + .038*cos(5*angle)
    return (hypot(u, v) - edge) * 112


def island(x, z):
    return (hypot((x + 38) / 14, (z + 27) / 10) - 1) * 11


def wave(x, z):
    return sin(x*.039+z*.028)*cos(z*.026-x*.017)


PEAKS = [
    (-590, -1010, 480, 218, 350), (-240, -870, 580, 188, 280),
    (120, -980, 710, 240, 280), (360, -1120, 560, 165, 280),
    (700, -620, 425, 210, 267), (870, -190, 325, 280, 280),
    (-730, -250, 330, 300, 290), (-680, 440, 305, 255, 325),
    (220, 770, 470, 340, 340), (720, 690, 390, 280, 280),
]


def elevation(x, z, distance=None):
    bank = max(shore(x, z), -island(x, z))
    hills = smooth((bank-5) / 32)
    near_height = -.46 + hills*(1.9 + 1.65*wave(x, z) + .46*sin(x*.098-z*.071))
    ground = -3.1 + (near_height + 3.1)*smooth((bank+14) / 20)
    outer = smooth((hypot(x*.94, z) - 203) / 290)
    if outer:
        ridges = 0.0
        for cx, cz, peak, sx, sz in PEAKS:
            dx, dz = x - cx, z - cz
            profile = (abs(dx) / sx)**1.37 + (abs(dz) / sz)**1.54
            ridges += peak * exp(-profile * 1.38)
        detail = sin(x*.023 + z*.009)*cos(z*.019) + .42*cos(x*.063-z*.078)
        ground += outer * (.83*ridges + detail * min(29, ridges * .17))
    if abs(x) < 198 and abs(z) < 211:
        d = distance if distance is not None else distance_to_course(x, z)
        ground = -.23 + (ground + .23) * smooth((d - 5) / 21)
    return ground


def terrain_mesh(mesh):
    axis = list(range(-256, 257, 4))
    outer = [272, 292, 316, 344, 376, 414, 455, 502, 551, 602, 656, 711, 768,
             829, 890, 953, 1018, 1085, 1154, 1225, 1298, 1374, 1453, 1534, 1617, 1702]
    axis = [-x for x in reversed(outer)] + axis + outer
    heights = [[elevation(x, z) for x in axis] for z in axis]
    for j, z in enumerate(axis):
        for i, x in enumerate(axis):
            y = heights[j][i]
            i0, i1 = max(0, i - 1), min(len(axis) - 1, i + 1)
            j0, j1 = max(0, j - 1), min(len(axis) - 1, j + 1)
            normal = normalize(-(heights[j][i1]-heights[j][i0])/(axis[i1]-axis[i0]), 1,
                               -(heights[j1][i]-heights[j0][i])/(axis[j1]-axis[j0]))
            variation = clamp(.48 + .29*wave(x, z) + .13*sin(x*.11+z*.08) + RNG.uniform(-.12, .12))
            meadow = mix((69, 111, 63), (135, 162, 85), variation)
            if y < -.25:
                meadow = mix((128, 124, 92), meadow, smooth((y-WATER+.15) / 1.3))
            if y > 25:
                meadow = mix(meadow, (68, 104, 78), smooth((y-25) / 83))
            if y > 120:
                rock = mix((107, 118, 127), (157, 151, 145), variation)
                meadow = mix(meadow, rock, smooth((y-150) / 200 + (1-normal[1])*.45))
            if y > 325:
                snow = smooth((y-354)/88 + (normal[1]-.78)*.84 + variation*.3)
                meadow = mix(meadow, (223, 231, 236), snow)
            mesh.vertex((x, y, z), normal, meadow, (x/5, z/5))
    size = len(axis)
    for j in range(size - 1):
        for i in range(size - 1):
            a = j * size + i
            mesh.indices.extend((a, a+size, a+1, a+1, a+size, a+size+1))


def water_mesh(mesh, glints):
    width = 79
    for j in range(97):
        for i in range(width):
            x, z = -181+i*4, -203+j*4
            depth = smooth(-shore(x, z)/35)
            color = mix((52, 144, 145), (38, 108, 157), depth)
            color = shade(color, 1+.08*sin(.17*z+.07*x)+.07*wave(x, z)+RNG.uniform(-.035, .035))
            mesh.vertex((x, WATER, z), (0, 1, 0), color)
    for j in range(96):
        for i in range(width - 1):
            a = j*width+i
            mesh.indices.extend((a, a+width, a+1, a+1, a+width, a+width+1))
    for _ in range(330):
        x, z = RNG.uniform(-135, 76), RNG.uniform(-151, 125)
        if shore(x, z) > -15 or island(x, z) < 3:
            continue
        width = RNG.uniform(.8, 5.2)
        y = WATER + .012
        glints.face([(x-width,y,z), (x,y,z+.13), (x+width,y,z), (x,y,z-.11)],
                    RNG.choice([(96, 160, 177), (108, 169, 180), (78, 144, 164)]))


def conifer(mesh, wood, x, y, z, height, radius):
    tint = RNG.choice([(51, 91, 62), (43, 82, 60), (60, 101, 69), (66, 104, 69), (48, 86, 66)])
    if height > 7:
        box(wood, x, y-.3, z, radius*.18, height*.46, radius*.18, (100, 79, 56))
    rotation = RNG.random()*pi
    tiers = [(0.23, .42, 1), (.43, .43, .81), (.65, .35, .59)]
    for tier, (floor, rise, scale) in enumerate(tiers):
        tips = []
        for i in range(7):
            angle = rotation + i*2*pi/7
            r = radius * scale * RNG.uniform(.86, 1.14)
            tips.append((x+r*cos(angle), y+height*floor+RNG.uniform(-.45, .35), z+r*sin(angle)))
        top = (x + .12*radius, y+height*(floor+rise), z - .17*radius)
        for i, a in enumerate(tips):
            b = tips[(i+1) % len(tips)]
            factor = .78 + i*.043 + tier*.065 + RNG.uniform(-.06,.07)
            mesh.face([a, top, b], shade(tint, factor))
            mesh.face([b, (x, y+height*(floor-.09), z), a], shade(tint, factor*.74))


def foliage_mesh(foliage, wood, flowers, stones):
    for _ in range(1100):
        x, z = RNG.uniform(-475, 460), RNG.uniform(-461, 440)
        if shore(x, z) < 2 and island(x, z) > 0:
            continue
        course = distance_to_course(x, z)
        if course < 9 or (x > 69 and z > 55 and x < 128 and z < 153):
            continue
        if 28 < x < 89 and -70 < z < 115:
            continue
        cluster = .54 + .25*sin(x*.035+z*.008) + .24*cos(z*.039-x*.02)
        if RNG.random() > cluster:
            continue
        height = RNG.uniform(5.1, 13.2)
        conifer(foliage, wood, x, elevation(x, z, course), z, height, height * RNG.uniform(.20, .29))
    for x, z, height in [(115,120,13), (122,96,10), (109,18,8), (113,-22,13), (12,124,9), (-42,-29,12),
                         (-34,-25,8), (-47,-26,7), (-37,-32,7), (-26,-30,6)]:
        if distance_to_course(x,z) > 8:
            conifer(foliage, wood, x, elevation(x,z), z, height, height*.25)
    for _ in range(165):
        i = RNG.randrange(len(TRACK))
        side = -1 if RNG.random() < .5 else 1
        x, _, z = track_point(i, side * RNG.uniform(7, 24))
        if elevation(x, z) < WATER + .2:
            continue
        color = RNG.choice([(236,202,79),(224,214,177),(157,128,193),(226,219,168)])
        for _ in range(RNG.randint(6, 14)):
            px, pz = x+RNG.uniform(-1.75,1.75), z+RNG.uniform(-1.75,1.75)
            if distance_to_course(px, pz) < 5.5:
                continue
            y = elevation(px,pz)
            height, width = RNG.uniform(.21,.56), RNG.uniform(.13,.21)
            flowers.face([(px-width,y,pz), (px+width,y,pz), (px+.06,y+height,pz)], (104,132,64))
            flowers.face([(px-width*.7,y+height*.83,pz), (px+.06,y+height+.09,pz+.03),
                          (px+width*.7,y+height*.81,pz)], shade(color, RNG.uniform(.77,1.08)))
    for _ in range(115):
        x, z = RNG.uniform(-161,98), RNG.uniform(-162,146)
        if -.5 < shore(x,z) < 8 and distance_to_course(x,z) > 6:
            y = elevation(x,z)-.13
            size = RNG.uniform(.35,1.1)
            rock = (138, 139, 128)
            stones.face([(x-size,y,z), (x,y+size*.7,z+.16), (x,y,z-size)], shade(rock,.88))
            stones.face([(x,y,z-size), (x,y+size*.7,z+.16), (x+size,y,z)], rock)
            stones.face([(x+size,y,z), (x,y+size*.7,z+.16), (x,y,z+size)], shade(rock,1.1))
            stones.face([(x,y,z+size), (x,y+size*.7,z+.16), (x-size,y,z)], shade(rock,.93))


def trail_sign(wood, surfaces):
    letters = {
        "S": ["111","100","111","001","111"], "I": ["111","010","010","010","111"],
        "L": ["100","100","100","100","111"], "B": ["110","101","110","101","110"],
        "E": ["111","100","110","100","111"], "R": ["110","101","110","101","101"],
    }
    i = 13
    lateral = 6.7
    x, _, z = track_point(i, lateral)
    before = track_point(i-1, lateral)
    dx, _, dz = normalize(x-before[0],0,z-before[2])
    base = elevation(x,z)

    def panel(left, lower, right, upper, depth):
        return [(x-dz*u-dx*depth, base+v, z+dx*u-dz*depth)
                for u,v in [(left,lower),(right,lower),(right,upper),(left,upper)]]

    for offset in (-1.03,1.03):
        px, _, pz = track_point(i,lateral+offset)
        box(wood, px, base-.2, pz, .14, 2.45, .16, (116,98,69))
    wood.face(panel(-1.48,1.22,1.48,2.29,.04),(166,135,94))
    surfaces.face(panel(-1.39,1.30,1.39,2.21,.06),(49,89,75))
    for j,c in enumerate("SILBERSEE"):
        for row, pattern in enumerate(letters[c]):
            for col, ink in enumerate(pattern):
                if ink == "1":
                    left = -.98 + (j*4+col)*.056
                    y = 1.77 + (4-row)*.056
                    surfaces.face(panel(left,y,left+.056,y+.056,.073),(236,229,199))
    for row in range(2):
        points = [(-.54+n*.072,1.52+row*.088+.029*sin(n*pi/3)) for n in range(16)]
        for (u,y),(v,ny) in zip(points,points[1:]):
            faces = panel(u,y,v,ny+.025,.074)
            faces[1] = (faces[1][0],base+ny,faces[1][2])
            faces[3] = (faces[3][0],base+y+.025,faces[3][2])
            surfaces.face(faces,(138,197,196))


def landmark_mesh(wood, surfaces):
    # A shore-side timber boathouse in sight from the first bend.
    x, z = 57, -22
    deck = -.19
    box(wood, x-4.5, deck, z, 17, .23, 12, (163,133,96))
    for px in (x-12, x-6, x, x+3):
        for pz in (z-5.1, z+5.1):
            box(wood, px, -4.0, pz, .32, 3.65, .32, (105,91,64))
    for step in range(25):
        box(wood, x-12.5+step*.67, deck+.23, z, .61, .045, 11.6,
            shade((166,139,101), RNG.uniform(.91,1.08)))
    wall = (166, 112, 78)
    y = deck + .3
    box(wood, x, y, z, 9.5, 3.25, 7.6, wall)
    for step in range(8):
        box(wood, x+4.77, y+.28+step*.37, z, .045, .12, 7.55, shade(wall,.83+step*.019))
    roof_base, ridge = y+3.25, y+5.45
    a, b, c, d = x-5.25, x+5.25, z-4.35, z+4.35
    roof = (130,68,57)
    surfaces.face([(a,roof_base,c),(a,ridge,z),(b,ridge,z),(b,roof_base,c)], shade(roof,.90))
    surfaces.face([(a,ridge,z),(a,roof_base,d),(b,roof_base,d),(b,ridge,z)], roof)
    for px in (a+.45, b-.45):
        surfaces.face([(px,roof_base,c),(px,roof_base,d),(px,ridge,z)], shade(wall,.81))
    for k in range(15):
        px = a+.14+k*.73
        surfaces.face([(px,roof_base+.02,d),(px,ridge+.025,z),
                       (px+.035,ridge+.025,z),(px+.035,roof_base+.02,d)], shade(roof,.72))
    for wz in (z-2.2,z+2.2):
        box(wood, x+4.80, y+1.23, wz, .10, 1.23, 1.35, (224,208,169))
        box(surfaces, x+4.88, y+1.34, wz, .06, 1.01, 1.13, (58,83,91))
        box(wood, x+4.93, y+1.80, wz, .06, .08, 1.15, (224,208,169))
        box(wood, x+4.93, y+1.34, wz, .06, 1.02, .08, (224,208,169))
    box(wood, x+4.85, y, z, .14, 2.27, 1.4, (100,68,48))
    # Low lakeside fence and route posts.
    for begin, end, side in [(4,57,-1), (146,172,-1), (382,406,-1), (510,535,-1)]:
        for i in range(begin, min(end, len(TRACK)-4), 5):
            px, _, pz = track_point(i, side*4.65)
            box(wood, px, -.34, pz, .16, 1.59, .16, (129,104,75))
            for h in (.48, .94):
                wood.face([track_point(k, side*4.65, level) for k,level in
                           [(i,h), (i+5,h), (i+5,h+.13), (i,h+.13)]], (160,135,97))
    for i in range(21,len(TRACK),32):
        for side in [-1, 1]:
            px, _, pz = track_point(i, side*4.63)
            box(surfaces, px, -.29, pz, .095, 1.07, .13, (205,209,187))
            box(surfaces, px, .55, pz, .101, .19, .136, (65,67,62))
    for bx,bz,angle in [(43,5,.36), (38,-18,1.21), (-51,-69,-.61)]:
        length, width = 2.45, .63
        def boat(along, cross, y):
            return (bx+along*cos(angle)-cross*sin(angle), y, bz+along*sin(angle)+cross*cos(angle))
        rim = [boat(along,cross,WATER+.42) for along,cross in
               [(-length,0), (-.8,-width), (1.42,-.49), (1.94,0), (1.42,.49), (-.8,width)]]
        hull = (153,77,60) if bx > 0 else (216,206,171)
        for i,p in enumerate(rim):
            surfaces.face([p, rim[(i+1)%6], (bx,WATER-.13,bz)], hull)
        surfaces.face(list(reversed(rim)), (132,114,83))
    trail_sign(wood, surfaces)


def export_world(destination):
    terrain, asphalt, verges, features, water, waves, trees, timber, flowers = [Mesh() for _ in range(9)]
    terrain_mesh(terrain)
    water_mesh(water, waves)
    road_mesh(COURSE, asphalt, features, verges)
    foliage_mesh(trees, timber, flowers, features)
    landmark_mesh(timber, features)
    write_world(destination, "Silbersee", COURSE, [
        ("Talmulde und Berge", terrain, .94, False, "grass"), ("Asphalt", asphalt, .99, False, "asphalt"),
        ("Bankett", verges, 1, False), ("Markierungen und Uferdetails", features, .90, True),
        ("Silbersee", water, .36, False), ("Licht auf dem Wasser", waves, .62, False),
        ("Fichtenwald", trees, .95, True), ("Holz", timber, .91, True),
        ("Bergwiese", flowers, 1, True),
    ])


if __name__ == "__main__":
    export_world(DESTINATION)
