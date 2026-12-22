#!/usr/bin/env bash
# Read-only look at Docker on the Minecraft host. Changes nothing and prints no passwords.
# Run from the repo root:
#   ssh lcastaa@node004 'bash -s' < tools/node004/inspect.sh | tee logs/node004-inspect.txt
set -u

echo "== containers"
docker ps -a --format '{{.Names}} | {{.Image}} | {{.Status}}'

echo "== mounts and compose origin"
for id in $(docker ps -aq); do
  docker inspect -f '{{.Name}} running={{.State.Running}} restart={{.HostConfig.RestartPolicy.Name}}
  compose={{index .Config.Labels "com.docker.compose.project.working_dir"}}
{{range .Mounts}}  {{.Type}} {{.Name}}{{if not .Name}}{{.Source}}{{end}} -> {{.Destination}}
{{end}}' "$id"
  docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$id" |
    grep -E '^(JAVA_TOOL_OPTIONS|MEMORY|FORGE_VERSION)=' | sed 's/^/  /'
done

echo "== volumes"
image=$(docker ps -a --format '{{.Image}}' | grep -m1 minecraft)
for volume in $(docker volume ls -q | grep -i minecraft); do
  echo "-- $volume"
  [ -n "$image" ] && docker run --rm --network none --entrypoint sh -v "$volume:/v:ro" "$image" -c '
    du -sh /v | cut -f1
    grep "^level-name=" /v/server.properties 2>/dev/null
    for f in /v/*/level.dat; do
      [ -f "$f" ] && echo "world=$(basename "$(dirname "$f")") size=$(du -sh "$(dirname "$f")" | cut -f1) last_saved=$(date -r "$f" "+%F %T %Z")"
    done'
done

echo "== free space"
df -h "$HOME" /var/lib/docker 2>/dev/null
