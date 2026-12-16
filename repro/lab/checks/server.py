"""Launch and stop a disposable Minecraft 26.4 world via loopback RCON."""

from contextlib import ExitStack
from errno import EADDRINUSE
from itertools import chain
import json
import os
from pathlib import Path
import re
import secrets
import shutil
import signal
import socket
import struct
import subprocess
import time
import tomllib
from zipfile import ZipFile

HOST = '127.0.0.1'
FLAT = dict(biome='minecraft:plains', layers=[dict(block='minecraft:bedrock', height=1),
            dict(block='minecraft:dirt', height=2), dict(block='minecraft:grass_block', height=1)],
            lakes=False, features=False, structure_overrides=[])
ERROR = re.compile(r'/(?:ERROR|FATAL)\]|Exception in (?:thread |server tick loop)|Encountered an unexpected exception|'
                   r'Mixin apply failed|ConcurrentModificationException|StackOverflowError|OutOfMemoryError|'
                   r'Failed to save (?:chunk|player|level)|Failed to load data ?packs|'
                   r'Exception (?:saving|loading) chunk|Exception stopping the server|This crash report has been saved')
COMMAND_ERROR = re.compile(r'Unknown or incomplete command|Incorrect argument for command|<--\[HERE\]|'
                           r'unexpected error occurred trying to execute|An internal error occurred')
NATIVE_ISA = 'Detected maximum supported ISA target:'
NATIVE_DISABLED = 'Disabling com.ishland.c2me.opts.natives_math.mixin'
NATIVE_ATTEMPT = 'Attempting to call native library.'
NATIVE_PROOF = re.compile(r'NATIVE_PROOF scope=server-run end=(?:interval\.end|server\.stop) native=(\w+) '
                          r'base_area=(\d+) legacy_area=(\d+) shifted=(\d+) '
                          r'shifted_base_area=(\d+) shifted_legacy_area=(\d+)')


def check(ok, message):
    if not ok:
        raise AssertionError(message)


class Rcon:
    def __init__(self, port, password):
        self.sock = socket.create_connection((HOST, port), timeout=35)
        self.reader = self.sock.makefile('rb')
        try:
            self.send(1, 3, password)
            check(self.receive()[:2] == (1, 2), 'RCON authentication failed')
        except BaseException:
            self.close()
            raise

    def close(self):
        self.reader.close()
        self.sock.close()

    def send(self, rid, kind, text):
        body = text.encode() + b'\0\0'
        self.sock.sendall(struct.pack('<iii', len(body) + 8, rid, kind) + body)

    def receive(self):
        header = self.reader.read(4)
        if len(header) != 4:
            raise EOFError('Lost RCON connection')
        size, = struct.unpack('<i', header)
        check(10 <= size <= 65536, f'Invalid RCON frame: {size}')
        body = self.reader.read(size)
        check(len(body) == size and body.endswith(b'\0\0'), 'Truncated RCON frame')
        return (*struct.unpack_from('<ii', body), body[8:-2])

    def command(self, text):
        self.send(1, 2, text)
        rid, kind, chunk = self.receive()
        check((rid, kind) == (1, 0), f'Unexpected RCON reply to {text!r}')
        chunks = [chunk]
        # Request a terminator after the first response so Java cannot coalesce the two requests.
        self.send(2, 0, '')
        while True:
            rid, kind, chunk = self.receive()
            if (rid, kind) == (2, 0):
                return b''.join(chunks).decode().strip()
            check((rid, kind) == (1, 0), 'Invalid RCON continuation')
            chunks.append(chunk)


