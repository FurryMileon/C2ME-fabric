"""Recompute the reported JVM means and paired differences from either saved or fresh CSVs."""
import csv
import json
import math
import statistics
import sys
import tomllib
from pathlib import Path


def records(path):
    with path.open() as file:
        return list(csv.DictReader(file))


def load(root, generation, repeat=False):
    groups = {}
    for path in sorted(root.glob('*/measurement.csv')):
        key, run = path.parent.name.rsplit('-', 1)
        if key == 'seed':
            continue
        config = tomllib.loads((path.parent / 'effective.toml').read_text())
        options = config['chunkSystem']
        assert (options.get('syncEntityManager') is True) == (key == 'sync'), path
        assert (options['lowMemoryMode'] is True) == key.endswith('+low'), path
        assert config['globalExecutorParallelism'] == 4, path
        rows = records(path)
        if generation:
            assert len(rows) == 18 and all(int(r['full']) == 81 for r in rows), path
            samples = rows[7:]
            n = sum(int(r['full']) for r in samples)
            rss = (path.parent / 'rss.csv').read_text().splitlines()
            result = {
                'chunks_per_second': n * 1000 / sum(float(r['ms']) for r in samples),
                'cpu_ms_per_chunk': sum(float(r['cpu_ms']) for r in samples) / n,
                'KiB_per_chunk': sum(float(r['bytes']) for r in samples) / n / 1024,
                'peak_RSS_MiB': max(int(r[1]) for r in csv.reader(rss)) / 2**20,
            }
        else:
            result = {'series_cpu_s': float((path.parent / 'series-with-flush-cpu-s').read_text())}
            assert len(rows) == 16, path
            for layout, targets, ring in [('dense', 49, 121), ('scatter', 9, 225)]:
                samples = [r for r in rows if r['mode'] == layout and int(r['round']) >= 3]
                assert len(samples) == 5 and all(int(r['chunks']) == targets and int(r['ring']) == ring for r in samples)
                for field in ('ms','ticks','ready_tick','cycle_ms','cycle_cpu_ms','server_ms'):
                    result[layout + '_' + field] = statistics.mean(float(r[field]) for r in samples)
        groups.setdefault(key, {})[int(run)] = result
    expected = {'release', 'candidate', 'candidate+low', 'release+low'} if generation else {'release','candidate','sync'}
    if repeat:
        expected = {'release', 'candidate'}
    assert set(groups) == expected, groups.keys()
    for group in groups.values():
        assert set(group) == set(range(1, 5 if generation or repeat else 7)), group.keys()
    return groups


def summarize(groups):
    means, comparisons = {}, {}
    for label, sample in groups.items():
        means[label] = {k: statistics.mean(r[k] for r in sample.values()) for k in sample[1]}
        if label.startswith('release'):
            continue
        ref = groups['release+low' if label.endswith('+low') else 'release']
        metrics = comparisons[label] = {}
        for metric in sample[1]:
            ratios = [math.log(sample[i][metric] / ref[i][metric]) for i in sorted(sample)]
            # Descriptive paired Student interval on log ratios; one pair per block.
            n = len(ratios)
            avg = statistics.mean(ratios)
            margin = {4:3.182446, 6:2.570582}[n] * statistics.stdev(ratios) / math.sqrt(n)
            metrics[metric] = {'change_pct': 100 * math.expm1(avg),
                               'interval_95_pct': [100 * math.expm1(x) for x in (avg-margin, avg+margin)]}
    return {'means': means, 'vs_matching_release': comparisons, 'runs': groups}


if __name__ == '__main__':
    base = Path(__file__).resolve().parent / 'data'
    gen, cold = (map(Path, sys.argv[1:3]) if len(sys.argv) > 1 else (base/'generation', base/'activation'))
    result = {'generation': summarize(load(gen, True)), 'activation': summarize(load(cold, False))}
    if len(sys.argv) == 1 or len(sys.argv) == 5:
        repeat, heap = (map(Path, sys.argv[3:]) if len(sys.argv) == 5 else (base/'repeat', base/'heap'))
        result['repeat'] = summarize(load(repeat, False, repeat=True))
        result['live_heap_MiB'] = {}
        for path in sorted(heap.glob('*/retained.csv')):
            row, = records(path)
            assert int(row['holders']) == 648 and int(row['gcs']) > 0
            result['live_heap_MiB'][path.parent.name] = int(row['after']) / 2**20
        assert len(result['live_heap_MiB']) == 4
    print(json.dumps(result, indent=2))
