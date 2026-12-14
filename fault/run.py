"""Use disposable local-only worlds. Inject one exceptional progress stage, never block on it."""
import argparse, sys, json, tempfile, shutil, os, subprocess, time
from pathlib import Path
from zipfile import ZipFile
p=argparse.ArgumentParser(description=__doc__)
for k in ('checks','cache','eula','out'):p.add_argument('--'+k,required=True,type=Path)
p.add_argument('--candidate',type=Path)
a=p.parse_args();sys.path.insert(0,str(a.checks.resolve()))
if 'eula=true' not in a.eula.read_text().splitlines():p.error('accepted EULA required')
from runtime import prepare
assets=prepare(a.cache.resolve(),{'vanilla','c2me'},True)
release=assets['c2me'][0];cp=os.pathsep.join(map(str,assets['classpath']))
a.out.mkdir(parents=True,exist_ok=True)
with tempfile.TemporaryDirectory(prefix='throwaway-test-') as temp:
    root=Path(temp);src=Path(__file__).resolve().parent
    build=root/'classes';build.mkdir();deps=root/'deps';deps.mkdir()
    with ZipFile(release) as z:
        for n in z.namelist():
            if n.startswith('META-INF/jars/') and n.endswith('.jar'):(deps/Path(n).name).write_bytes(z.read(n))
    subprocess.run(['javac','-proc:none','-cp',cp+os.pathsep+str(deps/'*'),'-d',str(build),*src.glob('*.java')],check=True)
    (build/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='fault_probe',version='1',environment='server',mixins=['audit.mixins.json'])))
    (build/'audit.mixins.json').write_text(json.dumps(dict(required=True,package='audit.hooks',compatibilityLevel='JAVA_25',mixins=['BreakStage','Watch'],injectors={'defaultRequire':1})))
    subprocess.run(['jar','cf',root/'probe.jar','-C',build,'.'],check=True)
    runs=[('release',release)]+([('next',a.candidate),('storage',a.candidate)] if a.candidate else [])
    for tag,jar in runs:
        for on in (('false',) if tag=='storage' else ('false','true')):
            name=tag+'-'+on
            w=root/name;w.mkdir();(w/'mods').mkdir();(w/'config').mkdir()
            if tag=='storage':(w/'test-writes').touch()
            shutil.copyfile(jar,w/'mods'/'c2me.jar');shutil.copyfile(root/'probe.jar',w/'mods'/'observer.jar')
            (w/'eula.txt').write_text('eula=true\n');(w/'config'/'c2me.toml').write_text('version=3\n[chunkSystem]\ncrashEagerlyOnError='+on+'\n')
            (w/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nwhite-list=true\nenable-status=false\nonline-mode=false\nlevel-seed=20261212\npause-when-empty-seconds=-1\n')
            log=a.out/(name+'.log');obs=w/'observation';crashes=w/'crash-reports'
            data='';report='';crash=False
            with log.open('wb') as sink:
                proc=subprocess.Popen(['java','-Xms256M','-Xmx1536M','-XX:ActiveProcessorCount=6','-Duser.language=en','-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotServer','--nogui'],stdout=sink,stderr=subprocess.STDOUT,cwd=w,stdin=subprocess.DEVNULL)
                try:
                    end=time.monotonic()+45
                    while time.monotonic()<end:
                        data=obs.read_text() if obs.exists() else ''
                        report=''.join(f.read_text(errors='replace') for f in crashes.glob('crash-*.txt'))
                        crash=('Exception in chunk system' in report and 'intentional-structure-failure' in report)
                        if 't+40' in data or crash or proc.poll() is not None:break
                        time.sleep(.075)
                finally:
                    # A deliberately broken holder may prevent even a normal shutdown.
                    # Only terminate the disposable test JVM started right above.
                    if proc.poll() is None:proc.kill()
                    proc.wait(10)
            result=f'{name} crash_report={crash}\n{data}'
            print(result,flush=True);(a.out/(name+'.txt')).write_text(result)
            text=log.read_text(errors='replace')
            if tag=='storage':
                assert 'reopen OK' in data and 'deliberate-supplier-error' in text,log
                stop=text.split('Stopping server')[-1]
                assert 'shutdown-write-failure' in text and 'continuing remaining saves' in stop,log
                assert all('minecraft:'+d in stop for d in ('overworld','the_end','the_nether')),log
                assert proc.returncode==0 and 'Exception stopping' not in stop,log
                with (a.out/(name+'.txt')).open('a') as f:f.write('first world flush failed; all three saves ran; clean exit\\n')
                continue
            assert 'intentional-structure-failure' in text and 'Error upgrading chunk' in text,log
            assert 't+40' in data or (on=='true' and crash),log
