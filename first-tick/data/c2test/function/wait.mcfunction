execute unless loaded 10000 300 10000 run return run schedule function c2test:wait 1t replace
summon minecraft:item 10000.5 300 10000.5 {Tags:["c2test_264_paper"],NoGravity:1b,Age:10s,PickupDelay:32767s,Item:{id:"minecraft:paper",count:1,components:{"minecraft:custom_data":{c2test_264:1b}}}}
execute store result storage c2test:probe before int 1 run time query gametime
execute unless entity @e[type=minecraft:item,tag=c2test_264_paper,nbt={Age:10s}] run return run function c2test:invalid
schedule function c2test:read 1t replace
