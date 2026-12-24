#!/usr/bin/env bash
# Watches the live server's heap while Chunky generates, and pauses Chunky before the heap fills.
# Writes one line a minute, takes a spark heap summary when use first passes SUMMARY_MB and again at
# PAUSE_MB. After a pause it waits for the heap to drain below RESUME_MB and continues Chunky, unless a
# player is online (the server's own script continues it when they leave). It stops when Chunky is no
# longer running or paused for it, or the container restarts.
# Usage on the Docker host: heap_guard.sh CONTAINER
set -u

c=$1
SUMMARY_MB=${SUMMARY_MB:-6000}
PAUSE_MB=${PAUSE_MB:-9500}
RESUME_MB=${RESUME_MB:-4500}
rcon() { docker exec "$c" rcon-cli "$*" 2>/dev/null | sed 's/\x1b\[[0-9;]*m//g'; }
started=$(docker inspect -f '{{.State.StartedAt}}' "$c")
summarised=0
high=0

# Heap left after the latest collection: the part that a collection could not free.
heap() {
  local value
  value=$(docker exec "$c" sh -c 'tail -n 400 /data/logs/gc.log' | grep -E 'Pause (Young|Full)' \
    | grep -oE '\->[0-9]+M' | tail -1 | tr -dc '0-9')
  echo "${value:-0}"
}

summary() {
  rcon spark heapsummary >/dev/null
  sleep 45
  echo "$(date -u +%T) heap summary: $(docker logs --since 2m "$c" 2>&1 | grep -oE 'https://spark\.lucko\.me/\w+' | tail -1)"
}

while true; do
  if [ "$(docker inspect -f '{{.State.StartedAt}}' "$c")" != "$started" ]; then
    echo "$(date -u +%T) SERVER RESTARTED"
    exit 1
  fi
  used=$(heap)
  echo "$(date -u +%T) heap=${used}M $(rcon chunky progress | head -1 | grep -oE 'Processed.*Rate: [0-9.]+ cps')"
  if [ "$used" -ge "$SUMMARY_MB" ] && [ "$summarised" = 0 ]; then
    summarised=1
    summary
  fi
  if [ "$used" -ge "$PAUSE_MB" ]; then high=$((high + 1)); else high=0; fi
  if [ "$high" -ge 2 ]; then
    rcon chunky pause >/dev/null
    echo "$(date -u +%T) PAUSED at heap=${used}M"
    high=0
    # Idle, the server collects rarely; wait until a collection shows the heap has drained.
    for _ in $(seq 1 120); do
      sleep 30
      [ "$(heap)" -lt "$RESUME_MB" ] && break
    done
    if [ "$(heap)" -ge "$RESUME_MB" ]; then
      echo "$(date -u +%T) STOPPED: heap=$(heap)M did not drain in an hour"
      exit 2
    fi
    if rcon list | grep -q 'There are 0 '; then
      rcon chunky continue >/dev/null
      echo "$(date -u +%T) RESUMED at heap=$(heap)M"
    else
      echo "$(date -u +%T) player online; Chunky continues when they leave"
    fi
  fi
  if docker logs --since 2m "$c" 2>&1 | grep -q 'Task finished for'; then
    echo "$(date -u +%T) FINISHED"
    exit 0
  fi
  sleep 30
done
