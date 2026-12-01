"""Blender script: one bubble world (Unity points.bytes + panorama_soft.png) as a GLB for the PICO portal.

Usage:
  Blender --background --factory-startup --python export_bubble.py -- \
      <points.bytes> <panorama_soft.png> <out.glb> <name> <stride>

points.bytes (BubbleWorldData.cs): "MSPC", int32 version 1, int32 count, float32 eyeHeight, float32 maxRadius,
count x {float32 x, y, z, half size, byte r, g, b, a}, Unity frame, metres, sorted near to far.

Every <stride>-th point is kept and drawn sqrt(stride) times larger, so coverage matches the full scan with
fewer quads. Each point is a quad facing the scan centre (as BubbleWorldData.BuildLayerMesh), coloured from a
4 x 4 soft round block of an atlas (PointCloudFx.BlobAlpha). The sky is the inward panorama sphere with the
same equirect mapping (u = 0.5 + atan2(x, z) / 2pi, v = 0.5 + asin(y) / pi). Materials are unlit (KHR_materials_unlit)
so the room lighting does not change them, like Unity's URP/Unlit points.

glTF frame: Unity (x, y, z) becomes (x, y, -z), so the scan's forward (the big tree) is -Z, PICO's forward.
"""
import json
import math
import os
import struct
import sys

import bpy
import numpy as np

points_path, sky_path, out, name, stride = sys.argv[sys.argv.index("--") + 1:]
stride = int(stride)

bpy.ops.wm.read_factory_settings(use_empty=True)

data = open(points_path, "rb").read()
assert data[:4] == b"MSPC"
version, count, eye_height, max_radius = struct.unpack("<iiff", data[4:20])
record = np.dtype([("x", "<f4"), ("y", "<f4"), ("z", "<f4"), ("s", "<f2"),
                   ("r", "u1"), ("g", "u1"), ("b", "u1"), ("a", "u1")])
cloud = np.frombuffer(data, dtype=record, count=count, offset=20)[::stride]
n = len(cloud)
centre = np.stack([cloud["x"], cloud["y"], cloud["z"]], axis=1).astype(np.float64)
sizes = cloud["s"].astype(np.float64) * math.sqrt(stride)

# Quad axes facing the scan centre, turned by a per-point angle (Unity: Hash01(i) * pi / 2).
to_centre = -centre / np.maximum(np.linalg.norm(centre, axis=1, keepdims=True), 1e-6)
helper = np.where(np.abs(to_centre[:, 1:2]) > 0.95, [[0, 0, 1]], [[0, 1, 0]])
t = np.cross(helper, to_centre)
t /= np.maximum(np.linalg.norm(t, axis=1, keepdims=True), 1e-9)
b = np.cross(to_centre, t)
angle = np.random.default_rng(7).random(n) * math.pi * 0.5
ca, sa = np.cos(angle)[:, None], np.sin(angle)[:, None]
half = (sizes * 0.5)[:, None]
tr = (t * ca + b * sa) * half
br = (-t * sa + b * ca) * half
corners = np.stack([centre - tr - br, centre + tr - br, centre + tr + br, centre - tr + br], axis=1).reshape(-1, 3)


def to_blender(unity):
    # glTF (x, y, -z) is Blender (x, z, y) once the exporter turns Blender Z-up into glTF Y-up.
    return np.stack([unity[:, 0], unity[:, 2], unity[:, 1]], axis=1)


# Colour atlas: one 4 x 4 soft round block per point, 512 blocks per row, rows from the bottom (Blender images).
width = 2048
per_row = width // 4
rows = (n + per_row - 1) // per_row
height = 1
while height < rows * 4:
    height *= 2
