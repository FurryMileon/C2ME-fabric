"""No /summon, entity edits, or loaded conditions. Stage an actual throw at an upward crossing."""
import os
import shutil
from pathlib import Path
from cases.pearls import CLIENTS, PACK, setup, stock
from cases.repeater import configure, inspect


def vector(s, target, field):
    return [float(x.strip().removesuffix('d')) for x in s.data(target, field).strip('[]').split(',')]


def run(s):
    name, = s.names
    x,z=8200,24
    sites=[(x,z)]
    if 'REPLAY_PATH' in os.environ:
        return inspect(s,name,sites)
    setup(s)
    for cx in (x,8):
        s.force(cx-4,20,cx+4,28)
        s.fill('stone',cx-4,59,20,cx+4,81,28)
    s.fill('soul_sand',x,60,z,x,60,z)
    s.fill('water',x,61,z,x,80,z)
    s.fill('air',x-2,81,z,x,81,z)
    s.until(lambda: s.test(f'if block {x} 80 {z} bubble_column[drag=false]'), 'column not established',30)
    s.cmd(f'tp {name} {x+.5} 81 {z+.5} 0 90')
    s.cmd(f'item replace entity {name} weapon.mainhand with minecraft:ender_pearl 2')
    s.wait_ticks(10)
    s.packet(name,'use',yaw=0.0,pitch=90.0)
    s.until(lambda: s.count('type=ender_pearl')==1, 'no projectile')
    s.move(name,8,y=82)
    s.wait_ticks(70)
    s.observe('stock',stock(s,name),1)
    s.observe('throws',s.score(name,'throws'),1)
    s.cmd('tick freeze')
    target='entity @e[type=ender_pearl,limit=1]'
    for _ in range(100):
        pos=vector(s,target,'Pos')
        dy=vector(s,target,'Motion')[1]
        if 80.72<pos[1]<81 and dy>0.07 and pos[1]+dy>81.04:
            break
        s.step()
    else:
        raise AssertionError('no upward crossing')
    s.note('armed',pos=pos,vy=dy,uuid=s.data(target,'UUID'))
    s.check(x<pos[0]<x+1 and z<pos[2]<z+1, 'pearl outside chamber')
    s.fill('oak_trapdoor[half=bottom,open=false,facing=east]',x,81,z,x,81,z)
    s.fill('repeater[delay=1,facing=west]',x-1,81,z,x-1,81,z)
    s.fill('redstone_block',x-2,81,z,x-2,81,z)
    s.check(s.test(f'if block {x} 81 {z} oak_trapdoor[open=false]'),'trapdoor not closed')
    s.cmd('forceload remove all')
    s.save()
    s._stop(active=True)
    if 'SNAPSHOT_PATH' in os.environ:
        shutil.copytree('world', os.environ['SNAPSHOT_PATH'])
    s._launch()
    inspect(s,name,sites)
