"""Launcher for the worldDiff Gradle verification task. Uses only the Python standard library."""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import time
from zipfile import ZipFile

PROBE = Path(__file__).resolve().parent / 'probe'
SEED, X, Z, EDGE = 20261212, 2560, -2240, 3
CHANNEL = re.compile(r' (blocks|biomes|skyLight|blockLight)\[(-?\d+)\]=([0-9a-f]{64})')
ERROR = re.compile(r'/(?:ERROR|FATAL)\]|Exception in thread|Encountered an unexpected exception|Mixin apply failed')


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def server_classpath(server, root):
    # The two ordered manifests belong to the exact bundler that Loom downloaded for this build.
    with ZipFile(server) as archive:
        for group in ('versions', 'libraries'):
            for line in archive.read(f'META-INF/{group}.list').decode().splitlines():
                digest, _, name = line.split('\t')
                dest = (root / group / name).resolve()
                require(dest.is_relative_to(root), f'Unexpected bundler path: {name}')
                dest.parent.mkdir(parents=True, exist_ok=True)
                sha = hashlib.sha256()
                with archive.open(f'META-INF/{group}/{name}') as source, dest.open('xb') as output:
                    while data := source.read(1024 * 1024):
                        output.write(data)
                        sha.update(data)
                require(sha.hexdigest() == digest, f'Invalid server library: {name}')
                yield str(dest)


def compile_probe(jdk, cp, root):
    classes = root / 'classes'
    classes.mkdir()
    subprocess.run([jdk / 'javac', '-proc:none', '-encoding', 'UTF-8', '-cp', cp, '-d', classes,
                    PROBE / 'Snapshot.java', PROBE / 'Capture.java'], check=True)
    probe = root / 'world-diff.jar'
    with ZipFile(probe, 'w') as jar:
        jar.writestr('fabric.mod.json', json.dumps(dict(schemaVersion=1, id='world_diff', version='1.0.0',
                                                       environment='server', mixins=['diff.mixins.json'])))
        jar.writestr('diff.mixins.json', json.dumps(dict(required=True, package='worlddiff.hooks',
                     compatibilityLevel='JAVA_25', server=['Capture'], injectors={'defaultRequire': 1})))
        for path in classes.rglob('*.class'):
            jar.write(path, path.relative_to(classes))
    return probe


def await_stage(proc, ready, stage, log):
    deadline = time.monotonic() + 240
    while not ready():
        require(proc.poll() is None, f'Server exited during {stage}; see {log}')
        require(time.monotonic() < deadline, f'Timeout during {stage}; see {log}')
        try:
            proc.wait(timeout=.1)
        except subprocess.TimeoutExpired:
            continue


def launch(jdk, cp, version, root, out, label, probe, candidate=None):
    print(f'Generating {label} ...', flush=True)
    home = root / label
    mods = home / 'mods'
    mods.mkdir(parents=True)
    shutil.copyfile(probe, mods / 'world-diff.jar')
    if candidate:
        shutil.copyfile(candidate, mods / 'c2me.jar')
    (home / 'eula.txt').write_text('eula=true\n')
    (home / 'server.properties').write_text(
        'server-ip=127.0.0.1\nserver-port=0\nwhite-list=true\nonline-mode=false\npause-when-empty-seconds=-1\n'
        'enable-status=false\nmax-tick-time=600000\nview-distance=6\nsimulation-distance=6\n'
        f'level-seed={SEED}\n')
    log = out / f'{label}.log'
    args = [jdk / 'java', '-Xmx4G', '-XX:ActiveProcessorCount=8', '-Duser.language=en',
            '-cp', cp, 'net.fabricmc.loader.impl.launch.knot.KnotServer', '--nogui']
    with log.open('wb') as output, log.open(errors='replace') as reader:
        proc = subprocess.Popen(args, cwd=home, stdin=subprocess.PIPE, stdout=output, stderr=subprocess.STDOUT)
        try:
            await_stage(proc, lambda: any('Done (' in line for line in reader), 'startup', log)
            (home / 'input').write_text(f'{X} {Z} {EDGE}')
            (home / 'input').rename(home / 'capture')
            await_stage(proc, (home / 'snapshot').is_file, 'generation', log)
            (home / 'snapshot').rename(out / f'{label}.txt')
            proc.communicate(input=b'stop\n', timeout=120)
        finally:
            if proc.poll() is None:
                proc.kill()
            proc.wait()
            proc.stdin.close()
    text = log.read_text(errors='replace')
    require(proc.returncode == 0 and 'Saving worlds' in text and 'Stopping server' in text and not ERROR.search(text),
            f'Unclean server run; see {log}')
    require(re.search(rf'Starting minecraft server version {re.escape(version)}\s', text), f'Wrong Minecraft: {log}')
    require(bool(re.search(r'(?m)^\s*- c2me \S+', text)) == bool(candidate), f'Unexpected mod set: {log}')
    return parse(out / f'{label}.txt')


