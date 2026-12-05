"""Split exported bubble point quads into radial layers for native wind and light ripples.
Usage: python3 tools/world-models/split_bubble_layers.py migration-assets/models/Bubble*.glb
"""
import json
import math
from pathlib import Path
import struct
import sys


def split(path):
    raw = path.read_bytes()
    count = struct.unpack_from('<I', raw, 12)[0]
    doc = json.loads(raw[20:20+count])
    if any('CloudLayer_' in n.get('name', '') for n in doc['nodes']):
        return
    source = memoryview(raw)[28+count:]
    views = doc['bufferViews']
    accessors = doc['accessors']
    point = next(n for n in doc['nodes'] if n['name'].endswith('Points'))
    original = doc['meshes'][point['mesh']]['primitives'][0]
    pos, uv, idx = original['attributes']['POSITION'], original['attributes']['TEXCOORD_0'], original['indices']
    def stream(accessor):
        view = views[accessors[accessor]['bufferView']]
        off = view.get('byteOffset', 0)
        return source[off:off+view['byteLength']]
    coords, texture, indices = stream(pos), stream(uv), stream(idx)
    bins = {}
    for i in range(0,accessors[pos]['count'],4):
        a,b,c,d,e,f = struct.unpack_from('<6I',indices,i//4*24)
        if (a,b,c,d,e,f) != (i,i+1,i+2,i,i+2,i+3):
            raise ValueError('Unexpected point quad layout')
        x,y,z = struct.unpack_from('<3f',coords,i*12)
        r = math.sqrt(x*x+y*y+z*z)
        layer = min(19,int(math.log1p(r)/math.log(1.22)))
        bins.setdefault(layer,[]).append(i)
    body = bytearray()
    def append(data, view):
        body.extend(bytes(-len(body)%4))
        view.update(byteOffset=len(body),byteLength=len(data))
        body.extend(data)
    replaced = {accessors[a]['bufferView'] for a in (pos,uv,idx)}
    for i,v in enumerate(views):
        if i not in replaced:
            off=v.get('byteOffset',0)
            append(source[off:off+v['byteLength']],v)
    parent = dict(point)
    point.pop('mesh')
    point['children'] = []
    for group,(layer,quads) in enumerate(sorted(bins.items())):
        positions = b''.join(coords[i*12:i*12+48] for i in quads)
        uvs = b''.join(texture[i*8:i*8+32] for i in quads)
        faces = b''.join(struct.pack('<6I',i,i+1,i+2,i,i+2,i+3) for i in range(0,len(quads)*4,4))
        ids = []
        for old,data,num in [(pos,positions,len(quads)*4),(uv,uvs,len(quads)*4),(idx,faces,len(quads)*6)]:
            acc=dict(accessors[old])
            view=dict(views[acc['bufferView']])
            append(data,view)
            if group:
                acc['bufferView']=len(views)
                views.append(view)
                ids.append(len(accessors))
                accessors.append(acc)
            else:
                views[acc['bufferView']]=view
                ids.append(old)
                accessors[old]=acc
            acc['count']=num
            if old==pos:
                triples=list(struct.iter_unpack('<3f',positions))
                acc['min']=[min(axis) for axis in zip(*triples)]
                acc['max']=[max(axis) for axis in zip(*triples)]
        material = dict(doc['materials'][original['material']])
        material['name']=f'CloudTint_{layer}'
        mat_id=len(doc['materials'])
        doc['materials'].append(material)
        mesh={'name':f'CloudLayer_{layer}','primitives':[{'attributes':{'POSITION':ids[0],'TEXCOORD_0':ids[1]},'indices':ids[2],'material':mat_id}]}
        mesh_id=len(doc['meshes']) if group else parent['mesh']
        if group: doc['meshes'].append(mesh)
        else: doc['meshes'][mesh_id]=mesh
        point['children'].append(len(doc['nodes']))
        doc['nodes'].append({'name':mesh['name'],'mesh':mesh_id})
    doc['buffers'][0]['byteLength']=len(body)
    body.extend(bytes(-len(body)%4))
    header=json.dumps(doc,separators=(',',':')).encode()
    header+=b' '*(-len(header)%4)
    packed=struct.pack('<I4s',len(header),b'JSON')+header+struct.pack('<I4s',len(body),b'BIN\0')+body
    path.write_bytes(struct.pack('<4sII',b'glTF',2,len(packed)+12)+packed)


for filename in sys.argv[1:]:
    split(Path(filename))
