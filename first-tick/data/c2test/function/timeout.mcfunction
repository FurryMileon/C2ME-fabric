schedule clear c2test:wait
data modify storage c2test:probe last set value {result:"timeout",message:"Chunk not ready after 600 ticks. Inconclusive.",color:"yellow"}
function c2test:finish
