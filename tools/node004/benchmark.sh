#!/usr/bin/env bash
# Repeatable load test: a fixed crowd on a flat arena in a throwaway copy of a fresh fixed-seed world,
# with no players. Publishes no ports and never touches a world volume.
# Usage on the Docker host: benchmark.sh NAME [extra Java options, e.g. -Dforgescale.fastSelectors=false]
# Needs in ~/forgescale-test: server.properties (with level-seed), java-options. Optional JAR=path
# replaces the image's ForgeScale jar.
set -euo pipefail

name=$1
extra=${2:-}
image=${IMAGE:?Set IMAGE to the built Minecraft image}
dir=$HOME/forgescale-test
out=$dir/bench/$name
base=forgescale-bench-base
volume=forgescale-bench-$name
box=$volume
password=$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')
# The GC log option is dropped: a fresh volume has no logs folder for it yet.
options="$(sed -e 's/-Xlog:[^ ]*//g' "$dir/java-options") $extra"
mount_jar=()
if [ -n "${JAR:-}" ]; then
  target=$(docker run --rm --network none --entrypoint sh "$image" -c 'ls /mods/forgescale-*.jar')
  mount_jar=(-v "$JAR:$target:ro")
fi

start() { # volume
  docker run -d --name "$box" --memory 16g -v "$1:/data" "${mount_jar[@]}" \
    -v "$dir/server.properties:/config/server.properties:ro" \
    -e EULA=TRUE -e FORGE_VERSION=47.4.32 -e MEMORY=12G -e USE_AIKAR_FLAGS=TRUE \
    -e JVM_DD_OPTS=chunky.maxWorkingCount=64 -e JVM_XX_OPTS=-XX:+UseTransparentHugePages \
    -e JAVA_TOOL_OPTIONS="$options" -e ENABLE_RCON=TRUE -e RCON_PASSWORD="$password" \
    -e CFG_RCON_PASSWORD="$password" "$image" >/dev/null
}
wait_for() { # pattern, count, seconds
  for _ in $(seq 1 $(($3 / 5))); do
    # Not grep -q: docker logs would die on the closed pipe and pipefail would hide the match.
    [ "$(docker logs "$box" 2>&1 | grep -cE "$1" || true)" -ge "$2" ] && return 0
    [ "$(docker inspect -f '{{.State.Running}}' "$box")" = true ] || break
    sleep 5
  done
  echo "$name: never saw $2 of: $1" >&2
  exit 1
}
rcon() { docker exec -i "$box" rcon-cli >/dev/null; }
count() { docker exec "$box" rcon-cli "execute if entity $1" | grep -oE '[0-9]+' | head -1; }
trap 'docker rm -f "$box" >/dev/null 2>&1 || true; docker volume rm "$volume" >/dev/null 2>&1 || true' EXIT

mkdir -p "$out"
if ! docker volume inspect "$base" >/dev/null 2>&1; then
  echo "Generating the base world..."
  start "$base"
  wait_for 'Done \([0-9.]+s\)!' 1 900
  docker stop -t 300 "$box" >/dev/null
  docker rm "$box" >/dev/null
fi
docker volume create "$volume" >/dev/null
docker run --rm --network none --user 0 --entrypoint sh -v "$base:/from:ro" -v "$volume:/to" "$image" \
  -c 'cp -a /from/. /to/'
start "$volume"
wait_for 'Done \([0-9.]+s\)!' 1 600

# A walled stone floor high above the terrain, night, and nothing spawning on its own.
rcon <<'EOF'
gamerule doMobSpawning false
gamerule doDaylightCycle false
gamerule doWeatherCycle false
gamerule randomTickSpeed 0
gamerule mobGriefing false
gamerule doMobLoot false
time set midnight
weather clear 1000000
forceload add -48 -48 47 47
EOF
sleep 20
rcon <<'EOF'
kill @e[type=!player]
fill -40 199 -40 40 199 40 minecraft:stone
fill -41 200 -41 41 203 -41 minecraft:barrier
fill -41 200 41 41 203 41 minecraft:barrier
fill -41 200 -41 -41 203 41 minecraft:barrier
fill 41 200 -41 41 203 41 minecraft:barrier
scoreboard players set $unlimited ts.dl.settings 1
EOF
# Villagers take no damage, so the hunters keep hunting and the crowd stays the same size.
python3 - <<'EOF' | rcon
def spot(i, step, offset):
    side = 76 // step
    return f"{-38 + offset + (i % side) * step} 200 {-38 + offset + (i // side % side) * step}"
for i in range(60):
    print(f"summon minecraft:villager {spot(i, 9, 2)} {{PersistenceRequired:1b}}")
for i in range(200):
    print(f"summon minecraft:zombie {spot(i, 5, 0)} {{PersistenceRequired:1b}}")
for i in range(60):
    print(f"summon minecraft:pillager {spot(i, 9, 6)} {{PersistenceRequired:1b}}")
items = ["rotten_flesh", "bone", "arrow", "string", "torch", "gunpowder", "iron_ingot", "apple"]
for i in range(600):
    print(f'summon minecraft:item {spot(i, 3, 1)} {{Age:-32768,PickupDelay:32767,Item:{{id:"minecraft:{items[i % 8]}",Count:1b}}}}')
for i in range(400):
    print(f"summon minecraft:experience_orb {spot(i, 3, 2)} {{Value:{1 + i % 50},Age:-32768}}")
print("effect give @e[type=minecraft:villager] minecraft:resistance infinite 4 true")
EOF

# The first 1200-tick window after setup covers settling; the next two are measured.
before=$(docker logs "$box" 2>&1 | grep -c 'ForgeScale 1200 ticks' || true)
wait_for 'ForgeScale 1200 ticks' $((before + 1)) 900
start_count=$(count @e)
docker exec "$box" rcon-cli "spark profiler start --timeout 120" >/dev/null
wait_for 'ForgeScale 1200 ticks' $((before + 3)) 900
wait_for 'spark\.lucko\.me' 1 300
end_count=$(count @e)
docker logs "$box" >"$out/server.log" 2>&1

ticks=$(grep 'ForgeScale 1200 ticks' "$out/server.log" | tail -2 | grep -oE 'p50=[0-9]+ p95=[0-9]+' | tr '\n' ' ')
echo "$name entities=$start_count->$end_count us: $ticks profile=$(grep -oE 'https://spark\.lucko\.me/\w+' "$out/server.log" | tail -1)"
