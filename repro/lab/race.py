"""Generate and time fresh Minecraft 26.4 chunks through real tickets."""

import argparse
import contextlib
import csv
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

from checks import runtime
from checks.server import Server

LAB = Path(__file__).resolve().parent
ROOT = LAB.parent
DEFAULT_CACHE = Path(os.environ.get('XDG_CACHE_HOME', Path.home() / '.cache')) / 'c2me-repro' / '26.4'


def classpath(args):
    if args.classpath:
        # The trial cwd is a disposable world, not the repro directory.
        return os.pathsep.join(str(Path(part).resolve(strict=True)) for part in args.classpath.split(os.pathsep))
    cache = args.cache.resolve()
    bundle = args.server.resolve(strict=True) if args.server else runtime._fetch(cache, runtime._SERVER, not args.online)
    if runtime._cached_sha256(bundle) != runtime._SERVER.sha256:
        raise ValueError(f'Not the pinned official 26.4 server bundler: {bundle}')
    jars = [runtime._fetch(cache, jar, not args.online) for jar in runtime._LOADER]
    jars.extend(runtime._bundled_jars(cache, bundle))
    return os.pathsep.join(map(str, jars))


def probe(cp, root, verify):
    src = LAB / 'gen'
    out = root / 'generation-classes'
    out.mkdir()
    sources = [src / 'GenHook.java', src / 'Generate.java', src / '26.4' / 'Biomes.java']
    hooks = ['GenHook']
    if verify:
        hooks.append('TerrainHook')
        sources.append(src / 'TerrainHook.java')
    (out / 'fabric.mod.json').write_text(json.dumps(dict(schemaVersion=1, id='generation_probe', version='1.0.0',
                                                        environment='server', mixins=['gen.mixins.json'])))
    (out / 'gen.mixins.json').write_text(json.dumps(dict(required=True, package='gen.hooks',
                                                        compatibilityLevel='JAVA_25', server=hooks,
                                                        injectors={'defaultRequire': 1})))
    subprocess.run(['javac', '-proc:none', '--release', '25', '-cp', cp, '-d', out, *sources], check=True)
    jar = root / 'generation-probe.jar'
    subprocess.run(['jar', '--create', '--file', jar, '-C', out, '.'], check=True)
    return jar


