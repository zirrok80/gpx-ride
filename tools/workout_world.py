"""Shared geometry and GLB export for the built-in workout worlds."""

from array import array
from bisect import bisect_right
import json
from math import cos, hypot, pi, sin, sqrt
from random import Random
from struct import pack
import sys
from zlib import compress, crc32


ROAD_WIDTH = 6.4


def shade(rgb, factor):
    return tuple(min(255, max(0, v * factor)) for v in rgb)


def mix(a, b, t):
    return tuple(x + (y - x) * t for x, y in zip(a, b))


def clamp(t):
    return max(0.0, min(1.0, t))


def smooth(t):
    t = clamp(t)
    return t * t * (3 - 2 * t)


def normalize(x, y, z):
    size = sqrt(x*x + y*y + z*z)
    return (x/size, y/size, z/size) if size else (0, 1, 0)


def closed_spline(control):
    points = []
    for i in range(len(control)):
        a, b, c, d = [control[j % len(control)] for j in range(i - 1, i + 3)]
        for step in range(60):
            t = step / 60
            points.append(tuple(0.5 * (2*q + (-p+r)*t + (2*p-5*q+4*r-s)*t*t
                                       + (-p+3*q-3*r+s)*t*t*t)
                                for p, q, r, s in zip(a, b, c, d)))
    points.append(points[0])
    return points


class Course:
    """Closed, evenly sampled riding line in the horizontal plane."""

    def __init__(self, control):
        points = closed_spline(control)
        cumulative = [0.0]
        for (x, z), (nx, nz) in zip(points, points[1:]):
            cumulative.append(cumulative[-1] + hypot(nx - x, nz - z))
        self.length = cumulative[-1]
        count = round(self.length / 1.65)
        self.track = []
        for i in range(count):
            meters = i / count * self.length
            step = bisect_right(cumulative, meters) - 1
            f = (meters - cumulative[step]) / (cumulative[step + 1] - cumulative[step])
            self.track.append(mix(points[step], points[step + 1], f))
        self.samples = self.track[::4]

    def point(self, i, lateral=0.0, height=0.0):
        """Positive lateral offsets are to the rider's right."""
        x, z = self.track[i % len(self.track)]
        bx, bz = self.track[(i - 1) % len(self.track)]
        ax, az = self.track[(i + 1) % len(self.track)]
        dx, _, dz = normalize(ax - bx, 0, az - bz)
        return (x - dz * lateral, height, z + dx * lateral)

    def distance(self, x, z):
        return sqrt(min((x-u)**2 + (z-v)**2 for u, v in self.samples))


class Mesh:
    def __init__(self):
        self.pos = array("f")
        self.normals = array("f")
        self.colors = array("B")
        self.uv = array("f")
        self.indices = array("I")

    def vertex(self, point, normal, color, uv=(0, 0)):
        index = len(self.pos) // 3
        self.pos.extend(point)
        self.normals.extend(normal)
        self.colors.extend((*[round(255 * (clamp(c / 255))**2.05) for c in color], 255))
        self.uv.extend(uv)
        return index

    def face(self, points, color):
        a, b, c = points[:3]
        u, v = (tuple(q-p for q, p in zip(k, a)) for k in (b, c))
        normal = normalize(u[1]*v[2]-u[2]*v[1], u[2]*v[0]-u[0]*v[2], u[0]*v[1]-u[1]*v[0])
        start = len(self.pos) // 3
        for point in points:
            self.vertex(point, normal, color)
        for i in range(1, len(points) - 1):
            self.indices.extend((start, start + i, start + i + 1))


def strip(course, mesh, left, right, y, color, textured=False):
    for i in range(len(course.track) + 1):
        for lateral in [left, right]:
            uv = (lateral/3, i/len(course.track)*round(course.length/3)) if textured else (0, 0)
            mesh.vertex(course.point(i, lateral, y), (0, 1, 0), color, uv)
    start = len(mesh.pos)//3 - (len(course.track)+1)*2
    for i in range(start, start + len(course.track)*2, 2):
        mesh.indices.extend((i, i+1, i+2, i+1, i+3, i+2))


def road_mesh(course, road, details, shoulder):
    strip(course, road, -ROAD_WIDTH/2, ROAD_WIDTH/2, 0, (227, 228, 230), True)
    strip(course, shoulder, -4.55, 4.55, -.045, (145, 135, 105))
    for lateral in [-2.96, 2.96]:
        strip(course, details, lateral-.044, lateral+.044, .014, (218, 220, 210))
    for i in range(0, len(course.track)-2, 8):
        points = [course.point(k, v, .016) for k, v in [(i,-.065), (i,.065), (i+2,.065), (i+2,-.065)]]
        details.face(points, (218, 215, 187))
    for offset in range(5, 13):
        lateral = -3.2 + offset*.48
        points = [course.point(k, v, .02) for k, v in [(0,lateral), (0,lateral+.40), (1,lateral+.40), (1,lateral)]]
        details.face(points, (214, 217, 207))


