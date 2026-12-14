import contextlib, importlib, json, os, sys, tempfile
from pathlib import Path
from runtime import prepare
from server import Server

case, profile, tag, processors, *extra = sys.argv[1:]
assert 'eula=true' in Path(os.environ['licensefile']).read_text().splitlines()
mod = importlib.import_module('cases.' + case)
out = Path(os.environ['c2aev']) / tag
out.mkdir(parents=True)
assets = prepare(Path(os.environ['runtimes']), {'vanilla', 'c2me'}, True)
mods = {'vanilla': [], 'loader': [], 'release': [os.environ['c2rel']], 'patched': [os.getenv('candidate', '')]}[profile]
launch = (['-jar', str(assets['vanilla'][0])] if profile == 'vanilla' else
          ['-cp', os.pathsep.join(map(str,assets['classpath'])), 'net.fabricmc.loader.impl.launch.knot.KnotServer'])
with tempfile.TemporaryDirectory(dir=os.environ['c2at']) as d, contextlib.chdir(d):
    settings = dict(profile=profile, cases=[case], rounds=1, launch=launch, mods=mods+extra, processors=int(processors), tick_rate=20)
    s = Server(mod, settings, out)
    s.current = case
    if hasattr(mod,'configure'):
        mod.configure(s)
    s.run(mod)
    results=json.dumps(s.observations,sort_keys=True)
    (out/'result.json').write_text(results+'\n')
    print(tag, results)
