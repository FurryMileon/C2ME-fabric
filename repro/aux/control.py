from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import os,shutil,tempfile,subprocess,sys,json,re
src=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve();out.mkdir(parents=True)
cache=Path(sys.argv[2]); eula=Path(sys.argv[3]); assert 'eula=true' in eula.read_text().splitlines()
sys.path.insert(0,str(src.parent/'checks'))
from runtime import prepare
assets=prepare(cache,{'vanilla','c2me'},True);cp=os.pathsep.join(map(str,assets['classpath']))
variants={'revised':src.parent/'revised.jar','default':src.parent/'default.jar'}
plan=[('revised',mode)for mode in ('store','save','plain','autosave','retrack','save','error','publication','retarget')]+[('default','store'),('default','save')]
if sys.argv[4:]:plan=[case for case in plan if case[1]in sys.argv[4:]]
with tempfile.TemporaryDirectory(dir=src) as d:
    tmp=Path(d);classes=tmp/'out';classes.mkdir();probe=tmp/'probe.jar'
    subprocess.run(['javac','-proc:none','-cp',cp,'-d',classes,src/'Contrast.java',src/'EntityRead.java',src/'Retarget.java'],check=True)
    (classes/'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1,id='comparator_ctrl',version='1',environment='server',mixins=['ctrl.mixins.json'])))
    (classes/'ctrl.mixins.json').write_text(json.dumps({'required':True,'package':'paired','compatibilityLevel':'JAVA_25','mixins':['Contrast','EntityRead','Retarget'],'injectors':{'defaultRequire':1}}))
    subprocess.run(['jar','cf',probe,'-C',classes,'.'],check=True)
    def play(args):
        i,(profile,mode)=args
        name=f'{profile}-{mode}-{i}';w=tmp/name;w.mkdir(); (w/'mods').mkdir();(w/'config').mkdir()
        if variants[profile]:shutil.copyfile(variants[profile],w/'mods'/'c2me.jar')
        shutil.copyfile(probe,w/'mods'/'probe.jar')
        flag={'revised':'syncEntityManager = true'}.get(profile,'')
        (w/'config/c2me.toml').write_text(f'version = 3\nglobalExecutorParallelism = 4\n[chunkSystem]\n{flag}\n')
        (w/'eula.txt').write_text('eula=true\n')
        (w/'server.properties').write_text('server-ip=127.0.0.1\nserver-port=0\nwhite-list=true\nenable-status=false\nonline-mode=false\nlevel-seed=20261212\npause-when-empty-seconds=-1\n')
        log=out/(name+'.log')
        with log.open('wb') as f:
            result=subprocess.run(['java','-Xms256M','-Xmx1536M','-XX:ActiveProcessorCount=6','-Duser.language=en','-Dprobe='+mode,'-cp',cp,'net.fabricmc.loader.impl.launch.knot.KnotServer','--nogui'],cwd=w,stdout=f,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,timeout=48)
        text=log.read_text(errors='replace'); err=re.findall(r'(?:Caused by: )?(java.lang.IllegalStateException: [^\n]+)',text)
        if flag:assert flag in (w/'config/c2me.toml').read_text()
        row={'exit':result.returncode,'retries':text.count('Retrying read of chunk'),'cause':err[:2],'crashed':any((w/'crash-reports').glob('*.txt')),'error':[line for line in text.splitlines() if '/ERROR]' in line]}
        for f in ('observed','result'):
            if(w/f).is_file():row[f]=(w/f).read_text()
        print(name,row,flush=True)
        return name,row
    with ThreadPoolExecutor(3) as ex: rows=dict(ex.map(play,enumerate(plan)))
    (out/'results.json').write_text(json.dumps(rows,indent=2)+'\n')
    for name,row in rows.items():
        if '-error-' in name:
            assert row['exit']==0 and not row['crashed'] and row.get('result')=='failure observed, old data protected, reactivation and second unload completed',row
            assert row['cause'] and all(s.endswith('intentional-entity-source') for s in row['cause']),row
            assert any('Failed to read chunk [128, 123]' in s for s in row['error']),row
            assert all(any(m in s for m in ('Failed to read chunk [128, 123]', 'Failed to load chunk 128,123', 'Failed to load entity chunk [128, 123]', 'Negative index in crash report handler (3/4)')) for s in row['error']),row
            continue
        assert row['exit']==0 and 'result' in row and not row['crashed'] and not row['cause'] and not row['error'],(name,row)
        if '-retarget-' in name:
            assert int(row['observed'].split(' -> ')[1])>33 and row['result']=='same holder recovered at 32, block ticks enabled, entities stayed inactive, unloaded'
        elif '-publication-' in name:
            assert row.get('observed')=='loaded across save' and row['result']=='synchronous FULL survived save'
        elif '-store-' in name:
            assert row['result'].endswith('newRead=2')
            assert 'read=supplier-exception' in row['result'] and row['retries']==0
            assert 'waiting=supplier-exception' in row['result']
        else:
            assert row['result']=='unloaded after tick'
            assert row['observed']==('beforeNextTickLoaded=true' if '-plain-' in name or '-retrack-' in name else 'beforeNextTickLoaded=false')
