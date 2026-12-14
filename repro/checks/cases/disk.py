from pathlib import Path


def run(s):
    Path('probe-disk').touch()
    s.until(lambda: Path('disk-result').exists(), 'DISK reissue did not settle', 20)
    drops, retained, callbacks = Path('disk-result').read_text().split()
    s.observe('downgrades-during-reissue', int(drops))
    s.observe('retained-same-payload', retained == 'true')
    s.observe('callbacks', int(callbacks), 2)
    if s.profile == 'patched':
        s.check(drops == '0' and retained == 'true', 'live disk payload lost')
