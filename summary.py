"""Summarize the 26.4 runs. No external Python packages or game files needed."""
import csv
import json
from pathlib import Path
from statistics import mean
import sys


def measure(folder):
    info = json.loads((folder / 'inputs.json').read_text())
    with (folder / 'measurement.csv').open() as f:
        tiles = list(csv.DictReader(f))
    if len(tiles) != info['count'] or any(int(r['tile']) != i or int(r['full']) != info['edge'] ** 2
                                         for i, r in enumerate(tiles)):
        raise ValueError(f'Incomplete trial: {folder}')
    rows = tiles[info['warmup']:]
    chunks = sum(int(r['full']) for r in rows)
    with (folder / 'rss.csv').open() as f:
        peak = max(int(r[1]) for r in csv.reader(f))
    return (chunks * 1000 / sum(float(r['ms']) for r in rows),
            sum(float(r['cpu_ms']) for r in rows) / chunks,
            sum(int(r['bytes']) for r in rows) / chunks / 1024,
            peak / (1024 ** 2))


def report(root):
    print('Route\tBuild\tJVMs\tFULL/s\tCPU ms/chunk\tKiB/chunk\tPeak MiB\tRange FULL/s')
    for routes in ('A', 'B', 'AB'):
        for build in ('release', 'v8', 'clean'):
            trials = []
            for route in routes:
                paths = sorted((root / ('primary-' + route)).glob(build + '-[0-9]*'))
                trials.extend(map(measure, paths))
            if not trials:
                continue
            columns = list(zip(*trials))
            print(routes, build, len(trials), *(f'{mean(c):.2f}' for c in columns),
                  f'{min(columns[0]):.2f}–{max(columns[0]):.2f}', sep='\t')


if __name__ == '__main__':
    report(Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / 'data' / 'runs')
