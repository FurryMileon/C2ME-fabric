"""Summarize independent server processes. Ignore diagnostics, JFR and seed runs."""
from pathlib import Path
from statistics import mean, median
import argparse, csv, math

p=argparse.ArgumentParser(description=__doc__)
p.add_argument('kind',choices=['gen','activation','compare'])
p.add_argument('folder',type=Path)
p.add_argument('labels',nargs='+',help='e.g. release:a,b,c candidate:a,b,c')
p.add_argument('--warmup',type=int,default=3)
a=p.parse_args()

def variants():
    for selector in a.labels:
        key,ids=selector.split(':')
        yield key,[a.folder/f'{key}-{suffix}' for suffix in ids.split(',')]

def rows(d):return list(csv.DictReader((d/'measurement.csv').read_text().splitlines()))

def summarize(k,observations):
    print(k,len(observations),'processes. Values: mean [min, max] of per-process statistics.')
    for field in observations[0]:
        vals=[r[field] for r in observations]
        print('  %-21s %10.3f [%10.3f, %10.3f]'%(field,mean(vals),min(vals),max(vals)))

def generate(d):
    series=rows(d)[a.warmup:]
    def total(field):return sum(float(r[field]) for r in series)
    n=total('full'); assert n and all(int(r['full'])==int(series[0]['full']) for r in series)
    rss=[int(r[1]) for r in csv.reader((d/'rss.csv').read_text().splitlines())]
    return {'targets':n,'FULL/s':n*1000/total('ms'),'process ms/FULL':total('cpu_ms')/n,'main ms/FULL':total('main_ms')/n,'alloc KiB/FULL':total('bytes')/1024/n,'peak RSS MiB':max(rss)/2**20,'peak heap used MiB':max(float(r['heap_abs_b']) for r in series)/2**20,'GC ms':total('gc_ms')}

def activate(d,mode):
    series=[r for r in rows(d) if int(r['round'])>=a.warmup and r['mode']==mode]
    def get(field):return [float(r[field]) for r in series]
    ms=get('ms'); hot=sum(get('hot_count'))
    return {'wall mean ms':mean(ms),'wall p50 ms':median(ms),'wall last rank ms':max(ms),'main CPU ms':mean(get('server_ms')),'process CPU ms':mean(get('cpu_ms')),'main alloc MB':mean(get('main_mb')),'early per 100':100*sum(get('early_count'))/sum(get('chunks')),**({'warm B/lookup':sum(get('hot_bytes'))/hot} if hot else {})}

def compare(d,ref):
    def values(d,fn):
        tab={}
        for x,z,digest in csv.reader((d/fn).read_text().splitlines(),delimiter='\t'):
            assert (x,z) not in tab
            tab[x,z]=digest
        return tab
    for name in ('terrain.tsv','checksums.tsv'):
        r=values(ref,name); t=values(d,name); assert r.keys()==t.keys() and r
        different=[pos for pos in r if r[pos]!=t[pos]]
        print(d.name,name,f'{len(different)}/{len(r)} different')
        if name=='terrain.tsv' and different:raise AssertionError(different[:5])
    checks=(d/'oracles.txt').read_text().splitlines()
    assert len(checks)>=2 and checks[:2]==(ref/'oracles.txt').read_text().splitlines()[:2]

ref=None
for label,dirs in variants():
    if a.kind=='gen':summarize(label,[generate(d) for d in dirs])
    elif a.kind=='activation':
        for mode in ('dense','scatter','new'):summarize(label+' '+mode,[activate(d,mode) for d in dirs])
    else:
        if ref is None:ref=dirs[0]
        for d in dirs:compare(d,ref)
