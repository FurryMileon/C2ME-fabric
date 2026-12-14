"""Replay the same cold tickets and persisted entities with one tiny observer. Run the profiles serially."""
import argparse, contextlib, csv, json, os, shutil, subprocess, sys, tempfile
from pathlib import Path
from statistics import median

base=Path(__file__).resolve().parent
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--checks',type=Path,required=True)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--eula',type=Path,required=True)
p.add_argument('--out',type=Path,required=True)
p.add_argument('--rounds',type=int,default=12)
p.add_argument('--cpus',type=int,default=4)
p.add_argument('--hz',type=int,default=200)
p.add_argument('--terrain',choices=['flat','normal'], default='flat')
p.add_argument('--build',action='append',default=[],help='name=absolute/path.jar or name=absolute/path.jar,true|false')
p.add_argument('order',nargs='+',help='seed or ordered labels name:id ...')
a=p.parse_args()
if 'eula=true' not in a.eula.read_text().splitlines(): p.error('accepted EULA required')
sys.path.insert(0,str(a.checks.resolve()))
from runtime import prepare
from server import Server
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True)
cp=os.pathsep.join(map(str,assets['classpath']))
out=a.out.resolve()
out.mkdir(parents=True,exist_ok=True)
profiles={'seed':(None,None),'release':(assets['c2me'][0],None),'loader':(None,None)}
for b in a.build:
    key,info=b.split('=',1)
    jar,_,setting=info.partition(',')
    if setting not in ('','true','false'):p.error(setting)
    profiles[key]=(Path(jar).resolve(),setting)

class Bench:
    TERRAIN=a.terrain
    @staticmethod
    def run(s):
        Path('signal').write_text(f'{label},{a.rounds}')
        Path('signal').rename('bench.start')
        s._until_io(Path('bench.done').exists,'Cold activation workload',180)
        s.save()
        stat=Path(f'/proc/{s.proc.pid}/stat').read_text().rsplit(')',1)[1].split()
        total_cpu=(int(stat[11])+int(stat[12]))/os.sysconf('SC_CLK_TCK')
        measured=total_cpu-int(Path('series-start-ns').read_text())/1e9
        assert measured>0
        (dest/'series-with-flush-cpu-s').write_text(str(measured)+'\n')
        shutil.copyfile('measurement.csv',dest/'measurement.csv')
        if Path('config/c2me.toml').exists():
            shutil.copyfile('config/c2me.toml',dest/'c2me.toml')
        s.observe('rounds',a.rounds)

with tempfile.TemporaryDirectory(prefix='c2-observe-') as tmp:
    root=Path(tmp)
    classes=root/'classes';classes.mkdir()
    (classes/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='activation_probe',version='1.0.0',environment='server',mixins=['activate.mixins.json'])))
    (classes/'activate.mixins.json').write_text(json.dumps({'required':True,'package':'bench.hooks','compatibilityLevel':'JAVA_25','mixins':['LevelProbe'],'injectors':{'defaultRequire':1}}))
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',classes,base/'LevelProbe.java',base/'Activation.java'],check=True)
    probe=root/'activation-probe.jar'
    subprocess.run(['jar','cf',probe,'-C',classes,'.'],check=True)
    for raw in a.order:
        label,_,run=raw.partition(':'); jar,setting=profiles[label]
        dest=out/(label+'-'+(run or '0'));dest.mkdir()
        print('Starting',raw,flush=True)
        with tempfile.TemporaryDirectory(dir=root) as d, contextlib.chdir(d):
            s=Server(Bench,dict(profile='loader',rounds=1,cases=['bench'],launch=['-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotServer'],mods=[probe]+([jar] if jar else []),processors=a.cpus,tick_rate=a.hz),dest)
            s.current='bench'
            if label!='seed':shutil.copytree(out/'world','world')
            s.settings['sync']=setting=='true'
            s.run(Bench)
            if label=='seed':shutil.copytree('world',out/'world')
        rows=list(csv.DictReader((dest/'measurement.csv').read_text().splitlines()))
        assert len(rows)==a.rounds*2
        for mode in ('dense','scatter'):
            mm=[r for r in rows if r['mode']==mode and int(r['round'])>=3]
            if mm:print(f"{raw} {mode} p50_ms={median(float(r['ms']) for r in mm):.2f} main_ms={median(float(r['server_ms']) for r in mm):.2f} early={sum(int(r['visible_early']) for r in mm)}/{sum(int(r['chunks']) for r in mm)}",flush=True)
