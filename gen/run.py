"""Normal Overworld; compare generated blocks, throughput, heap and RSS. Profiles are run serially."""
import argparse, contextlib, csv, json, os, shutil, subprocess, sys, tempfile, time
from pathlib import Path
base=Path(__file__).resolve().parent
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--checks',type=Path,required=True)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--eula',type=Path,required=True)
p.add_argument('--out',type=Path,required=True)
p.add_argument('--edge',type=int,default=9)
p.add_argument('--width',type=int,default=4)
p.add_argument('--warmup',type=int,default=3)
p.add_argument('--count',type=int,default=8)
p.add_argument('--cpus',type=int,default=8)
p.add_argument('--profile',action='store_true')
p.add_argument('--live-mib',type=int,help='Separate memory probe only: heap cap, full GC after generation before releasing tickets')
p.add_argument('--verify',action='store_true',help='Extra pre-decoration snapshots and numeric oracles, separate from timings')
p.add_argument('--workers',type=int,help='Override global C2ME parallelism for a diagnostic control')
p.add_argument('--build',action='append',default=[],help='name=absolute/path.jar')
p.add_argument('order',nargs='+',help='Ordered labels name:id, append +low to a name for lowMemoryMode')
a=p.parse_args()
if 'eula=true' not in a.eula.read_text().splitlines():p.error('accepted EULA required')
sys.path.insert(0,str(a.checks.resolve()))
from runtime import prepare
from server import Server
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True)
cp=os.pathsep.join(map(str,assets['classpath']))
out=a.out.resolve();out.mkdir(parents=True,exist_ok=True)
profiles={'release':assets['c2me'][0]}
for b in a.build:
    k,f=b.split('=',1);profiles[k]=Path(f).resolve()
class Gen:
    TERRAIN='normal'
    @staticmethod
    def run(s):
        Path('signal').write_text(f"{a.edge},{a.width},{a.warmup},{a.count},"+('profile' if a.profile else 'test')+','+('verify' if a.verify else 'time'))
        Path('signal').rename('bench.start')
        stat=Path(f'/proc/{s.proc.pid}/statm')
        begin=Path('interval.start');end=Path('interval.end');finish=Path('bench.done')
        t=time.monotonic();points=[]
        while not finish.exists():
            s._alive()
            if time.monotonic()-t>170:raise TimeoutError('generation')
            if begin.exists() and not end.exists():points.append((time.monotonic()-t,int(stat.read_text().split()[1])*os.sysconf('SC_PAGE_SIZE')))
            time.sleep(.01)
        with (dest/'rss.csv').open('w') as f:csv.writer(f).writerows(points)
        for name in ('measurement.csv','checksums.tsv','config/c2me.toml'):
            shutil.copyfile(name,dest/Path(name).name)
        if a.profile:shutil.copyfile('worldgen.jfr',dest/'worldgen.jfr')
        if a.live_mib:
            shutil.copyfile('retained.csv',dest/'retained.csv')
            live,=csv.DictReader((dest/'retained.csv').read_text().splitlines())
            assert int(live['max'])==a.live_mib*2**20 and int(live['gcs'])>0 and int(live['holders'])>=a.count*a.edge**2
        if a.verify:
            for name in ('terrain.tsv','oracles.txt'):shutil.copyfile(name,dest/name)
        s.observe('n',len(points));assert points
with tempfile.TemporaryDirectory(prefix='c2-generation-') as tmp:
    root=Path(tmp);classes=root/'classes';classes.mkdir()
    (classes/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='generation_probe',version='1.0.0',environment='server',mixins=['gen.mixins.json'])))
    hooks=['GenHook']+(['TerrainHook'] if a.verify else [])+(['LiveHeap'] if a.live_mib else [])
    (classes/'gen.mixins.json').write_text(json.dumps({'required':True,'package':'gen.hooks','compatibilityLevel':'JAVA_25','mixins':hooks,'injectors':{'defaultRequire':1}}))
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',classes,*sorted(base.glob('*.java'))],check=True)
    probe=root/'generate-probe.jar';subprocess.run(['jar','cf',probe,'-C',classes,'.'],check=True)
    for raw in a.order:
        label,_,run=raw.partition(':');key,_,low=label.partition('+');assert low in ('','low')
        dest=out/(label+'-'+(run or '0'));dest.mkdir()
        print('Starting',raw,flush=True)
        with tempfile.TemporaryDirectory(dir=root) as d, contextlib.chdir(d):
            limits=[f'-Xmx{a.live_mib}M'] if a.live_mib else []
            s=Server(Gen,dict(profile='loader',rounds=1,cases=['gen'],launch=[*limits,'-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotServer'],mods=[probe,profiles[key]],processors=a.cpus,tick_rate=200),dest)
            s.current='gen'
            if low or a.workers:
                text='version = 3\n'
                if a.workers:text+=f'globalExecutorParallelism = {a.workers}\n'
                if low:text+='[chunkSystem]\nlowMemoryMode = true\n'
                Path('config').mkdir();Path('config/c2me.toml').write_text(text)
            s.run(Gen)
        rows=list(csv.DictReader((dest/'measurement.csv').read_text().splitlines()))[a.warmup:]
        assert len(rows)==a.count-a.warmup
        n=sum(int(r['full']) for r in rows);assert n==a.edge*a.edge*(a.count-a.warmup)
        rss=max(int(r[1]) for r in csv.reader((dest/'rss.csv').read_text().splitlines()))
        print(f"{raw} n={n} rate={n*1000/sum(float(r['ms']) for r in rows):.2f} RSS={rss/2**20:.0f}MiB heap={max(int(r['heap_abs_b']) for r in rows)/2**20:.0f}MiB alloc={sum(int(r['bytes']) for r in rows)/n/1024:.0f}KiB/full",flush=True)
