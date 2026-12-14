from pathlib import Path
from cases.repeater import configure


def run(s):
    Path('test-rings').touch()
    s.until(lambda: Path('rings-ok').exists(), 'ticket progression stalled', 35)
    s.observe('lifecycle', Path('rings-ok').read_text())
    s.save()
