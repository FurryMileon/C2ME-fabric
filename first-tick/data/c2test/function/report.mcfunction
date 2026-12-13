$execute if entity @a[tag=c2test_report_264] run tellraw @a[tag=c2test_report_264] {text:"$(message)",color:"$(color)"}
$execute unless entity @a[tag=c2test_report_264] run say $(message)
