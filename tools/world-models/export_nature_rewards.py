"""Export the three authored NatureBurst prefab meshes; no Unity plug-in assets.
Blender --background --factory-startup --python export_nature_rewards.py -- <Unity-root> <models-dir>
"""
import json
from pathlib import Path
import sys
import bpy
from mathutils import Vector

source, output = map(Path, sys.argv[sys.argv.index('--') + 1:])
for model, fbx, texture, color in (
    ('MiniFlower', 'flower.fbx', 'Assets/Materials/flower/Color.jpg', (1, 1, 1, 1)),
    ('MiniClover', 'Four-leaf clover.fbx', None, (0.31970555, 0.6509434, 0.11360805, 1)),
    ('MiniMushroom', 'mushroom.fbx', 'Assets/Materials/mushroom/tripo_node_dfcf93e6_BaseColor.jpg', (1, 1, 1, 1)),
):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=str(source / 'Assets/Model' / fbx))
    meshes = [o for o in bpy.context.scene.objects if o.type == 'MESH']
    material = bpy.data.materials.new(model + 'Material')
    material.use_nodes = True
    bsdf = material.node_tree.nodes.get('Principled BSDF')
    bsdf.inputs['Base Color'].default_value = color
    bsdf.inputs['Roughness'].default_value = 0.7
    if texture:
        image = material.node_tree.nodes.new('ShaderNodeTexImage')
        image.image = bpy.data.images.load(str(source / texture))
        material.node_tree.links.new(image.outputs['Color'], bsdf.inputs['Base Color'])
    for obj in meshes:
        obj.data.materials.clear()
        obj.data.materials.append(material)
    corners = [o.matrix_world @ Vector(v) for o in meshes for v in o.bound_box]
    size = [max(v[i] for v in corners) - min(v[i] for v in corners) for i in range(3)]
    print('REWARD_BOUNDS', model, size, 'release-largest', max(size) * .375, 'burst-largest', max(size) * .05 * 1.5)
    bpy.ops.object.select_all(action='DESELECT')
    for o in meshes: o.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(output / (model + '.glb')), export_format='GLB', use_selection=True,
        export_yup=True, export_animations=False, export_cameras=False, export_lights=False)
# The original ParticleBurstEffect's white circle, built as an unlit disk for inexpensive clones.
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.mesh.primitive_circle_add(vertices=24, radius=0.5, fill_type='NGON', rotation=(1.57079632679,0,0))
o=bpy.context.object
o.name='WhitePop'
m=bpy.data.materials.new('WhitePopMaterial');m.diffuse_color=(1,1,1,1);m.use_nodes=True
nodes=m.node_tree.nodes;nodes.clear()
out=nodes.new('ShaderNodeOutputMaterial');emission=nodes.new('ShaderNodeEmission');emission.inputs['Color'].default_value=(1,1,1,1)
m.node_tree.links.new(emission.outputs[0],out.inputs[0]);m.use_backface_culling=False
o.data.materials.append(m)
bpy.ops.export_scene.gltf(filepath=str(output/'WhitePop.glb'),export_format='GLB',export_yup=True,export_animations=False)
