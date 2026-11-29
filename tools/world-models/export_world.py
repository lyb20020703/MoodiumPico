"""Blender script: bake a Unity world FBX and its PBR maps into one GLB.

Usage:
  Blender --background --factory-startup --python export_world.py -- \
      <model.fbx> <basecolor> <normal> <metallic-or-none> <output.glb> <root-name> <triangle-ratio> <texture-size>
"""
import os
import sys

import bpy

fbx, base_path, normal_path, metallic_path, out, root_name, ratio, texture_size = sys.argv[sys.argv.index("--") + 1:]
ratio = float(ratio)
texture_size = int(texture_size)

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.fbx(filepath=fbx)

meshes = [obj for obj in bpy.context.scene.objects if obj.type == "MESH"]
if not meshes:
    sys.exit("no mesh found in " + fbx)

material = bpy.data.materials.new(root_name + "_Material")
material.use_nodes = True
nodes = material.node_tree.nodes
links = material.node_tree.links
shader = next(node for node in nodes if node.type == "BSDF_PRINCIPLED")


def image_node(path, color_space):
    node = nodes.new("ShaderNodeTexImage")
    node.image = bpy.data.images.load(path)
    node.image.colorspace_settings.name = color_space
    if max(node.image.size) > texture_size:
        node.image.scale(texture_size, texture_size)
    return node


links.new(image_node(base_path, "sRGB").outputs["Color"], shader.inputs["Base Color"])
normal_map = nodes.new("ShaderNodeNormalMap")
links.new(image_node(normal_path, "Non-Color").outputs["Color"], normal_map.inputs["Color"])
links.new(normal_map.outputs["Normal"], shader.inputs["Normal"])
# Unity material: Smoothness 0.5 with Metallic taken from the map when one is assigned.
shader.inputs["Roughness"].default_value = 0.5
if metallic_path.lower() != "none":
    split = nodes.new("ShaderNodeSeparateColor")
    links.new(image_node(metallic_path, "Non-Color").outputs["Color"], split.inputs["Color"])
    links.new(split.outputs["Blue"], shader.inputs["Metallic"])
else:
    shader.inputs["Metallic"].default_value = 0.0

triangles = 0
for obj in meshes:
    obj.data.materials.clear()
    obj.data.materials.append(material)
    obj.data.calc_loop_triangles()
    triangles += len(obj.data.loop_triangles)

bpy.ops.object.select_all(action="DESELECT")
for obj in meshes:
    obj.select_set(True)
bpy.context.view_layer.objects.active = meshes[0]
if len(meshes) > 1:
    bpy.ops.object.join()
merged = bpy.context.view_layer.objects.active
merged.name = root_name
merged.data.name = root_name + "_Mesh"

if ratio < 1.0:
    modifier = merged.modifiers.new("Reduce", "DECIMATE")
    modifier.decimate_type = "COLLAPSE"
    modifier.ratio = ratio
    modifier.delimit = {"UV"}
    bpy.ops.object.modifier_apply(modifier=modifier.name)
merged.data.calc_loop_triangles()
final_triangles = len(merged.data.loop_triangles)

bpy.ops.export_scene.gltf(
    filepath=out,
    export_format="GLB",
    export_yup=True,
    export_image_format="JPEG",
    export_image_quality=90,
    export_animations=False,
    export_cameras=False,
    export_lights=False,
    use_selection=True,
)
size = merged.dimensions
print(
    f"EXPORTED {os.path.basename(out)} meshes={len(meshes)} triangles={triangles}->{final_triangles} "
    f"uv={len(merged.data.uv_layers)} size=({size.x:.3f},{size.y:.3f},{size.z:.3f}) "
    f"image={bpy.data.images[0].size[0]}x{bpy.data.images[0].size[1]}"
)
