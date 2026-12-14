from pathlib import Path

def run(s):
    Path('go').touch()
    s.until(lambda:Path('restored.txt').is_file(),'Unload probe did not settle')
    hidden, held, active = map(int,Path('unload.txt').read_text().split())
    s.observe('hidden-loaded', hidden)
    s.observe('retained-uuid', held)
    s.observe('retracked', active, 32)
    s.observe('paper-restored', int(Path('restored.txt').read_text()),96)
    s.save()
