"""Measure the interval between loss of managed tickets and actual tracking teardown."""
from pathlib import Path
import argparse,os,tempfile,sys,subprocess,json,concurrent.futures
p=argparse.ArgumentParser(description=__doc__)
for key in ('checks','cache','eula','out'):p.add_argument('--'+key,type=Path,required=True)
p.add_argument('profiles',nargs='+',help='loader, release or label=path.jar')
a=p.parse_args();checks=a.checks.resolve();out=a.out.resolve();out.mkdir(parents=True)
sys.path.insert(0,str(checks))
from runtime import prepare
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True);cp=os.pathsep.join(map(str,assets['classpath']))
with tempfile.TemporaryDirectory() as tmp:
    root=Path(tmp);classes=root/'classes';classes.mkdir();probe=root/'trace.jar'
    (classes/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='visibility_probe',version='1.0.0',environment='server',mixins=['trace.mixins.json'])))
    (classes/'trace.mixins.json').write_text(json.dumps(dict(required=True,package='latency.hooks',compatibilityLevel='JAVA_25',mixins=['OnDistance','OnTick'],injectors={'defaultRequire':1})))
    base=Path(__file__).resolve().parent
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',classes,base/'TraceHooks.java',base/'Visibility.java'],check=True)
    subprocess.run(['jar','cf',probe,'-C',classes,'.'],check=True)
    def trial(p):
        label,_,file=p.partition('=')
        env=dict(os.environ,licensefile=str(a.eula.resolve()),candidate=str(Path(file).resolve()),c2rel=str(assets['c2me'][0]),c2aev=str(out),c2at=str(root),runtimes=str(a.cache.resolve()))
        subprocess.run([sys.executable,'-B',checks/'compare.py','rings','patched' if file else label,label,'4',probe],check=True,env=env,timeout=120)
    with concurrent.futures.ThreadPoolExecutor(4) as pool:list(pool.map(trial,a.profiles))