def box(mesh, x, y, z, w, h, d, color):
    a, b, c, e = x-w*.5, x+w*.5, z-d*.5, z+d*.5
    top = y+h
    mesh.face([(a,top,c), (a,top,e), (b,top,e), (b,top,c)], shade(color, 1.09))
    mesh.face([(a,y,e), (a,y,c), (a,top,c), (a,top,e)], shade(color, .82))
    mesh.face([(b,y,c), (b,y,e), (b,top,e), (b,top,c)], color)
    mesh.face([(a,y,c), (b,y,c), (b,top,c), (a,top,c)], shade(color, .94))
    mesh.face([(b,y,e), (a,y,e), (a,top,e), (b,top,e)], shade(color, .89))


def png_texture(grass=False):
    def chunk(kind, data):
        return pack(">I", len(data)) + kind + data + pack(">I", crc32(kind+data))

    size = 128
    image = bytearray()
    noise = Random(48)
    for row in range(size):
        image.append(0)
        for col in range(size):
            grain = noise.gauss(0,8) + 3*sin(row*2*pi/size*3)*cos(col*2*pi/size*5)
            if grass:
                grain += 5*sin(row*2*pi/size*14)*cos(col*2*pi/size*11)
                value = max(209,min(255,round(239+grain)))
                image.extend((value, value, value))
            else:
                value = max(61,min(119,round(90+grain)))
                image.extend((value, value+1, value+3))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR",pack(">IIBBBBB",size,size,8,2,0,0,0))
            + chunk(b"IDAT",compress(image,9))+chunk(b"IEND",b""))


def write_world(destination, title, course, layers):
    binary = bytearray()
    views, accessors, primitives, materials = [], [], [], []

    def buffer(data, target=None):
        binary.extend(b"\0" * (-len(binary)%4))
        view = {"buffer":0, "byteOffset":len(binary), "byteLength":len(data)}
        if target:
            view["target"] = target
        binary.extend(data)
        views.append(view)
        return len(views)-1

    def accessor(data, component, count, kind, target=34962, **extra):
        if sys.byteorder != "little":
            data = array(data.typecode,data)
            data.byteswap()
        accessors.append({"bufferView":buffer(data.tobytes(),target), "componentType":component,
                          "count":count, "type":kind, **extra})
        return len(accessors)-1

    for name, mesh, roughness, two_sided, *texture in layers:
        count = len(mesh.pos)//3
        attrs = {
            "POSITION":accessor(mesh.pos,5126,count,"VEC3",
                min=[min(mesh.pos[i::3]) for i in range(3)], max=[max(mesh.pos[i::3]) for i in range(3)]),
            "NORMAL":accessor(mesh.normals,5126,count,"VEC3"),
            "COLOR_0":accessor(mesh.colors,5121,count,"VEC4",normalized=True),
        }
        pbr = {"roughnessFactor":roughness,"metallicFactor":0}
        if texture:
            pbr["baseColorTexture"] = {"index":["asphalt", "grass"].index(texture[0])}
            attrs["TEXCOORD_0"] = accessor(mesh.uv,5126,count,"VEC2")
        materials.append({"name":name,"doubleSided":two_sided,"pbrMetallicRoughness":pbr})
        primitives.append({"attributes":attrs, "material":len(materials)-1,
                           "indices":accessor(mesh.indices,5125,len(mesh.indices),"SCALAR",34963)})

    textures = [buffer(png_texture()), buffer(png_texture(grass=True))]
    binary.extend(b"\0" * (-len(binary)%4))
    gltf = {"asset":{"version":"2.0","generator":f"GPX Ride · {title}"}, "scene":0, "scenes":[{"nodes":[0]}],
            "nodes":[{"mesh":0,"name":title}], "meshes":[{"primitives":primitives}],
            "materials":materials, "textures":[{"source":i,"sampler":0} for i in range(len(textures))],
            "samplers":[{"magFilter":9729,"minFilter":9987,"wrapS":10497,"wrapT":10497}],
            "images":[{"bufferView":texture,"mimeType":"image/png"} for texture in textures],
            "buffers":[{"byteLength":len(binary)}], "bufferViews":views, "accessors":accessors}
    encoded = json.dumps(gltf,separators=(",",":")).encode()
    encoded += b" " * (-len(encoded)%4)
    destination.mkdir(parents=True,exist_ok=True)
    with (destination/"model.glb").open("wb") as file:
        file.write(pack("<4sII",b"glTF",2,28+len(encoded)+len(binary)))
        file.write(pack("<I4s",len(encoded),b"JSON"))
        file.write(encoded)
        file.write(pack("<I4s",len(binary),b"BIN\0"))
        file.write(binary)
    with (destination/"track.bin").open("wb") as file:
        file.write(pack(">di",course.length,len(course.track)+1))
        for x,z in course.track+[course.track[0]]:
            file.write(pack(">ff",x,z))
    vertices = sum(len(layer[1].pos)//3 for layer in layers)
    print(f"{title}: {course.length:.1f} m, {vertices:,} vertices, {(destination/'model.glb').stat().st_size/1e6:.1f} MB")
