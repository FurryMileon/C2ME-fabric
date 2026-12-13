execute store result storage c2test:probe after int 1 run time query gametime
execute if entity @e[type=minecraft:item,tag=c2test_264_paper,nbt={Age:10s}] run data modify storage c2test:probe last set value {result:"miss",message:"Paper age 10 → 10: missed the first tick after /execute if loaded passed.",color:"red"}
execute if entity @e[type=minecraft:item,tag=c2test_264_paper,nbt={Age:11s}] run data modify storage c2test:probe last set value {result:"ok",message:"Paper age 10 → 11: ticked on time.",color:"green"}
execute unless data storage c2test:probe last run return run function c2test:invalid
function c2test:finish
