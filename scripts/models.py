"""Run from the checkout root. Repack only inference files, preserving weight bytes."""
import hashlib
from pathlib import Path
import subprocess
import sys
import zipfile
import tarfile

profile = sys.argv[1] if len(sys.argv)>1 else 'tiny'
assert profile in ('tiny','base')
cache = Path('.tools')
cache.mkdir(exist_ok=True)
with zipfile.ZipFile('PVT-'+profile+'.zip','w',zipfile.ZIP_DEFLATED) as bundle:
    for row in Path('models.sha256').read_text().splitlines():
        digest,name,url = row.split()
        if name.endswith('.bin') and name != profile+'.bin':
            continue
        path = cache/name
        if not path.exists() or hashlib.sha256(path.read_bytes()).hexdigest()!=digest:
            subprocess.run(['curl','-fL','--retry','4','-C','-','-o',str(path),url],check=True)
        if hashlib.sha256(path.read_bytes()).hexdigest()!=digest:
            raise ValueError(f'Bad checksum. Remove {path} before retrying.')
        if name.endswith('.bin'):
            bundle.write(path,'speech.bin')
        elif name.endswith('.bz2'):
            code=name[:2]
            with tarfile.open(path) as package:
                for entry in package:
                    if not entry.isfile():
                        continue
                    relative=entry.name.split('/',1)[1]
                    if relative.endswith('.onnx'):
                        output=code+'/voice.onnx'
                    elif relative=='tokens.txt':
                        output=code+'/tokens.txt'
                    elif relative.startswith('espeak-ng-data/') and code=='en':
                        output=relative
                    else:
                        continue
                    bundle.writestr(output,package.extractfile(entry).read())
        else:
            with zipfile.ZipFile(path) as package:
                for item in package.namelist():
                    relative = item.split('/',1)[1]
                    if not item.endswith('/') and (relative.startswith('model/') or relative.endswith('.model') or relative=='README.md'):
                        bundle.writestr(path.stem+'/'+relative,package.read(item))
