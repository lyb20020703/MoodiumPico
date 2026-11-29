"""Blender script: export one Animated Trees Package tree (LOD0, skeleton and sway) as a GLB.

Usage:
  Blender --background --factory-startup --python export_tree.py -- \
      <tree.fbx> <textures-dir> <bark-prefix> <leaves-prefix> <leaf-cutoff> <output.glb> <root-name> <texture-size>

Textures are read as <prefix>_color.png and <prefix>_normal.png from <textures-dir>.
"""
import os
import sys

import bpy

fbx, tex_dir, bark, leaves, cutoff, out, root_name, texture_size = sys.argv[sys.argv.index("--") + 1:]
cutoff = float(cutoff)
texture_size = int(texture_size)

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.fbx(filepath=fbx)

# Keep the closest LOD only; the headset sees these trees from about three metres.
for obj in list(bpy.context.scene.objects):
    if obj.type == "MESH" and not obj.name.endswith("LOD0"):
        bpy.data.objects.remove(obj, do_unlink=True)
mesh = next(obj for obj in bpy.context.scene.objects if obj.type == "MESH")
armature = next(obj for obj in bpy.context.scene.objects if obj.type == "ARMATURE")


def image(prefix, kind, color_space):
    # A JPEG beside the PNG (opaque bark) keeps the GLB small; leaves stay PNG for their alpha.
    jpeg = os.path.join(tex_dir, f"{prefix}_{kind}.jpg")
    img = bpy.data.images.load(jpeg if os.path.exists(jpeg) else os.path.join(tex_dir, f"{prefix}_{kind}.png"))
    img.colorspace_settings.name = color_space
    if max(img.size) > texture_size:
        img.scale(texture_size, texture_size)
    return img


def build(material, prefix, clip):
    material.use_nodes = True
    material.use_backface_culling = not clip
    nodes = material.node_tree.nodes
    links = material.node_tree.links
    for node in list(nodes):
        if node.type not in ("BSDF_PRINCIPLED", "OUTPUT_MATERIAL"):
            nodes.remove(node)
    shader = next(node for node in nodes if node.type == "BSDF_PRINCIPLED")
    color = nodes.new("ShaderNodeTexImage")
    color.image = image(prefix, "color", "sRGB")
    links.new(color.outputs["Color"], shader.inputs["Base Color"])
    normal = nodes.new("ShaderNodeTexImage")
    normal.image = image(prefix, "normal", "Non-Color")
    normal_map = nodes.new("ShaderNodeNormalMap")
    links.new(normal.outputs["Color"], normal_map.inputs["Color"])
    links.new(normal_map.outputs["Normal"], shader.inputs["Normal"])
    shader.inputs["Roughness"].default_value = 0.8
    shader.inputs["Metallic"].default_value = 0.0
    shader.inputs["Alpha"].default_value = 1.0
    if hasattr(material, "surface_render_method"):
        material.surface_render_method = "DITHERED"
    if clip:
        # The glTF exporter reads "1 - (alpha < cutoff)" as alphaMode MASK with that cutoff.
        less = nodes.new("ShaderNodeMath")
        less.operation = "LESS_THAN"
        less.inputs[1].default_value = cutoff
        links.new(color.outputs["Alpha"], less.inputs[0])
        invert = nodes.new("ShaderNodeMath")
        invert.operation = "SUBTRACT"
        invert.inputs[0].default_value = 1.0
        links.new(less.outputs[0], invert.inputs[1])
        links.new(invert.outputs[0], shader.inputs["Alpha"])


for slot in mesh.material_slots:
    if slot.material is None:
        continue
    is_leaves = "leaves" in slot.material.name
    build(slot.material, leaves if is_leaves else bark, is_leaves)

armature.name = root_name
mesh.data.calc_loop_triangles()
triangles = len(mesh.data.loop_triangles)

bpy.ops.export_scene.gltf(
    filepath=out,
    export_format="GLB",
    export_yup=True,
    export_image_format="AUTO",
    export_animations=True,
    export_skins=True,
    export_cameras=False,
    export_lights=False,
)
print(
    f"EXPORTED {os.path.basename(out)} triangles={triangles} "
    f"materials={[s.material.name for s in mesh.material_slots]} actions={[a.name for a in bpy.data.actions]}"
)
