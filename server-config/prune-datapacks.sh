#!/bin/sh
# The image's /config -> /data sync only adds and overwrites files. Remove the
# repo-owned datapacks first so files deleted from git also leave the server.
set -eu

CONFIG_DATAPACKS=${CONFIG_DATAPACKS:-/config/new-world/datapacks}
DATA_DATAPACKS=${DATA_DATAPACKS:-/data/new-world/datapacks}

for pack in "$CONFIG_DATAPACKS"/*/; do
    [ -d "$pack" ] || continue
    name=$(basename "$pack")
    if [ -d "$DATA_DATAPACKS/$name" ]; then
        rm -rf "${DATA_DATAPACKS:?}/$name"
        echo "Pruned datapack $name before config sync"
    fi
done

exec "${IMAGE_START:-/image/scripts/start}" "$@"
