"""Compile separate 26.4 diagnostics; never create or modify a C2ME jar."""

import argparse
import json
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

LAB = Path(__file__).resolve().parent
ROOT = LAB.parent
GEN = LAB / 'gen' / '26.4'


def javac(cp, dest, sources):
    dest.mkdir(parents=True, exist_ok=True)
    classpath = ['-cp', cp] if cp else []
    subprocess.run(['javac', '-proc:none', '--release', '25', *classpath, '-d', dest, *sources], check=True)


def build(cp, output, mod, sources, *, package=None, hooks=(), plugin=None, entrypoint=None, agent=None):
    with tempfile.TemporaryDirectory(prefix='c2me-probe-') as tmp:
        root = Path(tmp)
        classes = root / 'classes'
        javac(cp, classes, sources)
        meta = dict(schemaVersion=1, id=mod, version='1.0.0', environment='server',
                    depends={'minecraft': '26.4', 'java': '>=25'})
        if package:
            config = mod + '.mixins.json'
            meta['mixins'] = [config]
            spec = dict(required=True, package=package, compatibilityLevel='JAVA_25',
                        server=list(hooks), injectors={'defaultRequire': 1})
            if plugin:
                spec['plugin'] = plugin
            (classes / config).write_text(json.dumps(spec))
        if entrypoint:
            meta['entrypoints'] = {'server': [entrypoint]}
        (classes / 'fabric.mod.json').write_text(json.dumps(meta))
        output.parent.mkdir(parents=True, exist_ok=True)
        cmd = ['jar', '--create', '--file', output]
        if agent:
            manifest = root / 'manifest.mf'
            manifest.write_text(f'Manifest-Version: 1.0\nPremain-Class: {agent}\n\n')
            cmd.extend(('--manifest', manifest))
        subprocess.run([*cmd, '-C', classes, '.'], check=True)
    return output


def sources(name):
    return sorted((ROOT / name / 'gen').glob('*.java'))


def build_phase(output):
    return build(None, output, 'phaseprobe', sources('phaseprobe'), agent='gen.phaseprobe.PhaseAgent')


def nested_paths(archive):
    return [entry['file'] for entry in json.loads(archive.read('fabric.mod.json')).get('jars', [])]


def layout_of(archive, paths):
    sentinel = 'com/ishland/c2me/opts/worldgen/vanilla/common/surface/SurfaceProgram.class'
    for path in paths:
        if '-opts-worldgen-vanilla-' in path:
            with archive.open(path) as stream, ZipFile(stream) as module:
                return 'clean' if sentinel in module.namelist() else 'release'
    raise ValueError('Expected a standard aggregate 26.4 C2ME jar with a nested vanilla-worldgen module')


def extract_jars(archive, paths, dest):
    dest.mkdir(parents=True, exist_ok=True)
    result = []
    for path in paths:
        jar = dest / Path(path).name
        with archive.open(path) as source, jar.open('wb') as output:
            shutil.copyfileobj(source, output)
        result.append(jar)
    return result


def expand_classpath(jars, scratch):
    # Fabric finds its bundled MixinExtras at runtime; javac does not see nested jars.
    if not any(jar.name.startswith('mixinextras-') for jar in jars):
        for jar in jars:
            if jar.name.startswith('fabric-loader-'):
                with ZipFile(jar) as loader:
                    jars.extend(extract_jars(loader, [path for path in loader.namelist()
                                                     if path.endswith('.jar') and Path(path).name.startswith('mixinextras-')],
                                             scratch))
                break
    return os.pathsep.join(map(str, jars))


