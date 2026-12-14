"""Run FutureCycles using only the given C2ME artifact and its runtime dependencies."""
from pathlib import Path
from zipfile import ZipFile
import os, tempfile, subprocess, argparse, sys
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--checks',type=Path,required=True)
p.add_argument('--retry',action='store_true',help='Also test the new operator against the original one in this jar')
p.add_argument('jars',type=Path,nargs='+')
a=p.parse_args()
sys.path.insert(0,str(a.checks.resolve()))
from runtime import prepare
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True)
for jar in a.jars:
    with tempfile.TemporaryDirectory() as tmp, ZipFile(jar) as artifact:
        root=Path(tmp)
        for name in artifact.namelist():
            if name.startswith('META-INF/jars/') and name.endswith('.jar'):
                (root/Path(name).name).write_bytes(artifact.read(name))
        cp=os.pathsep.join([str(root),str(root/'*'),*map(str,assets['classpath'])])
        subprocess.run(['javac','-proc:none','-cp',cp,'-d',root,Path(__file__).with_name('FutureCycles.java'),Path(__file__).with_name('FlowProbe.java')],check=True)
        print(jar.name,flush=True)
        if a.retry:
            subprocess.run(['javac','-proc:none','-cp',cp,'-d',root,Path(__file__).with_name('RetryProbe.java')],check=True)
            subprocess.run(['java','-cp',cp,'RetryProbe'],check=True,timeout=20,cwd=root)
        subprocess.run(['java','-cp',cp,'FutureCycles'],check=True,timeout=12,cwd=root)
        subprocess.run(['java','-cp',cp,'FlowProbe'],check=True,timeout=12,cwd=root)
