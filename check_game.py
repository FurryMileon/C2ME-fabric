"""Play the same two saves and independent controls under vanilla, Fabric, release, candidate."""
import argparse, os, subprocess, sys, json, tempfile
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
from zipfile import ZipFile

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--checks',type=Path,required=True)
p.add_argument('--cache',type=Path,required=True)
p.add_argument('--eula',type=Path,required=True)
p.add_argument('--candidate',type=Path,required=True)
p.add_argument('--out',type=Path,required=True)
p.add_argument('--fixtures',type=Path,help='Local saved worlds; otherwise create via vanilla')
p.add_argument('--jobs',type=int,default=3)
p.add_argument('--cases',nargs='+',default=['stale','natural','repeater','circuit_restart','rings','unload','storage','pearl_save','warm'])
p.add_argument('--also',type=Path,action='append',default=[],help='Optional companion mod for a separate smoke test')
a=p.parse_args();checks=a.checks.resolve();out=a.out.resolve();out.mkdir(parents=True)
if 'eula=true' not in a.eula.read_text().splitlines():p.error('accepted EULA required')
sys.path.insert(0,str(checks))
from runtime import prepare
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True)
release=assets['c2me'][0]
with tempfile.TemporaryDirectory(prefix='c2-mechanics-') as d:
    root=Path(d);nested=root/'nested';nested.mkdir()
    env=dict(os.environ,licensefile=str(a.eula.resolve()),candidate=str(a.candidate.resolve()),c2rel=str(release),c2aev=str(out),c2at=str(root),runtimes=str(a.cache.resolve()))
    for key in ('SYNC_CHUNKS','CHAMBERS','FAST_NBT','TRACE_ACTIVATION','SNAPSHOT_PATH','REPLAY_PATH','WARM_CIRCUIT'):env.pop(key,None)
    with ZipFile(release) as z:
        for n in z.namelist():
            if n.startswith('META-INF/jars/') and n.endswith('.jar'):(nested/Path(n).name).write_bytes(z.read(n))
    cp=os.pathsep.join([*map(str,assets['classpath']),str(nested/'*')])
    def probe(unit,source):
        c=root/unit;c.mkdir();jar=c.with_suffix('.jar')
        subprocess.run(['javac','-proc:none','-cp',cp,'-d',c,*sorted((checks/unit/source).glob('*.java'))],check=True)
        subprocess.run(['jar','cf',jar,'-C',c,'.','-C',checks/unit/'meta','.'],check=True)
        return jar
    extras={}
    if 'rings' in a.cases:extras['rings']=probe('proof','src')
    if 'unload' in a.cases:extras['unload']=probe('probe','source')
    if 'stale' in a.cases:
        classes=root/'stale';classes.mkdir()
        (classes/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='stale_probe',version='1.0.0',environment='server',mixins=['stale.mixins.json'])))
        (classes/'stale.mixins.json').write_text(json.dumps(dict(required=True,package='latency.hooks',compatibilityLevel='JAVA_25',mixins=['StaleTransition','ReplayReady'],injectors={'defaultRequire':1})))
        src=Path(__file__).resolve().parent/'bench'
        subprocess.run(['javac','-proc:none','-cp',cp,'-d',classes,src/'StaleTransition.java',src/'Epoch.java'],check=True)
        stale=root/'stale.jar';subprocess.run(['jar','cf',stale,'-C',classes,'.'],check=True)
    def play(case,profile,suffix='',extra=(),**kw):
        if profile=='patched' and case in ('rings','natural','repeater','circuit_restart'):
            kw.setdefault('SYNC_CHUNKS','true')
        label=profile+'-'+case+suffix
        mods=([extras[case]] if case in extras and not extra else [])+list(extra)
        with (out/(label+'.log')).open('wb') as f:
            subprocess.run([sys.executable,'-B',checks/'compare.py',case,profile,label,'4',*mods],env={**env,**kw},stdout=f,stderr=subprocess.STDOUT,check=True,timeout=230)
        return json.loads((out/label/'result.json').read_text())[case]
    def circuit(case):
        if case=='stale':
            result=play('rings','patched','-reissue',[stale])
            assert result['lifecycle']=='premature=false, ready=true, unloaded=true',result
            print('delayed promotion:',result,flush=True)
            return
        if case=='warm':
            baseline=play('circuit_restart','vanilla','-warm',WARM_CIRCUIT='1')
            candidate=play('circuit_restart','patched','-warm',WARM_CIRCUIT='1')
            assert baseline==candidate,(baseline,candidate)
            print('warm circuit matched',flush=True)
            return
        if case in ('natural','repeater'):
            fixture='survival-arm' if case=='natural' else 'fixture-12';n='1' if case=='natural' else '12'
            world=((a.fixtures.resolve() if a.fixtures else root)/fixture)
            options={'REPLAY_PATH':str(world),'CHAMBERS':n}
            if a.fixtures:base=play(case,'vanilla',**options)
            else:base=play(case,'vanilla',SNAPSHOT_PATH=str(world),CHAMBERS=n)
            assert base['returned'] and base['surviving-after-power']==0 and base['verified-open']>=1,base
            before=play(case,'release',**options)
            print('release',case,before,flush=True)
            default=play(case,'patched','-off',SYNC_CHUNKS='false',**options)
            print('candidate off',case,default,flush=True)
            result=play(case,'patched',**options)
            expected={k:base[k] for k in result}
        else:
            expected=play(case,'loader' if case in extras else 'vanilla')
            result=play(case,'patched')
        assert result==expected,(case,expected,result)
        print(case,'matched',flush=True)
        if a.also and case in ('storage','circuit_restart'):
            compat=play(case,'patched','-mods',extra=[f.resolve() for f in a.also]);assert compat==expected,compat
            print(case,'with companions matched',flush=True)
    with ThreadPoolExecutor(a.jobs) as pool:
        list(pool.map(circuit,a.cases))
