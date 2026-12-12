# Count pixies once per tick instead of once per Hallow vex; the per-vex count
# scanned every vex for each vex and froze the server when thousands piled up.
execute store result score #serverfixes.now stellarity.misc run time query gametime
execute unless score #serverfixes.now stellarity.misc = #serverfixes.pixie_tick stellarity.misc store result score #pixie_count stellarity.misc if entity @e[type=vex,tag=stellarity.pixie]
scoreboard players operation #serverfixes.pixie_tick stellarity.misc = #serverfixes.now stellarity.misc

execute unless score #pixie_count stellarity.misc matches 40.. run function serverfixes:stellarity/spawn_pixie

# Prevent death animation from playing
tp @s ~ -1000 ~
