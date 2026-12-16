"""Add official-name worldgen kernels to the matching C2ME remapJar."""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZipInfo, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parent
BASE = 'com.ishland.c2me.opts.worldgen.kernels'
PACKAGE = Path(*BASE.split('.'))
MOD = 'c2me-opts-worldgen-kernels'
TOPICS = {
    '26.1.2': ('noise', 'climate', 'fiddle', 'dfc', 'beard', 'surfacecpu', 'posdraw', 'demand'),
    '26.4': ('surface', 'density', 'climate', 'fiddle', 'columns', 'palette', 'hint', 'lattice', 'ridges',
             'cave', 'lowdim', 'shiftbatch', 'spread', 'blend', 'veins', 'support', 'readzone',
             'waterline', 'orecolumns', 'singles', 'sculk', 'singleore', 'snow', 'lichen', 'dungeon',
             'ceiling', 'window', 'flow'),
}


def put(archive, name, data):
    info = ZipInfo(name)
    info.compress_type = ZIP_DEFLATED
    info.external_attr = 0o644 << 16
    archive.writestr(info, data)


def select_mixins(data, name, remove):
    binary = io.BytesIO()
    with ZipFile(io.BytesIO(data)) as original, ZipFile(binary,'w') as z:
        config = json.loads(original.read(name))
        for mixin in remove:
            config['mixins'].remove(mixin)
        for filename in original.namelist():
            if not filename.endswith('/') and filename != name:
                put(z,filename,original.read(filename))
        put(z,name,json.dumps(config,indent=2)+'\n')
    return binary.getvalue()


def resolve_topics(topics):
    # Select the Java sources and remove competing upstream handlers from
    # the same effective set, including dependencies of a standalone topic.
    if 'spread' in topics and 'sculk' not in topics:
        topics = ['sculk', *topics]
    if {'sculk', 'dungeon', 'snow', 'lichen', 'singleore', 'window', 'ceiling'}.intersection(topics) and 'readzone' not in topics:
        topics = ['readzone', *topics]
    if 'veins' in topics:
        topics = [*(t for t in ('surface', 'cave', 'ridges') if t not in topics), *topics]
    if 'cave' not in topics and 'shiftbatch' in topics:
        topics = ['cave', *topics]
    if 'lattice' not in topics and ('blend' in topics or 'shiftbatch' in topics):
        topics = ['lattice', *topics]
    if 'buffers' not in topics and {'cave', 'ridges', 'lowdim', 'lattice'}.intersection(topics):
        topics = ['buffers', *topics]
    return topics


def package(version, classpath, topics, module_version):
    files = []
    mixins = {}
    for topic in topics:
        group = []
        for tree in ('main', version):
            root = ROOT / 'src' / tree / 'java' / PACKAGE / topic
            for file in sorted(root.rglob('*.java')):
                files.append(file)
                if 'mixin' in file.relative_to(root).parts:
                    group.append('.'.join(file.relative_to(root/'mixin').with_suffix('').parts))
        if not group:
            raise ValueError(f'No {topic} mixins for {version}')
        mixins[topic] = group
    with tempfile.TemporaryDirectory() as scratch:
        out = Path(scratch)
        if 'beard' in topics or 'support' in topics:
            files.append(ROOT/'src'/'main'/'java'/PACKAGE/'KernelPlugin.java')
        subprocess.run(['javac', '-proc:none', '--release', '25', '-g', '-cp', classpath,
                        '-d', str(out), *files], check=True)
        binary = io.BytesIO()
        with ZipFile(binary,'w') as z:
            for file in sorted(out.rglob('*.class')):
                put(z,file.relative_to(out).as_posix(),file.read_bytes())
            configs = []
            for topic, names in mixins.items():
                config = f'{MOD}.{topic}.mixins.json'
                configs.append(config)
                settings = dict(required=True, package=f'{BASE}.{topic}.mixin', mixinextras=dict(minVersion='0.5.5'),
                                compatibilityLevel='JAVA_25', mixins=names, injectors=dict(defaultRequire=1))
                if topic in ('beard', 'support'):
                    settings['plugin'] = f'{BASE}.KernelPlugin'
                if topic == 'demand':
                    settings['plugin'] = f'{BASE}.demand.InterpolatorPlugin'
                put(z,config,json.dumps(settings))
            put(z,'fabric.mod.json',json.dumps(dict(schemaVersion=1,id=MOD,version=module_version,
                name='C2ME (CPU world generation kernels)',environment='*',license='LGPL-3.0-only',
                mixins=configs, depends={'minecraft':'='+version,'java':'>=25','c2me-base':'*'})))
            put(z,'LICENSE-LGPL-3.0-only.txt',(ROOT.parent/'licenses/LICENSE-LGPL-3.0-only.txt').read_bytes())
        return binary.getvalue()


def with_flow_holder(base, cp, work):
    # The remapped archive shades FlowSched 6be06c4 inside c2me-base. Rebuild the
    # source with the submodule's Java release, without rewriting Java bytecode.
    path = 'com/ishland/flowsched/scheduler/ItemHolder'
    # Patch a temporary copy, never the submodule used by Gradle to build the base.
    relative = Path('src/main/java') / (path + '.java')
    source = work / relative
    source.parent.mkdir(parents=True)
    shutil.copyfile(ROOT.parent / 'FlowSched' / relative, source)
    subprocess.run(['git', 'apply', str(ROOT / 'FlowSched/holder.patch')], cwd=work, check=True)
    out = work / 'holder'
    out.mkdir()
    result = io.BytesIO()
    with ZipFile(io.BytesIO(base)) as original:
        template = original.read(path + '.class')
        if hashlib.sha256(template).hexdigest() != '82c9ff6381d2a411af8602d0bd49fe73e7b14fe9b30caf72f6e1da5b6739541f':
            raise ValueError('FlowSched does not match the pinned MC 26.4 base; rebase the holder changes first')
        subprocess.run(['javac', '-proc:none', '-g', '--release', '17', '-cp', os.pathsep.join(cp),
                        '-d', str(out), str(source)], check=True)
        with ZipFile(result, 'w') as archive:
            for filename in original.namelist():
                if filename.endswith('/'):
                    continue
                replacement = out / filename
                put(archive, filename, replacement.read_bytes() if replacement.is_file() else original.read(filename))
            put(archive, 'META-INF/licenses/FlowSched.txt', (ROOT.parent / 'FlowSched/LICENSE').read_bytes())
    return result.getvalue()