def parse(path):
    header, *rows = path.read_text().splitlines()
    seed, bottom, height, sky = header.split()
    require(int(seed) == SEED and sky == 'true', f'Unexpected overworld: {header}')
    sections = range(int(bottom) // 16, (int(bottom) + int(height)) // 16)
    result = {}
    for row in rows:
        stage, x, z, payload = row.split(' ', 3)
        key = (stage, int(x), int(z))
        require(key not in result, f'Duplicate chunk {key}')
        values = {(name, int(y)): h for name, y, h in CHANNEL.findall(row)}
        channels = ['blocks', 'biomes']
        if stage == 'minecraft:full':
            channels.extend(['skyLight', 'blockLight'])
        require(values.keys() == {(name, y) for name in channels for y in sections}, f'Missing section in {key}')
        values['metadata'] = payload.partition(' blocks[')[0]
        result[key] = values
    expected = {(f'minecraft:{stage}', x, z) for stage in ('terrain', 'features', 'full')
                for x in range(X, X + EDGE) for z in range(Z, Z + EDGE)}
    require(result.keys() == expected, f'Missing or extra chunks: {result.keys() ^ expected}')
    require(any(result['minecraft:terrain', x, z]['blocks', y] != result['minecraft:features', x, z]['blocks', y]
                for stage, x, z in expected if stage == 'minecraft:features' for y in sections), 'No feature changed any blocks')
    for layer in ('skyLight', 'blockLight'):
        hashes = {result[k][layer, y] for k in result if k[0] == 'minecraft:full' for y in sections}
        require(len(hashes) > 1, f'No variation in {layer}')
    return result


def main(java_home, version, server, mod, output, *loader):
    require(os.environ.get('WORLD_DIFF_EULA') == 'true', 'Run the Gradle worldDiff task and accept the Minecraft EULA')
    output = Path(output).resolve()
    output.mkdir(parents=True, exist_ok=True)
    out = Path(tempfile.mkdtemp(dir=output, prefix='comparison-'))
    print(f'Minecraft {version}, seed {SEED}; results: {out}', flush=True)
    jdk = Path(java_home) / 'bin'
    with tempfile.TemporaryDirectory(dir=out) as temp:
        root = Path(temp)
        cp = os.pathsep.join([*loader, *server_classpath(server, root)])
        probe = compile_probe(jdk, cp, root)
        args = (jdk, cp, version, root, out)
        base = launch(*args, 'vanilla', probe)
        got = launch(*args, 'candidate', probe, mod)
        if base != got:
            again = launch(*args, 'repeat', probe)
            differences = [(k, field, 'vanilla varied' if again[k].get(field) != value else 'vanilla repeated')
                           for k in base for field, value in base[k].items() if got[k].get(field) != value]
            raise RuntimeError(f'World mismatch; first differences (stage, chunk, channel, section): {differences[:8]}. See {out}')
        print(f'WORLD-DIFF-OK: {len(base)} ordered terrain/features/FULL snapshots, including sky and block light')


if __name__ == '__main__':
    main(*sys.argv[1:])
