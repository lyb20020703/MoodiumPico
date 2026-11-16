"""Restore upstream sample LFS assets, validating each object before replacement."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import hashlib, re, subprocess, tempfile
from urllib.parse import quote
root=Path(__file__).resolve().parents[1]
files=[]
for directory in ['app/src','editor-asset/src']:
 for p in (root/directory).rglob('*'):
  if p.is_file() and p.stat().st_size<300:
   data=p.read_bytes()
   if data.startswith(b'version https://git-lfs.github.com/spec/v1'):
    files.append((p,re.search(rb'oid sha256:(\w+)',data)[1].decode(),int(re.search(rb'size (\d+)',data)[1])))
def restore(item):
 p,digest,size=item
 url='https://media.githubusercontent.com/media/Pico-Developer/PICO-Spatial-SDK-Sample-WelcomeSpace/main/'+quote(p.relative_to(root).as_posix())
 with tempfile.TemporaryDirectory() as directory:
  temp=Path(directory)/'asset'
  subprocess.run(['curl','-fsSL','--connect-timeout','15','--max-time','120',url,'-o',str(temp)],check=True)
  data=temp.read_bytes()
  if len(data)!=size or hashlib.sha256(data).hexdigest()!=digest: raise ValueError('LFS integrity mismatch: '+str(p))
  p.write_bytes(data)
 print('Restored',p.relative_to(root),flush=True)
with ThreadPoolExecutor(max_workers=3) as executor: list(executor.map(restore,files))
print('Validated and restored',len(files),'upstream source assets')