def assemble(source, output, version, classpath, topics):
    if source.resolve()==output.resolve():
        raise ValueError('The output must not replace the input')
    with ZipFile(source) as original:
        meta = json.loads(original.read('fabric.mod.json'))
        if meta['id'] != 'c2me' or not meta['version'].endswith('+'+version):
            raise ValueError(f'Expected a C2ME build for {version}')
        native, = [item for item in meta['jars'] if '-opts-natives-math-' in item['file']]
        hybrid = version == '26.4'
        if hybrid:
            topics = resolve_topics(topics)
            meta['version'] += '.hybrid'
            meta['name'] += ' (CPU worldgen)'
        else:
            meta['jars'].remove(native)
            meta['version'] += '.java'
            meta['name'] += ' (Java worldgen)'
            meta.setdefault('breaks', {})['c2me-opts-accel-opencl'] = '*'
        meta['depends']['minecraft'] = '=' + version
        replacements = {}
        if hybrid and 'flow' in topics:
            topics = [t for t in topics if t != 'flow']
            with tempfile.TemporaryDirectory() as work:
                name, = [j['file'] for j in meta['jars'] if '-base-' in j['file']]
                deps = [original.extract(j['file'], work) for j in meta['jars']
                        if j['file'] == name or j['file'].startswith(('META-INF/jars/rxjava-', 'META-INF/jars/reactive-streams-'))]
                replacements[name] = with_flow_holder(original.read(name), [classpath, *deps], Path(work))
        if topics:
            meta['depends'][MOD] = '=' + meta['version']
            with tempfile.TemporaryDirectory() as jars:
                cp = [classpath]
                for item in meta['jars']:
                    name = item['file']
                    if '-opts-' in name or '-base-' in name or '-rewrites-' in name:
                        cp.append(original.extract(name,jars))
                loader, = [p for p in classpath.split(os.pathsep) if Path(p).name.startswith('fabric-loader-')]
                with ZipFile(loader) as fabric:
                    extras, = [p for p in fabric.namelist() if p.startswith('META-INF/jars/mixinextras-')]
                    cp.append(fabric.extract(extras,jars))
                kernel = package(version, os.pathsep.join(cp), topics, meta['version'])
            path = f'META-INF/jars/{MOD}-{version}.jar'
            meta['jars'].append({'file':path})
        output.parent.mkdir(exist_ok=True,parents=True)
        with ZipFile(output,'w') as z:
            for name in original.namelist():
                if name != 'fabric.mod.json' and (hybrid or name != native['file']) and not name.endswith('/'):
                    data = replacements[name] if name in replacements else original.read(name)
                    if hybrid and name == native['file'] and 'lattice' in topics:
                        # A single dispatcher owns each fill. Retain upstream's loader, ISA
                        # selection, bindings and shared tables. Never flatten another mod's stacks.
                        data = select_mixins(data,'c2me-opts-natives-math.mixins.json', [
                            'MixinCompositeNoiseSamplerBuilder', 'MixinCompositeNoiseSamplerMultiLegacyPerlin',
                            'MixinCompositeNoiseSamplerMultiPerlin', 'MixinLegacyPerlinNoiseSampler',
                            'MixinPerlinNoiseSampler', 'MixinNoiseDensityFunctionXyzShiftedSampler',
                            'MixinNoiseDensityFunctionXzShiftedSampler'])
                    if version == '26.4' and 'lattice' in topics and '-opts-math-' in name:
                        data = select_mixins(data,'c2me-opts-math.mixins.json',
                                              ['MixinPerlinNoiseSampler','MixinLegacyPerlinNoiseSampler'])
                    if version == '26.1.2' and 'noise' in topics and '-opts-math-' in name:
                        data = select_mixins(data,'c2me-opts-math.mixins.json',
                                              ['MixinPerlinNoiseSampler','MixinOctavePerlinNoiseSampler'])
                    if ('beard' in topics or 'support' in topics) and '-opts-worldgen-vanilla-' in name:
                        # The scalar overwrite snapshots caller-owned lists. Keep the actual
                        # scalar path for mutable collections and unsupported volumes.
                        data = select_mixins(data,'c2me-opts-worldgen-vanilla.mixins.json',
                                              ['structure_weight_sampler.MixinStructureWeightSampler'])
                    put(z,name,data)
            if topics:
                put(z,path,kernel)
            put(z,'fabric.mod.json',json.dumps(meta,indent=2)+'\n')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('version', choices=('26.4',))
    parser.add_argument('source',type=Path)
    parser.add_argument('output',type=Path)
    parser.add_argument('--classpath', required=True, help='Official game jar, its libraries, Fabric Loader, Mixin and ASM')
    parser.add_argument('--topics',nargs='*', help='Subset to compile for a controlled comparison')
    args=parser.parse_args()
    selected = TOPICS[args.version] if args.topics is None else args.topics
    assemble(args.source, args.output, args.version, args.classpath, selected)