def diagnostic_mods(cp, output, layout, pair_deps, only):
    candidate = layout == 'clean'
    core = [ROOT / 'caveproof' / 'gen' / name for name in ('CaveProbe.java', 'Demand.java')]
    mods = {
        'proofs-26.4': ('sample_oracle', [LAB / 'Exact.java', GEN / 'VersionProof.java'],
                       dict(entrypoint='gen.Exact')),
        'extras-26.4': ('cpu_extra_proofs', [GEN / 'ExtraProof.java'], dict(entrypoint='gen.ExtraProof')),
        'bandtests': ('bandcases', [GEN / 'BandCases.java'], dict(entrypoint='gen.BandCases')),
        'complete-26.4': ('complete_snapshots', [LAB / 'Complete.java', LAB / 'Ordered.java'],
                          dict(package='comparison', hooks=['Complete', 'Ordered'])),
        'caveproof': ('caveprobe', core, dict(package='gen.cave', hooks=['CaveProbe'])),
        'decorprobe': ('test_decorprobe', sources('decorprobe'),
                       dict(package='gen.decorprobe.mixin', hooks=['DecorTargets', 'DecorTick', 'MaskHook'],
                            plugin='gen.decorprobe.DecorProbePlugin')),
        'flowprobe': ('test_flowprobe', sources('flowprobe'),
                       dict(package='gen.flowprobe.mixin', hooks=['FlowHolderTarget', 'FlowIntervalTarget', 'FlowServerTarget'],
                            plugin='gen.flowprobe.FlowProbePlugin')),
        'phaseprobe': ('phaseprobe', sources('phaseprobe'), dict(agent='gen.phaseprobe.PhaseAgent')),
    }
    if candidate:
        mods['coverage'] = ('test_pathcoverage', [LAB / 'Paths.java', LAB / 'Events.java'], dict(agent='coverage.Paths'))
        mods['cavecounts'] = ('caveprobe', sources('caveproof'),
                              dict(package='gen.cave', hooks=['CaveProbe', 'IntervalCounter', 'LatticeCounter']))
    if pair_deps:
        mods['pairprobe'] = ('test_pairprobe', sources('pairprobe'), dict(package='gen.pairprobe.mixin', hooks=['PairProbeHook']))
    for name, package, hooks in (
            ('nativeproof', 'gen.nativetest', ['BindingsMixin', 'ServerMixin']),
            ('sections', 'gen.sectioncheck', ['TerrainCompletionMixin']),
            ('rimprobe', 'gen.rimprobe.mixin', ['RimProbeHook']),
            ('paletteprobe', 'gen.palettetest', ['PaletteProof']),
            ('climateprobe', 'gen.climatecheck', ['ClimateProbeHook']),
            ('veinprobe', 'gen.veincheck', ['VeinProbeHook']),
            ('counters', 'gen.active', ['Report', 'Veins', 'Regions']),
            ('hookprobe', 'gen.compat', ['ReadObserver', 'StackObserver', 'UpscaleObserver']),
            ('runprobe', 'gen.runhook', ['RunDecorationHook', 'RunTerminalHook']),
            ('waterprobe', 'gen.waterhook', ['WaterProbeHook']),
            ('oreprobe', 'gen.orehook', ['OreProbeHook', 'OreFeatureInvoker']),
            ('sculkprobe', 'gen.sculkcheck', ['SculkProbeHook']),
            ('edgeprobe', 'gen.edgehook', ['EdgeRunner']),
            ('heightprobe', 'gen.heightprobe.mixin', ['HeightProbeHook']),
            ('precision', 'gen.extra', ['FloatProof']),
            ('supportprobe', 'gen.supportproof', ['SupportProbe'])):
        if name != 'counters' or candidate:
            mods[name] = ('test_' + name, sources(name), dict(package=package, hooks=hooks))
    if unknown := set(only) - mods.keys():
        raise ValueError(f'Probe(s) not available for {layout}: {", ".join(sorted(unknown))}; pairprobe needs --c2me')
    selected = set(only) if only else mods.keys()
    if {'edgeprobe', 'heightprobe'} & selected:
        selected = selected | {'sculkprobe'}
    for name, (mod, files, options) in mods.items():
        if name not in selected:
            continue
        deps = {'edgeprobe': [output / 'sculkprobe.jar'], 'heightprobe': [output / 'sculkprobe.jar'],
                'pairprobe': pair_deps}.get(name, [])
        build(os.pathsep.join([cp, *map(str, deps)]), output / (name + '.jar'), mod, files,
              **options)


