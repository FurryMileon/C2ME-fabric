execute if data storage c2test:probe before run kill @e[type=minecraft:item,tag=c2test_264_paper]
execute if data storage c2test:probe {owned:1b} run forceload remove 10000 10000
execute unless data storage c2test:probe {last:{result:"timeout"}} if data storage c2test:probe {owned:1b} run schedule clear c2test:timeout
data remove storage c2test:probe busy
data remove storage c2test:probe owned
execute if data storage c2test:probe before run data modify storage c2test:probe last.before set from storage c2test:probe before
execute if data storage c2test:probe after run data modify storage c2test:probe last.after set from storage c2test:probe after
data remove storage c2test:probe before
data remove storage c2test:probe after
function c2test:report with storage c2test:probe last
tag @a[tag=c2test_report_264] remove c2test_report_264
