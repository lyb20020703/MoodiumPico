"""Blender script: the mercury door parts (BubbleDoor.cs / BubbleDoorSwitcher.cs) as chrome GLBs.

Usage:
  Blender --background --factory-startup --python export_door.py -- <out-dir>

Writes DoorRim.glb (the liquid lip round an upright oval hole, centre at the origin, in the XY plane, +Z toward
the room), DoorDroplet.glb (the folded door), DoorArrow.glb (a chevron pointing +X) and DoorClose.glb (a cross).
Chrome is Unity's: base (0.97, 0.97, 0.98), metallic 1, smoothness 0.97.
"""
import math
import os
import sys

import bmesh
import bpy
from mathutils import Vector

out_dir = sys.argv[sys.argv.index("--") + 1]

HALF_WIDTH, HALF_HEIGHT = 0.5, 0.9
RIM_RADIUS, RIM_THIN, RIM_THICK, RIM_OFFSET = 0.085, 0.6, 1.42, 0.025
RIM_SEGMENTS, RIM_SIDES = 96, 16


def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)


def chrome(name):
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    shader = next(node for node in material.node_tree.nodes if node.type == "BSDF_PRINCIPLED")
    shader.inputs["Base Color"].default_value = (0.94, 0.94, 0.96, 1.0)
    shader.inputs["Metallic"].default_value = 1.0
    shader.inputs["Roughness"].default_value = 0.03
    return material


def export(path, objects):
    bpy.ops.object.select_all(action="DESELECT")
    for obj in objects:
        obj.select_set(True)
    bpy.ops.export_scene.gltf(filepath=path, export_format="GLB", export_yup=True, use_selection=True,
                              export_animations=False, export_cameras=False, export_lights=False)
    print("EXPORTED", os.path.basename(path))


def to_blender(x, y, z):
    """glTF (x, y, z) -> Blender (x, -z, y)."""
    return (x, -z, y)


def rim_thickness(theta):
    """The lip swells and thins round the door between RIM_THIN and RIM_THICK of its radius."""
    wave = 0.5 + 0.5 * (0.6 * math.sin(3 * theta + 0.7) + 0.4 * math.sin(5 * theta + 2.1))
    return RIM_RADIUS * (RIM_THIN + (RIM_THICK - RIM_THIN) * wave)


def build_rim():
    reset()
    bm = bmesh.new()
    a, b = HALF_WIDTH + RIM_OFFSET, HALF_HEIGHT + RIM_OFFSET
    rings = []
    for i in range(RIM_SEGMENTS):
        theta = i / RIM_SEGMENTS * 2 * math.pi
        cx, cy = a * math.cos(theta), b * math.sin(theta)
        # Outward normal of the ellipse in the door plane.
        nx, ny = math.cos(theta) / a, math.sin(theta) / b
        length = math.hypot(nx, ny)
        nx, ny = nx / length, ny / length
        r = rim_thickness(theta)
        ring = []
        for k in range(RIM_SIDES):
            phi = k / RIM_SIDES * 2 * math.pi
            x = cx + r * math.cos(phi) * nx
            y = cy + r * math.cos(phi) * ny
            z = r * math.sin(phi)
            ring.append(bm.verts.new(to_blender(x, y, z)))
        rings.append(ring)
    for i in range(RIM_SEGMENTS):
        j = (i + 1) % RIM_SEGMENTS
        for k in range(RIM_SIDES):
            m = (k + 1) % RIM_SIDES
            bm.faces.new([rings[i][k], rings[j][k], rings[j][m], rings[i][m]])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    mesh = bpy.data.meshes.new("DoorRim")
    bm.to_mesh(mesh)
    bm.free()
    for poly in mesh.polygons:
        poly.use_smooth = True
    obj = bpy.data.objects.new("DoorRim", mesh)
    bpy.context.scene.collection.objects.link(obj)
    mesh.materials.append(chrome("DoorChrome"))
    export(os.path.join(out_dir, "DoorRim.glb"), [obj])


def capsule(start, end, radius):
    """A capsule between two glTF points."""
    sx, sy, sz = to_blender(*start)
    ex, ey, ez = to_blender(*end)
    dx, dy, dz = ex - sx, ey - sy, ez - sz
    length = math.sqrt(dx * dx + dy * dy + dz * dz)
    bpy.ops.mesh.primitive_cylinder_add(vertices=16, radius=radius, depth=length,
                                        location=((sx + ex) / 2, (sy + ey) / 2, (sz + ez) / 2))
    body = bpy.context.active_object
    body.rotation_mode = "QUATERNION"
    body.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(Vector((dx, dy, dz)))
    parts = [body]
    for x, y, z in ((sx, sy, sz), (ex, ey, ez)):
        bpy.ops.mesh.primitive_uv_sphere_add(segments=16, ring_count=8, radius=radius, location=(x, y, z))
        parts.append(bpy.context.active_object)
    return parts


def join(parts, name):
    bpy.ops.object.select_all(action="DESELECT")
    for part in parts:
        part.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    bpy.ops.object.join()
    obj = bpy.context.active_object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    bpy.ops.object.shade_smooth()
    obj.name = name
    obj.data.materials.clear()
    obj.data.materials.append(chrome(name + "Chrome"))
    return obj


def build_droplet():
    reset()
    bpy.ops.mesh.primitive_uv_sphere_add(segments=32, ring_count=16, radius=0.07)
    obj = bpy.context.active_object
    obj.scale = (1.0, 1.0, 1.12)
    obj = join([obj], "DoorDroplet")
    export(os.path.join(out_dir, "DoorDroplet.glb"), [obj])


def build_arrow():
    reset()
    arm, thick = 0.07, 0.022
    tip = (arm * 0.5, 0.0, 0.0)
    parts = capsule((-arm * 0.25, arm * 0.6, 0), tip, thick / 2) + capsule((-arm * 0.25, -arm * 0.6, 0), tip, thick / 2)
    export(os.path.join(out_dir, "DoorArrow.glb"), [join(parts, "DoorArrow")])


def build_close():
    reset()
    arm, thick = 0.045, 0.016
    h = arm / 2
    parts = capsule((-h, -h, 0), (h, h, 0), thick / 2) + capsule((-h, h, 0), (h, -h, 0), thick / 2)
    export(os.path.join(out_dir, "DoorClose.glb"), [join(parts, "DoorClose")])


build_rim()
build_droplet()
build_arrow()
build_close()
