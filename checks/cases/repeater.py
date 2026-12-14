"""Real player and real saved projectiles; a pending one-redstone-tick repeater opens each cap after restart."""
import os
import shutil
from pathlib import Path
from cases.pearls import CLIENTS, PACK, setup


def configure(s):
    if os.getenv('TRACE_ACTIVATION'):
        Path('trace').touch()
    if "REPLAY_PATH" in os.environ:
        shutil.copytree(os.environ["REPLAY_PATH"], 'world', dirs_exist_ok=True)
        s.starts = 1
    if "SYNC_CHUNKS" in os.environ:
        Path("config").mkdir(exist_ok=True)
        Path("config/c2me.toml").write_text("version = 3\n[chunkSystem]\nsyncEntityActivation = " + os.environ["SYNC_CHUNKS"] + "\n")


def run(s):
    name,=s.names
    sites=[(8192+i*448+8,24) for i in range(int(os.environ.get("CHAMBERS",12)))]
    if "REPLAY_PATH" in os.environ:
        return inspect(s, name, sites)
    setup(s)
    s.force(4,20,12,28)
    s.fill('stone',4,81,20,12,81,28)
    s.move(name,8,y=82)
    owner=s.data('entity '+name,'UUID')
    for x,z in sites:
        s.force(x-4,z-4,x+4,z+4)
        s.cmd(f'summon item {x+2} 87 {z} {{Item:{{id:"minecraft:paper",count:1}},NoGravity:1b,Age:0s}}')
    s.until(lambda: s.count('type=item,nbt=!{Age:0s}')==len(sites),'Setup did not tick every site',80)
    s.cmd('kill @e[type=item]')
    s.cmd('tick freeze')
    for x,z in sites:
        s.fill('stone',x-3,60,z-3,x+3,80,z+3)
        s.fill('soul_sand',x,60,z,x,60,z)
        s.fill('bubble_column[drag=false]',x,61,z,x,80,z)
        s.fill('oak_trapdoor[half=bottom,open=false,facing=east]',x,81,z,x,81,z)
        s.fill('repeater[delay=1,facing=west]',x-1,81,z,x-1,81,z)
        s.fill('redstone_block',x-2,81,z,x-2,81,z)
        s.check(s.test(f'if block {x} 81 {z} oak_trapdoor[open=false]'),'Trapdoor not closed')
        s.cmd(f'summon ender_pearl {x+.5} 80.94 {z+.5} {{Owner:{owner},Motion:[0.0d,0.25d,0.0d]}}')
    s.observe('prepared',s.count('type=ender_pearl'),len(sites))
    s.cmd('forceload remove all')
    s.save()
    s._stop(active=True)
    if "SNAPSHOT_PATH" in os.environ:
        shutil.copytree("world", os.environ["SNAPSHOT_PATH"])
    s._launch()
    inspect(s, name, sites)


def inspect(s, name, sites):
    s.wait_ticks(105)
    s.note('checkpoint',pos=s.data('entity '+name,'Pos'),many=s.count('type=ender_pearl'))
    s.observe('surviving-after-power',s.count('type=ender_pearl'))
    s.observe('verified-open',sum(s.cmd(f'execute if block {x} 81 {z} oak_trapdoor[open=true]')=='Test passed' for x,z in sites))
    at_home=s.test(f'positioned 8.5 82 24.5 if entity @a[name={name},distance=..2]')
    at_source=any(s.test(f'positioned {x+.5} 81 {z+.5} if entity @a[name={name},distance=..2]') for x,z in sites)
    s.check(at_home != at_source, 'Player at neither starting position nor source')
    s.observe('returned',at_source)
