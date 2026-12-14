from pathlib import Path
import tempfile,sys,os,subprocess,json,tomllib,zipfile,concurrent.futures as futures,argparse
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here/'checks'))
from runtime import prepare
p=argparse.ArgumentParser()
p.add_argument('out',type=Path);p.add_argument('cache',type=Path);p.add_argument('eula',type=Path)
p.add_argument('--cases',nargs='+',required=True);p.add_argument('--arms',nargs='+',required=True)
p.add_argument('--observe',action='store_true');p.add_argument('--serial',action='store_true');p.add_argument('--trials',type=int,default=1)
p.add_argument('--oracle',action='store_true');p.add_argument('--workers',type=int,default=4)
p.add_argument('--also',type=Path,action='append',default=[])
a=p.parse_args();assets=prepare(a.cache,{'vanilla','c2me'},True); release=assets['c2me'][0]
worlds=here.parent/'saves';worlds.mkdir(exist_ok=True);out=a.out.resolve();out.mkdir(parents=True)
paths={name:here/(name+'.jar') for name in ('revised','default','low','legacy')}
with tempfile.TemporaryDirectory(dir=here) as temp:
    tmp=Path(temp);nested=tmp/'nested';nested.mkdir()
    with zipfile.ZipFile(release)as z:
        for k in z.namelist():
            if k.startswith('META-INF/jars/') and k.endswith('.jar'):(nested/Path(k).name).write_bytes(z.read(k))
    cp=os.pathsep.join([*map(str,assets['classpath']),str(nested/'*')]);probes={}
    def compile_probe(name,source,meta=None):
        d=tmp/name;d.mkdir();jar=d.with_suffix('.jar')
        subprocess.run(['javac','-proc:none','-cp',cp,'-d',d,*source],check=True)
        extra=[]
        if meta:extra=['-C',meta,'.']
        else:
            (d/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='order_observer',environment='server',version='1.0.0',mixins=['observe.json'])))
            (d/'observe.json').write_text(json.dumps({'required':True,'package':'trail.hooks','compatibilityLevel':'JAVA_25','mixins':['LevelHooks','Chunks','Pearl','Motion'],'injectors':{'defaultRequire':1}}))
        subprocess.run(['jar','cf',jar,'-C',d,'.',*extra],check=True);probes[name]=jar
    if a.observe:compile_probe('order',[here/'Order.java',here/'Hooks.java'])
    for case,folder,src in [('rings','proof','src'),('unload','probe','source'),('disk','disk','src')]:
        if case in a.cases:
            base=here/'checks'/folder;compile_probe(case,sorted((base/src).glob('*.java')),base/'meta')
    def run(case0,arm,iteration,**kw):
        case,_,count=case0.partition(':');tag=f'{case0.replace(":","-")}-{arm}-{iteration}'
        env={k:v for k,v in os.environ.items() if k not in ('SYNC_CHUNKS','CHAMBERS','FAST_NBT','TRACE_ACTIVATION','SNAPSHOT_PATH','REPLAY_PATH','WARM_CIRCUIT')}
        env.update(licensefile=str(a.eula),runtimes=str(a.cache),candidate=str(paths.get(arm,'')),c2rel=str(release),c2aev=str(out),c2at=str(tmp),CHAMBERS=count or '12',**kw)
        extra=[probes[case]] if case in probes else []
        if a.observe and arm!='vanilla':extra+=[probes['order']]
        if arm in paths:extra.extend(jar.resolve() for jar in a.also)
        with (out/(tag+'.log')).open('wb') as log:
            subprocess.run([sys.executable,'-B',here/'checks/compare.py',case,'patched' if arm in paths else arm,tag,'8',*extra],env=env,stdout=log,stderr=subprocess.STDOUT,check=True,timeout=100)
        result=json.loads((out/tag/'result.json').read_text())[case]
        if arm in paths:
            config=tomllib.loads((out/tag/'effective.toml').read_text());flags=config['chunkSystem']
            if arm in ('revised','low','legacy'):assert flags['syncEntityManager'] is True
            if arm=='legacy':assert flags['useLegacyScheduling'] is True
            if arm=='low':assert flags['lowMemoryMode'] is True
            if arm=='default':assert flags['syncEntityManager'] in (False,'default')
        print(tag,result,flush=True)
        return result
    def scenario(name):
        case=name.partition(':')[0];save=worlds/name.replace(':','-'); expected={};kwargs={}
        if case in ('repeater','natural'):
            if not save.exists():
                ref=run(name,'vanilla',0,SNAPSHOT_PATH=str(save));assert ref['returned'] and ref['surviving-after-power']==0 and ref['verified-open']>=1,ref
                save.with_suffix('.json').write_text(json.dumps({k:ref[k]for k in ('returned','surviving-after-power','verified-open')}))
            expected=json.loads(save.with_suffix('.json').read_text());kwargs['REPLAY_PATH']=str(save)
        elif case in ('unload','rings'):
            expected=run(case,'loader',0)
        elif case=='circuit_restart':kwargs['WARM_CIRCUIT']='true'
        errors=[]
        for i in range(a.trials):
            for arm in (list(reversed(a.arms)) if i%2 else a.arms):
                actual=run(name,arm,i,**kwargs)
                if a.oracle and expected and not all(actual[k]==v for k,v in expected.items()):errors.append((name,i,arm,actual,expected))
        return errors
    with futures.ThreadPoolExecutor(max_workers=1 if a.serial else a.workers)as e:
        fs=[e.submit(scenario,k)for k in a.cases];failures=[]
        for task in futures.as_completed(fs):
            try: failures.extend(task.result())
            except Exception as ex:failures.append(repr(ex))
        if failures:raise RuntimeError(failures)