blob = np.array([[0.05, 0.35, 0.35, 0.05], [0.35, 1, 1, 0.35], [0.35, 1, 1, 0.35], [0.05, 0.35, 0.35, 0.05]])
pixels = np.zeros((height, width, 4), dtype=np.float32)
colours = np.stack([cloud["r"], cloud["g"], cloud["b"]], axis=1).astype(np.float32) / 255.0
index = np.arange(n)
bx = (index % per_row) * 4
by = (index // per_row) * 4
for yy in range(4):
    for xx in range(4):
        pixels[by + yy, bx + xx, :3] = colours
        pixels[by + yy, bx + xx, 3] = blob[yy, xx]
image = bpy.data.images.new(name + "_Colours", width, height, alpha=True)
image.colorspace_settings.name = "sRGB"
image.pixels.foreach_set(pixels.ravel())
image.filepath_raw = os.path.join(os.path.dirname(out), name + "_colours.png")
image.file_format = "PNG"
image.save()

u0 = (bx + 0.5) / width
u1 = (bx + 3.5) / width
v0 = (by + 0.5) / height
v1 = (by + 3.5) / height
uvs = np.stack([np.stack([u0, v0], 1), np.stack([u1, v0], 1), np.stack([u1, v1], 1), np.stack([u0, v1], 1)], axis=1).reshape(-1, 2)

mesh = bpy.data.meshes.new(name + "_Points")
verts = to_blender(corners)
mesh.vertices.add(len(verts))
mesh.vertices.foreach_set("co", verts.astype(np.float32).ravel())
loops = np.arange(n * 4, dtype=np.int32)
mesh.loops.add(len(loops))
mesh.loops.foreach_set("vertex_index", loops)
mesh.polygons.add(n)
mesh.polygons.foreach_set("loop_start", np.arange(0, n * 4, 4, dtype=np.int32))
mesh.polygons.foreach_set("loop_total", np.full(n, 4, dtype=np.int32))
uv_layer = mesh.uv_layers.new(name="UVMap")
uv_layer.data.foreach_set("uv", uvs.astype(np.float32).ravel())
mesh.update(calc_edges=True)
points_obj = bpy.data.objects.new(name + "Points", mesh)
bpy.context.scene.collection.objects.link(points_obj)


def world_material(material_name, img, clip):
    material = bpy.data.materials.new(material_name)
    material.use_nodes = True
    material.use_backface_culling = False
    nodes, links = material.node_tree.nodes, material.node_tree.links
    shader = next(node for node in nodes if node.type == "BSDF_PRINCIPLED")
    tex = nodes.new("ShaderNodeTexImage")
    tex.image = img
    links.new(tex.outputs["Color"], shader.inputs["Base Color"])
    if clip:
        less = nodes.new("ShaderNodeMath")
        less.operation = "LESS_THAN"
        less.inputs[1].default_value = 0.3
        links.new(tex.outputs["Alpha"], less.inputs[0])
        invert = nodes.new("ShaderNodeMath")
        invert.operation = "SUBTRACT"
        invert.inputs[0].default_value = 1.0
        links.new(less.outputs[0], invert.inputs[1])
        links.new(invert.outputs[0], shader.inputs["Alpha"])
    shader.inputs["Roughness"].default_value = 1.0
    return material


points_obj.data.materials.append(world_material(name + "_PointsMaterial", image, True))

# Sky: inward sphere a little beyond the farthest point, at most Unity's SkyMaxRadius (80 m).
radius = min(max_radius * 1.05, 80.0)
lon_steps, lat_steps = 96, 48
sky_verts, sky_uvs, faces = [], [], []
for j in range(lat_steps + 1):
    lat = (j / lat_steps - 0.5) * math.pi
    for i in range(lon_steps + 1):
        lon = (i / lon_steps - 0.5) * math.pi * 2
        unity = (math.sin(lon) * math.cos(lat) * radius, math.sin(lat) * radius, math.cos(lon) * math.cos(lat) * radius)
        sky_verts.append((unity[0], unity[2], unity[1]))
        sky_uvs.append((0.5 + math.atan2(unity[0], unity[2]) / (2 * math.pi) if i not in (0, lon_steps) else i / lon_steps,
                        0.5 + math.asin(max(-1.0, min(1.0, unity[1] / radius))) / math.pi))
for j in range(lat_steps):
    for i in range(lon_steps):
        a = j * (lon_steps + 1) + i
        faces.append((a, a + 1, a + lon_steps + 2, a + lon_steps + 1))
sky_mesh = bpy.data.meshes.new(name + "_Sky")
sky_mesh.from_pydata(sky_verts, [], faces)
sky_uv = sky_mesh.uv_layers.new(name="UVMap")
for poly in sky_mesh.polygons:
    for li in poly.loop_indices:
        sky_uv.data[li].uv = sky_uvs[sky_mesh.loops[li].vertex_index]
sky_obj = bpy.data.objects.new(name + "Sky", sky_mesh)
bpy.context.scene.collection.objects.link(sky_obj)
sky_image = bpy.data.images.load(sky_path)
sky_obj.data.materials.append(world_material(name + "_SkyMaterial", sky_image, False))

bpy.ops.export_scene.gltf(
    filepath=out, export_format="GLB", export_yup=True, export_image_format="AUTO",
    export_normals=False, export_animations=False, export_cameras=False, export_lights=False,
)


def patch(path):
    with open(path, "rb") as f:
        raw = f.read()
    length = struct.unpack("<I", raw[12:16])[0]
    doc = json.loads(raw[20:20 + length])
    rest = raw[20 + length:]
    # Unlit like Unity's URP/Unlit points; a renderer without KHR_materials_unlit still lights the base colour.
    for mat in doc["materials"]:
        pbr = mat["pbrMetallicRoughness"]
        pbr["baseColorFactor"] = [1.0, 1.0, 1.0, 1.0]
        pbr["metallicFactor"] = 0.0
        pbr["roughnessFactor"] = 1.0
        mat.pop("emissiveTexture", None)
        mat.pop("emissiveFactor", None)
        mat.setdefault("extensions", {})["KHR_materials_unlit"] = {}
    used = doc.setdefault("extensionsUsed", [])
    if "KHR_materials_unlit" not in used:
        used.append("KHR_materials_unlit")
    doc.setdefault("extras", {})["moodium"] = {"eyeHeight": eye_height, "maxRadius": max_radius, "points": n}
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    body = struct.pack("<I", len(text)) + b"JSON" + text + rest
    with open(path, "wb") as f:
        f.write(raw[:8] + struct.pack("<I", 12 + len(body)) + body)


patch(out)
print(f"EXPORTED {os.path.basename(out)} points={n} quads={n} eye={eye_height:.3f} sky={radius:.1f} atlas={width}x{height}")
