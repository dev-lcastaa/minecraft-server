#!/usr/bin/env bash
# Pregenerates one fresh fixed-seed world in its own throwaway volume and keeps its region files.
# Publishes no ports and never touches another volume.
# Usage on the Docker host: determinism.sh NAME true|false   (concurrent pipeline on or off)
# Needs in ~/forgescale-test: forgescale.jar, server.properties (with level-seed), java-options.
set -euo pipefail

name=$1 pipeline=$2
image=${IMAGE:?Set IMAGE to the built Minecraft image}
dir=$HOME/forgescale-test
out=$dir/results/$name
box=forgescale-det-$name
jar=$(docker run --rm --network none --entrypoint sh "$image" -c 'ls /mods/forgescale-*.jar')

docker volume inspect "$box" >/dev/null 2>&1 && { echo "Volume $box already exists" >&2; exit 1; }
mkdir -p "$out"
password=$(head -c 18 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')
# The GC log option is dropped: a fresh volume has no logs folder yet, and Java will not start without it.
options=$(sed -e "s/-Dforgescale.concurrentPipeline=[a-z]*/-Dforgescale.concurrentPipeline=$pipeline/" \
  -e 's/-Xlog:[^ ]*//g' "$dir/java-options")
trap 'docker rm -f "$box" >/dev/null 2>&1 || true' EXIT

docker run -d --name "$box" --memory 16g \
  -v "$box:/data" -v "$dir/forgescale.jar:$jar:ro" -v "$dir/server.properties:/config/server.properties:ro" \
  -e EULA=TRUE -e FORGE_VERSION=47.4.32 -e MEMORY=12G -e USE_AIKAR_FLAGS=TRUE \
  -e JVM_DD_OPTS=chunky.maxWorkingCount=64 -e JVM_XX_OPTS=-XX:+UseTransparentHugePages \
  -e JAVA_TOOL_OPTIONS="$options" -e ENABLE_RCON=TRUE -e RCON_PASSWORD="$password" \
  -e CFG_RCON_PASSWORD="$password" "$image" >/dev/null

wait_for() {
  for _ in $(seq 1 ${2}); do
    # Not grep -q: it exits early, docker logs then dies on the pipe and pipefail hides the match.
    docker logs "$box" 2>&1 | grep -E "$1" >/dev/null && return 0
    [ "$(docker inspect -f '{{.State.Running}}' "$box")" = true ] || break
    sleep 5
  done
  docker logs "$box" >"$out/server.log" 2>&1
  echo "$name: never saw: $1" >&2
  exit 1
}

wait_for 'Done \([0-9.]+s\)!' 120
for command in "chunky world minecraft:overworld" "chunky center 0 0" "chunky radius 768" "chunky start"; do
  docker exec "$box" rcon-cli "$command"
done
wait_for 'Task finished for minecraft:overworld' 360
docker exec "$box" rcon-cli "save-all flush" >/dev/null
docker stop -t 300 "$box" >/dev/null
docker logs "$box" >"$out/server.log" 2>&1
docker cp "$box:/data/new-world/region" "$out/region"
echo "$name pipeline=$pipeline $(grep -oE 'Task finished for minecraft:overworld.*' "$out/server.log" | head -1)"
echo "$name exceptions=$(grep -cE 'Exception|/FATAL\]' "$out/server.log") pipeline_log=$(grep -m1 -oE 'concurrentPipeline=[a-z]+' "$out/server.log")"
