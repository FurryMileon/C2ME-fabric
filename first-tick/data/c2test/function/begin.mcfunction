execute if loaded 10000 300 10000 run return run function c2test:occupied
execute store success storage c2test:probe owned byte 1 run forceload add 10000 10000
execute unless data storage c2test:probe {owned:1b} run return run function c2test:occupied
schedule function c2test:timeout 600t replace
function c2test:wait
