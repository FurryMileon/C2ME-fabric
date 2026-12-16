"""Recompute the two comparison tables from per-JVM logs, not the summary CSV."""
import csv
import json
from pathlib import Path
from statistics import mean
import sys

ROOT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).parent / 'data/throughput'


def measure(folder, warmup, count):
    cfg = json.loads((folder / 'inputs.json').read_text())
    with (folder / 'measurement.csv').open() as f:
        rows = list(csv.DictReader(f))
    if (cfg['warmup'], cfg['count'], len(rows), cfg['edge']) != (warmup, count, count, 9):
        raise ValueError(f'Unexpected run size: {folder}')
    if cfg['profile'] or cfg['probe'] or len(cfg['mods']) != 1 or any(int(r['full']) != 81 for r in rows):
        raise ValueError(f'Instrumented or incomplete run: {folder}')
    rows = rows[warmup:]
    chunks = len(rows) * 81
    with (folder / 'rss.csv').open() as f:
        rss = max(int(row[1]) for row in csv.reader(f))
    return (chunks * 1000 / sum(float(row['ms']) for row in rows),
            sum(float(row['cpu_ms']) for row in rows) / chunks,
            sum(int(row['bytes']) for row in rows) / chunks / 1024,
            rss / 2**20)


def report(series, builds, reps, warmup, count):
    print(f'{series:<10} build       FULL/s   CPU ms/chunk   KiB/chunk    RSS MiB')
    by_route = {}
    for route in ('A', 'B'):
        for build in builds:
            samples = [measure(ROOT / f'{series}-{route}' / f'{build}-{i}', warmup, count)
                       for i in range(1, reps + 1)]
            by_route[route, build] = tuple(map(mean, zip(*samples)))
    for route in ('A', 'B', 'overall'):
        results = {}
        for build in builds:
            row = (tuple(map(mean, zip(by_route['A', build], by_route['B', build])))
                   if route == 'overall' else by_route[route, build])
            results[build] = row
            print(f'{route:<10} {build:<9} {row[0]:8.2f} {row[1]:14.2f} {row[2]:11.2f} {row[3]:10.2f}')
        for control in builds[:-1]:
            delta = [100 * (a / b - 1) for a, b in zip(results['v8'], results[control])]
            print(f'v8 vs {control:<13} {delta[0]:+7.2f}% {delta[1]:+13.2f}% {delta[2]:+10.2f}% {delta[3]:+9.2f}%')


if __name__ == '__main__':
    report('final', ['release', 'v7', 'v8'], 3, 7, 18)
    report('steady', ['v7', 'v8'], 2, 10, 34)