class Server:
    def __init__(self, terrain, settings, output):
        self.settings = settings
        self.output = output
        self.home = Path.cwd()
        self.terrain = terrain
        self.proc = self.rcon = None
        self.leases = ExitStack()
        self.starts = 0
        self.timeline = (output / 'timeline.jsonl').open('w', buffering=1)
        self.env = {k: v for k, v in os.environ.items() if k not in
                    ('CLASSPATH', 'JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', '_JAVA_OPTIONS', 'POSITION_REMINDER')}
        tmp = self.home / 'tmp'
        tmp.mkdir()
        self.env.update(HOME=str(self.home), TMPDIR=str(tmp))
        Path('eula.txt').write_text('eula=true\n')  # Checked by each public driver before constructing a Server.
        Path('whitelist.json').write_text('[]')
        self.mods = {}
        Path('mods').mkdir()
        for src in settings['mods']:
            with ZipFile(src) as jar:
                mod = json.loads(jar.read('fabric.mod.json'))
            check(mod['id'] not in self.mods, f'Duplicate mod {mod["id"]}')
            self.mods[mod['id']] = mod['version']
            shutil.copyfile(src, Path('mods') / (mod['id'] + '.jar'))
        if pack := settings.get('pack'):
            root = Path('world/datapacks/repro')
            root.mkdir(parents=True)
            (root / 'pack.mcmeta').write_text(json.dumps({'pack': {'description': 'Worldgen repro',
                                                                  'min_format': 129, 'max_format': 129}}))
            for name, contents in pack.items():
                file = root / name
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text(contents, encoding='utf-8')

    def note(self, event, **fields):
        print(json.dumps(dict(event=event, at=round(time.monotonic(), 4), **fields), sort_keys=True), file=self.timeline)

    def observe(self, label, value):
        self.note('observation', label=label, value=value)

    def _alive(self):
        if self.proc.poll() is not None:
            raise RuntimeError(f'Server exited ({self.proc.returncode}); see {self.log}')

    def _until_io(self, predicate, description, timeout):
        deadline = time.monotonic() + timeout
        while True:
            self._alive()
            if predicate():
                return
            if time.monotonic() >= deadline:
                raise TimeoutError(f'{description}; see {self.log}')
            time.sleep(.04)

    def cmd(self, text):
        self._alive()
        reply = self.rcon.command(text)
        self.note('command', command=text, reply=reply)
        check(not COMMAND_ERROR.search(reply), f'{text}: {reply}')
        return reply

    def save(self):
        reply = self.cmd('save-all flush')
        check('Saved the game' in reply, reply)

    def _reserve_ports(self):
        first, last = map(int, Path('/proc/sys/net/ipv4/ip_local_port_range').read_text().split())
        floor = max(1, int(Path('/proc/sys/net/ipv4/ip_unprivileged_port_start').read_text()))
        candidates = chain(range(max(last + 1, floor), 65536), range(first - 1, floor - 1, -1))
        ports = []
        for port in candidates:
            # Keep parallel harness instances off the chosen ports until the JVM stops.
            lease = socket.socket(type=socket.SOCK_DGRAM)
            try:
                lease.bind((HOST, port))
                with socket.socket() as test:
                    test.bind((HOST, port))
            except OSError as exc:
                lease.close()
                if exc.errno != EADDRINUSE:
                    raise
                continue
            self.leases.enter_context(lease)
            ports.append(port)
            if len(ports) == 2:
                return ports
        raise RuntimeError('No two free loopback ports outside the ephemeral range')

    def _c2me_config(self):
        config = Path('config/c2me.toml')
        config.parent.mkdir(exist_ok=True)
        workers = self.settings['workers']
        disabled = {key: flag for key, flag in (
            ('optimizeStructureWeightSampler', 'GEN_DISABLE_SUPPORT'), ('optimizeAquifer', 'GEN_DISABLE_AQUIFER'),
            ('optimizeInterpolation', 'GEN_DISABLE_INTERPOLATION'),
            ('useDensityFunctionCompiler', 'GEN_DISABLE_DFC')) if self.env.get(flag) == '1'}
        low = self.env.get('GEN_LOW_MEMORY') == '1'
        native = self.settings['native']
        rows = ['version = 3']
        if workers is not None:
            rows.append(f'globalExecutorParallelism = {workers}')
        if low:
            rows.extend(('[chunkSystem]', 'lowMemoryMode = true'))
        if disabled:
            rows.append('[vanillaWorldGenOptimizations]')
            rows.extend(f'{key} = false' for key in disabled)
        rows.extend(('[vanillaWorldGenOptimizations.nativeAcceleration]', f'enabled = {str(native).lower()}'))
        config.write_text('\n'.join(rows) + '\n')
        return config, disabled, low

    def _check_native(self, text):
        native = self.settings['native']
        if native:
            check(NATIVE_ISA in text and NATIVE_DISABLED not in text,
                  f'Native mode requested but no successful ISA detection; see {self.log}')
        else:
            check(NATIVE_DISABLED in text and NATIVE_ATTEMPT not in text and NATIVE_ISA not in text,
                  f'Native disable was not honored; see {self.log}')

    def _launch(self):
        self.starts += 1
        self.log = self.output / f'server-{self.starts}.log'
        password = secrets.token_hex(24)
        port, rcon_port = self._reserve_ports()
        props = {'server-ip': HOST, 'server-port': port, 'enable-rcon': 'true', 'rcon.port': rcon_port,
                 'rcon.password': password, 'broadcast-rcon-to-ops': 'false', 'enable-status': 'false',
                 'online-mode': 'false', 'white-list': 'true', 'enforce-secure-profile': 'false',
                 'network-compression-threshold': -1, 'pause-when-empty-seconds': -1,
                 'level-seed': self.settings['seed'], 'spawn-protection': 0, 'allow-flight': 'true',
                 'difficulty': 'normal', 'view-distance': 6, 'simulation-distance': 6, 'max-players': 20}
        if self.terrain == 'flat':
            props.update({'level-type': 'minecraft:flat', 'generator-settings': json.dumps(FLAT), 'generate-structures': 'false'})
        Path('server.properties').write_text(''.join(f'{key}={value}\n' for key, value in props.items()))
        c2me = 'c2me' in self.mods
        if c2me:
            config, disabled, low = self._c2me_config()
        java = ['java', '-Xms256M', f'-Xmx{self.settings["heap"]}M',
                f'-XX:ActiveProcessorCount={self.settings["cpus"]}', f'-Duser.home={self.home}',
                f'-Djava.io.tmpdir={self.home / "tmp"}', '-Duser.language=en', '-Duser.country=US',
                *(f'-javaagent:{agent}' for agent in self.settings.get('agents', ())),
                '-cp', self.settings['classpath'], 'net.fabricmc.loader.impl.launch.knot.KnotServer', '--nogui']
        self.note('boot', mods=self.mods, terrain=self.terrain, start=self.starts)
        with self.log.open('wb') as out:
            self.proc = subprocess.Popen(java, stdin=subprocess.PIPE, stdout=out, stderr=subprocess.STDOUT, env=self.env)
        with self.log.open(errors='replace') as reader:
            def ready():
                for line in reader:
                    if 'Unable to initialise RCON' in line or 'FAILED TO BIND TO PORT!' in line or 'Mixin apply failed' in line:
                        raise RuntimeError(f'{self.log}: {line.strip()}')
                    if 'RCON running on ' in line:
                        receipts.add('rcon')
                    if 'Done (' in line:
                        receipts.add('done')
                return len(receipts) == 2

            receipts = set()
            self._until_io(ready, 'Server did not finish boot or start RCON', 120)
        text = self.log.read_text(errors='replace')
        check('Starting minecraft server version 26.4' in text, 'Not a Minecraft 26.4 server')
        for mod, version in self.mods.items():
            check(re.search(rf'(?m)^\s*- {re.escape(mod)} {re.escape(version)}\s*$', text), f'Did not load {mod} {version}; see {self.log}')
        if c2me:
            cfg = tomllib.loads(config.read_text())
            workers = self.settings['workers']
            if workers is not None:
                check(cfg['globalExecutorParallelism'] == workers, 'Wrong C2ME worker budget')
            options = cfg['vanillaWorldGenOptimizations']
            for key, flag in disabled.items():
                check(options[key] is False, f'{flag} did not disable {key}')
            check(not low or cfg['chunkSystem'].get('lowMemoryMode') is True, 'Low memory mode not enabled')
            check(options['nativeAcceleration']['enabled'] is self.settings['native'], 'Wrong C2ME native configuration')
            check(re.search(r'(?m)^\s*(?:\|--|\\--|-) c2me-opts-natives-math \S+', text), 'Missing bundled C2ME native module')
            self._check_native(text)
            shutil.copyfile(config, self.output / 'effective.toml')
            self.note('activation-setting', native=self.settings['native'], workers=workers)
        self.rcon = Rcon(rcon_port, password)
        self.cmd('tick rate 200')

        def ticks():
            reply = self.cmd('time query gametime')
            match = re.fullmatch(r'The game time is (\d+) tick\(s\)', reply)
            check(match, f'Bad game clock: {reply!r}')
            return int(match[1])

        target = ticks() + 2
        self._until_io(lambda: ticks() >= target, 'World clock did not advance', 25)
        if self.starts == 1:
            for key, value in [('spawn_mobs', 'false'), ('advance_time', 'false'), ('mob_drops', 'false'),
                               ('random_tick_speed', '0'), ('command_blocks_work', 'true'), ('command_block_output', 'false')]:
                reply = self.cmd(f'gamerule minecraft:{key} {value}')
                check(reply.endswith(f'set to {value}'), reply)
            self.cmd('time set 6000')
            self.cmd('weather clear 100000')
            if self.terrain == 'flat':
                self.cmd('setworldspawn 8 -63 24')
                self.cmd('forceload add 0 0')

    def _stop(self, checked=True):
        try:
            if self.rcon:
                self.rcon.close()
                self.rcon = None
            if not self.proc:
                return
            proc, self.proc = self.proc, None
            try:
                if proc.poll() is None:
                    try:
                        proc.stdin.write(b'stop\n')
                        proc.stdin.flush()
                    except BrokenPipeError:
                        pass  # The exit code/log below reports a JVM that died before stop.
                try:
                    code = proc.wait(timeout=45)
                except subprocess.TimeoutExpired:
                    proc.send_signal(signal.SIGQUIT)  # JVM stack dump in the trial log.
                    try:
                        proc.wait(timeout=2)
                    except subprocess.TimeoutExpired:
                        proc.kill()
                        proc.wait()
                    raise
            finally:
                proc.stdin.close()
                for report in [*Path('crash-reports').glob('*.txt'), *Path('.').glob('hs_err_pid*.log')]:
                    shutil.copyfile(report, self.output / report.name)
            if not checked:
                return
            text = self.log.read_text(errors='replace')
            if match := ERROR.search(text):
                line = text[text.rfind('\n', 0, match.start()) + 1:].splitlines()[0]
                raise RuntimeError(f'{self.log}: {line}')
            check(code == 0 and 'Stopping server' in text and 'Saving worlds' in text, f'Missing orderly stop/save ({code}); see {self.log}')
            if 'c2me' in self.mods:
                self._check_native(text)
            if 'test_nativeproof' in self.mods:
                native = self.settings['native']
                expected = ('enabled' if native else 'disabled') if 'c2me' in self.mods else 'absent'
                receipts = NATIVE_PROOF.findall(text)
                check(len(receipts) == 1, f'Expected one native wrapper receipt; see {self.log}')
                state, base, legacy, shifted, shifted_base, shifted_legacy = receipts[0]
                check(int(shifted) == int(shifted_base) + int(shifted_legacy), f'Incorrect shifted count; see {self.log}')
                calls = int(base) + int(legacy) + int(shifted)
                check(state == expected and (calls > 0) == (expected == 'enabled'),
                      f'Expected {expected} native mode, saw {state} with {calls} area downcalls; see {self.log}')
        finally:
            self.leases.close()

    def restart(self):
        self._stop()
        self._launch()

    def run(self, case):
        try:
            self._launch()
            case.run(self)
            self._alive()
        except BaseException as error:
            try:
                self._stop(checked=False)
            except Exception as shutdown:
                error.add_note(f'Server cleanup: {shutdown}; see {self.log}')
            raise
        else:
            self._stop()
        finally:
            self.timeline.close()