def workload_args(parser, workers=None):
    parser.add_argument('--eula', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--mc', choices=('26.4',), default='26.4')
    parser.add_argument('--classpath', help='Official 26.4 game/runtime classpath; overrides --cache and --server')
    parser.add_argument('--cache', type=Path, default=DEFAULT_CACHE)
    parser.add_argument('--server', type=Path, help='Pinned stock 26.4 bundler (default: under --cache)')
    parser.add_argument('--online', action='store_true', help='Download missing pinned inputs into --cache')
    parser.add_argument('--native', choices=('on', 'off'), default='off' if os.getenv('GEN_DISABLE_NATIVE') == '1' else 'on')
    for flag, value in [('seed', 20261212), ('edge', 9), ('width', 4), ('warmup', 7), ('count', 18),
                        ('x', 2560), ('z', -2240), ('cpus', 8), ('heap', 2048), ('workers', workers)]:
        parser.add_argument('--' + flag, type=int, default=value)
    parser.add_argument('--build', action='append', default=[], metavar='LABEL=JAR[,JAR]')


def argument_parser(description):
    parser = argparse.ArgumentParser(description=description)
    workload_args(parser)
    parser.add_argument('--verify', action='store_true')
    parser.add_argument('--profile', action='store_true')
    parser.add_argument('--common', action='append', type=Path, default=[], metavar='PROBE_JAR')
    parser.add_argument('--coverage', type=Path, metavar='COVERAGE_JAR',
                        help='Load a branch counter agent in the diagnostic JVM only')
    parser.add_argument('order', nargs='+', metavar='LABEL:RUN')
    return parser


def inputs(args):
    if 'eula=true' not in args.eula.read_text().splitlines():
        raise ValueError('Accepted server EULA required')
    if not 0 <= args.warmup < args.count or args.edge <= 0 or args.width <= 0:
        raise ValueError('Require positive edge/width and 0 <= warmup < count')
    builds = {'vanilla': []}
    for build in args.build:
        label, jars = build.split('=', 1)
        if label in builds:
            raise ValueError(f'Duplicate build label: {label}')
        builds[label] = [Path(jar).resolve(strict=True) for jar in jars.split(',')]
    out = args.out.resolve()
    orders = args.order or [f'{label}:1' for label in builds]
    trials = []
    destinations = set()
    for item in orders:
        if not re.fullmatch(r'[\w.-]+:[\w.-]+', item):
            raise ValueError(f'Expected LABEL:RUN, got {item}')
        label, number = item.split(':')
        dest = out / (label + '-' + number)
        if dest.exists() or dest in destinations:
            raise ValueError(f'Use a fresh trial directory: {dest}')
        destinations.add(dest)
        if label == 'release' and label not in builds:
            builds[label] = [runtime._fetch(args.cache.resolve(), runtime._C2ME, not args.online)]
        trials.append((item, dest, builds[label]))
    return trials


def settings(args, cp, mods, agents=(), pack=None):
    return dict(classpath=cp, mods=mods, agents=agents, pack=pack, cpus=args.cpus, heap=args.heap,
                seed=args.seed, workers=args.workers, native=args.native == 'on')


def record(args, dest, mods, **extra):
    keys = ('mc', 'seed', 'x', 'z', 'edge', 'width', 'count', 'warmup', 'cpus', 'workers', 'heap', 'native')
    meta = {key: getattr(args, key) for key in keys}
    meta.update(affinity=sorted(os.sched_getaffinity(0)), mods={p.name: runtime._cached_sha256(p) for p in mods},
                dimension=os.getenv('GEN_DIMENSION', 'overworld'), **extra)
    if 'GEN_SPACING' in os.environ:
        meta['spacing'] = int(os.environ['GEN_SPACING'])
        if meta['spacing'] < args.edge:
            raise ValueError('Requested tiles must not overlap')
    (dest / 'inputs.json').write_text(json.dumps(meta, indent=2) + '\n')


class Trial:
    def __init__(self, args):
        self.args = args
        self.terrain = 'flat' if os.getenv('GEN_FLAT') == '1' else 'normal'
        self.pack = None
        if os.getenv('V7_AIR') == '1':
            self.pack = {'data/minecraft/tags/block/air.json': json.dumps(
                dict(replace=True, values=['minecraft:air', 'minecraft:water', 'minecraft:stone']))}

    def signal(self, name='bench.start', profile=None, verify=None):
        a = self.args
        if profile is None:
            profile = a.profile
        if verify is None:
            verify = a.verify
        marker = Path('signal')
        marker.write_text(','.join(map(str, (a.edge, a.width, a.warmup, a.count, 'profile' if profile else 'test',
                                             'verify' if verify else 'time', a.x, a.z))))
        marker.rename(name)

    def measure(self, server):
        stat = Path(f'/proc/{server.proc.pid}/statm')
        begin, end, finish = map(Path, ('interval.start', 'interval.end', 'bench.done'))
        page_size = os.sysconf('SC_PAGE_SIZE')
        start = time.monotonic()
        points = []
        while not finish.exists():
            server._alive()
            now = time.monotonic()
            if now - start > 140:
                raise TimeoutError(f'Generation did not finish; see {server.log}')
            if begin.exists() and not end.exists():
                points.append((now - start, int(stat.read_text().split()[1]) * page_size))
            time.sleep(.01)
        if not points:
            raise RuntimeError('No RSS samples during the marked generation interval')
        with (server.output / 'rss.csv').open('w') as stream:
            csv.writer(stream).writerows(points)
        server.observe('measured', len(points))

    def files(self, server):
        result = ['measurement.csv', 'checksums.tsv']
        if self.args.profile:
            result.append('worldgen.jfr')
        if self.args.verify:
            result.append('terrain.tsv')
        return result

    def run(self, server):
        self.signal()
        self.measure(server)
        for name in self.files(server):
            shutil.copyfile(name, server.output / name)


def summary(args, item, dest, hashes):
    with (dest / 'measurement.csv').open() as stream:
        rows = list(csv.DictReader(stream))
    if len(rows) != args.count or any(int(row['full']) != args.edge ** 2 for row in rows):
        raise AssertionError(f'Wrong number of completed chunks: {dest}')
    for name in hashes:
        lines = (dest / name).read_text().splitlines()
        if not len(lines) == args.count * args.edge ** 2 == len({row.rsplit('\t', 1)[0] for row in lines}):
            raise AssertionError(f'Missing or repeated chunks in {dest / name}')
    rows = rows[args.warmup:]
    n = len(rows) * args.edge ** 2
    print(f"{item} n={n} rate={n*1000/sum(float(r['ms']) for r in rows):.2f} "
          f"cpu_ms={sum(float(r['cpu_ms']) for r in rows)/n:.2f} "
          f"Kalloc={sum(float(r['bytes']) for r in rows)/n/1024:.0f}", flush=True)


def run(args, trial_type=Trial):
    trials = inputs(args)
    cp = classpath(args)
    common = [p.resolve(strict=True) for p in args.common]
    if args.coverage:
        if args.profile:
            raise ValueError('Run coverage and profiling separately')
        agents = [args.coverage.resolve(strict=True)]
        common.extend(agents)
    else:
        agents = []
    case = trial_type(args)
    with tempfile.TemporaryDirectory(prefix='c2me-repro-') as td:
        root = Path(td)
        driver = probe(cp, root, args.verify)
        for item, dest, build in trials:
            mods = [*common, *build]
            dest.mkdir(parents=True)
            record(args, dest, mods, verify=args.verify, profile=args.profile, coverage=bool(agents),
                   ordered=getattr(args, 'ordered', False), terrain=case.terrain)
            print('Starting', item, flush=True)
            with tempfile.TemporaryDirectory(dir=root) as home, contextlib.chdir(home):
                server = Server(case.terrain, settings(args, cp, [driver, *mods], agents, case.pack), dest)
                server.run(case)
            summary(args, item, dest, ['checksums.tsv', *(['terrain.tsv'] if args.verify else [])])


if __name__ == '__main__':
    run(argument_parser(__doc__).parse_args())
