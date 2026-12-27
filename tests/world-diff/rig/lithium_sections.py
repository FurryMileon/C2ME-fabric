"""light32/run.sh any python3 -B w/l32-live/tests/world-diff/rig/lithium_sections.py OUT JAR"""
import contextlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile

sys.path.insert(0, str(Path.cwd() / 'light32/judge'))
from judge import CP, Server, mod


class Check:
    def run(self, server):
        side = server.output.name
        if side != 'base':
            Path(side).touch()
        if side == 'foreign':
            Path('capture').touch()
            server._until_io(Path('result').is_file, 'Foreign guard check timed out', 60)
            return
        for phase in ['fresh', 'reload']:
            if phase == 'reload':
                server.save()
                Path('reload').touch()
                server.restart()
            Path('capture').touch()
            server._until_io(Path('result').is_file, 'No section check result', 120)
            Path('result').rename(server.output / phase)
            for line in server.log.read_text().splitlines():
                if 'TRACKING-OK' in line or 'PALETTE-OK' in line:
                    print(server.output.name, phase, line, flush=True)
        fresh = (server.output / 'fresh').read_bytes()
        if fresh.split(b'edited\n', 1)[1] != (server.output / 'reload').read_bytes().split(b'edited\n', 1)[1]:
            raise AssertionError(f'edited section changed on reload: {server.output}')


def main(name, jar):
    if 'eula=true' not in Path('eula.txt').read_text().splitlines():
        raise ValueError('Accepted server EULA required')
    out = Path.cwd() / 'runs' / name
    classes = out / 'classes'
    classes.mkdir(parents=True)
    src = Path(__file__).parent
    mods = Path.cwd() / 'light32/compat/mods'
    lithium, = mods.glob('lithium-*.jar')
    candidate = Path(jar).resolve(strict=True)
    loader, = (p for p in CP.split(os.pathsep) if Path(p).name.startswith('fabric-loader-'))
    libraries = [CP, str(lithium)]
    for path, prefixes in [(candidate, ('c2me-fabric-base-', 'c2me-fabric-opts-worldgen-')),
                           (loader, ('mixinextras-fabric-',))]:
        with ZipFile(path) as archive:
            for entry in archive.namelist():
                if entry.startswith('META-INF/jars/') and Path(entry).name.startswith(prefixes):
                    libraries.append(archive.extract(entry, out))
    subprocess.run(['javac', '-proc:none', '--release', '25', '-cp', os.pathsep.join(libraries),
                    '-d', classes, src / '../probe/Snapshot.java', src / 'LithiumSections.java',
                    src / 'CheckSections.java', src / 'PaletteChecks.java', src / 'ForeignPalette.java'], check=True)
    common = [Path('jars/luxC2.jar').resolve(strict=True), *sorted(mods.glob('*.jar'))]
    for side in ['base', 'mod', 'foreign']:
        (out / side).mkdir()
        hooks = ['CheckSections']
        if side == 'foreign':
            hooks.extend(['ForeignPalette', 'ForeignSection'])
        driver = mod(classes, 'check_sections', 'worlddiff.hooks', hooks, ['worlddiff/**/*.class'])
        inputs = [*common, driver] if side == 'base' else [*common, driver, candidate]
        settings = dict(classpath=CP, mods=inputs, cpus=8, workers=7, heap=4096, seed=20261212, native=True)
        with tempfile.TemporaryDirectory(dir=out) as home, contextlib.chdir(home):
            Server('normal', settings, out / side).run(Check())
    for phase in ['fresh', 'reload']:
        if (out / 'base' / phase).read_bytes() != (out / 'mod' / phase).read_bytes():
            raise AssertionError(f'Modded snapshot mismatch: {out} {phase}')
    print('LITHIUM-SECTIONS-OK')


if __name__ == '__main__':
    main(*sys.argv[1:])
