"""Run in headless Blender; reads Unity FBX files without modifying source assets."""
import bpy, pathlib, json
from mathutils import Vector
source = pathlib.Path('/Users/yibei/Desktop/appcontest2026/Moodium/Assets/Model')
target = pathlib.Path('/Users/yibei/Desktop/appcontest2026/Moodium_Android/migration-assets/models')
results=[]
for filename in ['Moodi_Rigged.fbx', 'chocolate.fbx', 'Chocolate_Capsule.fbx']:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.fbx(filepath=str(source/filename))
    bpy.context.scene.frame_set(0)
    if filename == 'Moodi_Rigged.fbx':
        # Unity binds these textures outside the FBX; preserve the original UVs.
        # This PBR material does not reproduce the custom Aqua matcap/flow shader.
        material = bpy.data.materials.new('Moodi_Unity_Base_PBR')
        material.use_nodes = True
        shader = material.node_tree.nodes.get('Principled BSDF')
        shader.inputs['Roughness'].default_value = .25
        texture_root = source.parent/'Materials/moodi'
        albedo = material.node_tree.nodes.new('ShaderNodeTexImage')
        albedo.image = bpy.data.images.load(str(texture_root/'base_color.png'))
        material.node_tree.links.new(albedo.outputs['Color'], shader.inputs['Base Color'])
        normal_image = material.node_tree.nodes.new('ShaderNodeTexImage')
        normal_image.image = bpy.data.images.load(str(texture_root/'normal.png'))
        normal_image.image.colorspace_settings.name = 'Non-Color'
        normal = material.node_tree.nodes.new('ShaderNodeNormalMap')
        material.node_tree.links.new(normal_image.outputs['Color'], normal.inputs['Color'])
        material.node_tree.links.new(normal.outputs['Normal'], shader.inputs['Normal'])
        for obj in bpy.data.objects:
            if obj.type == 'MESH':
                obj.data.materials.clear()
                obj.data.materials.append(material)
    corners = [obj.matrix_world @ Vector(corner) for obj in bpy.data.objects if obj.type == 'MESH' for corner in obj.bound_box]
    bounds = {'min': [min(v[i] for v in corners) for i in range(3)], 'max': [max(v[i] for v in corners) for i in range(3)]}
    if filename == 'Chocolate_Capsule.fbx':
        # FBX contains millimetre-scale geometry and a large authored offset.
        # Add an outer node; retain inner animation channels and their targets.
        roots = [obj for obj in bpy.data.objects if obj.parent is None]
        center = Vector([(bounds['min'][i]+bounds['max'][i])*.5 for i in range(3)])
        factor = .12 / max(bounds['max'][i]-bounds['min'][i] for i in range(3))
        wrapper = bpy.data.objects.new('Moodium_Capsule_12cm', None)
        bpy.context.collection.objects.link(wrapper)
        for obj in roots: obj.parent = wrapper
        wrapper.scale = (factor, factor, factor)
        wrapper.location = -center * factor
        bounds['normalizationScale'] = factor
    output=target/(pathlib.Path(filename).stem+'.glb')
    bpy.ops.export_scene.gltf(filepath=str(output), export_format='GLB', export_animations=True)
    results.append({'source':str(source/filename),'output':str(output),'boundsBlenderZUp':bounds,'meshes':len([o for o in bpy.data.objects if o.type=='MESH']),'armatures':len([o for o in bpy.data.objects if o.type=='ARMATURE']),'actions':len(bpy.data.actions),'status':'converted; visual and Spatial runtime validation pending'})
(target/'conversion-report.json').write_text(json.dumps(results,indent=2))
