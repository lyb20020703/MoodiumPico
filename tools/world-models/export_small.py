"""Blender script: small Moodium props as GLBs.

Usage:
  Blender --background --factory-startup --python export_small.py -- leaf <texture.png> <r,g,b,a> <out.glb> <name>
      A 1 x 1 m double-sided quad facing +Z with an alpha-blended texture tinted by the colour,
      matching Unity's NatureLeafFall particle (built-in Quad, start colour multiplied in).
  Blender ... -- clipleaf <texture.png> <r,g,b> <cutoff> <out.glb> <name>
      A 1 x 1 m double-sided quad in XY facing +Z (texture up = +Y), alpha-clipped: the vine leaf
      (Unity's Quad with the NativeVine leaf material).
  Blender ... -- stem <r,g,b> <out.glb> <name>
      An 8-sided cylinder of radius 1 m from y = 0 to y = 1 m, scaled per vine segment at runtime.
  Blender ... -- dome <radius> <r,g,b,a> <out.glb> <name>
      The squeeze video's transparent jelly hemisphere (SqueezeProgressVideoController, 10 rings x 48).
  Blender ... -- flat <model.fbx> <r,g,b> <metallic> <smoothness> <out.glb> <name>
      An FBX with one Unity Lit colour (chocolate, cookie, heart, star).
  Blender ... -- parts <model.fbx> <textures-dir> <triangle-ratio> <out.glb> <name> <mesh>=<prefix> ...
      An FBX whose meshes each use <textures-dir>/<prefix>_basecolor.jpg and _normal.jpg (Macaron).
"""
import json
import os
import struct
import sys

import bpy

args = sys.argv[sys.argv.index("--") + 1:]
mode = args[0]
bpy.ops.wm.read_factory_settings(use_empty=True)


def principled(name):
    material = bpy.data.materials.new(name)
    material.use_nodes = True
    shader = next(node for node in material.node_tree.nodes if node.type == "BSDF_PRINCIPLED")
    return material, shader


def export(out, objects):
    bpy.ops.object.select_all(action="DESELECT")
    for obj in objects:
        obj.select_set(True)
    bpy.ops.export_scene.gltf(
        filepath=out, export_format="GLB", export_yup=True, export_image_format="AUTO",
        export_animations=False, export_cameras=False, export_lights=False, use_selection=True,
    )
    tris = 0
    for obj in objects:
        obj.data.calc_loop_triangles()
        tris += len(obj.data.loop_triangles)
    print(f"EXPORTED {os.path.basename(out)} triangles={tris}")


def import_meshes(fbx):
    bpy.ops.import_scene.fbx(filepath=fbx)
    return [obj for obj in bpy.context.scene.objects if obj.type == "MESH"]


def patch_glb(path, edit):
    """Rewrites the JSON chunk of a GLB in place."""
    with open(path, "rb") as f:
        data = f.read()
    length = struct.unpack("<I", data[12:16])[0]
    doc = json.loads(data[20:20 + length])
    rest = data[20 + length:]
    edit(doc)
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    body = struct.pack("<I", len(text)) + b"JSON" + text + rest
    with open(path, "wb") as f:
        f.write(data[:8] + struct.pack("<I", 12 + len(body)) + body)


if mode == "leaf":
    texture, color, out, name = args[1:5]
    r, g, b, a = (float(v) for v in color.split(","))
    # Blender plane lies in XY facing +Z; with Y-up export that faces -Y, so stand it up to face +Z.
    bpy.ops.mesh.primitive_plane_add(size=1.0, rotation=(1.5707963, 0, 0))
    quad = bpy.context.active_object
    quad.name = name
    material, shader = principled(name + "_Material")
    material.use_backface_culling = False
    if hasattr(material, "surface_render_method"):
        material.surface_render_method = "BLENDED"
    nodes, links = material.node_tree.nodes, material.node_tree.links
    image = nodes.new("ShaderNodeTexImage")
    image.image = bpy.data.images.load(texture)
    tint = nodes.new("ShaderNodeMix")
    tint.data_type = "RGBA"
    tint.blend_type = "MULTIPLY"
    tint.inputs["Factor"].default_value = 1.0
    links.new(image.outputs["Color"], tint.inputs["A"])
    tint.inputs["B"].default_value = (r, g, b, 1.0)
    links.new(tint.outputs["Result"], shader.inputs["Base Color"])
    alpha = nodes.new("ShaderNodeMath")
    alpha.operation = "MULTIPLY"
    alpha.inputs[1].default_value = a
    links.new(image.outputs["Alpha"], alpha.inputs[0])
    links.new(alpha.outputs[0], shader.inputs["Alpha"])
    shader.inputs["Roughness"].default_value = 1.0
    quad.data.materials.append(material)
    export(out, [quad])

    # Unity draws these leaves with the unlit particle shader (the PICO renderer shows emissive textures black).
    def unlit(doc):
        for mat in doc["materials"]:
            pbr = mat["pbrMetallicRoughness"]
            pbr["baseColorFactor"] = [r, g, b, a]
            pbr["metallicFactor"] = 0.0
            pbr["roughnessFactor"] = 1.0
            mat.pop("emissiveTexture", None)
            mat.pop("emissiveFactor", None)
            mat.setdefault("extensions", {})["KHR_materials_unlit"] = {}
        used = doc.setdefault("extensionsUsed", [])
        if "KHR_materials_unlit" not in used:
            used.append("KHR_materials_unlit")

    patch_glb(out, unlit)

