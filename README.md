# Modded Minecraft server

Minecraft **1.20.1**, **Forge**, and **Java 17**, using the
[`itzg/minecraft-server`](https://docker-minecraft-server.readthedocs.io/)
base image. The server is configured to admit up to two simultaneous players.

## Requirements

- Docker Engine and Docker Compose v2 with support for `up --wait`.
- Docker BuildKit with Dockerfile frontend 1.6 support for checksum-verified downloads.
- Enough host RAM for a 16 GiB Minecraft container plus other services and the
  operating system. Java heap is 12 GiB, leaving approximately 4 GiB for JVM
  overhead within the container limit.
- Host swap enabled to use the container's additional allowance of up to 2 GiB.
  Compose sets a 16 GiB RAM limit and an 18 GiB combined RAM-plus-swap limit.
  Swap is a safety net, not a substitute for RAM; heavy swapping can worsen lag
  and host responsiveness. Recreate the container with
  `docker compose up -d --force-recreate minecraft` after changing these limits.
- Outbound internet access to download Forge and Minecraft during first startup.
- Build-time access to Docker Hub for the Dockerfile frontend/base image and
  `cdn.modrinth.com` for the two externally hosted mod JARs.
- TCP port **25565** accessible to your players.
- UDP port **24454** accessible to your players for Simple Voice Chat.

## Add your mods

`mods/` contains the server's mod JARs. Add only **server-compatible Forge 1.20.1**
mods and their dependencies. Do not include client-only mods.

Sophisticated Storage (with Sophisticated Core) and Waystones (with the already
installed Balm) were added on December 26, 2026. The server and every player
instance need all three new JARs from `mods/`.

When reviewing additions, keep mods that support both client and dedicated
server, including optional server features and shared libraries. A dependency's
`side="BOTH"` in `mods.toml` describes when that dependency is required; it does
not prove that the declaring mod supports dedicated servers. Check the project's
documentation or distribution metadata when its supported side is unclear.

Keep Connector and Forgified Fabric API: Hardcore Totem Nerf is a Fabric mod
in this pack, and its MidnightLib dependency is bundled inside its JAR. Do not
replace Forgified Fabric API with the regular Fabric API. Cloth Config is also
required on the server by Bosses of Mass Destruction, even though several
client-only mods use it too.

The initial review inspected 172 top-level JARs and 145 nested archives and
removed 27 client-only JARs, leaving 145 top-level JARs for the server.
[`client-only-mods.json`](./client-only-mods.json) records the latest November 4, 2026
cleanup below; earlier counts describe historical reviews. It is a review record, not an
automatic filter for future mod versions. Keep removed mods in your separate
client installation if you want their UI and rendering features.

The October 17, 2026 import reviewed 225 incoming JARs by filename, internal mod
ID, bundled dependencies, and published side/version metadata. It added 87 JARs,
bringing the server to 232 top-level JARs, without replacing or removing any
installed JARs. It skipped 98 duplicates/alternate versions, 39 client-only JARs,
and Canary, which is an alternative Lithium port to the installed Radium.
Even differently named versions and same-named files with different hashes were
left unchanged when their mod was already installed.

Additions include Alex's Caves, Mekanism, Quark/Zeta, Oh The Biomes We've Gone,
Serene Seasons, Weather2, Bountiful, structure/content mods, and their libraries.
Shared libraries and optional server components were retained rather than
discarded merely because client mods also use them. Every added JAR matched a
published Modrinth file hash; client-only exclusions also use project documentation
and the earlier exact-file review where appropriate.

The subsequent dedicated-server launch exposed a runtime defect in
`ToadLib-1.20.1-1.3.5S-3.jar` (internal version `1.3.5S-2`): it loads
`com.mr_toad.lib.api.config.ToadConfig`, which is annotated for the client only.
This unused library was removed, leaving **231 top-level JARs**. No other
installed mod, including nested libraries, declares a ToadLib dependency or
references its classes. This is a broken-build exclusion, not a classification
of all ToadLib versions as client-only. Rebuild and redeploy to remove the old
JAR from the persistent server's mod directory; do not delete the world volume.

Shared mods remain, including AppleSkin, Jade, JEI, ShulkerBoxTooltip, Xaero's
maps, EnhancedVisuals, AtomicStryker's Dynamic Lights, and What Are They Up To.
Their server components provide synchronization or other functionality.
HotVP is Hero of the Village Plus, a client-and-server gameplay mod, not a HUD
mod. Shared libraries (Bookshelf, CreativeCore, Iceberg, Fzzy Config, and YACL)
also remain even when their only current consumer uses them on the client.

The dependency review found no missing declared mandatory server dependencies,
including nested libraries and the Connector/Forgified Fabric API compatibility
layer. This is not a runtime compatibility guarantee: verify startup through the
Compose health check and inspect the server logs after deploying. Current retained
mods require Forge **47.4.0 or newer**; use a compatible version matching the clients.
Forge's recommended 1.20.1 release at the time of this import is **47.4.10**.
The import's static checks found no missing or out-of-range mandatory server
dependencies and no duplicate top-level mod IDs; a dedicated-server startup test
is still required after rebuilding and deploying.

### October 22, 2026 client-only cleanup

The replacement pack contained **243 top-level JARs**. This review removed
**47 confirmed client-only JARs**, leaving **195**. Of the original JARs, 236
matched exact published Modrinth file hashes. Forty-five removals have
`server_side=unsupported` project metadata; the other two, Farsight and the
installed True Darkness fork, were confirmed from embedded descriptions and
client entrypoint/rendering code. The JSON review record lists every removed
filename, SHA-1, and verification source or embedded evidence.

Server-only and shared/optional-server mods remain, including JEI, Jade,
AppleSkin, Enchantment Descriptions, Sound Physics Remastered, Xaero's maps,
Konkrete, and shared libraries. Unknown-side mods were not removed speculatively.
Metadata checks covered 342 top-level/nested mod archives; no retained mandatory
server dependency references a removed mod ID. All 196 retained JARs were
verified unchanged by hash. (An earlier count of 196 was a miscount; 195 were
committed and deployed.)

This cleanup is not a full compatibility or startup test. The replacement pack
also reintroduced the ToadLib version with the previously observed server defect
described above and contained two Alex's Mobs JARs. The shadowed
`alexsmobs-1.22.9.jar` was later removed (Forge only loaded Alex's Mobs
Continued 2.2.3), leaving **194** JARs. Players must remove it from their
client `mods` folder too.

### November 3, 2026 client-only cleanup

The new list contained **313 top-level JARs**. This review removed **57
confirmed client-only JARs**, leaving **256**. Fifty-five exact-file matches
declare a client-only environment in Modrinth metadata. The other two, Farsight
and the installed True Darkness fork, match the exact JARs previously verified
from their embedded descriptions and client-only code. Mods declared shared,
server-only, server-optional, or with unknown side support were retained. This
is a side-support review, not a dedicated-server startup test.

### November 4, 2026 client-only cleanup

The updated pack contained **316 top-level JARs**. This review removed **57
confirmed client-only JARs**, leaving **259**. Of the original JARs, 301 matched
exact published Modrinth hashes; 54 removals have unsupported server-side project
metadata. Farsight and True Darkness match the exact JARs previously verified
from embedded descriptions and code. Punchy Moves explicitly declares
`clientSideOnly=true` in its embedded `META-INF/mods.toml`, despite unknown sides
in the exact-file project's API metadata.

The review inspected **589 top-level/nested archives**. No retained mandatory
Forge server/BOTH dependency or Fabric `depends` entry references an exclusively
removed mod ID, and all 259 retained JARs were verified unchanged by SHA-1.
Simple Voice Chat, shared libraries, and optional-server mods remain, including
JEI, EMI, Jade, AppleSkin, Sound Physics Remastered, and Xaero's maps. Thirteen
retained JARs lack exact Modrinth matches; they were not removed speculatively.
The JSON record lists each removal, its hash, and its classification evidence.
Keep client-only mods in players' separate client installations.

This pass does not establish runtime compatibility. It also found three duplicate
mod IDs: Ecliptic Seasons **0.15.4.1 / 0.15.5**, Alex's Mobs **1.22.9** / Alex's
Mobs Continued **2.2.4**, and EMI Loot **0.7.9 / 0.7.10**.
`nofriendlyfire-1.1-neoforge-1.21.1.jar` targets NeoForge/Minecraft 1.21.1 rather
than this Forge/Minecraft 1.20.1 server. These are not client-only exclusions. The subsequent compatibility cleanup
removed Ecliptic Seasons 0.15.4.1, EMI Loot 0.7.9, Alex's Mobs 1.22.9,
and the incompatible NoFriendlyFire JAR, leaving **255 top-level JARs**.
No duplicate top-level Forge mod IDs remain. A dedicated-server startup test
is still required.

### November 7, 2026 60-minute day/night cycle

[Better Days](https://modrinth.com/mod/betterdays) **1.20.1-3.3.4.5-FORGE**
slows overworld time to one third of vanilla speed, so a full day/night cycle
takes **60 real minutes** instead of 20. Its config,
[`betterdays-common.toml`](./server-config/config/betterdays-common.toml), uses a
uniform `daySpeed = nightSpeed = 0.3333333333` rather than per-phase minutes, so
Ecliptic Seasons' `DynamicDaylightDuration` still decides where sunset falls:
about 30/30 minutes at the equinoxes, up to about 38-minute days in summer and
about 37-minute nights in winter. Ecliptic Seasons has no cycle-length setting of
its own; it only remaps the sun angle and does not advance time, so the two mods
do not conflict. Each solar term stays at 7 in-game days, so seasons last 3x
longer in real time (about 42 hours per season).

Crop growth, furnaces, potions, and hunger keep their vanilla real-time speed
(`randomTickEffect`, `blockEntityEffect`, `potionEffect`, and `hungerEffect` are
`NEVER`), so roughly three times as much happens per in-game day. Better Days'
sleep feature replaces the instant night skip: time accelerates while players
sleep (about vanilla duration when everyone sleeps, partially when only some do),
and morning still fires Forge's sleep-finished event for Bed Benefits and
Ecliptic Seasons' clear-after-sleep. Better Days must be installed on clients
together with the matching `config/betterdays-common.toml` from the client
overlay. Restart the server after changing the config.

Villager trading is adjusted for the same slower clock. Trade offers have twice
their normal stock, and villagers may restock up to six times per in-game day
instead of two. This keeps more stock available between their work periods
without changing prices or the number of offers.

**Phantoms follow the slower day.** Vanilla counts the phantom timer in real
ticks, so it would trigger after about one slowed in-game day without sleep.
The [`pack-overhaul compatibility hooks`](./tools/pack-overhaul-compat/coremods/phantom_rest.js)
make the timer advance only when the dimension's day time advances. Phantoms can
appear after about three in-game days without rest, as in vanilla. Fast-forwards
and `/time` jumps never add extra time. When a sleep-skipped night reaches
morning, Forge's sleep-finished event resets the timer for every player in that
dimension, including players who stayed awake. If nobody sleeps, the timer keeps
counting. With `doDaylightCycle` off, the timer does not advance.

**Locator Bar follows moving players.** VanillaBackport 1.2.2 checks whether an
entity moved at the end of `Entity.setPosRaw`, after the new position is already
stored, so a moving player never sent waypoint updates. Up close, the client
only uses the other player's real position while they stay within 3 blocks of
the last position it received. After that the dot pointed at where they used to
be, so the bar seemed to stop working beyond about 5 blocks.
[`LocatorBarSync`](./tools/pack-overhaul-compat/src/serverfixes/overhaul/LocatorBarSync.java)
calls VanillaBackport's own `ServerWaypointManager.updateWaypoint` at the end of
every player tick in which that player moved. Player transmit and receive
ranges stay at VanillaBackport's 60,000,000 blocks. Sneaking, invisibility and
carved pumpkins or mob heads still hide you. This is a server-side fix.

**Dog inventories from Better Inventory.** Doggy Talents Next only adds its dog
inventory button to the vanilla inventory screen. The pack-overhaul JAR adds the
same button to Better Inventory's screen, in the top-right corner beside the
settings button. It works like the original: it opens the Pack Puppy
inventories of your dogs within 12 blocks. Clients need the JAR.

**Dogs eat Delight food.** Doggy Talents Next dogs can be fed the 149 dog-safe
Delight foods in the `serverfixes:dog_food` tag (`modpack-fixes` datapack):
Butcher's Delight cuts, cooked meats, meat stews and broths, fish and seafood
rolls. Foods containing onion, garlic, chocolate, grapes, alcohol, caffeine,
sweets, spice or monster parts are left out. Feeding uses DTN's hunger scale
(5 dog hunger per food point), adds the food's saturation, applies its
non-harmful effects with their usual chances and returns any bowl to you.
Nourishment stops the dog's hunger from draining, and Comfort heals it.
The handler only claims tagged foods, so empty-hand right-click still makes a
dog sit or stand, and sneak-right-click opens its menu. If Pet Mode is active,
select **Exit Pet Mode** in its petting screen to use those controls again.
`tools/dog-food/build.py` regenerates the tag from the food catalog and recipe
ingredients. Multiplayer needs the compatibility JAR on both clients and server,
and the datapack on the server.

**Pillager horde horns use normal volume.** Immersive Pillagers broadcasts its
raid-horn alarm when a horde spawns, placing it eight blocks from each nearby
player but setting sound volume to 128. The pack-overhaul coremod lowers that
packet volume to 1; the warning and horde frequency remain unchanged. It emits
the JVM's `FCONST_1` instruction without importing `java.lang.Float`, which Forge's
coremod class filter blocks during startup.

**Inventory effects no longer overlap.** EMI's `effect-location: top` squeezes
more than five effects into overlapping boxes, which also cover tabs in the
top-right corner of the survival inventory. The pack-overhaul JAR hides EMI's
and vanilla's effect boxes on that screen only. It stacks 24-pixel icons in
columns beside the panel instead: six per column on the right, up to three
columns, or on the left when the screen has no room on the right. A `+N` tile
holds the rest. Nothing is drawn above the panel, so the top-right tabs stay
clear, and an EMI exclusion area keeps EMI's item list off the column. Hover a
tile to see the effect's name, level and time left. Client only.

### November 7, 2026 Enhanced Celestials compatibility fix

Keep Enhanced Celestials 2 only; the original Enhanced Celestials cannot load
alongside the rewrite. Default Lunar Events **1.0.0.7** references
`dev/corgitaco/enhancedcelestials2core/platform/BuiltAgainstLog`, which is missing
from Core **1.0.3.3**. Core was updated to **1.0.3.4**, whose JAR contains that
class. The installed Corgilib **4.0.3.6** and Data Anchor **1.0.0.24** satisfy
this pair's declared dependencies.

Players must also remove original Enhanced Celestials and replace EC2 Core
1.0.3.3 with 1.0.3.4 in their client installations, keeping Default Lunar Events
1.0.0.7. Rebuild and redeploy the server image to replace the persistent server's
old Core JAR. This fixes the reported missing class; a dedicated-server startup
test is still required.

The Docker build copies this directory into `/mods` in the image. On startup,
the base image copies the bundled mods into `/data/mods`. Old mod JARs are removed
before copying so deleted or upgraded mods do not linger in the persistent
volume. Do not manually install additional JARs in `/data/mods`; manage them in
the image instead. World data and mod configuration remain persistent.

The Cravings food lists are maintained in
[`server-config/new-world/serverconfig/Cravings/cravings-foods.toml`](./server-config/new-world/serverconfig/Cravings/cravings-foods.toml).
They cover all eight craving categories with foods from Delightful, Abnormals
Delight, Alex's Delight, Ender's Delight, Festive Delight, Dungeons Delight,
Mekanism Delight, Miner's Delight, My Nether's Delight,
Oceanic Delight, Butcher's Delight Foods, and Supplementaries, in addition to vanilla and
Farmer's Delight foods. Butcher's Delight itself registers no foods; its
butchering drops come from the required companion mod Butcher's Delight Foods
`1.0.3` (`butchersdelightfoods`), which clients must also install.
Chef's Delight, Display Delight, Storage Delight, and compatibility-only mods
do not add edible items to these lists.
The Cravings registry script additionally covers all registered foods
automatically; see the food coverage and meal rewards section below.
Rebuild and redeploy after changing these lists; the
image syncs the world server config into the persistent data volume.

The Bumblezone `7.15.2` is an exception to Git storage: its large JAR is
downloaded into `/mods` during the Docker build from a pinned Modrinth version
URL in [`Dockerfile`](./Dockerfile). The download is verified against its pinned
SHA-256; a failed download or checksum mismatch fails the build. A local copy may
remain in `mods/`, but is ignored by Git and excluded from the Docker build
context. Bundled JARs and generated compatibility add-ons are copied from
`mods/`; pinned downloads are added during image construction. Jenkins uses the
same Docker build and needs no separate download step.

Dreamshift is no longer part of the pack. It bundles Immersive Portals, which
crashes clients that have it when the server does not; remove
`dreamshift-0.2.2-hotfix-forge.jar` from client `mods/` folders.

To update an externally hosted mod, change its URL and SHA-256 in
[`Dockerfile`](./Dockerfile) together, verifying the hash against the intended JAR.
If its filename changes, update the matching `.gitignore` and `.dockerignore`
entries too.

Rebuild and redeploy whenever the bundled mods change. Back up the world before
changing mods, especially when removing mods that add blocks or items.

## Server settings

[`server.properties`](./server.properties) is bundled into the image and copied
to `/data/server.properties` on every startup, including when a persistent volume
already exists. The bundled file takes precedence over changes made directly in
the volume. The base image's automatic property generation is disabled so this
file is the source of truth for server settings.
During copying, only `CFG_RCON_` placeholders in properties files are expanded
to inject the RCON password at runtime; files already in `/data` are not interpolated.

Defaults include survival mode, normal difficulty, 4 players, PvP enabled,
online authentication, view distance 8, simulation distance 6, disabled query,
and enabled RCON. Flight is allowed to avoid false flying kicks from movement mods; this
does not grant players creative flight. Spawn protection is 16 blocks, and the
whitelist is disabled.

Edit this file, then rebuild and redeploy to apply settings. Change the MOTD here,
not in `.env`. Keep `server-ip` empty so the server can bind inside the container.
If you change `server-port`, update the Compose port mapping and health-check
configuration to match. The configured world folder is `level-name=new-world`;
changing this setting selects a different world folder rather than deleting the
old one. Keep it unchanged to continue that world. Changing the seed does not
regenerate an existing world.

## Run locally

Copy `.env.example` to `.env`, review the
[Minecraft EULA](https://aka.ms/MinecraftEULA), and set `EULA=TRUE` only if you
accept it. Set `FORGE_VERSION` to the exact Forge version required by your
modpack/clients; `recommended` selects Forge's current recommended release for
Minecraft 1.20.1 and can change over time.
Set `RCON_PASSWORD` to a newly generated password of at least 24 characters using
only letters, digits, underscores, and hyphens to avoid Java properties escaping
issues. Set `RCON_BIND_IP` to the host's LAN/VPN IPv4 address (defaults to
`192.168.1.208`, as shown for node004). It must exist on the Docker host.
Do not commit `.env` or put the password directly in `server.properties`.

```sh
docker compose config --quiet
docker compose build --pull
docker compose up -d --no-build --wait --wait-timeout 900
docker compose logs -f minecraft
```

Connect to `<server-address>:25565`. Clients need matching Minecraft, Forge,
and mods, except mods explicitly documented as server-only.

The first startup downloads and installs the server and may take several minutes.
The health check tests whether Minecraft is responding, and `--wait` reports
startup failures rather than treating a running container as a ready server.

## Jenkins deployment

Configure a Pipeline job using **Pipeline script from SCM** and `Jenkinsfile`.
The **`production`** agent must be a Unix-like agent with a POSIX shell, Docker
Engine access, Git, and Docker Compose v2. Its Docker daemon must be the host
where you want the server to run; a temporary daemon will not preserve the world.
Docker access grants privileged control of that host, so restrict this job to
trusted repository changes and users.

Ensure `mods/` is present after checkout: commit the mods you are permitted to
redistribute (use Git LFS if needed), or add your own provisioning step after
checkout to retrieve them from your private artifact storage. A directory only
on your development machine is not available to Jenkins.

Run the job with:

- `ACCEPT_EULA` enabled after reviewing and accepting the EULA.
- `FORGE_VERSION` matching the clients/modpack.
- `RCON_BIND_IP` set to the production host's LAN/VPN IPv4 address.

Before the first deployment, create a Jenkins **Secret text** credential with ID
**`minecraft-rcon-password`**, containing a newly generated password of at least
24 letters/digits/underscores/hyphens. The pipeline injects it at runtime and
rejects missing/invalid credentials. Rotate any password previously saved in
`server.properties`; it must not be reused. The image contains only a placeholder,
but the runtime properties file and Docker container environment contain the
password, so restrict host, Docker, volume-backup, and Jenkins access.

Both local and Jenkins deployments use a fixed **12 GiB heap**, **16 GiB RAM
limit**, and **18 GiB combined RAM-plus-swap limit**, allowing up to **2 GiB of
host swap**. The host must have swap enabled and Docker swap-limit support.
Exhausting these limits may trigger an out-of-memory kill. Monitor usage with
`docker stats` and host swap usage with `swapon --show`; heavy swapping can worsen
lag, and other services can grow beyond their current usage, so the remaining
host RAM and swap are not guaranteed.

### JVM tuning

Both deployment paths enable the image's
[`USE_AIKAR_FLAGS`](https://docker-minecraft-server.readthedocs.io/en/latest/configuration/jvm-options/#enable-aikars-flags)
G1GC preset on Java 17. The 12 GiB heap is an initial lower-heap trial to leave
more host and container headroom while evaluating two-player performance. Check
the effective JVM flags after deployment because the image may select different
settings at its 12 GiB large-heap threshold. Heap sizing stays controlled by
`MEMORY`; do not add duplicate `-Xms`/`-Xmx` arguments or combine this preset with
MeowIce's flags or another garbage collector.
`JVM_XX_OPTS` adds `-XX:+UseTransparentHugePages`, backing the heap with 2 MiB
pages through the host's `madvise` transparent huge page mode to reduce TLB
misses; check that it appears in `/data/user_jvm_args.txt` after deployment.
`JVM_DD_OPTS` sets `chunky.maxWorkingCount=64`, raising Chunky's in-flight
chunk limit from its default of 50. A pause only takes effect once the in-flight
chunks finish; at 250 that took about a minute after a player joined and caused
join lag, so the limit stays low. It takes effect after a server restart;
check for `-Dchunky.maxWorkingCount=64` in `/data/user_jvm_args.txt`.
`kubejs/server_scripts/chunky_player_pause.js` pauses Chunky whenever a player
joins and continues it when the last player leaves; `continueOnRestart` resumes
saved tasks after a restart. Use `/chunky cancel` to stop a job for good.
`JAVA_TOOL_OPTIONS` enables bounded GC and safepoint logs at
`/data/logs/gc.log` (five rotated files, up to 20 MiB each) to correlate pauses
with slow ticks.
The Bountiful board refresh interval is 300 seconds (five minutes) on both sides
of the pack. This reduces how often expensive objective generation runs; it does
not make each generation cheaper by itself. The compatibility generator now
limits the shared supply objective and reward pools to 2,500 entries, selected
deterministically across item namespaces, and omits 312 unique item IDs (624
objective/reward entries) that the runtime safety check rejects as block entities.
The pool weight is recalculated to keep
the shared pool's overall selection weight unchanged; the trade-off is fewer
distinct supply bounties and rewards. These source changes take effect after the
next deploy/restart, not on the currently running server; profile the first
refresh afterward to measure the improvement.

#### ForgeScale (server only)

See the [ForgeScale roadmap](FORGESCALE_ROADMAP.md) for milestones, benchmark
results and rollout decisions.

The December 11 slow-tick Spark capture attributed
696 of 788 sampled server-thread milliseconds to saves, including 180 ms in
compressed world metadata writing. This is a selected spike window, not average
tick cost. ForgeScale logs the `level.dat` temporary write duration and reports
Forge tick p50/p95/p99/max in microseconds plus ticks over 50 ms every 1,200
ticks. The write timing excludes world data construction and file rotation.

ForgeScale 1.1.0 also reports `loopMax` (start to next start) and `gapMax`
(end to next start), both in microseconds and including normal tick pacing.
`loopPlayers` and `loopGliding` describe the start of the longest loop.
Gaps of at least 250 ms produce a separate warning when the next tick starts.

`FORGESCALE_SCHEDULER` defaults to `true`. The server admits up to 64 jobs,
including undelivered results, with one worker per four JVM-visible processors
(minimum one, maximum four). Set `FORGESCALE_SCHEDULER=false` and recreate
the container to calculate summaries inline and disable predictive prefetch.
The save worker is independent of this switch.

ForgeScale logs `ForgeScale chunk wait` when the synchronous server
chunk lookup spends at least 250 ms in its managed wait. The message includes
elapsed milliseconds, dimension, chunk coordinates and callers. This measures
the wait (including tasks run by Minecraft while waiting), not generation
CPU time or the entire lookup. Diagnostics work with prefetch off.

**Loaded-only look checks.** Compose enables `FORGESCALE_LOADED_QUERIES`
and disables parallel saves by default. Verify
`ForgeScale loaded-only look checks=true` at startup. Only SCP Ultimate's
SCP-151 look check and Unusual End's waystone overlay use this path. They
reuse one ray result per invocation and stop at unavailable terrain instead
of loading it or seeing through it. SCP-151 checks again on the next player
tick; a waystone interaction may need another click. `ForgeScale unavailable
rays` counts these skips per caller, not ordinary misses or time saved.
Set `FORGESCALE_LOADED_QUERIES=false` and recreate the container to restore
the original queries. No client update is required.

**Dynamic Lights placement.** Compose also enables
`FORGESCALE_LOADED_PREDICATES`. Verify `ForgeScale loaded-only light placement=true`
at startup. When a command tests `dynamiclights:world/place_light/valid_pos`,
ForgeScale checks that the target chunk and any chunks needed by the installed
placement predicates are ready. If not, the whole candidate fails this attempt;
light may appear later or in another position. Loaded positions still run the
original block, fluid and piston checks. Other named predicates, loot tables
and advancements are unchanged. `ForgeScale light placement` logs checks and
deferrals every 1,200 ticks. Set `FORGESCALE_LOADED_PREDICATES=false` and
recreate the container to disable this guard independently.

**Path search trace.** Compose enables `FORGESCALE_PATH_TRACE`. Verify
`ForgeScale path trace=true` at startup. Every 1,200 ticks, `ForgeScale
pathfinding` reports vanilla `PathFinder` calls, average milliseconds per
tick (of a 50 ms budget), the slowest search, searches that returned no path,
searches off the server thread and the five costliest mob types. Mods with
their own path finder are not counted. It changes no paths. Set
`FORGESCALE_PATH_TRACE=false` and recreate the container to turn it off.

**Path refresh budget.** Compose sets `FORGESCALE_PATH_BUDGET_US=3000`.
Verify `ForgeScale path budget us=3000` at startup. Once path searches have
used 3 ms in a tick, a mob chasing an entity keeps the unfinished path it is
walking, provided it leads within 8 blocks of the target, and tries again the
next time its AI asks. Mobs without a usable path still search, so one tick can
exceed 3 ms. Under load, chasing mobs may react a little later to a moving
target. `ForgeScale path budget: deferred=` counts kept paths every 1,200
ticks. Set the value to `0` and recreate the container to turn it off.

**Parallel selector filtering.** `FORGESCALE_PARALLEL_SELECTORS` is off in
Compose until the load test shows a gain. When on, an `@e` selector with 256 or
more candidates tests them on up to six worker threads while the server thread
waits, and adds matches in the usual order. Selectors using `nbt=`,
`predicate=`, a mod's own option, or a result limit run as before, and players
are always tested on the server thread. `ForgeScale parallel selectors:` counts
parallel and serial queries every 1,200 ticks.

**Release terrain scratch data.** Compose enables `FORGESCALE_RELEASE_NOISE`.
Verify `ForgeScale release noise=true` at startup. A half-generated chunk drops
its terrain-shaping data once features are placed, instead of keeping it until
the chunk is collected. Long pregeneration ran out of memory because
Structurify's per-thread height cache holds such chunks. Terrain is unchanged.
Set `FORGESCALE_RELEASE_NOISE=false` and recreate the container to turn it off.

**Solid entity lookup.** Compose enables `FORGESCALE_SOLID_LOOKUP`. Verify
`ForgeScale solid entity lookup=true` at startup. Vanilla searches every entity
near a moving one for those that are solid. The server now keeps the entities
whose class can be solid (boats, shulkers and modded equivalents) and, when
none overlaps the movement, answers without searching. Movers with their own
collision rules, such as boats and minecarts, and any overlap use vanilla. To
check in play: stand on a boat, have a mob walk into one, and stand on a
shulker. Set `FORGESCALE_SOLID_LOOKUP=false` and recreate the container to turn
it off.

**Function lines.** Compose enables `FORGESCALE_COMPILED_FUNCTIONS`. Verify
`ForgeScale compiled functions=true` at startup; `false` with the switch on
means Brigadier could not be reached and vanilla is running. Vanilla copies and
rebuilds each parsed function line's command chain on every run. With the
switch on, the chain is built once and reused until a reload. Command results,
order and error handling follow Brigadier 1.1.8. It does not make the commands'
own work cheaper, so expect a few percent of function time at most. Set
`FORGESCALE_COMPILED_FUNCTIONS=false` and recreate the container to turn it
off.

**Entity selectors.** Compose enables `FORGESCALE_FAST_SELECTORS`. Verify
`ForgeScale fast selectors=true` at startup. An unbounded `@e[type=...]`
visits only that type, in the same order as a full scan, and `@e` applies its
alive check (a health read) after the other filters instead of before. The
matched entities are the same. One difference: a filter with a random chance
can now be evaluated for a dying mob before it is rejected. Set
`FORGESCALE_FAST_SELECTORS=false` and recreate the container to turn it off.

**Predicate references.** Compose enables `FORGESCALE_PREDICATE_REFS`.
Verify `ForgeScale predicate references=true` at startup. A predicate that
names another one (`minecraft:reference`) looks it up once per data reload
instead of on every test, and recursion tracking compares instances instead
of hashing them. Results and `/reload` behavior are unchanged. It helps any
datapack that uses predicates; the speedup has not been measured. Set
`FORGESCALE_PREDICATE_REFS=false` and recreate the container to turn it off.

**Lock-free entity data reads.** Compose enables
`FORGESCALE_LOCK_FREE_ENTITY_DATA`. Verify `ForgeScale lock-free entity
data=true` at startup. Vanilla takes a read lock on every `SynchedEntityData`
read (health, pose, flags and mod values). With the switch on, reads use a
copy-on-write array instead; writes, client sync and saved data are unchanged.
In the horde profile that motivated it, the locking was about 5% of server
thread time; the speedup itself has not been measured. Set
`FORGESCALE_LOCK_FREE_ENTITY_DATA=false` and recreate the container to turn it
off.

**Chunk execution trace (ForgeScale 1.5.0+).** Compose enables
`FORGESCALE_CHUNK_TRACE`. Verify `ForgeScale chunk trace=true` on startup.
Minecraft still schedules the work. Every 1,200 ticks, `ForgeScale pipeline`
reports counts, mean and maximum elapsed microseconds, and current and peak
in-flight counts across dimensions. `loopP99` includes time between ticks.

- `full`: new FULL requests through future completion, including existing
  terrain. `completed * 1000 / windowMs` gives successful completions per
  second, not unique new chunks. Failed, cancelled and unloaded results
  don't count as successful.
- `read`: storage requests through read completion, before data upgrades.
  `dependencies`: generation neighborhood requests through readiness.
  `generate/<status>`: generation method entry through stage completion.
- `workerQueue` and `workerRun`: time waiting for and executing work submitted
  to the chunk generation executor. `publishQueue` and `publishRun` cover
  the main-thread conversion to a full chunk. `workerTaskMs` in slow waits
  sums the overlapping lifetimes of traced worker tasks during that wait.
  It can exceed wall time and is not CPU time or a count of all JVM workers.

Stage durations overlap; do not add them. Durations belong to the window in
which work completes and include unsuccessful attempts. Compare exploration
with travel through existing terrain. Set `FORGESCALE_CHUNK_TRACE=false` and
recreate the container to remove the task wrappers and future observers.

**Current world.** Since 2026-12-22 Compose mounts the original
`minecraft-forge-data` volume with the ForgeScale switches on, at the owner's
request. `minecraft-forge-test-f` holds the test world and is not mounted. To
go back to the test world, restore its volume mapping in `compose.yaml` and
redeploy. The paragraph below describes the earlier test setup.

**Tests F through T: experimental world.** Test T starts from Test K's four
terrain workers and two each for structure heights and worldgen dispatch,
then adjusts terrain and dispatch capacity. It requires the existing external volume
`minecraft-forge-test-f`. The original `minecraft-forge-data` is not mounted.
To restore it after testing, stop the test server, restore the production
volume mapping from `7e253d59`, set `FORGESCALE_PARALLEL_CHUNKS`,
`FORGESCALE_PARALLEL_STRUCTURES`, `FORGESCALE_WORLDGEN_DISPATCHER`,
`FORGESCALE_NOISE_GRAPH`, `FORGESCALE_HEIGHT_CACHE`, `FORGESCALE_BIOME_GRAPH`,
`FORGESCALE_TERRAIN_MATH`, `FORGESCALE_URGENT_DEPENDENCIES`,
`FORGESCALE_AQUIFER_INDICES`, `FORGESCALE_COLLISION_READINESS`,
`FORGESCALE_PREFETCH`, `FORGESCALE_EXPANDED_DISPATCH`, `FORGESCALE_ADAPTIVE_WORKERS`,
`FORGESCALE_AQUIFER_SURFACE`, `FORGESCALE_ENTITY_MOTION`, `FORGESCALE_START_COLUMNS`,
`FORGESCALE_COLUMN_NOISE`, `FORGESCALE_SHADOW_PATHS`, `FORGESCALE_FLIGHT_PRIORITY`,
`FORGESCALE_REGION_QUERIES`, `FORGESCALE_ASYNC_READINESS`, `FORGESCALE_DEADLINES`,
`FORGESCALE_STRUCTURE_DENSITY`, `FORGESCALE_FAST_WRAP`, `FORGESCALE_REGION_INDEX`,
`FORGESCALE_ADAPTIVE_FLIGHT`, `FORGESCALE_ELASTIC_TICKETS`, `FORGESCALE_COLLISION_TURNS`,
`FORGESCALE_SPLIT_DENSITY`, `FORGESCALE_START_TURNS`, `FORGESCALE_AQUIFER_SEARCH`,
`FORGESCALE_FLUID_NOISE`, `FORGESCALE_START_NOISE`, `FORGESCALE_GENERATION_LANES`,
`FORGESCALE_GENERATION_PRESSURE`, `FORGESCALE_FLIGHT_RESERVE`,
`FORGESCALE_SPATIAL_PROBES` and `FORGESCALE_PARALLEL_REGIONS` to `false`, and
redeploy. Confirm the original volume is mounted, the three experimental
worker counts are zero and the experimental switches are off. Keep the
shared RNG fix separate from performance experiments. Do not delete either volume.

**Test F:** Run the same route twice from fresh copies of one snapshot, first with
`FORGESCALE_PARALLEL_CHUNKS=false`, then `true`. Keep chunk tracing on and
all other settings identical. Verify `ForgeScale terrain workers=2` after
startup on the enabled run (`0` on the baseline). The pool is independent
of the tick snapshot scheduler.

Minecraft still gates work on its chunk dependencies. For ordinary server
protochunks in the noise-based generator, ForgeScale schedules the existing
biome and noise calculations and noise section release on two dedicated
workers. The calculations were already asynchronous; release no longer has
to wait behind unrelated structure work on the worldgen mailbox. Section
release and FULL-ticket work get bounded priority. At 32 outstanding tasks
additional submissions use their original executors. Old chunks with
blending data, below-zero regeneration and unmarked callers stay on vanilla.
Structure starts, features, lighting, collisions and publication are not
parallelized by this switch.

Compare `terrainQueue` and `terrainRun` (new pool), `workerQueue` and
`workerRun` (original mailbox), `ForgeScale terrain fallback`, FULL throughput,
noise latency and `loopP99`. `workerTaskMs` still covers only the original
dispatcher. Verify terrain, biomes, structures, save/reload and clean shutdown
before considering rollout. Stop normally and recreate with the flag off to
restore vanilla routing. Reverting the flag does not undo generated terrain.

**Test G: parallel structure heights (ForgeScale 1.7.0).** Compare
`FORGESCALE_PARALLEL_STRUCTURES=false` and `true` on fresh copies of the
same test snapshot, keeping terrain workers enabled. Verify `ForgeScale
structure height workers=2` on the enabled run. For the noise-based generator
and ordinary protochunks, workers sample independent corners and up to eight
connector heights per non-rigid jigsaw piece. They receive coordinates,
height bounds and noise inputs, not a live chunk or the structure RNG.
Structure selection, layout, and publication stay on their original thread.

Check `structureQueue` and `structureRun` alongside `ForgeScale structure
heights`. `cornerBatches` counts four-corner probes. For jigsaws, compare
`prepared`, `used` and `ready` at lookup. Some speculative columns may
never be used. `offloaded` counts actual worker samples, `claimed` counts
queued samples taken over by the caller, and `fallback` counts rejected
submissions. A reported `failed` sample requires investigation. Compare
structure starts, placements and terrain after reload as well as latency.

**Test H: worldgen dispatcher (ForgeScale 1.8.0).** Verify `ForgeScale
worldgen dispatcher workers=2`. After Minecraft resolves the neighborhood,
the new queue bypasses the single worldgen mailbox for biome, noise and
surface continuations on ordinary noise-generator protochunks at the exact
parent status. The generator's own executor and main-thread publication
are unchanged. Unloaded results, blending, retrogen, custom generators and
other stages (including structure starts and features) retain the mailbox.
FULL tickets get bounded priority. At 64 outstanding tasks or shutdown,
new work falls back to the mailbox; accepted tasks drain.

Fly through new terrain, then revisit it after save and reload. Check all
three `ForgeScale worldgen dispatched` stage counts, serial routing and
fallback. Compare `worldgenQueue` and `worldgenRun` (look for peak 2)
with `workerQueue` and `workerRun` (mailbox). Slow waits now report
`worldgenTaskMs` separately from `workerTaskMs`; both measure overlapping
task lifetimes, not CPU. Keep the 60-second watchdog. For a baseline,
recreate with `FORGESCALE_WORLDGEN_DISPATCHER=false` and use a fresh
copy of the same snapshot. Check terrain and structure equivalence,
FULL throughput and loop p99 before interpreting any speedup.

**Test I: noise setup and base heights (ForgeScale 1.9.0).** Both options
are on in the isolated deployment and independently reversible by recreating
the container. Keep the Test H dispatcher and watchdog settings fixed.

- `FORGESCALE_NOISE_GRAPH` reuses mapped density nodes by identity within
  a single `NoiseChunk` constructor visitor. It also maps spline child lists
  in order without creating a stream per branch. Minecraft still computes
  the bounds and interpolation. No mapped node cache crosses visitors,
  chunks or threads. Check `ForgeScale noise graph` for `traversals`,
  `mapped`, `reused` and `splineLists`.
- `FORGESCALE_HEIGHT_CACHE` stores up to 8,192 integer base heights per
  server using generator, random state, heightmap, vertical bounds and exact
  X/Z. No live chunks or mutable columns are cached. The first repeated
  query and every 64th repeat thereafter are recomputed. A detected
  disagreement logs an error, returns the fresh value and disables height
  caching until restart. Check `hits`, `misses`, `checks`, `evictions`
  and `size`. These checks test repeatability, not vanilla equivalence.

Replay fresh copies of the same seed and route with both options off, then
both on. Compare structure starts, heights, chunk contents and reloads
before comparing mailbox queue tails, FULL throughput, loop p99 and
all-thread Spark samples under noise construction. If results diverge,
stop the experiment and isolate the switches on fresh copies. Disabling
the switches does not regenerate already saved terrain.

**Test J: biome setup and terrain math (ForgeScale 2.0.0).** This test
keeps Test I enabled and adds two switches. Set both to `false` and
recreate the container for the Test I baseline.

- `FORGESCALE_BIOME_GRAPH` requires `FORGESCALE_NOISE_GRAPH`. It reuses
  mapped density nodes across the six climate inputs of one biome sampler.
  Check `ForgeScale biome graph=true` and `biomeSamplers` in the noise
  graph report. No biome result is shared between chunks.
- `FORGESCALE_TERRAIN_MATH` enables a flat Perlin gradient lookup, a direct
  spline interval search and exact floor division for aquifer grid cells.
  Check `ForgeScale terrain math=true`. This JVM-wide switch applies from
  startup. It does not change fluid selection, RNG order or entity ticking.

Keep the watchdog enabled. Use fresh copies of the same world snapshot
and compare saved biomes, blocks, water/lava boundaries, structures and
reloads, not just the client map or cached terrain previews. Repeat the
same route with all-thread Spark and compare climate sampler setup,
biome and noise latency, FULL completions per second and loop p99.
Use `FORGESCALE_BENCHMARK=1` with the engine tests for the optional
synthetic Perlin comparison; this is not a server throughput measurement.

**Test K: flight readiness and aquifer lookups (ForgeScale 2.1.0).**
For the Test J baseline (also before replaying older tests), set
`FORGESCALE_TERRAIN_WORKERS=2`, turn all four switches below off and recreate
the container. Test K defaults to four terrain workers (valid range 1–4),
with the same 32 outstanding tasks and two dispatcher workers.

- `FORGESCALE_PREFETCH` and `FORGESCALE_COLLISION_READINESS` enable the
  bounded tickets below and expand each projected segment by two blocks
  on either side, including diagonal crossings. Disabling just the corridor
  restores centerline prediction. Movement and collision checks stay vanilla.
- `FORGESCALE_URGENT_DEPENDENCIES` uses Minecraft's status distance to
  prioritize newly submitted biome, noise and surface work near synchronous
  waits and pending ticket targets in the same dimension. Section release
  has the largest priority bonus, then waits, predictions and FULL tickets.
  It does not reorder the vanilla mailbox or bypass dependency futures.
- `FORGESCALE_AQUIFER_INDICES` carries the three nearest cell indices alongside
  vanilla positions to read the aquifer's own fluid cache directly. Misses
  and extreme vertical cells use vanilla lookup. No cross-chunk cache.

Verify `ForgeScale terrain workers=4`, `urgent dependencies=true`,
`aquifer indices=true` and `collision corridor=true`. Compare dependency
promotions, terrain queue depth and peak concurrency, ticket readiness,
collision wait totals, loop p99 and newly generated terrain on identical
routes from fresh snapshot copies. Keep the watchdog enabled and repeat
Test J's saved terrain checks before any rollout.

**Test L: expanded dispatch and entity movement preparation (ForgeScale 2.2.0).**
All four switches below default on in the experimental Compose deployment.
Set all four to `false` and recreate the container for the Test K settings.

- `FORGESCALE_EXPANDED_DISPATCH` adds structure references, light initialization,
  light and FULL handoffs to the three existing parallel stages. The lighting
  engine and main thread still own lighting and publication. Eligible structure
  starts use a bounded priority queue per level with one vanilla mailbox turn
  per start. Placement, carvers, features and spawning remain serialized.
  Compare `references`, `lighting`, `publicationHandoffs`, `orderedStarts`,
  `serial` and `fallback` with actual queue delays, not just task counts.
- `FORGESCALE_ADAPTIVE_WORKERS` samples JVM-visible CPU load and recent queue
  depths every 20 ticks. Below 72% load it can grow a backlogged pool; at
  90% or higher, unavailable readings or sustained idle it shrinks toward
  minimum capacity. The terrain and dispatcher pools together target at most
  visible CPUs minus one (minimum two), not a reservation or total JVM limit.
  On eight logical CPUs, expect up to five terrain plus two dispatcher workers
  or three terrain plus four dispatcher workers. Monitor `ForgeScale scale`.
- `FORGESCALE_AQUIFER_SURFACE` adds a lazy 32 by 32 quart-column lookup table
  to each busy noise sampler. It checks the complete packed column key and
  keeps vanilla surface sampling and fluid decisions on misses. The optional
  warmed stencil benchmark measures lookups, not terrain throughput.
- `FORGESCALE_ENTITY_MOTION` requires the scheduler and urgent dependencies.
  Workers project detached mob movement envelopes up to eight ticks or one
  chunk ahead. The server validates results before issuing short-lived,
  low-priority hints for existing generation jobs. No extra tickets, async AI,
  entity mutation or collision bypass. Check `sampled`, `delivered`, `crossings`
  and `entityPromotions`; forecasts alone are not proof of useful work.

Profile the same fresh-copy flight and a mob-heavy route with the watchdog on.
Compare saved structure references, lighting, fluids, mob behavior and reloads
as well as collision waits, generated FULL stages, CPU and tick percentiles.

**Test M: shared randomness and asynchronous path comparison (ForgeScale 2.3.0).**
Keep the watchdog and worker ceilings unchanged. Compose enables:

- `FORGESCALE_LEVEL_RANDOM`: serialize draws, reseeding and Gaussian state on
  each server level's shared legacy random source. Client and independently
  seeded generation RNGs stay vanilla. Check `ForgeScale shared RNG verified`
  at startup; a missing hook fails startup rather than running unprotected.
  This protects individual draws, not the order in which threads request them.
  Disabling it restores the original shared-source race seen in Test L.
- `FORGESCALE_START_COLUMNS`: Test M tried predicting recurring height
  offsets but never scheduled a column during the flight. Test N replaces
  this predictor with required batches under the same switch.
- `FORGESCALE_COLUMN_NOISE`: within a preliminary surface scan, reuse
  horizontal noise only for identical sampler and bit-exact coordinates.
  Requires the Test L aquifer surface map. Compare `reused` and `computed`
  with the time spent on actual surface sampling and verify saved fluids.
- `FORGESCALE_SHADOW_PATHS`: in Test M the scheduler searched immutable 9x9 loaded
  grids for up to two nearby ground navigation endpoints per tick. Only
  four-direction movement through two air blocks above stone, grass block
  or dirt is modeled. Recheck the mob, path and grid before counting results.
  `equalLength` compares steps to remaining vanilla nodes, not path identity.
  Vanilla still controls navigation and unsupported cases. Test near moving
  mobs as well as during flight; inspect `delivered`, `stale` and `unreachable`.

**Test N: collision priorities and detached mob queries (ForgeScale 2.4.0).**

- `FORGESCALE_FLIGHT_PRIORITY` uses the prefetch corridor and urgent
  dependencies. Up to eight missing targets within 30 predicted ticks can
  promote eligible generation work even when ticket admission is throttled.
  Queued structure starts refresh their priority on each mailbox turn.
  No new tickets, skipped collision checks or changes to publication ownership.
  Compare `flightPromotions` with actual collision waits, not just throughput.
- `FORGESCALE_START_COLUMNS` requires parallel structure workers. Ruined
  portals request four independent noise columns together. Workers sample
  detached bounds while the caller computes the first column and can claim
  queued work. Preserve list order and vanilla fallback. Check `columnBatches`
  and `offloaded` while generating portals. Single-height jigsaw calls remain
  synchronous; this does not parallelize arbitrary structure placement.
- `FORGESCALE_ADAPTIVE_WORKERS` now averages queue depths over 20 ticks,
  smooths CPU load and requires three consecutive pressure samples before
  growth, with ten samples between growth decisions. Three overload readings
  or ten idle readings allow shrinking. Quota cuts remain immediate.
- `FORGESCALE_SHADOW_PATHS` now compares weighted routes on the loaded 9x9
  grid. Allow flat diagonals without cutting corners, one-block elevation
  changes, and one- or two-block clearance for mobs up to one block wide.
  Gravel and elevation penalties are experimental, not vanilla path costs.
  Exclude a current-position node from remaining vanilla steps.
- `FORGESCALE_REGION_QUERIES` samples up to 128 ticking mobs every ten
  ticks. Two scheduler jobs count nearby pairs within 16 blocks across
  horizontal region boundaries, without crossing dimensions. Monitor
  `sampled`, `submitted`, `delivered`, `comparisons`, `nearby` and `rejected`.
  Both mob experiments are observational; neither changes AI or movement.

To disable Test N experiments, set these five switches to `false` and
recreate the container. Leave shared RNG protection and the watchdog on.
For an exact Test M comparison use its original build and configuration.

**Test O: early FULL requests and arrival deadlines (ForgeScale 2.5.0).**
The following switches default on in the test container. Set all five to
`false` and recreate it to disable these experiments. Keep RNG protection
and the watchdog on. Compare against Test N on identical snapshot copies.

- `FORGESCALE_ASYNC_READINESS` requires prefetch. Check `FULL bridge verified`
  at startup. After ticket admission the server can schedule or reuse the
  real FULL future for an eligible holder without forcing a distance update,
  joining it or calling the blocking public wrapper. An unavailable holder can
  retry while leased. Only observed publication counts as ready. A completed
  lease outside the latest plan can be recycled after ten ticks. With collision
  readiness enabled, each tick also checks eight ticks of gliding velocity
  before movement. Both predictors share two admissions per five ticks and
  six active tickets. Monitor `immediate`, `futureRequests`, `unavailable`,
  `failed`, `recycled` and `expiredUnready`.
- `FORGESCALE_DEADLINES` with urgent dependencies rechecks pending terrain,
  dispatcher and ordered structure jobs when a worker becomes free. Nearer
  arrivals take precedence, with a smaller bonus for adjacent dependencies
  near imminent flight or blocked requests. Release work and actual waits
  rank highest. Compare `incompleteWaits`, `anticipatedWaits`, `neighborPromotions`
  and slow waits' `forecast` (ETA in ticks or outside prediction; `+ticket`
  means a pending prefetch hint). Required reads still wait if not ready:
  no placeholder chunks, skipped collisions or deferred mutations.
- `FORGESCALE_STRUCTURE_DENSITY` uses the existing bounded structure pool
  during ordered starts. On the first vanilla blended-noise sample of a
  column, compute up to 16 further Y samples on detached coordinates. Use
  only finished results matching the exact sampler, X/Z and Y step; otherwise
  evaluate normally. Compare `densityHits` to `16 * densityBatches`, worker
  occupancy and structure latency. The work is speculative.
- `FORGESCALE_FAST_WRAP` skips Perlin coordinate wrapping only where the
  original calculation subtracts zero. Boundary and nonfinite inputs retain
  vanilla arithmetic. Compare terrain time and saved blocks and fluids.
- `FORGESCALE_REGION_INDEX` retains the latest sampled region buckets for
  at most ten ticks. A live, same-level mob validated within 16 blocks can
  raise a shadow path probe from background to normal priority. Check
  `indexQueries` and `validatedHits`. The partial index cannot establish
  absence and never replaces authoritative entity searches.

**Test P: adaptive flight and split density (ForgeScale 2.6.0).**
Disable these four switches and recreate the container to turn off Test P.
Use the original build and settings for an exact Test O baseline.

- `FORGESCALE_ADAPTIVE_FLIGHT`: use an exponentially smoothed ticket-to-ready
  time plus five ticks to project gliding velocity 8–36 ticks ahead, still
  bounded by view distance plus three chunks (maximum 16). Only the first
  eight ticks bypass the spare-time check. Track `horizon`, `ahead` admissions
  and `ticketAgeTicks` on slow waits. Age is measured in ticks, not wall time.
- `FORGESCALE_ELASTIC_TICKETS`: three consecutive five-tick checks with
  gliding, spare time, a full budget and at least 14 ticks of smoothed latency
  add one slot, up to 12. Above six slots allow three admissions per five
  ticks. Lost headroom or demand shrinks the limit without revoking live
  leases. Check `peakCapacity`, `capacity` and generation backlog.
- `FORGESCALE_COLLISION_TURNS`: one in four terrain and dispatcher turns
  can bypass normal queue aging for section releases, blocked requests or
  imminent flight dependencies. No worker waits for urgent work. Monitor
  `collisionBypasses`, non-flight queue delays and slow collision reads.
- `FORGESCALE_SPLIT_DENSITY`: a second independent structure task can
  prepare up to 32 more samples above the first 16, bounded by the top
  interpolation cell. Compare `upperHits` with `upperSamples` and structure
  latency; unfinished samples fall back to the original calculation.

**Test Q: serialized structure deadlines (ForgeScale 2.7.0).**
`FORGESCALE_START_TURNS` extends the one-in-four reservation to each
level's ordered structure starts. It requires expanded dispatch, flight
priority and deadlines. Only the next callback changes; the vanilla mailbox
still supplies every turn. No active callback is interrupted. Check
`peakPendingStarts` (largest per-level queue at submission) and `startBypasses`
(reserved turns that changed the selection) separately from worker queue
depth and `collisionBypasses`. Set the switch to `false` and recreate the
container to restore Test P ordering.

`FORGESCALE_BENCHMARK=1 python3 -m unittest tests.test_forgescale` compares
both policies on synthetic bursts. It models delay using Test O mean service
times, not recorded task arrivals or live tick times. Monitor ordinary work
as well as collision waits: each bypass delays other starts.

**Test R: Perlin gradients (ForgeScale 2.8.0).** Under the existing
`FORGESCALE_TERRAIN_MATH` switch, the JVM initializes the flat gradient
table once on first use instead of reading a volatile reference at each
corner. No new worker or cache per dimension is required. The offline
benchmark now checks sparse multi-octave noise with coordinate wrapping
as well as individual samples. Disable terrain math for vanilla gradients
or use the Test Q build to compare only the gradient change.

**Test S: warm aquifer search (ForgeScale 2.9.0).** Check `ForgeScale
aquifer search=true` at startup. If all twelve candidate positions are
cached, ForgeScale ranks four cells per horizontal layer and merges the
three nearest results, preserving vanilla tie order. Cold cells, grids
larger than 1,024 slots and unsupported coordinates use the original
search. Fluid selection and cache population stay on the original path.
Set `FORGESCALE_AQUIFER_SEARCH=false` and recreate the container to disable
only this search. Compare saved water and lava boundaries on identical
snapshots; the offline benchmark measures warm searches, not fluid generation.

**Test T: fluid and structure noise reuse (ForgeScale 2.10.0).**
Both switches default on in the experimental container. Each worker matches
the exact vanilla `NormalNoise` instance and raw X/Y/Z double bits. Density
callbacks still execute; only repeated numerical samples can be skipped.

- `FORGESCALE_FLUID_NOISE` adds a 128-slot table with weak sampler references
  for aquifer spread and lava density calls. It also adds a second lookup
  slot for colliding horizontal samplers during preliminary surface scans
  when column noise and aquifer surface caching are active.
- `FORGESCALE_START_NOISE` caches up to 2,048 samples during an ordered
  structure start. The outermost start clears its references even on failure.
  After at least 2,048 probes, a worker with less than 20% reuse bypasses
  the cache for 128 starts before sampling again. Structure placement,
  random draws and callbacks remain on their original execution path.

Check `fluidHits`, `fluidComputed`, `startHits`, `startComputed` and
`startsBypassed` against structure times and fluid profiles. Set either
switch to `false` and recreate the container to disable that path. Check
saved structures, terrain and water/lava boundaries on matching snapshots.

**Test U: generation scheduling (ForgeScale 2.11.0).** Check for
`ForgeScale generation lanes=true pressure=true`. With the dispatcher enabled,
`FORGESCALE_GENERATION_LANES` replaces the ChunkMap worldgen mailbox for both
the dependency continuation and generator follow-ups, including startup and
shutdown. The light engine and main-thread publication keep their own queues.

- Different levels can run concurrently on Minecraft's background pool.
  Within a level, structure starts, carvers, features, spawning and unsupported
  jobs share one writer. Existing parallel stages and seven pass-through
  loading paths use the bounded dispatcher. A full pool returns work to
  the same level writer, never to a competing vanilla mailbox.
- The writer yields after four tasks, ranks the first 512 pending jobs and
  admits additional required work in FIFO order as slots open. This limits
  scanning, not total pending work. `FORGESCALE_START_TURNS` now reserves
  every fourth owner turn for imminent dependencies across stages.
- `FORGESCALE_GENERATION_PRESSURE` uses the busiest writer's pending count,
  even with tracing off. At 16 queued jobs, async prefetch stops distant
  admissions, returns to six slots without revoking leases and budgets one
  imminent admission per new five-tick interval. Ten consecutive ticks at
  six or fewer restore normal admission. With CPU headroom, sustained
  backlog halves the ready-work threshold for adaptive pool growth.

Compare `workerQueue` and `workerRun` (now level writer jobs), `peakQueued`,
`bypasses`, owner `stages`, `parallelLoads` and `limitedTicks` against FULL
throughput and actual collision waits. Disable pressure alone to isolate
admission and scaling changes. Set both switches to `false` and recreate
the container to restore Test T scheduling.

**Test V: flight reserve and structure probes (ForgeScale 2.12.0).** Check
for `ForgeScale flight reserve=true spatial probes=true`. To restore Test U
scheduling, set both switches below to `false` and recreate the container.

- `FORGESCALE_FLIGHT_RESERVE` requires adaptive flight and generation
  pressure. Keep two imminent admissions per five ticks during congestion,
  still capped at six active tickets. Extend the immediate path from eight
  to fourteen ticks and include the ETA 14-15 priority bucket in the level
  writer's existing one-in-four reservations. Distant prefetch still stops
  under pressure. `reserved` counts new tickets beyond the old cutoff.
- `FORGESCALE_SPATIAL_PROBES` requires parallel structures. Look ahead up to
  two coordinates within each Moogs terrain-check row. Sample Valhelsia
  flatness corners concurrently and overlap spawner-room column sampling
  with height checks. Only detached terrain queries go to structure workers;
  placement rules, RNG and writes remain on the original thread. Check
  `gridHits`, `cornerBatches`, `spawnerColumns`, `fallback` and `failed`.
- `directLoads` counts eligible statuses already satisfied when ChunkMap
  schedules them, before the generation dispatcher. `readyLoads` counts
  pass-through loads found after dependencies resolve; `parallelLoads`
  counts those accepted by workers. Do not force an already-ready load
  through another queue to increase the parallel count.

Compare five-minute flights over matching fresh snapshots. Check collision
waits, generated FULL/s, queue tails and saved structure integrity after reload.

**Test W: same-dimension region scheduling (ForgeScale 2.13.0).** Check
`ForgeScale ... parallelRegions=true`. `FORGESCALE_PARALLEL_REGIONS=false`
restores the Test V serialized lane without disabling other optimizations.
Biome, noise, surface, carver and feature tasks may overlap only when their
full Minecraft `WorldGenRegion` dependency bounds do not intersect. The lock
uses the complete `ChunkStatus` range, conservatively covering neighboring
chunks callbacks may read as well as write. Stage callbacks with unknown
footprints, including structure starts and spawning, remain exclusive. The
per-level cap is four active callbacks. Every exclusive callback waits for
active region work and blocks spatial jobs submitted behind it.

This protects writes/read visibility made through vanilla's bounded
`WorldGenRegion` APIs. It cannot guard arbitrary mod code that reaches around
the region into shared `ServerLevel` or static state. Treat it as an
experimental opt-in for the isolated test world. Compare structure placement,
carved terrain, feature placement, reload/save integrity, FULL throughput and
same-level concurrent peak against Test V before considering broader rollout.
`spatial`, `exclusive`, `conflictWaits` and `concurrentPeak` report scheduler
admissions; they are not proof of a worldgen speedup.

**Test X: bounded region backfill (ForgeScale 2.14.0).** On an isolated
test world, set `FORGESCALE_REGION_BACKFILL=true` and confirm
`regionBackfill=true` in the startup log. While an exclusive callback waits
for active region work to finish, up to three later ready callbacks with
non-overlapping footprints can fill spare slots. Once the lane drains, work
behind that barrier cannot pass it. Region bounds and exclusive execution
are unchanged. Set the flag to `false` for the Test W scheduling policy.

**Test Y: concurrent chunk pipeline (ForgeScale 2.15.0).** Compose enables
`FORGESCALE_CONCURRENT_PIPELINE=true` by default for the isolated test world
(requires `FORGESCALE_PARALLEL_REGIONS=true`); confirm `concurrentPipeline=true` in
the startup log. Each stage callback owns the chunks it writes, so separate
chunks in one dimension generate at the same time. Every routed stage except
`features` writes only its own chunk. The neighbor data it reads was finished
by an earlier status that Minecraft requires first. `features` writes its
3x3 square and keeps a read margin of 2. Structure starts run in parallel.
Set `FORGESCALE_PARALLEL_STARTS=false` to run them one at a time beside other
stages. Spawn stays one at a time because mod spawn events run there. Unknown
or modded statuses remain exclusive. `FORGESCALE_GENERATION_PARALLELISM`
(default 6 in Compose) caps admitted callbacks per dimension.
`executingPeak` and `avgExecuting` report callbacks actually running;
`avgExecuting` is callback time divided by the report window. Minecraft and
mod terrain code still compute every chunk; only scheduling and ownership
changed. Set the flag to `false` to restore the Test W/X policy.

Dimensions with a custom chunk generator run one generation step at a time, as
vanilla does. Only dimensions using the vanilla noise or flat generator generate
concurrently. The startup log names each dimension's choice:
`ForgeScale generation in <dimension> concurrent=<true|false> generator=<class>`.

Verify that a seed still produces the same world before rollout. Use three
fresh copies of the same fixed-seed world. Pregenerate the same Chunky area
with no players: once serial, once again serial and once with the pipeline.
Then run:

```bash
python3 tools/forgescale/compare_worlds.py serial-1/region serial-2/region
python3 tools/forgescale/compare_worlds.py serial-1/region pipeline/region --block-tolerance <serial baseline>
```

Structure starts, references and biomes must match exactly; references are
compared as position sets because Minecraft saves them in hash order.
Serial vanilla can already vary where features overlap at chunk borders, so
the block tolerance is the fraction measured between the two serial copies.
A vanilla-only run of this check (seed 8675309, radius 768) matched every
structure and biome. Block variation was 0.156-0.158% between serial copies
and 0.165-0.168% against the pipeline. Repeat it with the full modpack
before rollout.

The full-modpack check did not pass (Forge 47.4.32, 278 mods, seed 8675309,
radius 768, 9409 FULL chunks per copy). Two pipeline-off copies differed in
four structure starts and 0.5775% of blocks. Two copies with the same pipeline
settings differed in nine structure starts and 0.6432% of blocks. Biomes
matched in all copies. The differing start data was in Alex's Caves underground
cabins and Better Mineshafts overgrown mineshafts; disabling parallel structure
starts did not remove the variation. Since the serial baseline itself varies,
the pipeline-vs-serial difference is not a clean attribution, but the repeated
pipeline copies confirm that the full modpack is not deterministic yet. Keep
the pipeline experimental and do not roll it out until these mod interactions
are understood.

**Predictive prefetch:** set `FORGESCALE_PREFETCH=true` with the
scheduler enabled. Verify `ForgeScale predictive chunk tickets enabled` at startup.
Every five ticks a worker can project horizontal movement from detached
positions. Gliding gets a longer lookahead. The server rechecks the player,
dimension, border and chunk availability before requesting up to two new
non-forced FULL tickets per plan. The base six-ticket limit (see Test P for
elastic limits) holds each lease for
up to 80 ticks each. Minecraft may generate additional neighboring chunks to
service a ticket; the limit is not a cap on total loaded chunks or disk use.
Long-range admissions pause when tick time is tight. `ForgeScale prefetch 1200 ticks`
reports requests, active tickets, throttled batches, first observed readiness
(`ready`), summed ticks to readiness (`readyTicksTotal`) and expirations
without observed readiness (`expiredUnready`). `rayHits` and `rayMisses`
count available and unavailable lookups for active tickets by the two
loaded-only checks. A hit does not establish that prefetch caused the load.

The default uses vanilla saving. On a separate copy of the world and volume,
set `FORGESCALE_PARALLEL_SAVE=true` in the Compose environment and recreate the
container to test overlapping main-thread NBT serialization with one compression
and file-write worker. Only one 64 KiB batch can be outstanding. The caller waits
for completion before vanilla replaces the file; failures propagate to Forge.
This does not change chunk saving, network transport or entity ticking. Compare
several autosaves with the same workload in both modes, then restart and check
world data before rollout. Unset the variable and recreate to revert.

Rebuild with `python3 tools/forgescale/build.py` using the same `MC_LIBRARIES`
as the compatibility mods. Run `FORGESCALE_BENCHMARK=1 python3 -m unittest
tests.test_forgescale` for worker CPU vs wall time, chunk prediction and ticket
checks, a synthetic NBT comparison and round-trip checks.
`FORGESCALE_JAVA` optionally selects the Java 17 runtime for the test.

The November 3 hardware check of `node004` reported an Intel Core i7-4790
(4 cores/8 threads) and about 23 GiB usable RAM, rather than the expected
OptiPlex 3090 configuration. The 16 GiB container limit leaves roughly
7 GiB for the host, with 4 GiB inside the container for non-heap allocations.
GC thread counts remain JVM-managed rather than hardcoded to a CPU model.
The November 27 check found the four DIMMs (2×8 GiB + 2×4 GiB DDR3-1600) in
symmetric dual-channel (12 GiB per channel) and no thermal throttling. The host
runs a persistent `cpu-performance.service` (performance CPU governor) and
`vm.swappiness=10` (`/etc/sysctl.d/90-minecraft-swappiness.conf`) to cut
clock ramp-up latency and keep the heap out of swap.
This is a tuning trial, not a guarantee of improved tick times. Compare the same
two-player base and exploration workloads against the previous configuration.
Monitor post-GC heap, GC pauses, tick times, and container memory for at least
24 hours. If memory pressure, GC churn, or lag worsens, roll back or test a
14 GiB heap while preserving host headroom.

Apply the change with your normal Jenkins deployment or
`docker compose up -d --no-build --wait --wait-timeout 900` for an existing local
image. This recreates the container without deleting the world volume.

The pipeline checks out the repository, validates prerequisites, builds a local
image tagged with the Jenkins build number, and deploys it using
`docker compose up -d`. It waits up to 15 minutes for server health and prints
logs if deployment fails. No registry or registry credentials are needed.
Environment variables from Jenkins override `.env` values.

This Compose project is a single production server. Do not deploy separate
Jenkins jobs or branches to the same Docker host with this project name.
Deployments restart the server when its image changes; schedule them when players
can disconnect. Failed deployments are reported but are not automatically rolled
back. Old images are retained; manage disk usage on the production host.

## Client configuration

[`client-config/config/`](./client-config/config/) mirrors the server's
bundled common configs. Each player
should close Minecraft, back up their instance `config` folder, copy the
contents of `client-config/config/` into it (overwrite), remove
`alexsmobs-1.22.9.jar` and `weather2-1.20.1-2.8.3.jar` from their `mods` folder,
then restart.

See the [client import instructions](./client-config/README.md). Extract the
client config ZIP into the instance directory, merging `config/`, `kubejs/`,
`mods/`, and `resourcepacks/`; it includes Quark Oddities and the Butcher texture
refresh, not a complete launcher-importable modpack.
Do not delete other configs or mods. `kubejs/assets/` contains missing English
tooltip, enchantment-description, and block-name text; KubeJS loads it
automatically, so these text fixes need no resource pack enabled. The separate
Butcher texture refresh must be enabled in **Options > Resource Packs**.
`kubejs/client_scripts/item_stat_tooltips.js` adds generated gray stat lines to
every item, read from the item's own data:
- breakable items (tools, weapons, armor, shields, bows, …): durability (hidden in
  F3+H advanced mode, where vanilla already shows it), armor and toughness,
  mining level and speed, enchantability, and repair material;
- all other items: fuel value (items smelted), block hardness, blast
  resistance, and light level, and stack size, so every item shows at least one
  line. Food hunger/saturation is left to AppleSkin. Enchanted books also show Enchantment Descriptions text.

It was checked against all 11,935 registered items on node004: every item
receives at least one line, with no errors.
To reproduce the ZIP from the repository:

```sh
(cd client-config && zip -r ../minecraft-client-config.zip README.md config kubejs mods resourcepacks -x '*/.DS_Store')
```

## Persistent data and operations

The named Docker volume **`minecraft-forge-data`** stores the world, server
properties, Forge installation, and mod configuration independently of the
Jenkins workspace and container image.

```sh
# Gracefully stop the server without deleting its data.
docker compose stop

# Remove the container/network but keep the world.
docker compose down

# Inspect status and recent logs.
docker compose ps
docker compose logs --tail 200 minecraft
```

**Do not run `docker compose down -v` unless you intend to delete the world.**
Back up the named volume while the server is stopped for a consistent backup.
Do not prune volumes that contain server data.

### Bundled loot compatibility datapack

The server-only [`loot-compat` datapack](./server-config/new-world/datapacks/loot-compat/)
fixes Dungeon's Delight 1.3.1 spawner drops with Farmer's Delight 1.3.4.
Both normal and rotten spawner modifiers require `lootTable`, not the older
`table` field. The pack preserves the original conditions and loot table:
8-12 Stained Scrap, with the original Fortune bonus.

The Dockerfile copies the pack to `/config/new-world/datapacks/`, which is synced
to `/data/new-world/datapacks/` at startup. Because that sync never deletes files,
the image entrypoint [`prune-datapacks.sh`](./server-config/prune-datapacks.sh)
first removes every repo-owned datapack from `/data`, so files deleted in git also
leave the server. For a live deployment, copy the pack
into that world directory and run `reload` from the server console to discover it.
If it is not enabled automatically, run `datapack enable "file/loot-compat" last`.
No restart is needed. Keep the pack enabled and edit the repository copy rather
than the volume copy. Clients do not need the pack.
Validate with `python3 -m unittest discover -s tests -p 'test_loot_compat.py'`.

### Butchering Alex's Mobs

Adult bison, moose, kangaroos, gazelles and tusklins drop only their carcass
(plus any saddle or shoes they wore; tamed kangaroos are unchanged); meat, hide
and horns come from butchering. Right-click
a Butcher's Delight meat hook, or the top of a solid block, with the carcass, then
cut it with any knife: four cuts per stage. A hung carcass gives more than one cut
on the ground. Cuts are each animal's own (from this pack's KubeJS items, Alex's
Delight or Alex's Mobs) and carry the Forge meat tags, so existing recipes accept them.

#### Roasting

Put a Butcher's Delight roaster on a lit campfire and right-click it with a
carcass: cow, pig, sheep, goat, llama, hoglin, rabbit, chicken, strider, bison,
moose, kangaroo, gazelle or tusklin. It roasts for ten seconds, then is carved
with any knife, four cuts to a stage, into that animal's cooked cuts. An uncooked
roast comes back with the roaster when broken; a cooked one is lost. Placed
roasters become this pack's `kubejs:roast_spit`, which drops the roaster again.
The animals, yields and shapes are in
[`tools/butcher-alex-compat/roast.py`](./tools/butcher-alex-compat/roast.py).

#### Egg crates

Nine eggs, brown eggs or blue eggs craft into a crate, and a crate crafts back.

These are KubeJS items and blocks, so the server **and both clients** need the
mirrored `butcher_alex_compat.js` scripts, clients also need
`client-config/kubejs/assets/`, and all need a restart. The yields are the
`ANIMALS` table in [`tools/butcher-alex-compat/build.py`](./tools/butcher-alex-compat/build.py);
edit it, run the script, then
`python3 -m unittest tests.test_butcher_alex_compat`. Every animal has its own
carcass shape and cutting stages, in `tools/butcher-alex-compat/shapes.py`; hides
come from the Krea images in `tools/butcher-alex-compat/art/`. The meat,
fat and bone tiles and the cut and dish icons are 16x16 pixel art drawn in
`shapes.py` and `icons.py`.

Each animal has its own cuts (bison ribs and hump, moose haunch, gazelle loin,
leg and rack, tusklin chop, ham and ribs, kangaroo tail), which cook in a
furnace, smoker or campfire, and one signature dish: Bison Hump Roast, Kangaroo
Tail Soup and Glazed Tusklin Ham in a cooking pot; Moose Hunter's Pie and Spiced
Gazelle Skewer by crafting. They are listed in
`tools/butcher-alex-compat/foods.py`.
Cuts are Tier 1 and dishes Tier 2-4; after changing that file also rebuild
`tools/hydration-compat`, `tools/skillet-compat` (cookbook tabs) and
`tools/dog-food`, then give both players the two rebuilt JARs.

### Butcher's Delight texture refresh and recipe compatibility

The client [resource pack](./client-config/resourcepacks/butchers-delight-refresh/)
contains **258 original pixel-art textures** for Butcher's Delight 2.1.0 and
Butcher's Delight Foods 1.0.3: meat cuts, cleaver, hooks, hides, carcasses,
partial carcasses, roasting equipment and drying frames. Icons are 16x16;
model-bound textures retain their original UV dimensions (for example 64x32)
to preserve existing block models. No mod artwork or models are redistributed.
It also corrects Foods' mislabeled llama loin and raw sheep loin/rack names.

Copy the resource-pack folder to the client's `resourcepacks/` directory, or
install the client config overlay above. Enable **Butcher's Delight Refresh**
in **Options > Resource Packs**, above packs that override the same textures.
Use F3+T after updating an enabled pack. This does not change item IDs, food
stats, models, animations, or butchering mechanics. A server datapack cannot
deliver textures; every player needs the resource pack. Automatic server
resource-pack download is not configured: that needs a publicly hosted ZIP URL.

The separate server-only
[`butchers-delight-compat` datapack](./server-config/new-world/datapacks/butchers-delight-compat/)
adds compatibility without replacing existing recipes:

- Foods already supplies all six Forge raw/cooked beef, pork and mutton tags,
  including goat/llama as mutton. Those existing memberships are preserved;
  Delight recipes that accept these tags already accept the matching cuts.
- Bridges `forge:meat_uncooked` into `forge:raw_meat` and adds the cooked species
  and `forge:meat_cooked` to `forge:cooked_meat`. All additions use `replace: false`.
- Adds all ten Dungeons Delight cleavers to the Forge and Farmer's Delight
  knife tags. The old Butcher cleaver is retired; the inventory/carcass add-on
  transfers its native butchering mechanics and migrates saved old cleavers.
- Adds **15 cooked cutting recipes**: cooked beef cuts become beef patties,
  pork cuts become cooked bacon, and sheep/goat/llama cuts become cooked mutton
  chops. Yields equal the original raw cut's meat yield times Farmer's Delight's
  two slices per vanilla meat item, with the same bone count/chance.
  For example, cooked pork loin gives 6 cooked bacon and a 50% chance of a bone.
  Existing raw cutting, smelting, smoking and campfire recipes remain unchanged.
  Raw cuts can already be cut into vanilla meat, then sliced into Delight items.

This supports installed Delight recipes through shared tags and Farmer's
Delight ingredients; recipes with hard-coded special meats (for example hoglin
or End-specific dishes) are intentionally not broadened to unrelated animals.
Requires the installed Butcher's Delight, Foods, and Farmer's Delight mods.
The resource pack and datapack can be used independently.

The existing Dockerfile automatically includes the datapack. For an existing
world, also copy it to that world's `datapacks/butchers-delight-compat/` directory
(the default deployment uses `/data/new-world/datapacks/`), run `reload` and check
`datapack list enabled`. If necessary, run
`datapack enable "file/butchers-delight-compat" last`. Check server reload logs
for recipe/tag errors and JEI for the new cooked cutting recipes.
Clients do not need the datapack; singleplayer users can copy it into
`saves/<world>/datapacks/`.

Rebuild the repository pack files with
`python3 tools/build_butchers_packs.py` (requires Pillow). The builder reads
asset names, dimensions, model UVs and original recipe metadata from the
installed JARs, but draws all artwork from scratch. To write a contact sheet,
add `--preview /path/to/preview.png`.
Validate with `python3 -m unittest discover -s tests -p 'test_butchers_packs.py'`
(also requires Pillow). Static tests cover every texture path, UV dimensions,
raw/cooked and partial-stage differences, additive tag cycles, all 15 exact
recipe yields and installed ingredient/output models. An in-game check is
still needed to judge the rendered appearance and confirm server reload.

### Bundled modpack fixes datapack and KubeJS script

The server-only [`modpack-fixes` datapack](./server-config/new-world/datapacks/modpack-fixes/)
is deployed and enabled the same way as `loot-compat`:

- **Bone meal from bones:** Legionary replaces `minecraft:bone_meal` with a
  forgotten-bone recipe. `serverfixes:bone_meal_from_bone` restores
  1 bone → 3 bone meal; Legionary's recipe still works.
- **Hoe straw harvesting:** adds `#minecraft:hoes` to Farmer's Delight's
  `straw_harvesters` item tag, preserving knives while allowing hoes to trigger
  the existing straw drops from grass, wheat, rice and sandy shrubs.
- **Quark seed pouch vegetables:** adds `#forge:vegetables` to the pouch's
  holdable items, allowing harvested vegetables and crops alongside its existing
  seed support.
- **Mutant More crash:** Mutant More's wandering-trader mixin searches for
  `#mutantmore:on_suspicious_entrance_maps` and builds a map using a
  client-only decoration type, crashing the server. The tag is replaced with an
  empty list, so the search finds nothing and the map is never created.
- **Sons of Sins slicing stays sickle-only:** the earlier extension that let
  knives and cleavers roll Sons of Sins organ drops was reverted.
  `forge/loot_modifiers/global_loot_modifiers.json` is kept with an empty entry
  list so the old modifier is unregistered even where its deleted files remain in
  the server's world datapack.
- **Graveyard corrupted illagers:** the corrupted evoker, vindicator, and pillager
  keep Graveyard's corruption drop and also roll the vanilla illager table
  (Dungeons & Taverns' versions for pillager/vindicator). The evoker also rolls
  Illager Invasion's Sorcerer loot and the vindicator its Basher loot. The
  evoker therefore always drops a Totem of Undying, like a vanilla evoker.
- **Alex's Mobs / vanilla spawn balance:** 91 `forge:add_spawns` biome
  modifiers under `serverfixes:spawn_balance/<namespace>/<biome>` bring the
  passive pools (`creature`, `water_creature`, `water_ambient`, `ambient`) of
  overworld biomes to roughly 50/50 Alex's Mobs vs vanilla spawn weight (every
  adjusted pool lands within 40-60%). Backported Animal Variants counts as
  vanilla; other mods' mobs are not counted. Together with the lowered weights in
  `amc.json` (see config overrides), they work as follows:
  - Where one side dominates, its weight is matched by extra copies of the other
    side's existing mobs.
  - Where a side is missing, mobs are borrowed from a similar biome. For example,
    windswept hills/stony peaks gain bald eagles and gelada monkeys, rivers gain
    plains livestock, and beaches/shores gain cod.
  - End biomes have no vanilla animals, so vanilla placeholders (cow, pig,
    chicken, bat) are added. They cannot spawn on end stone, which roughly halves
    Alex's Mobs End spawns.
  - Hostile pools (Alex's Mobs is about 4%) and the Nether and other dimensions
    are untouched. So are ocean `creature` pools, Devil's Hole pupfish (limited
    to rare chunks), the deep dark, lush-cave pools, and river squid.
  - Each biome is referenced through an optional (`required: false`) biome tag,
    so removing a biome mod does not break the pack.
  - Mob caps are per category, so the total number of mobs is unchanged.
  - Biome modifiers load only at startup, so this part needs a **server
    restart** rather than `reload`; it then applies to existing chunks too.
- **Skinning with cleavers:** Butcher's Delight skins hooked carcasses only
  with items in `#forge:tools/knives`. The datapack adds Dungeons Delight
  cleavers (including the fiery and Twilight Forest cleavers) to that tag as
  optional entries. All ten work on hooked carcasses and cutting boards;
  the inventory/carcass add-on also transfers the native animal/hoglin melee
  procedures and NBT-preserving, damageable crafting remainders. The retired
  Butcher cleaver is removed from recipes, JEI and knife tags. Saved old items
  become Dungeons Delight iron cleavers when loaded, retaining their NBT.
- **My Nether's Delight only:** Nether's Delight is not installed; My Nether's
  Delight provides the hoglin and strider foods. Butcher's Delight replaces the
  strider loot table with an empty one, so the datapack restores the vanilla
  table (string) and My Nether's Delight's loot modifiers add strider slices,
  hoglin loin and hide. My Nether's Delight ships one cutting recipe for
  Nether's Delight hoglin loin; the datapack overrides it with a
  `forge:mod_loaded` condition so it is skipped instead of logging a parse
  error.
- **Cold Sweat hides and fur:** finishing hoglin butchering (dead hoglin block
  with a knife/cleaver, or the final hooked stage) also drops **1**
  `cold_sweat:hoglin_hide`, once per carcass, alongside the normal hoglin skin.
  Finishing goat-hide shearing on the leather rack also drops **1**
  `cold_sweat:goat_fur` alongside the leather and string. Both are patched
  into Butcher's Delight procedures by the inventory/carcass add-on, which
  now requires Cold Sweat 2.4.5; partly processed carcasses and other hides are
  unchanged.

[`server-config/kubejs/startup_scripts/htn_extra_totems.js`](./server-config/kubejs/startup_scripts/htn_extra_totems.js)
is copied to `/config/kubejs/` and synced into `/data/kubejs/`. It applies
Hardcore Totem Nerf's post-totem penalties to totems that bypass its vanilla
hook: the seven More Totems totems, Fangs & Claws' Totem of Frost, and
Unusual End's (Linked) Void Totem. HTN's pre-use cooldown still blocks More
Totems, but cannot block Totem of Frost or the Void Totem. Startup scripts load
only at boot, so restart the server after changing it. Clients do not need it.

[`festive_delight_fixes.js`](./server-config/kubejs/server_scripts/festive_delight_fixes.js)
fixes cinnamon harvesting. Right-clicking a ripe cinnamon bush with the main
hand drops one cinnamon stick, resets the bush and plays the berry-pick sound.
Festive Delight's own handler did not drop cinnamon on the server. The click is
cancelled so that handler cannot drop a second stick. Both scripts apply after
`/reload` or a restart.

Validate with `python3 -m unittest discover -s tests -p 'test_modpack_fixes.py'`
and `-p 'test_nether_compat.py'`.

### Supplementaries lunch basket food compatibility

The bundled [`lunch-basket-compat` add-on](./tools/lunch-basket-compat/) and
[`food registry script`](./server-config/kubejs/server_scripts/lunch_basket_foods.js)
allow every registered edible item, including hidden items, in lunch baskets.
Foods added by future mods are picked up automatically on tag reload. Whole
cakes, pies, Farmer's Delight feasts and their subclasses, the pack's custom
Oceanic/Ender's/My Nether's Delight cakes and pies, Supplementaries pancakes,
and Display Delight plated foods are also accepted. Optional food/cake/feast/pie
tags cover additional integrations. BBQ Sauce (`kubejs:bbq_sauce`) can also be
packed, though it is not edible by itself. A new mod's non-edible placeable meal may
need its block class or food tag added to this integration.

This patches Supplementaries' shared insertion predicate, so inventory clicks,
placed baskets and automation agree. Container nesting restrictions remain;
non-food items retain Supplementaries' existing rules. Foods keep their nutrition,
effects, serving sizes and bowl/bottle returns. Whole cakes and feasts are
**storage-compatible**, not directly edible from the basket: take them out and
place/serve them normally.

Install `mods/lunch-basket-compat-1.20.1-1.0.0.jar` on **both server and clients**
(included in the client overlay), then restart both. Tags synchronize from the
server; the client's copy of the registry script also supports singleplayer.
On server startup the script tests every food-tag item against the actual basket
predicate, logs the validated count, and reports an error listing any rejected
items (or an empty food tag). Check this validation message after deployment.
The add-on targets the installed Supplementaries **1.20-3.1.44** and Forge 1.20.1;
review the patch before upgrading Supplementaries. Rebuild both identical JARs
and synchronize the singleplayer script with
`python3 tools/lunch-basket-compat/build.py`. No Java compilation is needed.

Validate with `python3 -m unittest discover -s tests -p 'test_lunch_basket_compat.py'`.
The registry-script fixture requires Node.js. To also execute the installed
Supplementaries predicate before and after the patch, set `JAVA` to a JDK's
`java` executable and `LUNCH_BASKET_TEST_CLASSPATH` to a colon-separated list of
Nashorn Core and ASM (`asm`, `asm-tree`, `asm-commons`, `asm-util`) JARs.

### Cravings food coverage, meal rewards and matching-food chimes

The bundled [`cravings-compat` add-on](./tools/cravings-compat/) and
[`registry script`](./server-config/kubejs/server_scripts/craving_foods.js)
extend the existing Cravings 1.2.1 rules instead of replacing its rewards.
Every eligible registered edible item, supported placeable food, and non-potion
drink receives at least one native craving category and exactly one duration
tier. Uncooked dishes and inedible crafting ingredients are excluded. Raw meat
and fish (every Butcher's Delight / Butcher's Delight Foods carcass cut, Forge
raw-meat tags, and edible meat/fish items) satisfy only the native **Raw**
craving (10 base XP, scaled to 5 as T1; 0.5 saturation; 30 s nausea) and never
a meal category; rotten
food, eggs, oils, dough, flour, pasta, sauces and crusts are never raw. The Raw
list is built by the registry script (the toml lists stay empty) and startup
fails if it is empty or overlaps a meal category. All eight non-food consumables
(soap, the SCP syringes/pills and the Dungeons Delight logo item) are excluded.
Sweet, savory and drink classifications are audited rather than blindly
preserving incorrect configured/native memberships. Cravings 1.2.1 has no
separate Drink or Savory category: beverages are assigned by contents, and
savory meals use Meaty/Hearty and other appropriate native categories. Food
reward tiers come from the food catalog and reviewed tier list; the registry
script logs unknown runtime foods and conservatively treats them as T1 until
the catalog is rebuilt.

- Supplementaries candy satisfies **Sweet**.
- Supplementaries pancakes satisfy **Hearty** and count as a big meal when
  eaten from a placed stack. They are not edible from the hand.
- **T1** foods receive **0.5x** the configured base buff duration and XP:
  normally **2.5 minutes**. All raw meats/fish count as T1 for Raw XP; Raw's
  nausea remains at its configured 30 seconds.
- **T2** foods receive **1x / 5 minutes**. Normal and Long drinks are T1;
  Strong drinks are T2.
- **T3** foods receive **2x / 10 minutes** and double the base XP.
- **T4** foods receive **3x / 15 minutes**, triple the base XP, and level II
  Speed, Haste, Strength, Resistance or Health Boost effects. Night Vision and
  Water Breathing have no stronger level, so their duration alone scales.
- Tier multipliers apply to the base duration and XP reward of all seven
  beneficial cravings and to Raw XP (halves truncate as whole XP). Saturation,
  streak bonuses (`Bonus XP`, bonus duration and bonus level), craving
  frequency, consequences, achievements and container returns are preserved.
  Streak bonuses remain additive, after scaling the base. Fishy's advancement
  eligibility window scales with its base reward timer.

Eating placed vanilla cake, pancakes, Ender's Delight pies, My Nether's Delight
magma cake and Oceanic Delight sponge cake now emits the missing consumption
event. It fires only on the server after food is actually eaten, not when
placing food, adding toppings, cutting a slice or collecting a serving.
Farmer's Delight pies already emit that event and are not patched again.
Multi-serving dishes reward the portion actually consumed, not the entire
displayed dish.

The client's [`feedback script`](./client-config/kubejs/client_scripts/craving_feedback.js)
plays the same amethyst resonance as a new craving when hovering a matching
food or switching to one in either hand. A shared **2-second cooldown** prevents
ringing while repeatedly hovering or holding the same item. Matching tooltips
show a green craving confirmation and the duration multiplier; Raw omits the
duration multiplier but displays its XP multiplier. T4 foods that grant a
levelable buff also show that it becomes level II.

Install `mods/cravings-compat-1.20.1-1.0.0.jar` and the updated lunch basket
overlay on **both server and clients**, including the server/client
scripts. Restart both; a reload alone cannot install bytecode hooks. For an existing server, stop and back up the world,
rebuild/redeploy the image, then import the updated client overlay. Check the
`Cravings: validated categories` startup message and review fallback warnings.
The existing world config stays in
`new-world/serverconfig/Cravings/cravings-foods.toml`; future edits there are
read by the registry script on tag reload.

Rebuild the identical server/client JARs and synchronize singleplayer scripts:

```sh
python3 tools/lunch-basket-compat/build.py
python3 tools/food-catalog/build.py
python3 tools/cravings-compat/build.py
python3 -m unittest discover -s tests -p 'test_cravings_compat.py'
```

The script fixtures require Node.js. For installed-mod bytecode execution, set
`CRAVINGS_TEST_CLASSPATH` to Nashorn Core and ASM (`asm`, `asm-tree`,
`asm-analysis`, `asm-commons`, `asm-util`) JARs and use a JDK. Tests verify all
patched installed-mod paths and exact 3000/6000/12000-tick durations; vanilla
cake uses a method-shape fixture. After deployment, also check in-game
consumption, rendered tooltips and audible feedback; automated fixtures do
not launch Minecraft. Review the hooks before upgrading Cravings or these
placeable-food mods.

### Cross-mod gameplay compatibility

The compatibility sources live under [`tools/`](./tools/). Their generated
add-ons are installed in [`mods/`](./mods/) and mirrored in
[`client-config/mods/`](./client-config/mods/). Import the matching client
overlay and **restart both server and clients**; coremods, item stack sizes,
and custom fluids cannot be installed with `/reload`. Existing root-level
`config/`, `kubejs/`, and `resourcepacks/` are not deployment sources.

#### Cutting, kettles, and Monster Pot cooking

[`cooking-compat`](./server-config/new-world/datapacks/cooking-compat/) adds
38 cutting-board recipes, including cobweb and wool recovery, cooked-meat
processing, dye extraction, and a shared recipe covering 58 saplings, and fixes six
tentacle recipes so Oceanic Delight and Miner's Delight ingredients are
interchangeable. Existing compatible cutting recipes remain.

Sixteen Ender's Delight foods previously made by ordinary crafting move to
17 Dungeons Delight Monster Pot recipes. Non-food crafting is preserved.
The Miner's Delight Copper Pot also gets a 3×2 input grid and aliases for
Monster Pot recipes that are not routed to kettles, leaving existing kettle
recipes unchanged. Its client GUI override is in
[`client-config/kubejs/assets/miners_delight/`](./client-config/kubejs/assets/miners_delight/),
and existing Copper Pot inventories are migrated when first loaded.
Sixteen tea/juice recipes move to Farmer's Respite kettles: nine crafting,
five Cooking Pot and two Monster Pot recipes. These include Christmas Tea,
Spider Bubble Tea, Taro Milk Tea and both Chorus Tea ingredient routes.
The overlay supplies 31 brewing stages and 17 pouring recipes and removes
26 competing non-kettle producers. Cider and soda are not classified as juice.
Ingredient costs, serving counts,
containers, and missing-mod conditions are preserved; staged kettle recipes
require their specified fluid amounts and do not multiply water.
If an explicit item is not registered, the runtime recipe guard warns and skips
that replacement instead of removing its original. The calamari datapack
override also checks that its optional output exists before Forge loads it.
The juice census also distinguishes eight decorative display items, Farmer's
Respite's already kettle-made juice, and a Backrooms item with no production
recipe. The [recipe audit](./tools/cooking-compat/manifest.json) records the
candidate lists and 684 installed cutting definitions across 673 paths.

The mirrored [`startup script`](./server-config/kubejs/startup_scripts/cooking_compat.js)
registers 31 custom fluids. Clients need the same script before connecting.
The [`tooltips`](./client-config/kubejs/client_scripts/cooking_compat_tooltips.js)
show custom drink effects. Use the recipe viewer for stations and ingredients.

#### Food, honey drinks and cooking rewards

The Phase 3 food rebalance is generated from
[`food-catalog`](./tools/food-catalog/) and applied by
`hydration-compat-1.20.1-1.0.0.jar`; install matching server/client JARs and
restart. Tier 1 foods become 2 hunger / 1.5 effective saturation, Tier 2
foods keep their current hunger clamped to 3–4 / 3 saturation, and Tier 3
foods become 8 / 8.5. Tier 4 foods keep current hunger and gain 4 effective
saturation. The vanilla cake block's individual bites use the Tier 1 target.
All configured Thirst drinks restore thirst without hunger or saturation.
Teas and matcha lattes also grant Farmer's Delight Comfort for **60 seconds**.
Dungeons Delight non-drink foods have an 80% chance to apply Hunger for 30
seconds, like rotten flesh.

Honey bottles are not configured as thirst drinks. They retain their hunger
restoration, provide **2 saturation**, and apply the harmful Thirst effect for
**45 seconds**, as does drinking bottled dirty water. Thirst increases thirst
exhaustion at the same rate as vanilla Hunger increases food exhaustion.
The beneficial **Thirst Nourishment** effect
suppresses thirst exhaustion without reducing hunger exhaustion.

Kettles can upgrade tea with `festive_delight:cinnamon_powder` and juice with
sugar into **38 distinct drink items**. Each variant keeps its base thirst
values, is visually marked, and grants Thirst Nourishment for **90 seconds**.
Teas retain their 60-second Comfort effect.

Smoke wood planks in a vanilla smoker using normal fuel. With an empty glass
bottle on your cursor, click the Unbottled Liquid Smoke in the output slot to
fill one bottle. The unbottled result cannot be taken by hand, extracted by
automation, or recovered by breaking the smoker. If you already have unbottled
smoke, combine it with an empty glass bottle in a crafting grid. Liquid Smoke, sugar,
Mekanism salt, and a honey bottle make three bottles of BBQ Sauce in the
Cooking Pot. The Liquid Smoke and honey bottle return their two empty glass
bottles; an empty bottle can also be used to collect sauce directly from the
pot. Four cooked pork ribs and BBQ Sauce make a placeable four-serving BBQ Ribs
Feast. Chicken Alfredo is cooked in the pot from Ad Astra cheese, Farmer's
Delight raw pasta, milk, chicken, and Mekanism salt; the milk bucket is returned
and the meal returns a bowl when eaten. The nut-butter bottle and salted rice
ball recipes now use Mekanism salt explicitly.
Eight more meals use the Cooking Pot unless noted (tiers in brackets).
Rack Roast [3] and Rib & Mushroom Pot [4] accept any cooked beef, pork or llama
ribs, goat rack or sheep rack. Rack Roast adds potato, carrot, onion and salt;
Rib & Mushroom Pot adds brown and red mushrooms, potato, onion and salt.
Lobster Mac and Cheese [3] uses cooked lobster tail, raw pasta, cheese, milk and
salt. Brisket Mac and Cheese [3] uses cooked beef, raw pasta, cheese, milk,
salt and BBQ Sauce. Butter Chicken [4] uses raw chicken, animal fat, two
onions, potato and salt. Mushroom-Stuffed Baked Potato [2] uses a baked potato,
brown and red mushrooms, cheese, onion and salt. In the skillet, Ham & Potato
Hash [3] uses either cooked or smoked ham with potato, egg, onion and salt, and
Alex's Mobs Shrimp Fried Rice [3] uses raw shrimp, cooked rice, egg, onion and
carrot; it has a new texture. Pot meals except the stuffed potato return a bowl.

Eligible Tier 1–4 food servings award **0.25 / 0.75 / 1.25 / 1.75 XP
points** at the skillet, Cooking Pot, Monster Pot and kettle, based on the
output food's tier rather than its regular/big-meal tag. Simple foods keep
their native point-XP rewards. Drinks have no food tier, so kettle drinks
retain their legacy **0.35 / 0.70 XP** per regular/big serving. Fractional XP
carries between servings. Ordinary searing on a placed skillet rewards the
last successful manual loader if that player is still online in the dimension;
a handheld skillet rewards its user. Four eligible servings award **1 / 3 / 5 / 7 points**
at Tiers 1–4; four regular or big kettle drinks award 1.4 / 2.8 points,
respectively. Fractional XP accumulates in persistent player data until a
whole point can be awarded, independent of player level. Fresh successful feast
placement still awards **0.70 points**;
creative, cancelled and failed placement awards none for existing feasts; the
BBQ Ribs Feast earns Tier 4 XP when its Cooking Pot output is collected instead.
Broken feast drops carry a spent marker to prevent ordinary break/re-place XP farming.
Pot/Monster Pot/kettle awards consume production credits created only by
successful cooking/brewing; prefilled meals or re-pouring prepared drinks do
not create XP.

Sneak-right-click a placed skillet to open its 3×3 recipe grid. The slot in
the pictured pan stays empty until a heated cook finishes. The 3×3 skillet
accumulates fractional XP in the block and drops whole XP points on completion.
Taking the meal (including shift-click) returns leftovers, such as empty buckets, to
the collecting player's inventory. If the inventory is full, the excess drops
at the player. Ordinary right-click searing is unchanged.
After recipes load, eligible meals that need a 3×3 grid move to the skillet.
Meals that also fit the 2×2 inventory grid can use either method. Drinks,
storage unpacking and non-crafting stations keep their recipes.
Build the skillet before building the client EMI integration; the EMI compiler
uses the local skillet JAR.

##### Delights & Thirst rollout

1. Back up the world and stop the server. Rebuild and deploy the image with the
   matching skillet and hydration JARs, updated cooking datapack, Thirst config,
   and KubeJS scripts. Keep the replacement `skillet_recipes.js`: older copies
   removed crafting recipes before the skillet could inspect them.
2. With Minecraft closed, apply the [client overlay](./client-config/README.md#delights--thirst-update)
   and restart clients. The EMI and container-label JARs are client-only.
3. After the server is healthy, check for recipe or registry errors in the startup
   log. In-game, confirm that bread uses the heated Skillet rather than the
   crafting table, the Skillet category opens in EMI, a tea with cinnamon grants
   Thirst Nourishment, and the smoker, BBQ Ribs Feast and Chicken Alfredo work.
   Also verify that the two thirst effects show the new icons.

Copper tools, weapons and armor (Vanilla Backport sword/pickaxe/axe/shovel/
hoe/spear, armor, horse and nautilus armor, Delightful's copper knife and
Create's copper diving helmet/boots) recycle into **one copper nugget** with **0.1 XP** in furnaces (200 ticks) and blast
furnaces (100 ticks). Variants using standard smelting/blasting recipes inherit
these recipes, including damaged or enchanted equipment. Reload the world
datapacks after installation; the cooking runtime requires a restart on both sides.

Iron and golden **spears and nautilus armor** likewise recycle into one iron or
gold nugget with 0.1 XP, in furnaces (200 ticks) and blast furnaces (100 ticks).
Wooden, stone, diamond and netherite versions cannot be smelted, as in vanilla.

`modpack-fixes` also adds furnace (200 ticks) and blast furnace (100 ticks) recipes:

| Input | Output | XP |
|---|---|---|
| Anvil | 1 iron block | 6.3 |
| Chipped anvil | 6 iron ingots | 4.2 |
| Damaged anvil | 3 iron ingots | 2.1 |
| Raw iron block | 1 iron block | 6.3 |
| Raw gold block | 1 gold block | 9.0 |

Farmer's Delight rice integrates with Doggy Talents rice recipes, food bowls
and feeding. Available Abnormals Delight chocolate/banana cake slices have
fallback recipes using Farmer's Delight cake slices with cocoa/Alex's Mobs
bananas. **Existing-items-only was selected:** full chocolate/banana cakes
still require absent Neapolitan, and Cherry Cream Soda does not exist in
Abnormals Delight 5.0.1 for Forge 1.20.1 (it is a 6.x/1.21.1 feature).
No missing dependency mods, alternative full cakes or soda items were added.

#### Farmer's Delight: Contracts & Feasts

`farmerscontracts-1.0.3` (required on **both sides**) adds village contract
boards. [`contracts-compat`](./tools/contracts-compat/) (both sides; the same
data is also generated into the `contracts-compat` world datapack) makes the
Delight addons eligible and tunes rewards against cooking XP:

- `build.py` adds **286** prepared addon foods/drinks to the mod's own contract
  tags plus new `contracts_compat:drinks` (Tavern) and `contracts_compat:desserts`
  (Bakery) pools; feast drink/dessert requests use those lists. Raw items,
  ingredients, crops, condiments and cups are excluded using the Cravings
  rules. Farmer's Delight's own `meals`/`drinks` tags are untouched, and every
  entry is optional. Rerun `python3 tools/contracts-compat/build.py` after mod
  updates.
- A coremod teaches contract pricing kettle brewing/pouring and Monster Pot
  recipes, and reprices from the live recipe list after `/reload`, so KubeJS
  removals/replacements and the kettle migration are respected.
- Rewards continue to favour emeralds over XP: contract XP remains
  **0.25 points per worth** (was 1.0, minimum 3)
  and currency `unit_worth` is **0.9** (about 11% more emeralds). Example: 12
  beef stews pay 17 emeralds + 17 XP points instead of 15 + 69.
- Harder food pays more. Each contract's emeralds and XP are multiplied by the
  tier of the food it asks for: x1.25, x2, x3 and x4 for tiers 1-4, averaged by
  each line's worth. Tier 2 orders add Bottles o' Enchanting, tier 3 orders add
  1-4 diamonds and tier 4 orders 2-8. Contracts already on a board keep their
  old pay until it refreshes.
- Feast delivery ignores NBT, so fresh and spent feasts are both accepted and
  consumed; there is no cook→deliver XP loop.
- The board village-injection lookup is fixed for production servers. The
  upstream one-board-per-village limit cannot apply on production, so expect
  a board in roughly 15–20% of villages; duplicates are rare.
- Bountiful no longer requests food (see Bounties below), so the two boards
  do not overlap.

#### Storage and enchanting overhaul

Install `pack-overhaul-compat-1.20.1-1.0.0.jar` on **both sides** with the
mirrored startup/server scripts and configs, then restart Minecraft and the
server. Build it with `python3 tools/pack-overhaul-compat/build.py`; validate
with `python3 -m unittest tests.test_pack_overhaul_compat`.

- Nine `sons_of_sins:ether_ashes` compact into a placeable **Ether Ash Sack**;
  unpacking returns exactly nine ashes. It uses Quark's existing gunpowder-sack
  model; it is a bulk storage block, not a portable inventory.
- Supplementaries' portable Sacks use their native bundle-style inventory
  right-click insertion/extraction. The compatibility hook enables only the
  two Sack handlers, preserving nesting protection, capacity and encumbrance.
  Quark's globally disabled Expanded Item Interactions stays disabled.
- Create item vaults and fluid tanks no longer load their controller's chunk
  on the server thread. If the chunk is unavailable, the funnel's or pipe's
  normal retry handles it once the chunk loads, avoiding the watchdog hang in
  [Creators-of-Create/Create#10888](https://github.com/Creators-of-Create/Create/issues/10888).
- Cages automatically accept small hitboxes across mods and all baby mobs;
  taming is no longer required. `allow_all_mobs` stays false, so adult large
  mobs remain restricted.
- Missing Delight drink mappings are generated as Moonlight soft fluids from
  the registered items. Goblets can pour/drink the original beverages with
  their food properties, effects and containers. Native definitions remain
  unchanged; new definitions preserve purity and potion tags. Startup validates
  that every registered Delight drink has a nonempty food/fluid mapping.
- Enchanting tables, including Easy Magic, sample eligible enchantments with
  equal weight instead of vanilla's 10:5:2:1 rarity bias. Modded treasure and
  nondiscoverable enchantments are included on suitable gear or permitted books.
  The level-30 option can offer level I of a modded enchantment whose minimum
  cost is otherwise unreachable; modded entries do not disappear just because
  their narrow maximum-cost window was exceeded. Native level limits, item
  applicability and incompatibilities remain. Vanilla treasure restrictions
  remain, and loot, fishing and trading selection are untouched.
  Easy Magic shows **all** offered enchantments and retains a reroll cost of
  one lapis plus five XP points. Rerolls draw fresh offers, but randomness can
  still produce repeats; no enchantment is guaranteed on a particular roll.
- Client stability: the same jar makes vanilla's sound engine tick a snapshot
  of its ticking-sound list. A sound added mid-loop (seen in the Bumblezone)
  previously crashed the client with a `ConcurrentModificationException` in
  `SoundEngine.tickNonPaused`; it now starts ticking on the next tick.

#### Growth Detector and seasonal bonemeal

[`jade-season-compat`](./tools/jade-season-compat/) (the jar keeps its old name)
no longer adds anything to Jade tooltips. Instead, **right-clicking any crop,
sapling, or other plantable with Ecliptic Seasons' Growth Detector** sends a
chat report:

- plant type: sapling (and whether it can grow into a tree right now, plus 2×2
  and clearance hints) or a regular crop/plant
- current season and whether the plant is **in season**, with the seasons it
  grows in
- growth chance under current conditions, including a too-dark warning below
  light 9
- **bonemeal success %** if used now
- current humidity, whether it is humid, and the plant's preferred humidity

Hovering with the detector still shows Ecliptic's own in-world panel.

Bonemeal follows the plant's season. A plant is in season when its current
solar-term growth chance in that biome's climate zone exceeds Ecliptic's 0.4
"liked" threshold, or when a season core greenhouse covers it. **In season,
bonemeal always passes the season gate**; **out of season it passes 25%**, and a
failed attempt still consumes the bonemeal (`BoneMealConsumeOnFailure`).
Successful attempts skip Ecliptic's follow-up season roll, so a bonemealed
sapling is not re-checked when it tries to grow into a tree. Plants with their
own odds apply them after the gate: saplings 45%, mushrooms and fungi 40%.
Creative players and plants without Ecliptic rules use vanilla bonemeal.

The installed Ecliptic Seasons crop rules remain authoritative. Plants without
native rules are identified by the registry audit rather than assigned invented
season preferences. Serene Seasons remains disabled.

The realistic trees come from **Dynamic Trees**. It remains installed:
removing its registry entries can damage saved trees even without declared mod
dependents. A backed-up world clone must establish safety before removal.
Its bundled definitions include 88 block IDs: branches, roots, foliage,
saplings, rooty soils, and four supporting blocks. For example, an existing
tree can contain `dynamictrees:oak_branch`, `dynamictrees:oak_leaves`, and
`dynamictrees:rooty_dirt`, not just vanilla logs, leaves, and dirt.
This is an installed-definition census, not evidence that all 88 IDs occur
in the current world; automatic conversion to vanilla blocks is not established.

#### Prepared drinks and safe water

[`hydration-compat`](./tools/hydration-compat/) marks prepared drink outputs
with Thirst's `Purity:3`, preserving other NBT, potion effects, output counts,
and returned containers. Brewing changes only drink slots, not fuel or
ingredients. Successful heated kettle processing purifies the tank without
changing its amount.
The add-on requires the installed Thirst version reported by Forge as
`1.20.1-1.4.0`. After updating it, replace the hydration add-on on both server
and clients before restarting. The KubeJS startup hook keeps temporary brewing
state in its synchronous event callbacks; it does not load Java utility classes
outside KubeJS's class allowlist.
The installed vendor audit covers 150 declarative recipe outputs for 70 of
the 140 configured drink IDs across 10 serializers, including conditional
recipes that may not be active. No unsupported output shapes remain in that
catalog. The remaining 70 IDs have no vendor-declared production result;
generated kettle variants are covered by the cooking compatibility datapack.
This count does not imply 140 verified active recipes. Runtime logs report
changed, already-pure, and unsupported outputs. Already-pure outputs remain untouched.

[`water-compat`](./server-config/new-world/datapacks/water-compat/) adds pot
and kettle purification. A heated Farmer's Respite kettle holding water and no
ingredient items boils it to Purity 3 after 10 seconds (200 ticks). Farmer's
Respite only brews when an ingredient slot holds an item, so
`water_compat:kettle_water` alone never ran; the hydration add-on's
`KettleBoil` hook does the boiling, and the recipe remains as the boil step shown
in EMI. Glass bottles fill from the kettle (250 mB each) and carry the tank's
purity, so boiled water pours out purified and unboiled water at the default
purity. Potions cannot be poured into the kettle, which previously would
have turned them into water. Farmer's Delight skillets (placed and handheld)
ignore Thirst's campfire purification recipes, so bottles, bowls and buckets of
water cannot be cooked on them; campfires still purify. Pot purification
requires a serving glass bottle;
named or effect-bearing potion inputs are excluded to avoid losing their data.
For reverse pouring into an empty kettle, hydration compatibility deterministically
prefers the smallest matching serving. Purchased melon juice therefore uses the
native 250 mB fluid instead of an alternate recipe's 1000 mB private fluid.
Existing nonempty tanks keep their fluid-specific recipes; brewing yields are
unchanged. Thirst only applies purity to registered water containers, so juices,
teas and other drinks poured from kettles, kegs or spouts, or made in cooking
pots or Create, carry no Purity tag (nor the empty tag Thirst used to leave).
They stack with bought or crafted copies; older kettle drinks stack again after
one pour through a kettle. A kettle brewing recipe whose base fluid reads as
0 mB is skipped (and logged once by id) instead of crashing the server tick
with a divide by zero. Install matching hydration JARs on server/client and restart both.
Doggy Talents food bowls and dog baths no longer fill glass bottles, whether you
click the block (the dog bath hands out water bottles itself) or the water
inside a waterlogged bowl or bath.

SCP cooler dispensing/refilling is **not implemented**: the installed coolers
are ordinary blocks without persistent inventory. A coordinate-only reservoir
would not safely survive moving/replacing blocks or support finite refills.
Their existing behavior remains unchanged.

#### Exposure, Species and the paintings/disc backport

These replace Old Glass Photograph and are required on **both server and clients**:

| Mod | Version |
|---|---|
| [Exposure](https://modrinth.com/mod/exposure) (film camera) | 1.9.24 |
| [Species](https://modrinth.com/mod/species) (new mobs) | 4.1 |
| [Paintings N' Discs Backport](https://www.curseforge.com/minecraft/mc-mods/paintings-n-discs-backport) | 1.3.1 |

The backport's Dennis painting and Tears and Relic discs duplicate ones that
Vanilla Backport or vanilla already provide.

#### Bottling potions from a jar in the inventory

With an empty glass bottle on the cursor, right-click a Supplementaries Jar or
Tinted Jar holding potions to take one bottle out; holding the jar and
right-clicking a bottle stack works too. To fill a jar, left-click it with a
potion on the cursor: it takes the potion if the jar is empty or already holds
that exact potion (same effect, strength, duration and bottle kind) and has
room, and hands the empty bottle back. Otherwise the items just swap as usual.
Placing the jar is not needed. This is
in `pack-overhaul-compat`, so both server and clients need the updated JAR.

#### Zombie head drop

A zombie killed by a player holding a sword with Looting has a 1% chance to drop
a zombie head, at any Looting level (`modpack-fixes` datapack).

#### Zombification potion

In a brewing stand, brew water bottles with **nether wart**, then add a
**zombie head** to the awkward potions for **Potion of Zombification (1:00)**.
Gunpowder makes splash potions; dragon's breath turns those into lingering
potions. All three bottles glint and use a green potion color.

Zombification is one harmful status effect with a zombie-face icon, combining
**Hunger V** exhaustion and **Slowness I** movement reduction without separate
Hunger/Slowness icons. After **10 seconds of continuous exposure**, villagers
become zombie villagers, piglins/piglin brutes become zombified piglins, and
hoglins become zoglins, in any dimension and difficulty. Pigs, players, and
other mobs do not transform. Villager profession, trades, gossip, and experience
are preserved for curing. Removing the effect resets the conversion timer;
refreshing it does not.

Vanilla throwable duration rules apply: splash duration depends on distance
(up to one minute), and lingering clouds apply 15 seconds per exposure.
Build with `python3 tools/pack-overhaul-compat/build.py`. Install the mirrored
compatibility JAR on **the server and every client**, then restart both.

#### EMI/JEI recipe viewer

[`emi-jei-compat`](./tools/emi-jei-compat/) (client only, in
`client-config/mods`) adds the Skillet recipe category and patches EMI 1.1.24's
JEI bridge, which predates the installed JEI 15.74:

- Skillet recipes show their 3×3 ingredients, returned containers, and output.
  Hover over the progress arrow for the cook time. The skillet is also listed
  as the workstation.
- The client compatibility coremod skips EMI Delight's duplicated Farmer's
  Delight cooking, cutting, and decomposition tabs; Farmer's Delight's native
  EMI categories and recipes remain available. This also works without JEI.
- Upgraded tea and juice tooltips show the Thirst Nourishment duration in
  inventory and EMI. Their recipe pages show the ingredients.
- Hovering an empty Farmer's Respite kettle tank no longer shows "Error
  rendering tooltip"; EMI treats the tank's null ingredient as empty.
- Recipe pages with JEI recipe transfer, such as Brewing while the kettle is
  open, no longer show "Error Rendering"; `JemiRecipeSlot` gains JEI's
  `getAllIngredientsList()`.
- Every modded item (11,448 of them, vanilla excluded) has an EMI info page
  that says what it is, what it does and how to get it. Look-alike variants
  (colours, wood types, stairs and slabs, tiers) share one page, 3,068 in all.
  The text lives in [`tools/emi-info/descriptions`](./tools/emi-info/), one JSON
  list of `{"items", "text"}` per mod. `python3 tools/emi-info/build.py` copies it
  into the add-on's `emi_info` assets, and `ItemInfoPlugin` registers the pages.
  After adding a mod, describe its new items and rebuild both. The test fails
  while any modded item lacks a page.
- Chef specials: foods are in `kubejs/*/chef_specials.js`, drinks are brewed in
  the kettle from `tools/cooking-compat/chef_drinks.json`. Hot drinks can be
  Spiced (cinnamon powder), cold ones Sweetened (sugar), and either made Strong
  with honey. Rebuild with `python3 tools/cooking-compat/build.py`.
- The Ultimate Cookbook lists every food and drink that has a recipe, from any
  mod, except those tagged `skillet_compat:cookbook/excluded`.
- The Ultimate Cookbook has a Dog Food tab listing every food in
  `serverfixes:dog_food`. Its tooltip shows the dog hunger the food restores and
  the good effects a dog can get from it.

JEI cannot simply be downgraded: the method arrived in 15.35, and Polymorph
requires JEI 15.57 or newer. EMI still lacks JEI's newer `IPlaceable.setPosition`
and `IRecipeLayoutBuilder.createFocusLink`; a recipe page that calls them can
still fail. Remove the bridge workarounds once EMI implements the newer JEI API.

#### Container screen labels

[`container-label-compat`](./tools/container-label-compat/) is client-only.
It hides container titles and inventory headings on vanilla and installed
modded screens, including cooking containers, Create and Mekanism machines.
It changes label components at their drawing sites, not the underlying screen
title or inventory name. Tooltips, buttons, recipe names, machine status and
slot positions remain unchanged. Text baked into a texture is not affected.
Install `client-config/mods/container-label-compat-1.20.1-1.0.0.jar` and restart
Minecraft; the server does not need the patch or a restart.

Rebuild after adding or updating GUI mods with
`python3 tools/container-label-compat/build.py`. The build discovers container
subclasses and their title drawing methods from the bundled Forge client and
mod JARs. Validate against those actual classes with
`python3 -m unittest tests.test_container_labels_compat`.

#### Food and drink catalog

[`food-catalog`](./tools/food-catalog/) records the live edible, drinkable and
placeable-food registry, current nutrition and saturation, configured thirst
values, and declared recipes from mod JARs and server datapacks. Recipe entries
include their station, ingredient count, conditions and source. Nutrition is
`null` when an item has no direct food properties, as with placeable meal
blocks; the served food item is listed separately when registered.
The complete human-readable list is [catalog.md](./tools/food-catalog/catalog.md);
`catalog.json` is the detailed machine-readable manifest.

The active Tier 1–4 assignments are based on recipe complexity and the reviewed
named exceptions. Copper carrots, golden apples (including enchanted), raw and
cooked Butcher's Delight meats, and cake slices are Tier 1; rock candy is Tier 2,
pies are Tier 3 and whole cakes are Tier 4. The catalog records current and
target hunger/saturation values and XP per cook; items without direct food
properties use their serving item's or block's food values. Rebuild from its
checked-in registry snapshot with `python3 tools/food-catalog/build.py`; the
hydration and skillet builders package the data used at runtime. Validate with
`python3 -m unittest tests.test_food_catalog tests.test_skillet_compat`.
Refresh the live snapshot with `export_registry.js`, then pass the captured
KubeJS log to the build command using `--registry-log <path>`.

#### Planters and fungus colonies

[`planter-compat`](./tools/planter-compat/) (also needed on clients) lets any
seed, crop, sapling, flower, bush, mushroom or fungus be placed on and survive on
Supplementaries planters. This covers vanilla and modded plants, including
Ender's Delight, Farmer's Respite, My Nether's Delight, KubeJS crops and bamboo,
and it overrides each plant's own soil and light survival checks. Normal growth
rules, such as crop light and Ecliptic Seasons, still apply. Crimson and warped
fungi on Farmer's Delight rich soil or on a planter turn into My Nether's Delight
fungus colonies, which then grow over time. On rich soil, as with mushroom
colonies, that needs light below 13; on planters it works at any light level.
Rebuild with `python3 tools/planter-compat/build.py`; test with
`python3 -m unittest tests.test_planter_compat`.

#### Stray light blocks

Invisible light patches in the world are `minecraft:light` blocks left by
Tschipcraft's Dynamic Lights when the server crashes or is force-stopped before
it removes them; they do not come from worldgen or End of Herobrine. To clear
them, stand near the area as an op and run
`/function serverfixes:clear_stray_lights`. It removes every light block within
15 blocks, so active dynamic lights blink off for one tick and any light blocks
placed on purpose are also removed. To remove the mod entirely, run
`/function dynamiclights:uninstall` before deleting its JAR.

#### Herobrine obsidian letters

End of Herobrine's Builder spells out "HEROBRINE" one glowing-obsidian letter at
a time. The pack-overhaul-compat coremod `herobrine_letters.js` lets only 1 in
10 Builders that would build a letter actually do so; the rest leave a sign
instead and the spelling does not advance. Lantern traps are unchanged, and
letters already in the world are not removed. Test with
`python3 -m unittest tests.test_pack_overhaul_compat`.

#### Bumblezone temperature

Bumblezone biomes use vanilla temperature 1.85, so Cold Sweat treated the
whole hive like a desert at noon: 115 °F, above its 100 °F damage threshold.
The Bumblezone is always noon, so it never cooled down. `modpack-fixes` sets
every biome in `#the_bumblezone:the_bumblezone` to a constant 80 °F, which is
warm but safe. The Nether heat is unchanged. Cold Sweat loads these files as
datapack registries, so changes need a server restart, not `/reload`.

#### Space dimension temperatures

Planets+ has no Cold Sweat data, so its planets used their biome temperatures:
Pluto was 77 °F and Vulcan up to 257 °F. Cold Sweat's own Ad Astra values are
literal: Venus about 940 °F and orbits about −430 °F. Both are lethal even in a
space suit, because a suit with oxygen only pulls the felt temperature 75% of the
way toward neutral (about 75 °F). `modpack-fixes` sets absolute day/night ranges
in `cold_sweat/world/dimension_temp/<mod>/` from each body's official Ad Astra
planet temperature:

| Official °C | World °F (night–day) | Dimensions |
| --- | --- | --- |
| orbit | −20 | every Ad Astra and Planets+ orbit, including `moon_orbit` |
| ≤ −150 | −25 to 10 | Atmas, Charon, Diater, Enceladus, Ganymede, Iapetus, Io, Pluto, Ringetic |
| ≤ −100 | −15 to 25 | Callisto, Eclipsa, Europa, Jada, Titan |
| ≤ −50 | 0 to 40 | Mars, Dread, Dytiona, Evedva, Reveda |
| < 0 | 15 to 50 | Glacio (breathable), Galia, Glacies |
| < 100 | 45 to 75 | Vonic |
| < 150 | 95 to 130 | Dune, Mixeus |
| < 300 | 110 to 155 | Flade, Molvon, Soulfer |
| < 500 | 130 to 165 | Venus, Fierer |
| ≥ 500 | 150 to 175 | Sorea, Vulcan |
| 167 | −20 to 170 | Mercury (airless day/night swing) |

Everything stays within −25 to 175 °F, which a suited player feels as 50–100 °F,
and the airless bodies are still deadly without a suit. Cold Sweat only gives
Mars a −10 °F offset on its biomes, so the wastelands and canyons ran about
35–80 °F (comfortable despite −65 °C) and the polar caps about −21 to 2 °F; it
now uses the same band as the other ≤ −50 °C bodies. Cold Sweat's Moon offset is
already in range and unchanged. These files also need a server restart.

#### Netherite space suit and jet suit heat immunity

A full netherite space suit with oxygen in the chestpiece blocks all heat
gain, so it works in the Nether as well as on Venus and Mercury. Cold Sweat
ships it with 20% heat dampening; `modpack-fixes` overrides the four files in
`cold_sweat/item/insulator/ad_astra/netherite_space_suit/` to 100%. Cold
dampening and the regular space suit are unchanged. Needs a server restart.

The full jet suit with oxygen gets the same: its four files in
`cold_sweat/item/insulator/ad_astra/jet_suit/` raise heat dampening from 12.5%
to 100%.

#### Backpack tabs on containers

On chests and other screens with your inventory under them, a column of buttons
on the left picks what the 9×3 rows show: **I** for your inventory, or 1–5 for
that backpack page (on a villager's trade screen the buttons run along the top
of those rows, clear of the trade list). A page has five rows, so scroll with the wheel or the arrow
buttons. Nothing is moved by looking; shift-click and dragging work on whatever
is shown. The hotbar never changes. With a Trash Upgrade
fitted, a trash slot sits right of the hotbar: drop a held stack on it to
destroy it when the screen closes, or click it empty-handed to take it back. Dark mode (Mindful Darkness) only darkens textures in the folders listed under
`paths` in `client-config/config/mindfuldarkness-client.toml`. A screen that
stays light needs its texture folder added there; draw our own screen art from
textures under `textures/gui` rather than with colour fills. `tools/backpack-tabs/build.py` builds the
`backpack-tabs` mod; the server and both clients need it. Rebuild it after
updating Better Inventory.

#### Hopper furnace queue

Better Inventory's furnace panel has a hopper slot. With a hopper in it, the
panel shows four queue slots (the first is the one smelting), and finished
items go to your inventory, then the backpack; if both are full they wait in
the output slot. Shift-click sends smeltable items to the queue. Fuel is still
loaded by hand. Without a hopper the furnace behaves as before, and removing it
returns anything still queued. `tools/hopper-furnace/build.py` builds the
`hopper-furnace` mod (a coremod plus Java hooks); server and both clients need
it. Rebuild after updating Better Inventory.

#### Cozy Home drawer storage

Cozy Home's eleven drawers hold ten stacks in two rows instead of five.
`drawer-compat` (`tools/drawer-compat/build.py`) is a coremod that widens the
block entity and menu, moves shift-click ranges and uses its own screen image,
`assets/drawer_compat/textures/gui/drawer_gui.png`. Items in existing drawers
stay in the top row. Server and both clients need the jar.

#### Water cooler and sinks

The SCP water cooler and every Cozy Home sink counter give drinking water of
Thirst's "Acceptable" quality. A glass bottle on the cooler fills it. A sink
holds three bottles, like a cauldron. Cozy Home's own tap only works with water
or a waterloggable block under the sink, and most woods have none, so the script
runs the tap everywhere else; no plumbing is needed. The bamboo sink has no
water model and fills unseen. To use one: take water with a bottle (one level) or a
bucket (only when full), or pour either back in. An empty hand still works the
tap. The script is `water_fixtures.js`.

#### Off-hand totems

Death, frost, freezing and illusion totems trigger from any of Better
Inventory's four off-hand slots. `offhand_totems.js` selects that slot for a
moment when a hit may set the totem off, then switches back. A totem already in
either hand is used first. Friends and Foes' freezing and illusion totems act
before a hit does its damage, so the `backpack_tabs` mod shows them the stored
slots directly instead.

Hardcore Totem Nerf's cooldown between totem uses is 5 minutes
([`hardcoretotemnerf.json`](./server-config/config/hardcoretotemnerf.json)).

#### Drink temperatures

Drinking a juice or nectar instantly cools your body temperature by 5 Cold
Sweat points. Teas, coffee, hot cocoa and hot chocolate, lattes, apple cider,
hot cream and bone broth warm it by 5. This covers the Strong, Long, Spiced and
Sweetened kettle drinks too. `tools/drink-temperatures/build.py` picks drinks
by name from the food catalog and the KubeJS drinks, then writes
`cold_sweat/item/food/cooling_drinks.json` and `warming_drinks.json` in
`modpack-fixes`. Rerun it after adding drinks. These files need a server restart.

#### Dynamic Lights performance

Each tick, Dynamic Lights normally runs its per-entity function for every
loaded entity, then drops the ones with no player within 55 blocks. On the
live server that was about 475 entities per tick, of which about 65 were in
range. `modpack-fixes` overrides `dynamiclights:internal/main`, so with the
default limited range (`$unlimited` = 0) only entities within 55 blocks of a
non-spectator player are visited. Ghasts are still visited everywhere, as
before. Light behavior and settings are unchanged. With `$unlimited` set to
1, the original full scan runs. `tests/test_modpack_fixes.py` pins the
override to the installed JAR, so a Dynamic Lights update that changes
`main` fails the test until the override is regenerated.

Dynamic Lights also caches per-entity scores (`ts.dl.*`), which vanilla only
clears when an entity dies, so entities that unload with their chunks leave
entries behind. On the live server they reached about 36,000, and every
autosave rewrote them. `kubejs/server_scripts/dynamic_lights_score_cleanup.js`
drops `ts.dl.*` entries of entities that are not loaded on startup and every
5 minutes; Dynamic Lights recreates them when the entity is next near a player.

#### Stellarity pixies and Dungeons and Taverns vexes

Stellarity replaces vexes in its Hallow End biome with up to 40 pixies, which it
counts by the `stellarity.pixie` tag. Dungeons and Taverns' tick function
weakens every new vex with `data merge ... {Tags:["vex"]}`, which replaces all of
a vex's tags, so pixies lost theirs and the Hallow spawned new ones without
limit. Stellarity also recounted every pixie once per Hallow vex, so each tick
cost vexes². On the live server about 9,200 vexes piled up in the End and one
tick took over 60 seconds, so the watchdog killed the server.
`modpack-fixes` overrides `nova_structures:mobs` to skip pixies and add the
`vex` tag instead of replacing tags, and overrides
`stellarity:mobs/pixie/check` to count pixies once per tick.
`tests/test_modpack_fixes.py` pins both overrides to the installed JARs.

#### Extra lunar events (Enhanced Celestials 2)

The `lunar-events-compat` world datapack, generated by
[`tools/lunar-events-compat/build.py`](./tools/lunar-events-compat/build.py), adds
twelve Overworld moons:

- **Peaceful:** no natural hostile spawns.
- **Horde:** only zombie types spawn, buffed with Strength, slowed with
  Slowness; regular zombies also get double health and extra armour. By share of
  mobs, 99.6% are regular variants, 0.36% are the mutant zombie, mutant husk and
  mutant frozen zombie (0.12% each) and 0.04% are the mutant jungle zombie. At 5:30am
  every zombie that arrived during the night (named ones excepted) bursts into
  flames and dies two seconds later, and no more horde zombies spawn.
- **Super Horde:** 5× monster cap plus hostiles from Fangs & Claws, Graveyard,
  Rotten Creatures, the illager mods, Quark and Mutant Monsters. Zombies get
  Strength II and Slowness. Mutants are 0.34% of the mobs in its list (Chaos
  uses the same list). Blood Moons add their three mutants at weight 1.
- **Skeleton Horde** and **Super Skeleton Horde:** only skeleton types spawn
  (skeleton, stray, wither skeleton, silver skeleton, Forgotten), with the Horde
  Moons' moon phases and Strength (II on the super moon) and Slowness. 0.4% are mutant
  skeletons; mutant wither skeletons never spawn. No dawn burn. These and the
  Creeper moon come less often than the zombie Horde Moons.
- **Creeper:** only creeper types spawn (creeper, sulfur creeper, skeleton
  creeper); 0.4% are mutant creepers.
- **Baby Horde:** most new mob spawns become babies.
- **Miner's:** Haste II, Night Vision and doubled ore drops.
- **Black:** blindness all night.
- **Ender:** endermen, endermites, rare shulkers and modded ender mobs. A
  minute before it sets, chat warns that its creatures are leaving; when the
  moon ends every mob it brought (including enderiophage offspring) vanishes,
  and ones in unloaded chunks vanish when their chunk loads. Spawn-egg,
  spawner and name-tagged mobs stay.
- **Spider:** spiders, cave spiders, silverfish and scorpions.
- **Chaos:** 4× monsters and 2× animals, using the Super Horde's mixed monster
  list, all spawning on the surface. Every mob near a fight picks the nearest
  mob (or, about a third of the time, a nearby player) and attacks it. Hit mobs
  strike back, and animals with no attack of their own get a basic melee. Tamed
  pets, villagers, player-built golems and name-tagged mobs are left out.

Harvest, Blue and their Super variants are also peaceful now. The
`lunar-events-compat` mod (`mods/lunar-events-compat-1.20.1-1.0.0.jar`, built by
the same script; clients without it can still join, and the client copy only
matters in singleplayer) adds what the datapack format can't: peaceful spawn blocking,
Horde health and armour, babies, Ender Moon cleanup and Chaos fighting.
It replaced a KubeJS script that errored on every spawn on the server, where
KubeJS cannot resolve vanilla method names such as `getGameTime()`. Delete
`/data/kubejs/server_scripts/lunar_events_compat.js` on the server if it is
still there. A moon comes every 2–3 nights: the overworld `dimension_settings`
override sets `min_days_between_all_events` 1 (EC2 needs a gap above it) and
`max_days_between_all_events` 3 (EC2 forces an event then). Each moon's own
`min_nights` still spaces out repeats. Peaceful and Miner's nights never block
sleep. Clients need the `client-config/kubejs/assets` language files
for moon names and messages.

Moons run on a fixed clock: they rise at **7pm** (tick 13000) and set at **7am**
(tick 1000 the next morning). Noon is tick 6000 and midnight tick 18000. Enhanced
Celestials 2 always ends a moon at day tick 23999 (6am), so the `moon_night_clock`
coremod in the same JAR shifts the clock `LunarForecast` reads by 1000 ticks, and
the generated datapack overrides the overworld `dimension_settings` with
`night_start_time` 12000. The override also sets `requires_clear_skies` to false.
Before, rain switched the moon off and clearing skies switched it back on, sending
a new rise message each time, so one night looked like several moons. Sunrise and
sunset still move with Ecliptic Seasons; only the moon window is fixed. Clients need
the JAR too, otherwise their moon sky and fades keep the old window. The EC2 debug
overlay still shows the real day time.

After deploying, restart the server and run `/ec lunarForecast recompute` so
already-scheduled years include the new moons. Test with
`/ec setLunarEvent lunar_events_compat:<id>` and
`python3 -m unittest tests.test_lunar_events_compat`.

#### Carcasses and backpack persistence

[`inventory-carcass-compat`](./tools/inventory-carcass-compat/) prevents
Butcher's Delight harvesting callbacks from dropping items during Carry On's
permission checks, while retaining the checks and normal pickup behavior.
All 87 carcass forms stack to **16**.

Carry On no longer allows picking up players. Its native entity-size and block-NBT
weight levels remain enabled; carrying above the normal level adds a small,
once-per-second hunger and thirst exhaustion cost scaled to that weight.

The pack-overhaul compatibility patch restores saved attributes and health on
Carry On's client-only render copies before any scripted render overrides.
Vanilla skips attribute loading on clients and can clamp a healthy dog's health
before its tame/level bonuses load, causing Visual Health to paint false wounds.
Real mob health, genuinely injured mobs, and Simple Blood effects are unchanged.
Both clients need the updated compatibility JAR for this visual fix.

Better Inventory slot changes now save through its native inventory handlers,
preventing old serialized pages from reappearing after items are removed.
Existing inventory data and the native 180-to-360-slot migration are retained;
no inventory-clearing workaround is used.

#### SCP Ultimate variable sync

[`scp-ultimate-compat`](./tools/scp-ultimate-compat/) fixes SCP-250's day/night
check. SCP Ultimate ran it at the end of every dimension tick, re-sending all of
its global variables to every player each time. With 83 dimensions that was
about 1,600 packets per second per player, and the shared flag flipped between
dimensions so SCP-250's sleep state followed whichever dimension ticked last.
The server now follows only the overworld's day/night and syncs when it changes;
client-side behavior is unchanged. Rebuild with
`python3 tools/scp-ultimate-compat/build.py`; the JAR is pinned to SCP Ultimate
1.2.2 and refuses to patch a changed procedure.

#### Mob loot and sickle blood

[`mob-loot-compat`](./tools/mob-loot-compat/) adds player-kill drops:

- Evil bats: 1–2 Miner's Delight bat wings.
- Skeletons: **1%** quiver chance, with no Looting increase; quivers contain
  3–8 vanilla arrows. Randomly generated quivers, including chest loot, are
  also restricted to vanilla arrows.
- Zombies: **5%** chance of one cabbage, tomato, onion, rice, cabbage seed,
  or tomato seed, equally weighted.
- Additional rare thematic drops, independent of Looting: zombies have a
  **2%** rotten-tripe roll, skeletons **2%** Sons of Sins ribs, spiders **1%**
  spider meat, and creepers **1%** creeperilla. Each adds at most one item;
  original mob loot and existing compatibility rolls remain intact.

The Sons of Sins death-weapon Ether Ash rolls are reduced to **5%** for
osseous/sinful weapons and **15%** for flesh weapons, with at most one ash.
Flesh is three times as likely; other ash sources and advancement/kill
eligibility are unchanged. Rebuild the loot and cleaver hooks with
`python3 tools/mob-loot-compat/build.py` and
`python3 tools/inventory-carcass-compat/build.py`, then install both mirrored
JARs and the cleaver script on clients and restart both sides.

Direct player kills with a Sons of Sins sickle can exchange one glass bottle
for the applicable blood type. Knives and cleavers get no Sons of Sins blood or
organ drops. Biological equivalents are used;
bloodless mobs, constructs, and undead are excluded unless Sons of Sins
already defines a blood type for them.

The [blood coverage audit](./tools/mob-loot-compat/blood_coverage.json) verifies
447 constructor bindings across 26 namespaces: 326 eligible and 121 excluded,
with zero unknown classifications in execution fixtures. It includes all 296
bindings from the original audit. Startup separately audits the actual Forge
entity registry and logs eligible, bloodless, missing, and failed mappings;
unclassified entities are excluded rather than assigned invented blood types.
Constructor-fixture coverage is not a live-world or live-registry census.
KubeJS's `entity.getType()` returns the entity id string, not the vanilla
`EntityType`, so the script looks the type up in the Forge registry before
checking tags or width. Before this was fixed, every sickle kill and every
startup audit entry failed with "Cannot find function is".

#### Bounties and backported animals

[`bounty-backport-compat`](./tools/bounty-backport-compat/) supplies 12 decrees,
27 additive pools plus 3 native-pool food-filter overrides, with 6,607 entries
covering 3,425 items across 72 namespaces.
Two verified goblin hunts include a Forge spawn-compatibility repair.
Existing bounty pools and villager offers are preserved, except that food
objectives are filtered out (see below).
The trade bridge avoids Rhino's string-key coercion against Forge's integer-keyed
villager trade map. Rebuild the generated add-on and mirrored scripts with
`PYTHONDONTWRITEBYTECODE=1 python3 tools/bounty-backport-compat/build.py`; this
requires a JDK compiler. Deploy the resulting server JAR and install the matching
client JAR, since the startup script loads the bridge from that add-on.

The [item coverage audit](./tools/bounty-backport-compat/coverage.json) accounts
for 14,261 candidates: 6,932 have recipe/loot evidence, of which 3,507 are
explicitly excluded and 3,425 are covered. Exclusions include block entities,
containers, processing stations, disabled content, vehicles, butchery stations,
and intermediate items. No evidence-proven candidate is left unaccounted for.
Recipe/loot evidence is not a guarantee of availability in every world:
conditional content, fluid/procedural acquisition, and world-spawn limits remain
documented, and runtime registry/station checks reject invalid candidates.
The add-on also patches Bountiful's registry-tag lookup to use the registry's
direct tag lookup instead of scanning every tag. On node004 that scan took about
1.2 seconds of each 1.0–1.4-second board refresh. The patch returns the same
tag contents, Minecraft refreshes them on datapack reload, and the patch logs a
warning and leaves Bountiful unchanged if the expected Bountiful methods change.
Its regression test runs against the Forge 1.20.1-47.4.28 SRG libraries from
`MC_LIBRARIES` (the Modrinth App library folder by default) and skips when they
are unavailable.
Three candidates missing from the installed server's item registry are recorded
in [`unregistered_items.json`](./tools/bounty-backport-compat/unregistered_items.json).
Recheck those exclusions against the running registry whenever the corresponding
mod JARs or registration-affecting configuration change; the generator refuses
to use the evidence if a JAR is missing or its hash changes.

Backported warm/cold eggs gain 15 recipe overrides and two pot recipes across
crafting and cooking stations, including copper pots. Nineteen animal tags
provide shared compatibility. Three farmer trades are appended rather than
replacing existing trades; backported animals are also included in the bounty
integration.

**Food bounties removed:** Farmer's Delight: Contracts & Feasts now owns food
deliveries, so the generator drops every food, drink, meal, feast and
contract-requested crop from bounty **objectives** (removed: butcher 71, farmer
171, fisherman 35, cleric 4, librarian 2, shared supplies 204). Food is found
by explicit lists, food tags, cooking/brewing/serving recipe outputs, dish
names, mod-declared edibility and contract-mod demand; evidence is recorded in
`coverage.json`. Raw/hatchable eggs, potions, spider eyes, rotten flesh,
seeds, sugar and mostly non-food produce (cactus, sugar cane, nether wart,
cocoa) stay. Food may still appear as a **reward**. Three filtered overrides
of Bountiful's own `butcher_objs`, `farmer_objs` and `fisherman_objs` sit at
Bountiful's paths (30 pool files in total; the world datapack wins on the
server). The build fails if any pool empties or a decree keeps fewer than three
non-food objectives. Re-run `build.py` after changing food mods.

#### December 26, 2026 gameplay fixes

- Spiced and Sweetened drinks hand back their glass bottle (`cooking-compat`).
- Kettle brews take 2-6 seconds (stage 2, base drink 4, long or spiced 5,
  strong 6). Skillet recipes take 3-8 seconds by food tier.
- The skillet grid screen dims the background and shows item tooltips.
- While carrying something, right-click still uses doors, trapdoors, fence
  gates, buttons, levers, bells and waystones; sneak to set the load down
  against one. Chests and other containers stay closed while carrying.
- Carry On can pick up another player's Doggy Talents dog
  (`carryOtherPlayersDogs` in `pack_overhaul_compat-common.toml`).
- Zombification has a description, and its tipped arrows last 3 minutes.
- Chameleons can shed every 10 minutes instead of every 30.
- Butchering striders and hoglins gives My Nether's Delight meat and hide.
- Hostile moons spawn roughly half as many monsters. Those that spawn have
  double health, +35% damage and more armour; 8% are glowing elites with much
  more health and damage. Mutants are about five times as likely.

#### Walkie talkie

[`walkie-talkie`](./tools/walkie-talkie/) (server and clients) adds a radio for
Simple Voice Chat. Craft it with iron ingots in the corners and bottom middle,
a lightning rod on top, redstone either side of and below a block of gold.
Right-click opens its menu: a power switch and one channel per dimension in the
pack, named after it. A channel is a shared frequency, so both of you pick the
same one, wherever you are. While it is switched on in either hand or any Better
Inventory off-hand slot, your voice goes over the radio to everyone carrying a
switched-on one on the same channel, in place of proximity chat. Switched off,
it neither sends nor receives.
A radio stored in a backpack or tool belt does not receive.

#### Validation and rollout

Run `PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s tests -v`.
Bytecode fixtures additionally require local Nashorn Core and ASM JARs:
set `CRAVINGS_TEST_CLASSPATH`, `LUNCH_BASKET_TEST_CLASSPATH`,
`HYDRATION_TEST_CLASSPATH`, `INVENTORY_CARCASS_TEST_CLASSPATH`,
`JADE_SEASONS_TEST_CLASSPATH`, `MOB_LOOT_TEST_CLASSPATH`,
`SCP_ULTIMATE_TEST_CLASSPATH`, and `LUNAR_EVENTS_TEST_CLASSPATH` to that classpath (Nashorn also needs ASM Commons).
To exercise the mob-loot handler with the installed Rhino engine, set
`MOB_LOOT_RHINO_TEST_CLASSPATH` to a classpath containing Gson 2.10.1 and
Commons Lang 3.12.0. Set `COOKING_RHINO_TEST_CLASSPATH` to the same classpath
to exercise the generated recipe registry guard with Rhino, and
`HYDRATION_RHINO_TEST_CLASSPATH` to run the bowl, crafting, and brewing hooks.
Rhino fixtures model KubeJS bean properties that shadow vanilla methods, so
scripts must use Forge or KubeJS accessors such as `event.getLevel()` and
`server.getOverworld()` instead of `player.level()` or `server.overworld()`.
Rhino also binds `const`/`let` inside loop bodies only once; use `var` there.
The cooking and bounty fixtures also exercise installed serializers.
Set `FORGE_UNIVERSAL_JAR` to the server's Forge universal JAR to verify the
item-exists condition used by the cooking datapack.
Set `FORGE_VERSION_TEST_CLASSPATH` to a classpath containing Maven Artifact
3.8.5 and Commons Lang 3.12.0 to check add-on dependency ranges using the
same libraries as Forge 47.4.28.

These checks cover packaged resources, installed APIs/bytecode, recipe shapes,
inventory persistence, and matching client/server overlays. They do not replace
a Forge server startup or multiplayer test. No live deployment is performed
as part of these changes.

Before deploying, back up the world and inventories, rebuild the image, install
the client overlay, and restart. Confirm all bundled datapacks are enabled in
the existing world. Check startup coverage/recipe logs and test carcass pickup,
backpack removal followed by reconnect, cooking/container returns, drink purity,
sickle blood, seasonal growth, egg cooking, villager offers, and bounty
generation/completion in game before calling the rollout complete.

### Bundled mod config overrides

Files in [`server-config/config/`](./server-config/config/) are copied into the
image at `/config/config/` and synced over `/data/config/` on **every start**.
They override edits made directly in the volume; change them in the repo and
redeploy. Other mod configs stay persistent in the volume.

| File | Change | Reason |
| --- | --- | --- |
| `vanillabackport-common.toml` | `has_zombie_horses = false` | Zombie Horse Spawn already adds natural zombie horses |
| `carryon-common.toml` | Player pickup disabled; native entity/tile weight levels enabled | Prevents carrying players and keeps the heavy-carry penalty aligned with Carry On |
| `quark-common.toml` | `Expanded Item Interactions = false` | Duplicates Puzzles Lib/Easy Shulker Boxes container item interactions |
| `quark-common.toml` | `Shulker Tooltips = false` | Duplicates Easy Shulker Boxes tooltips |
| `quark-common.toml` | `Horses Swim = false` | Duplicates Horses Can Swim |
| `quark-common.toml` | `Totem Of Holding = true` | Explicitly selected death-recovery totem; Backrooms random retention remains disabled |
| `quark-common.toml` | `Automatic Tool Restock = false`, `Inventory Sorting = false` | Selected inventory profile |
| `quark-common.toml` | `Quick Armor Swapping = true` | Sneak-right-click armor stands to exchange equipped armor |
| `quark-common.toml` | `Villagers Use Simple Harvest = false` | Leave villager farming to Smarter Farmers; player harvesting stays enabled |
| `thirst/item_settings.toml` | 140 explicit drink IDs and 176 food IDs | Add verified drinks, soups, cups, fruit, and moist foods from the installed pack |
| `thirst/common.toml`, `thirst/keyword.toml` | Preserve current balance; keyword matching off | Match client gameplay settings without matching decorative food-display items |
| `chunky/config.json` | `updateInterval = 60`, `continueOnRestart = true` | Pregeneration progress logs once a minute instead of every second; saved tasks resume after restarts |
| `amc.json` | 36 Alex's Mobs spawn weights lowered (e.g. gazelle 40→20, elephant 30→15, tiger 30→21, kangaroo 25→12); all other settings are the live server's values | AM animals outweighed vanilla animals in savanna, jungle, cherry grove, swamp, beach, and ocean pools; works with the `modpack-fixes` spawn-balance modifiers. The full file is synced, so make AM config edits here, not in the volume |

Quark common settings must match on clients; use the client package below.

The November 4 overrides were seeded from the running server's configs, not
regenerated defaults. Existing Quark overlap protections, zombie-horse
exclusion, and sand/snow tuning are preserved.

The subsequent Quark feature review selected **86 enabled / 78 disabled** across
all **164 feature toggles**. Both server and client copies contain the same
profile. Category-wide switches and internal settings are unchanged. Matrix
Enchanting is disabled by choice, not because its separate station conflicts
with Easy Magic. Quick Armor Swapping is enabled: it exchanges armor with an
armor stand and is distinct from Better Inventory's armor-pack swap.

Runtime validation checked all 164 modules. Two selected-true features remain
automatically suppressed by Quark's anti-overlap rules: Automatic Recipe Unlock
with NERB, and Map Washing with Supplementaries. Their `Ignore Anti Overlap`
options stay `false`; the 86/78 totals describe selected toggles, not 86 active
modules. The three Quark block IDs found in the pre-rollout terrain palettes
(`limestone`, `shale`, and `monster_box`) remain registered after the change.

Disabled world features are Chorus Vegetation, Glimmering Weald, New Stone
Types, and Spiral Spires. This changes future generation, not existing terrain.
Many building palettes and a few automation/mob features are also disabled;
consult `quark-common.toml` for the complete selected profile. Disabled content
can lose recipes/behavior even if its registry entries and existing blocks
remain. Back up saves before applying the profile.

Totem of Holding requires the separate **Quark Oddities 1.20.1** marker add-on.
The [Dockerfile](./Dockerfile) downloads its exact published Modrinth artifact
with SHA-256 verification; the client overlay includes the same JAR. All other
Oddities features remain disabled. The add-on itself contains no gameplay code;
it unlocks the implementations already in Quark. Its mandatory Quark dependency
is satisfied by the installed Quark 4.0-462.

Thirst now has **140 drinks and 176 foods**, with identical server and client
item settings. The November 4 expansion adds 44 drinks and 101 foods without
changing the previous entries. The November 7 pass adds 52 more IDs: milk
buckets, Cold Sweat's filled waterskin (`6/8`), Doggy Talents soy milk and sake,
Farmer's Respite strong hot cocoa, the remaining Mekanism Delight shakes, and
additional soups, curries, salads, fruit, and jellies across the Delight mods.
`miners_delight:water_cup` was removed because it is not drinkable. Every
configured ID was checked against node004's live item registry using
`clear @a <item> 0`, which does not remove items.

The November 26 audit dumped every edible or drink-animation item from node004's
live registry with a temporary KubeJS script and added the 13 remaining
water-bearing foods: Farmer's Delight ratatouille and Alex's Caves green soylent
(`4/5`); Ender's Delight twisted cereal (made with milk), Alex's Caves ice cream
bowls, My Nether's Delight hot cream cone, giant sweetberry, warped squash
wedge, and Dungeons Delight sculk apple/dogapple (`2/3`); and sculk catblueberry
and Farmer's Respite coffee berries (`1/2`). Every registered drink-animation
beverage was already configured. The remaining unconfigured drink-animation
items are splash/lingering potions, fish oil, mayo, eggs, SCP artifacts,
lumisene, essence, and Mekanism canteen/paste. The other edibles are dry foods.
Modded drinks only restored thirst after `hydration_hooks.js` began loading
`ThirstHelper` lazily: loading it in a startup script froze Thirst's drink
tables before items and configs existed.

Cold Sweat's own Thirst integration requires Thirst 3.x, so the waterskin is
configured manually; pouring it over yourself may also hydrate. Mekanism
Delight items registered only by Mekanism Generators, Evolved Mekanism, or
Mekanism Extras (none installed) are excluded.

Coverage includes suspicious stew, Bumblezone bee soup and royal jelly, hot
cocoa, all 23 SCP Ultimate drinks, Miner's Delight soups and cups (including
My Nether's Delight integration cups), My Nether's Delight soups and dried
ghast with milk, Unusual End, Biomes We've Gone fruit/juice/soups, Delightful,
Alex's Delight, Dungeons Delight, Ender's Delight,
Alex's Caves, and Abnormals Delight drinks.

New soups use hydration/quenching `4/5`; cups use half their bowl's values,
rounded up. Fruit uses `1/2` or `2/3`, melon slices `4/5`, juices/milkshakes
`8/13`, teas `10/14`, and water/cocoa/potions `6/8`. Water and milk cups use
`3/4`. Existing stronger teas and other previous values remain unchanged.
SCP drink effects, including harmful ones, are not removed by hydration support.
Dry baked goods, decorative food displays, and placeable fluid buckets are not
automatically included; keyword matching stays off.

Unusual End's brewed potions use `minecraft:potion`, already configured at
`6/8`; its separate `unusualend:warped_potion` is now explicit. Splash/lingering
potions are not drinks. Mekanism Delight's `dt_drink` and `fissile_fuel_drink`
are absent from the live registry: their registration requires the uninstalled
`mekanismgenerators` mod. Do not add these invalid IDs unless that dependency is
installed and their registration is verified again. Its available antimatter
and robit stews are included. Ender's Delight's unused `_wood` stew IDs are
also absent and excluded.

Restart the server after changing item settings: Thirst builds its hydration
lookup tables during startup, so a datapack reload is not sufficient. Players
should import the matching client config and restart for consistent tooltips
and singleplayer behavior. These checks verify configuration and registry IDs,
not an automated in-game consumption test.

`keepInventory` must remain `false` in the active world; it is a world gamerule,
not a property set by these files. Totem of Holding is now deliberately enabled
for death-drop recovery, with its existing PvP and collection rules unchanged.
This intentionally replaces the earlier loose-drop-only preference; it does not
keep a random subset of inventory on respawn. Backrooms' loot-retention feature is disabled
entirely, not merely set to a zero random percentage (tagged items could otherwise
still be retained). Test main inventory, armor, offhand, and Better Inventory
storage after respawning; modded storage is not covered by the gamerule alone.

**Backrooms deaths are exempt from item and XP loss.** The
[`pack-overhaul compatibility hooks`](./tools/pack-overhaul-compat/coremods/backrooms_death.js)
preserve main inventory, armor, offhand, Better Inventory storage, XP level,
total XP and progress within the current level for deaths in any
`faithfulbackrooms` dimension. The normal death screen remains; respawning uses the saved bed or
respawn anchor, with vanilla's Overworld spawn fallback when it is unavailable.
Quark's death-totem handling is skipped for these deaths, including updates to
the previous totem's recovery record. The world gamerule is not changed, and
deaths in other dimensions keep their existing penalties and recovery totems.

### Faithful Backrooms

[Faithful Backrooms](https://modrinth.com/mod/faithfulbackrooms) 0.3.1.01 replaced
Meulti's Backrooms. It needs MrCrayfish's Furniture Mod Refurbished and
Framework (both from CurseForge), Yuushya Townscape, eleven Macaw's building
mods and GeckoLib; the server and both clients need all of them. It handles
entering by suffocation itself. None of these mods' items are offered as bounty
objectives or rewards. Its sodas, cans and almond water restore thirst; its foods
are not in the food catalog, so they keep their own values.

Rebuild with `python3 tools/pack-overhaul-compat/build.py`, then validate with
`python3 -m unittest tests.test_pack_overhaul_compat`. Install the matching
pack-overhaul JAR and restart. Multiplayer needs the
server update; local client installation alone enables this in singleplayer.
In-game, test a Backrooms death with armor, offhand, extra inventory slots and
partial XP progress, then an ordinary Overworld death to confirm unchanged
penalties. Review these bytecode hooks before updating Backrooms, Better
Inventory, Quark or Minecraft.

Before a rollout, gracefully stop the server and back up the volume. Rebuild and
redeploy to include these files in the image. For a live config-only rollout,
copy the same overrides into both `/data/config/` and `/config/config/` in the
existing container, then start it again. The latter is the startup sync source;
the former is persistent volume data. A future image must also be rebuilt from
this repository so it carries the same overrides.

Validate TOML syntax, client/server parity, hydration entries, and intended
gameplay/particle limits with Python 3.11 or newer:

```sh
python3 -m unittest discover -s tests -v
```

### Weather2 removal and fresh worlds

Weather2 `2.8.3` was removed on November 4 after a local Spark profile showed
storm biome checks synchronously waiting for chunks, consuming roughly 48-70%
of server-thread wall time during lag windows. The previous workload caps did
not prevent these stalls. Its server and client config overlays were removed too.
Players should remove the Weather2 JAR from their clients. CoroUtil remains
required by What Are They Up To and Zombie Awareness. Storms of the Wild is a
separate mod and remains installed.

When regenerating a world, stop the server cleanly first and back up the entire
directory named by `level-name` in the active `/data/server.properties`, including
player data and all modded dimensions. Do not assume it is named `world`.
Move the old save out of that path before restarting; an empty `level-seed`
generates a random seed. This resets inventories, advancements, and world progress.
Keep the old save outside the active world directory so it can be restored.
Never delete the Docker data volume to reset a world.

After startup, verify the new seed, container health, and tick times. Target
20 TPS with mean tick time below 50 ms; an idle snapshot does not prove performance
under exploration or multiplayer load.

The game port **TCP 25565** and Simple Voice Chat port **UDP 24454** are published
on all host interfaces. RCON **TCP 25575**
is published only on `RCON_BIND_IP`. Online authentication remains enabled.
Allow both player-facing ports through your host firewall and configure router forwarding
if needed. RCON grants administrative control and is unencrypted: restrict it to
trusted LAN/VPN clients using Docker-aware firewall rules and never forward it
publicly through your router. A LAN bind alone is not a firewall rule.

After deployment, check memory limits and test authenticated RCON:

```sh
docker inspect "$(docker compose ps -q minecraft)" \
  --format 'Memory={{.HostConfig.Memory}} MemorySwap={{.HostConfig.MemorySwap}}'
docker compose exec -T minecraft rcon-cli list
docker stats --no-stream
```

`Memory` should be **17179869184** bytes (16 GiB), and `MemorySwap` should be
**19327352832** bytes (18 GiB). The RCON command
should return the player list without displaying the password. Also test from
your trusted remote RCON client at `192.168.1.208:25575` (or your configured IP)
to verify host network/firewall access.
