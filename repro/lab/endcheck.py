"""Generate fresh Overworld chunks from real tickets on 26.1.2 or 26.4. Server only."""
import argparse, contextlib, csv, hashlib, json, os, shutil, subprocess, sys, tempfile, time
from pathlib import Path

base = Path(__file__).resolve().parent
sys.path.insert(0,str(base/'checks'))
import runtime
from server import Server


def classpath(mc, cache, server):
    libs = [runtime._fetch(cache, jar, True) for jar in runtime._LOADER]
    if mc == '26.4':
        bundle = runtime._fetch(cache, runtime._SERVER, True)
        libs.extend(runtime._bundled_jars(cache, bundle))
    else:
        assert runtime._cached_sha256(server) == 'cd47e7c38328f64768fd17af8fcd8b22496b40b63d4ffee81e71ae059fedcb42'
        libs.extend(runtime._bundled_jars(server.parent/'cache', server))
    return os.pathsep.join(map(str,libs))


def probe(cp, mc, root, verify):
    src = base/'gen'
    out = root/'classes'
    out.mkdir()
    sources = [src/'GenHook.java', src/'Generate.java', src/mc/'Biomes.java']
    hooks = ['GenHook']
    if verify:
        hooks.append('TerrainHook')
        sources.append((src if mc == '26.4' else src/mc)/'TerrainHook.java')
    (out/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='generation_probe',version='1.0.0',environment='server',mixins=['gen.mixins.json'])))
    (out/'gen.mixins.json').write_text(json.dumps({'required':True,'package':'gen.hooks','compatibilityLevel':'JAVA_25','mixins':hooks,'injectors':{'defaultRequire':1}}))
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',out,*sources],check=True)
    jar = root/'generation-probe.jar'
    subprocess.run(['jar','cf',jar,'-C',out,'.'],check=True)
    return jar


class Trial:
    TERRAIN='normal'
    def __init__(self, args):
        self.args = args

    def run(self,s):
        a = self.args
        dst = s.output
        marker = Path('signal')
        marker.write_text(','.join(map(str,[a.edge,a.width,a.warmup,a.count,'profile' if a.profile else 'test','verify' if a.verify else 'time',a.x,a.z])))
        if a.ordered and a.verify:
            raise ValueError('FEATURES replay and terrain snapshots must run separately')
        marker.rename('ordered.start' if a.ordered else 'bench.start')
        stat = Path(f'/proc/{s.proc.pid}/statm')
        begin,end,finish = map(Path,['interval.start','interval.end','bench.done'])
        t = time.monotonic()
        points = []
        while not finish.exists():
            s._alive()
            if time.monotonic()-t>140:
                raise TimeoutError('generation did not finish')
            if begin.exists() and not end.exists():
                points.append((time.monotonic()-t,int(stat.read_text().split()[1])*os.sysconf('SC_PAGE_SIZE')))
            time.sleep(.01)
        assert points
        with (dst/'rss.csv').open('w') as f:csv.writer(f).writerows(points)
        files=['measurement.csv','checksums.tsv','complete.tsv']
        if a.ordered:files.append('features.tsv')
        if a.ordered and os.getenv('V7_SITES') == '1':files.append('sites.tsv')
        if a.ordered and 'test_decorprobe' in s.mods:
            files.extend(('decor-order.tsv', 'decor-features.tsv', 'decor-terminals.tsv'))
        if a.sample:files.extend(('sample.raw','sample.map'))
        if a.profile:files.append('worldgen.jfr')
        if a.verify:files.append('terrain.tsv')
        for f in files:shutil.copyfile(f,dst/f)
        if a.dump_dfc:
            assert 'c2me' in s.mods and 'generatoraccelerator2' not in s.mods
            shutil.copytree('cache/c2me-dfc', dst/'compiled')
        s.observe('measured',len(points))


def run(args):
    if 'eula=true' not in args.eula.read_text().splitlines(): raise ValueError('accepted EULA required')
    if not 0 <= args.warmup < args.count:raise ValueError('invalid warmup')
    cp=classpath(args.mc,args.cache.resolve(),args.server.resolve())
    out=args.out.resolve();out.mkdir(parents=True,exist_ok=True)
    builds={k:[Path(j).resolve() for j in v.split(',')] for k,v in (arg.split('=',1) for arg in args.build)}
    builds['vanilla']=[]
    common=[p.resolve() for p in args.common]+[base.parent/('complete-'+args.mc+'.jar')]
    if args.sample:common.append(base.parent/'capture.jar')
    with tempfile.TemporaryDirectory(prefix='c2me-compare-') as td:
        root=Path(td)
        test=probe(cp, args.mc,root,args.verify)
        for entry in args.order:
            label,i=entry.split(':'); dest=out/(label+'-'+i);dest.mkdir()
            mods=[*common,*builds[label]]
            meta=dict(mc=args.mc,seed=args.seed,x=args.x,z=args.z,edge=args.edge,width=args.width,count=args.count,warmup=args.warmup,cpus=args.cpus,workers=args.workers,affinity=sorted(os.sched_getaffinity(0)),heap=args.heap,probe=args.verify,profile=args.profile,mods={p.name:runtime._cached_sha256(p) for p in mods})
            (dest/'inputs.json').write_text(json.dumps(meta,indent=2)+'\n')
            print('Starting',entry,flush=True)
            with tempfile.TemporaryDirectory(dir=root) as home, contextlib.chdir(home):
                launcher=[f'-Xmx{args.heap}M','-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotServer']
                if args.sample:launcher[:0]=[f'-Dcapture.x={args.sample[0]}',f'-Dcapture.z={args.sample[1]}']
                s=Server(Trial,dict(profile='loader',rounds=1,cases=['gen'],launch=launcher,mods=[test,*mods],processors=args.cpus,tick_rate=200,seed=args.seed,minecraft=args.mc,workers=args.workers),dest)
                s.current='gen';s.run(Trial(args))
            rows=list(csv.DictReader((dest/'measurement.csv').read_text().splitlines()))
            assert len(rows)==args.count and all(int(row['full'])==args.edge**2 for row in rows)
            for f in ['checksums.tsv']+(['terrain.tsv'] if args.verify else []):
                hashes=(dest/f).read_text().splitlines()
                assert len(hashes)==args.count*args.edge**2==len({row.rsplit('\t',1)[0]for row in hashes})
            rows=rows[args.warmup:]
            n=len(rows)*args.edge**2
            print(f"{entry} n={n} rate={n*1000/sum(float(r['ms']) for r in rows):.2f} cpu_ms={sum(float(r['cpu_ms'])for r in rows)/n:.2f} Kalloc={sum(float(r['bytes']) for r in rows)/n/1024:.0f}",flush=True)


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    for flag in ('cache','server','out','eula'):p.add_argument('--'+flag,required=True,type=Path)
    for flag,value in [('seed',20261212),('edge',9),('width',4),('warmup',7),('count',18),('x',2560),('z',-2240),('cpus',8),('heap',2048),('workers',None)]:p.add_argument('--'+flag,type=int,default=value)
    p.add_argument('--mc',choices=['26.1.2','26.4'],required=True)
    p.add_argument('--verify',action='store_true')
    p.add_argument('--ordered',action='store_true')
    p.add_argument('--dump-dfc',action='store_true')
    p.add_argument('--sample',type=int,nargs=2)
    p.add_argument('--profile',action='store_true')
    p.add_argument('--build',action='append',default=[])
    p.add_argument('--common',action='append',type=Path,default=[])
    p.add_argument('order',nargs='+')
    run(p.parse_args())
