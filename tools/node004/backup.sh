#!/usr/bin/env bash
# Gracefully stops one Minecraft container and archives its /data volume on the same host.
# Never deletes or modifies a volume. The server stays stopped afterwards.
# Run from the repo root:
#   ssh lcastaa@node004 'bash -s -- CONTAINER_NAME' < tools/node004/backup.sh
set -euo pipefail

container=${1:?Usage: backup.sh CONTAINER_NAME (see inspect.sh output)}
volume=$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Name}}{{end}}{{end}}' "$container")
image=$(docker inspect -f '{{.Config.Image}}' "$container")
[ -n "$volume" ] || { echo "$container has no named volume at /data; nothing was stopped." >&2; exit 1; }

dir=$HOME/minecraft-backups
mkdir -p "$dir"
# Require room for an uncompressed copy, so the archive cannot fill the disk.
need=$(docker run --rm --network none --entrypoint sh -v "$volume:/v:ro" "$image" -c 'du -sk /v | cut -f1')
free=$(df -Pk "$dir" | awk 'NR==2 {print $4}')
[ "$free" -gt "$need" ] || { echo "Need ${need} KB, only ${free} KB free; nothing was stopped." >&2; exit 1; }

echo "Stopping $container (volume $volume)..."
docker stop -t 120 "$container" >/dev/null
code=$(docker inspect -f '{{.State.ExitCode}}' "$container")
[ "$code" != 137 ] || echo "WARNING: the server was force-killed, so the last save may be incomplete." >&2

# Any other running container on this volume would change it mid-copy.
others=$(docker ps -q --filter "volume=$volume")
[ -z "$others" ] || { echo "Another container is still using $volume; no backup made." >&2; exit 1; }

name=$volume-$(date +%Y%m%d-%H%M%S).tar.gz
docker run --rm --network none --user 0 --entrypoint sh \
  -v "$volume:/v:ro" -v "$dir:/backup" "$image" -c \
  "tar -czf '/backup/$name.part' -C /v . && tar -tzf '/backup/$name.part' >/dev/null && chown $(id -u):$(id -g) '/backup/$name.part'"
mv "$dir/$name.part" "$dir/$name"
(cd "$dir" && sha256sum "$name" | tee "$name.sha256")
ls -lh "$dir/$name"
echo "Backup complete. $container is still stopped."
