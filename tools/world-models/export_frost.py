"""Run with Blender -b -P to export one lightweight batch of sugar-dust particles."""
from pathlib import Path
from random import Random
import bpy

bpy.ops.wm.read_factory_settings(use_empty=True)
rng = Random(20261205)
vertices, triangles = [], []
for _ in range(16):
    x, y, z = rng.uniform(-1.1, 1.1), rng.uniform(-1.1, 1.1), rng.uniform(-.45, .45)
    r = rng.uniform(.0035, .011)
    start = len(vertices)
    vertices.extend([(x+r,y,z), (x-r,y,z), (x,y+r,z), (x,y-r,z), (x,y,z+r), (x,y,z-r)])
    for a,b in [(0,2),(2,1),(1,3),(3,0)]:
        triangles.extend([(start+a,start+b,start+4),(start+b,start+a,start+5)])
mesh = bpy.data.meshes.new("Sugar dust")
mesh.from_pydata(vertices, [], triangles)
mesh.update()
obj = bpy.data.objects.new("Sugar dust", mesh)
bpy.context.collection.objects.link(obj)
material = bpy.data.materials.new("Sugar")
material.diffuse_color = (.98,.93,.95,1)
mesh.materials.append(material)
output = Path(__file__).resolve().parents[2] / "migration-assets/models/SugarDust.glb"
bpy.ops.export_scene.gltf(filepath=str(output), export_format="GLB")