def standalone(cp, layout, dest):
    dest.mkdir(parents=True, exist_ok=True)
    classes = dest / 'classes'
    colocated = {
        LAB / 'PackedHeightParity.java': 'com.ishland.c2me.opts.worldgen.vanilla.common.ceiling',
        LAB / 'DiskCases.java': 'com.ishland.c2me.opts.worldgen.vanilla.common.disk',
        LAB / 'TreeFaces.java': 'com.ishland.c2me.opts.worldgen.vanilla.common.crown',
        **{path: 'com.ishland.c2me.opts.worldgen.general.common.fiddle' for path in (ROOT / 'fiddle-math').glob('*.java')},
    } if layout != 'release' else {}
    files = [LAB / 'Samples.java', *sorted((LAB / 'bench').glob('*.java'))]
    if layout != 'release':
        files.append(LAB / 'SurfaceCases.java')
    javac(cp, classes, [*files, *colocated])
    commands = {path.stem: ((), path.stem) for path in files}
    for path, package in colocated.items():
        if path.name == 'CachedBiomeFiddleV5.java':
            continue
        main = f'{package}.{path.stem}'
        if path.name == 'FiddleExperiment.java':
            flags = ('-XX:-UsePerfData', '-Xms64m', '-Xmx128m')
            commands['FiddleBench'] = (flags, main)
            commands[path.stem] = (flags, main + ' 913650535324 parity')
        elif path.name == 'VanillaParity.java':
            commands[path.stem] = (('-XX:-UsePerfData', '-Xmx512m'), main)
        else:
            commands[path.stem] = ((), main)
    classpath = shlex.quote(os.pathsep.join((str(classes), cp)))
    branches = '\n'.join(f'  {name}) shift; exec "${{prefix[@]}}" java {" ".join(flags)} -cp "$classpath" {main} "$@" ;;'
                         for name, (flags, main) in commands.items())
    (dest / 'run').write_text(
        f'#!/usr/bin/env bash\nset -eu\nclasspath={classpath}\n'
        'prefix=()\nif [[ ${1:-} == FiddleBench && -v CPU ]]; then prefix=(taskset -c "$CPU"); fi\n'
        f'case "${{1:-}}" in\n{branches}\n'
        f'  *) echo "Use one of: {", ".join(commands)}" >&2; exit 2 ;;\nesac\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--classpath', required=True, help='Official 26.4 server and libraries, Fabric Loader, ASM and Mixin')
    parser.add_argument('--c2me', type=Path, help='Detect the production layout from this aggregate release or clean jar')
    parser.add_argument('--out', type=Path, help='Default: build/probes/<detected-layout>; with no --c2me, use clean names')
    parser.add_argument('--only', action='append', default=[], metavar='PROBE', help='Build only the named diagnostic (repeatable)')
    parser.add_argument('--standalone', action='store_true', help='Also compile standalone cases against the supplied --c2me jar')
    args = parser.parse_args()
    if args.standalone and not args.c2me:
        parser.error('--standalone requires --c2me')
    with tempfile.TemporaryDirectory(prefix='c2me-test-deps-') as tmp:
        scratch = Path(tmp)
        provided = [Path(path).resolve(strict=True) for path in args.classpath.split(os.pathsep)]
        cp = expand_classpath(provided.copy(), scratch / 'loader')
        layout = 'clean'
        pair_deps = []
        if args.c2me:
            with ZipFile(args.c2me) as archive:
                paths = nested_paths(archive)
                layout = layout_of(archive, paths)
                out = (args.out or ROOT / 'build' / 'probes' / layout).resolve()
                if args.standalone:
                    jars = extract_jars(archive, paths, out / 'standalone' / 'deps')
                    standalone_cp = os.pathsep.join(map(str, [*provided, *jars]))
                    standalone(standalone_cp, layout, out / 'standalone')
                    pair_deps = jars
                else:
                    pair_deps = extract_jars(archive, [path for path in paths
                                                       if '-base-' in path or '-rewrites-chunk-system-' in path], scratch / 'c2me')
        else:
            out = (args.out or ROOT / 'build' / 'probes' / layout).resolve()
        diagnostic_mods(cp, out, layout, pair_deps, args.only)
        print(out)


if __name__ == '__main__':
    main()
