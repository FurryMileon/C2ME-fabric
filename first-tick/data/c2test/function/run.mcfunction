execute if data storage c2test:probe busy run return run tellraw @s {text:"Probe already running. Make sure ticks aren't frozen.",color:"yellow"}
data modify storage c2test:probe busy set value 1b
data remove storage c2test:probe last
execute if entity @s[type=minecraft:player] run tag @s add c2test_report_264
tellraw @s {text:"Checking the Overworld chunk at X=10000 Z=10000. Stay away from it and keep ticks running.",color:"aqua"}
schedule function c2test:begin 1t replace
