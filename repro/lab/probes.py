"""Build only the separate test mods for the Minecraft 26.4 generation checks."""
from pathlib import Path
import argparse
import os
import json
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

LAB = Path(__file__).resolve().parent
ROOT = LAB.parent
GEN = LAB / 'gen' / '26.4'


def build(cp, name, mod, sources, package=None, mixins=(), plugin=None):
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp)
        subprocess.run(['javac', '-proc:none', '--release', '25', '-cp', cp, '-d', out, *sources], check=True)
        meta = dict(schemaVersion=1, id=mod, version='1.0.0', environment='server')
        with ZipFile(ROOT / (name + '.jar'), 'w', compression=ZIP_DEFLATED) as jar:
            if package:
                config = mod + '.mixins.json'
                meta['mixins'] = [config]
                spec = dict(required=True, package=package, compatibilityLevel='JAVA_25',
                            server=list(mixins), injectors={'defaultRequire': 1})
                if plugin:
                    spec['plugin'] = plugin
                jar.writestr(config, json.dumps(spec))
            else:
                meta['entrypoints'] = {'server': ['gen.' + sources[0].stem]}
            jar.writestr('fabric.mod.json', json.dumps(meta))
            for file in sorted(out.rglob('*.class')):
                jar.write(file, file.relative_to(out))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--classpath', required=True, help='Official 26.4 server and libraries, Fabric Loader, ASM and Mixin')
    cp = parser.parse_args().classpath
    build(cp, 'proofs-26.4', 'sample_oracle', [LAB / 'Exact.java', GEN / 'VersionProof.java'])
    build(cp, 'extras-26.4', 'cpu_extra_proofs', [GEN / 'ExtraProof.java'])
    build(cp, 'bandtests', 'bandcases', [GEN / 'BandCases.java'])
    build(cp, 'complete-26.4', 'complete_snapshots', [LAB / 'Complete.java', LAB / 'Ordered.java'],
          'comparison', ['Complete', 'Ordered'])
    source = ROOT / 'caveproof' / 'gen'
    core = [source / 'CaveProbe.java', source / 'Demand.java']
    build(cp, 'caveproof', 'caveprobe', core, 'gen.cave', ['CaveProbe'])
    build(cp, 'cavecounts', 'caveprobe', [*core, source / 'IntervalCounter.java', source / 'LatticeCounter.java'],
          'gen.cave', ['CaveProbe', 'IntervalCounter', 'LatticeCounter'])
    build(cp, 'decorprobe', 'test_decorprobe', sorted((ROOT / 'decorprobe/gen').glob('*.java')),
          'gen.decorprobe.mixin', ['DecorTargets', 'DecorTick', 'MaskHook'], 'gen.decorprobe.DecorProbePlugin')
    build(cp, 'flowprobe', 'test_flowprobe', sorted((ROOT / 'flowprobe/gen').glob('*.java')),
          'gen.flowprobe.mixin', ['FlowHolderTarget', 'FlowIntervalTarget', 'FlowServerTarget'], 'gen.flowprobe.FlowProbePlugin')
    for name, package, hooks in (
            ('nativeproof', 'gen.nativetest', ['BindingsMixin', 'ServerMixin']),
            ('sections', 'gen.sectioncheck', ['TerrainCompletionMixin']),
            ('paletteprobe', 'gen.palettetest', ['PaletteProof']),
            ('climateprobe', 'gen.climatecheck', ['ClimateProbeHook']),
            ('veinprobe', 'gen.veincheck', ['VeinProbeHook']),
            ('counters', 'gen.active', ['Report', 'Veins', 'Regions']),
            ('hookprobe', 'gen.compat', ['ReadObserver']),
            ('runprobe', 'gen.runhook', ['RunDecorationHook', 'RunTerminalHook']),
            ('waterprobe', 'gen.waterhook', ['WaterProbeHook']),
            ('oreprobe', 'gen.orehook', ['OreProbeHook', 'OreFeatureInvoker']),
            ('sculkprobe', 'gen.sculkcheck', ['SculkProbeHook']),
            ('edgeprobe', 'gen.edgehook', ['EdgeRunner']),
            ('heightprobe', 'gen.heightprobe.mixin', ['HeightProbeHook']),
            ('precision', 'gen.extra', ['FloatProof']),
            ('supportprobe', 'gen.supportproof', ['SupportProbe'])):
        sources = sorted((ROOT / name / 'gen').glob('*.java'))
        # Both tests use the same detached region. Do not shadow its implementation
        # when both probes are loaded by Fabric in a single run.
        deps = cp + os.pathsep + str(ROOT / 'sculkprobe.jar') if name in ('heightprobe', 'edgeprobe') else cp
        build(deps, name, 'test_' + name, sources, package, hooks)


if __name__ == '__main__':
    main()