elif mode == "clipleaf":
    texture, color, cutoff, out, name = args[1:6]
    r, g, b = (float(v) for v in color.split(","))
    bpy.ops.mesh.primitive_plane_add(size=1.0, rotation=(1.5707963, 0, 0))
    quad = bpy.context.active_object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    quad.name = name
    material, shader = principled(name + "_Material")
    material.use_backface_culling = False
    nodes, links = material.node_tree.nodes, material.node_tree.links
    image = nodes.new("ShaderNodeTexImage")
    image.image = bpy.data.images.load(texture)
    links.new(image.outputs["Color"], shader.inputs["Base Color"])
    less = nodes.new("ShaderNodeMath")
    less.operation = "LESS_THAN"
    less.inputs[1].default_value = float(cutoff)
    links.new(image.outputs["Alpha"], less.inputs[0])
    invert = nodes.new("ShaderNodeMath")
    invert.operation = "SUBTRACT"
    invert.inputs[0].default_value = 1.0
    links.new(less.outputs[0], invert.inputs[1])
    links.new(invert.outputs[0], shader.inputs["Alpha"])
    shader.inputs["Roughness"].default_value = 0.6
    quad.data.materials.append(material)
    export(out, [quad])

    def tint(doc):
        for mat in doc["materials"]:
            mat["pbrMetallicRoughness"]["baseColorFactor"] = [r, g, b, 1.0]

    patch_glb(out, tint)

elif mode == "stem":
    color, out, name = args[1:4]
    r, g, b = (float(v) for v in color.split(","))
    bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=1.0, depth=1.0, location=(0, 0, 0.5))
    stem = bpy.context.active_object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    bpy.ops.object.shade_smooth()
    stem.name = name
    material, shader = principled(name + "_Material")
    shader.inputs["Base Color"].default_value = (r, g, b, 1.0)
    shader.inputs["Roughness"].default_value = 0.8
    stem.data.materials.append(material)
    export(out, [stem])

elif mode == "dome":
    import bmesh
    import math

    radius, color, out, name = args[1:5]
    radius = float(radius)
    r, g, b, a = (float(v) for v in color.split(","))
    mesh = bpy.data.meshes.new(name + "_Mesh")
    bm = bmesh.new()
    rings, segments = 10, 48
    grid = []
    for ring in range(rings + 1):
        theta = ring / rings * math.pi * 0.5
        row = []
        for segment in range(segments):
            phi = segment / segments * math.pi * 2
            # Blender Z is up; the exporter turns it into glTF +Y.
            row.append(bm.verts.new((math.cos(phi) * math.sin(theta) * radius,
                                     math.sin(phi) * math.sin(theta) * radius,
                                     math.cos(theta) * radius)))
        grid.append(row)
    top = grid[0][0]
    for ring in range(rings):
        for segment in range(segments):
            n = (segment + 1) % segments
            quad = [grid[ring][segment], grid[ring + 1][segment], grid[ring + 1][n], grid[ring][n]]
            unique = list(dict.fromkeys(top if ring == 0 else v for v in quad))
            if len(unique) >= 3:
                try:
                    bm.faces.new(unique)
                except ValueError:
                    pass
    bm.to_mesh(mesh)
    bm.free()
    for poly in mesh.polygons:
        poly.use_smooth = True
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    material, shader = principled(name + "_Material")
    material.use_backface_culling = False
    if hasattr(material, "surface_render_method"):
        material.surface_render_method = "BLENDED"
    shader.inputs["Base Color"].default_value = (r, g, b, 1.0)
    shader.inputs["Alpha"].default_value = a
    shader.inputs["Roughness"].default_value = 0.25
    mesh.materials.append(material)
    export(out, [obj])

elif mode == "flat":
    fbx, color, metallic, smoothness, out, name = args[1:7]
    meshes = import_meshes(fbx)
    material, shader = principled(name + "_Material")
    shader.inputs["Base Color"].default_value = tuple(float(v) for v in color.split(",")) + (1.0,)
    shader.inputs["Metallic"].default_value = float(metallic)
    shader.inputs["Roughness"].default_value = 1.0 - float(smoothness)
    for obj in meshes:
        obj.data.materials.clear()
        obj.data.materials.append(material)
    meshes[0].name = name
    export(out, meshes)

elif mode == "parts":
    fbx, tex_dir, ratio, out, name = args[1:6]
    mapping = dict(item.split("=", 1) for item in args[6:])
    meshes = import_meshes(fbx)
    for obj in meshes:
        prefix = mapping[obj.name]
        material, shader = principled(f"{name}_{obj.name}")
        nodes, links = material.node_tree.nodes, material.node_tree.links
        base = nodes.new("ShaderNodeTexImage")
        base.image = bpy.data.images.load(os.path.join(tex_dir, prefix + "_basecolor.jpg"))
        links.new(base.outputs["Color"], shader.inputs["Base Color"])
        normal = nodes.new("ShaderNodeTexImage")
        normal.image = bpy.data.images.load(os.path.join(tex_dir, prefix + "_normal.jpg"))
        normal.image.colorspace_settings.name = "Non-Color"
        normal_map = nodes.new("ShaderNodeNormalMap")
        links.new(normal.outputs["Color"], normal_map.inputs["Color"])
        links.new(normal_map.outputs["Normal"], shader.inputs["Normal"])
        shader.inputs["Roughness"].default_value = 0.5
        shader.inputs["Metallic"].default_value = 0.0
        obj.data.materials.clear()
        obj.data.materials.append(material)
        if float(ratio) < 1.0:
            modifier = obj.modifiers.new("Reduce", "DECIMATE")
            modifier.ratio = float(ratio)
            modifier.delimit = {"UV"}
            bpy.context.view_layer.objects.active = obj
            bpy.ops.object.modifier_apply(modifier=modifier.name)
    export(out, meshes)

else:
    sys.exit("unknown mode " + mode)
