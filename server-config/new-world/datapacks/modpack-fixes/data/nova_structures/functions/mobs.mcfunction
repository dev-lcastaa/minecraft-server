# Dungeons and Taverns weakens vexes by merging Tags:["vex"], which replaces every
# other tag. That stripped Stellarity's stellarity.pixie tag, so the Hallow kept
# spawning pixies without limit. Leave pixies alone and add the tag instead.
execute as @e[type=vex,tag=!vex,tag=!stellarity.pixie] run data merge entity @s {Health:2.0f,LifeTicks:400,Attributes:[{Name:generic.max_health,Base:2},{Name:generic.attack_damage,Base:4}]}
tag @e[type=vex,tag=!vex,tag=!stellarity.pixie] add vex
