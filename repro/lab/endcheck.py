"""Run Minecraft 26.4 FULL snapshots, ordered FEATURES replay, and restart checks."""

import os
from pathlib import Path
import shutil

from race import ROOT, Trial, argument_parser, run


class EndCheck(Trial):
    def __init__(self, args):
        super().__init__(args)
        self.terrain = 'normal'
        self.pack = None
        self.marker = 'ordered.start' if args.ordered else 'bench.start'
        self.reload = os.getenv('GEN_RELOAD') == '1'
        if args.ordered and args.verify:
            raise ValueError('FEATURES replay and terrain snapshots must run separately')
        if self.reload and not args.ordered:
            raise ValueError('GEN_RELOAD requires --ordered')

    def files(self, server):
        files = [*super().files(server), 'complete.tsv']
        if self.args.ordered:
            files.append('features.tsv')
            if os.getenv('V7_SITES') == '1':
                files.append('sites.tsv')
            if 'test_decorprobe' in server.mods:
                files.extend(('decor-order.tsv', 'decor-features.tsv', 'decor-terminals.tsv'))
        return files

    def run(self, server):
        self.signal(self.marker)
        self.measure(server)
        files = self.files(server)
        for name in files:
            shutil.copyfile(name, server.output / name)
        if self.args.dump_dfc:
            shutil.copytree('cache/c2me-dfc', server.output / 'compiled')
        if not self.reload:
            return
        if not Path('reload.marker').is_file():
            raise AssertionError('No saved chest marker before restart')
        server.save()
        for name in [*files, 'interval.start', 'interval.end', 'bench.done', 'bench.start']:
            Path(name).unlink()
        server.restart()
        self.signal(self.marker, profile=False, verify=False)
        server._until_io(Path('bench.done').exists, 'Reload did not finish', 120)
        if not Path('reload.ok').is_file():
            raise AssertionError('Saved chest was not verified')
        for name in ('complete.tsv', 'checksums.tsv'):
            shutil.copyfile(name, server.output / ('reloaded-' + name))
            if (server.output / name).read_bytes() != Path(name).read_bytes():
                raise AssertionError('Reload mismatch: ' + name)
        server.observe('reloaded', self.args.count * self.args.edge ** 2)


if __name__ == '__main__':
    parser = argument_parser(__doc__)
    parser.add_argument('--ordered', action='store_true')
    parser.add_argument('--dump-dfc', action='store_true')
    parser.add_argument('--probes', type=Path, default=ROOT / 'build' / 'probes' / 'clean',
                        help='Diagnostic build directory containing complete-26.4.jar')
    args = parser.parse_args()
    args.common.append(args.probes / 'complete-26.4.jar')
    run(args, EndCheck)
