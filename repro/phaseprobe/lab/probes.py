# SPDX-License-Identifier: LGPL-3.0-only
"""Run the 26.4 phase CPU diagnostic in fresh server processes."""

import argparse
from collections import Counter
import contextlib
import csv
import os
from pathlib import Path
import shutil
import sys
import tempfile
import time

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'lab'))
# This file and lab/probes.py share a basename; the latter owns all probe staging.
from probes import build_phase
from race import Server, Trial as GenerationTrial, classpath, inputs, probe, record, settings, workload_args


def phases(run):
    with (run / 'phase.tsv').open() as report:
        return {row['lane']: row for row in csv.DictReader(report, delimiter='\t')}


def compare(runs):
    tables = [phases(run) for run in runs]
    if not tables[0] or any(table.keys() != tables[0].keys() for table in tables[1:]):
        raise ValueError('Missing or different phase lanes')
    print('Each cell: inclusive thread CPU ms / completed calls / unique non-target chunk coordinates')
    print('\t'.join(['lane', *(run.name for run in runs)]))
    for lane in tables[0]:
        cells = []
        for table in tables:
            row = table[lane]
            cells.append(f"{int(row['cpu_ns_inclusive']) / 1e6:.2f}/{row['calls']}/{row['other_chunks']}")
        print('\t'.join([lane, *cells]))


def thread_cpu(pid):
    totals = Counter()
    for path in Path(f'/proc/{pid}/task').glob('*/stat'):
        try:
            stat = path.read_text()
        except (FileNotFoundError, ProcessLookupError):
            continue
        name = stat[stat.index('(')+1:stat.rindex(')')]
        fields = stat.rsplit(')', 1)[1].split()
        totals[(path.parent.name, name)] = int(fields[11]) + int(fields[12])
    return totals


def interval_cpu(server):
    snapshots = []
    for name in ('interval.start', 'interval.end'):
        deadline = time.monotonic() + 140
        marker = Path(name)
        while not marker.exists():
            server._alive()
            if time.monotonic() >= deadline:
                raise TimeoutError(name)
            time.sleep(.002)
        snapshots.append(thread_cpu(server.proc.pid))
    with (server.output / 'thread-cpu.tsv').open('w') as stream:
        print('thread', 'cpu_ms', sep='\t', file=stream)
        for (_, name), ticks in (snapshots[1] - snapshots[0]).items():
            print(name, ticks * 1000 / os.sysconf('SC_CLK_TCK'), sep='\t', file=stream)


class Trial(GenerationTrial):
    def run(self, server):
        self.signal(profile=False, verify=False)
        interval_cpu(server)
        server._until_io(Path('bench.done').exists, 'Generation did not finish', 140)
        for name in ('phase.tsv', 'measurement.csv', 'checksums.tsv'):
            shutil.copyfile(name, server.output / name)
        with (server.output / 'measurement.csv').open() as result:
            measured = list(csv.DictReader(result))
        a = self.args
        if len(measured) != a.count or any(int(row['full']) != a.edge ** 2 for row in measured):
            raise RuntimeError('Wrong number of completed chunks')
        server.observe('measured', sum(int(row['full']) for row in measured[a.warmup:]))


def measure(args):
    trials = inputs(args)
    cp = classpath(args)
    with tempfile.TemporaryDirectory(prefix='c2me-phase-') as temp:
        work = Path(temp)
        agent = args.probe.resolve(strict=True) if args.probe else build_phase(work / 'phaseprobe.jar')
        generation = probe(cp, work, False)
        for item, dest, mods in trials:
            dest.mkdir(parents=True)
            common = [generation, agent, *mods]
            record(args, dest, common)
            print(f'Starting {item}', flush=True)
            with tempfile.TemporaryDirectory(dir=work) as home, contextlib.chdir(home):
                server = Server('normal', settings(args, cp, common, [agent]), dest)
                server.run(Trial(args))
    compare([dest for _, dest, _ in trials])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest='command', required=True)
    build = commands.add_parser('build', help='compile the phase agent')
    build.add_argument('--out', type=Path, default=ROOT / 'build' / 'probes' / 'clean' / 'phaseprobe.jar')
    run = commands.add_parser('run', help='measure separate arms with the existing ticket workload')
    workload_args(run, workers=7)
    run.add_argument('--probe', type=Path, help='reuse an existing phaseprobe.jar')
    run.add_argument('--dimension', choices=('overworld', 'nether', 'end'), default='overworld')
    run.add_argument('order', nargs='*', metavar='LABEL:RUN', help='default: vanilla then each --build')
    render = commands.add_parser('compare', help='print a side-by-side summary of run directories')
    render.add_argument('runs', nargs='+', type=Path)
    args = parser.parse_args()
    if args.command == 'build':
        print(build_phase(args.out.resolve()))
    elif args.command == 'run':
        os.environ['GEN_DIMENSION'] = args.dimension
        measure(args)
    else:
        compare(args.runs)


if __name__ == '__main__':
    main()
