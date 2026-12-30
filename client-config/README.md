# Client config import

For the Minecraft 1.20.1 Forge pack used by this server.

1. Close Minecraft completely.
2. Back up your instance's `config/` directory.
3. Extract the client ZIP into the **instance directory**, merging its `config/`,
   `kubejs/`, `mods/`, and `resourcepacks/` folders with yours. Alternatively copy this directory's
   `config/` and `kubejs/` contents into the instance's matching folders and copy
   all JARs in `mods/` into the instance's `mods/` folder and the
   `resourcepacks/butchers-delight-refresh/` folder into its `resourcepacks/`.
   Overwrite
   matching files; do not delete other configs, and do not create `config/config/`.
4. Restart Minecraft. In **Options > Resource Packs**, enable **Butcher's Delight
   Refresh** above other packs that change Butcher textures, then connect to the server.

Remove `weather2-1.20.1-2.8.3.jar`, `dreamshift-0.2.2-hotfix-forge.jar`, and the outdated duplicate
`alexsmobs-1.22.9.jar` (keep Alex's Mobs 2.2.4) from the client `mods/` folder.
Dreamshift bundles Immersive Portals and crashes clients connected to this server.
Weather2 was removed from the server after profiling showed storm biome checks
blocking the server thread on chunk loads. Its config overlay is no longer included.
Keep CoroUtil: What Are They Up To and Zombie Awareness still require it.

This is a config overlay with Quark Oddities and the pack's compatibility add-ons, not a complete
launcher-importable modpack or a world download. It contains no server passwords,
player data, or server properties. Quark Oddities 1.20.1 is the official small
marker add-on that unlocks Oddities features already implemented in Quark.
It requires the pack's existing Quark and must be present on clients too.

Published download: https://modrinth.com/mod/quark-oddities/version/NrzERFzz

SHA-256: `230af45e645ebe36f621d0b4362afed6ad0faf940129f4363aaba8058f245576`

## Included settings

- Mindful Darkness (`config/mindfuldarkness-client.toml`): adds
  `animal_dictionary.title` to `font_color_blacklist`, so dark mode no longer
  brightens the text on the Alex's Mobs Animal Dictionary's light pages. To keep
  your own darkness settings, add only that entry, then restart Minecraft.
- Butcher's Delight Refresh (`resourcepacks/butchers-delight-refresh/`): original
  16x16 pixel-art meat, tool, hide, equipment and carcass icons for Butcher's
  Delight 2.1.0 and Foods 1.0.3. Carcass/block UV sheets retain their original
  dimensions, UVs and model geometry, with new pixel art rather than resized photographs.
  Hooked hoglins retain the original mod palette and hoof/cut details with
  Krea-designed darker muscle and fat layers; the final processing stage adds
  the Krea spine profile through a stage-specific texture reference.
  Raw/cooked cuts and partial carcasses are visually distinct. Also corrects the
  mislabeled llama loin and adds the missing "Raw" prefix to sheep loin/rack.
  This is visual only; the server's separate `butchers-delight-compat` datapack
  provides cooked cutting recipes and shared meat/tool tags.

- Quark: all 164 feature toggles reflect the selected profile: 86 enabled and
  78 disabled. Armor-stand Quick Armor Swapping and Totem of Holding are enabled;
  tool restock, sorting, Simple Harvest, Expanded Item Interactions, Horses Swim,
  and Improved Tooltips are disabled. Category switches and internal tuning
  remain unchanged, including disabled villager harvesting and Shulker Tooltips.
  Totem of Holding intentionally uses a recovery totem for eligible death drops,
  rather than ordinary loose drops; it does not restore Backrooms' random keeping.
  Existing items/blocks from disabled features may remain, but their recipes,
  generation, and feature behavior can be unavailable.
  Quark still suppresses Automatic Recipe Unlock when NERB is installed and Map
  Washing when Supplementaries is installed; their selected toggles remain True
  without overriding Quark's compatibility protection.
- Soul Spring Lamp (`config/punchy/punchy_config.json`): excludes
  `cold_sweat:soulspring_lamp` from Punchy's hand rendering, including the opposite
  hand while holding it, so Cold Sweat retains its own lamp model and arm pose.
  Other items still use Fluid & Foolish/Punchy. Merge the supplied `itemBlacklist`
  entry and `blacklistApplyDualHanded` entry into an existing Punchy config rather
  than replacing other animation preferences, then restart Minecraft.
  The earlier `amendments-client.toml` lantern setting affected vanilla lanterns,
  not this lamp; restore `lantern_item_holding = true` if you applied that workaround.
- Thirst Was Taken: 140 drinks and 163 foods, verified against the live item
  registry. Includes milk buckets, Cold Sweat's filled waterskin, Doggy Talents
  drinks, Farmer's Respite strong hot cocoa, and the remaining Delight soups,
  salads, fruit, and jellies. Includes suspicious stew, bee soup, royal jelly, hot cocoa, all 23
  SCP drinks, Miner's Delight soup cups, My Nether's Delight, Unusual End,
  Biomes We've Gone, Delightful, Alex's Delight/Caves, Dungeons Delight,
  Backrooms, Ender's Delight, and Abnormals Delight drinks. Existing values
  are retained; new soups use 4/5, cups half the bowl values rounded up,
  fruit 1/2 or 2/3, juices/milkshakes 8/13, teas 10/14, and water/cocoa/potions
  6/8. Water/milk cups use 3/4. Keyword matching remains off.
  Unusual End's brewed potions already use the vanilla potion entry; its
  Warped Potion is now explicit. Mekanism Delight drinks that require
  uninstalled Mekanism add-ons are excluded. Harmful drink effects are preserved.
  The hydration and cooking compatibility additions below change drink purity
  and juice preparation recipes.
- Tooltips (`kubejs/assets/`, loaded automatically by KubeJS): restores 33
  Farmer's Respite, Dungeons Delight, and My Nether's Delight item tooltips
  that use Farmer's Delight's old key format, adds Enchantment Descriptions text
  for 8 Fangs & Claws, Storms of the Wild, and End of Herobrine enchantments,
  and names 134 unnamed Dawn of Time blocks. Farmer's Delight Backstabbing's
  description is mapped to the key Enchantment Descriptions reads, so all
  enchantments in the pack now show a description.
- Item stat tooltips (`kubejs/client_scripts/item_stat_tooltips.js`): every
  item shows gray stat lines. Tools, weapons, armor, shields, and bows show
  durability, armor/toughness, mining level/speed, enchantability, and repair
  material; other items show food values, fuel value, block hardness, blast
  resistance and light level, and stack size.
- Cinnamon bushes (`kubejs/server_scripts/festive_delight_fixes.js`): applies
  the cinnamon-bush harvest fix in singleplayer. The datapack changes to
  skinning tools and loot are server-only.
- Nether's Delight is no longer part of the pack; remove
  `nethersdelight-1.20.1-4.0.jar` from the client `mods/` folder. My Nether's
  Delight stays.
- Alex's Mobs (`config/amc.json`): matches the server's lowered spawn weights
  for 36 dominant animals; only matters in singleplayer.
- Better Days (`config/betterdays-common.toml`): 60-minute day/night cycle
  (one third of vanilla speed). Clients must also install
  `betterdays-1.20.1-3.3.4.5-FORGE.jar` from
  https://modrinth.com/mod/betterdays so the sun moves smoothly.
- Phantoms: the pack-overhaul compatibility JAR counts insomnia in in-game time
  (phantoms after about three slowed days without rest). It also resets everyone
  in the dimension when a sleep fast-forward reaches morning. Multiplayer only
  needs it on the server. Install it locally for singleplayer.
- Locator Bar: the pack-overhaul JAR pushes VanillaBackport waypoint updates
  whenever a player moves, so other players' dots follow them at any distance.
  This is a server-side fix.
- Doggy Talents: the pack-overhaul JAR adds the dog inventory button to Better
  Inventory's screen (top-right, beside settings). This needs the JAR on the client.
- Dog food: dogs eat the dog-safe Delight foods in `serverfixes:dog_food`, which
  fill their hunger and saturation and apply good effects. Nourishment pauses
  their hunger. Other interactions remain available: right-click with an empty
  hand to sit or stand, and sneak-right-click to open the dog menu. Exit Pet Mode
  in its petting screen first if it is active. Multiplayer needs the JAR on both
  client and server, plus the `modpack-fixes` datapack on the server.
- Inventory effects: the survival inventory stacks active effects as icons in
  columns beside the panel instead of EMI's top boxes, so nothing overlaps the
  top-right tabs and EMI's item list moves aside. Hover a tile for name and time
  left. Client only.
- Cold Sweat drinks: juices cool you by 5 and teas, coffee, cocoa and other hot
  drinks warm you by 5 (`modpack-fixes` datapack, server only).
- Effect descriptions: `kubejs/assets/<mod>/lang/en_us.json` adds
  `effect.<mod>.<id>.description` text for the 101 effects that had none. EMIffect
  shows it in EMI's status effect info. Descriptions longer than 12 lines get a
  scroll bar in that panel (mouse wheel, or click the bar) instead of spilling
  out of it; `emi-jei-compat` provides this. Client only.
- Item info: every modded item has an EMI info page describing it, generated
  from `tools/emi-info/descriptions` into `emi-jei-compat`. Client only.
- Ultimate Cookbook Dog Food tab: lists the foods dogs can eat, with the dog
  hunger and effects each one gives.
- Backrooms: deaths keep all inventory, Better Inventory storage and exact XP,
  with the normal death screen followed by bed/anchor respawn. If the spawn is
  unavailable, use the normal Overworld spawn fallback. The pack-overhaul
  compatibility JAR prevents Backrooms teleporters from replacing your spawn
  and skips Quark death-totem handling for these deaths. Deaths outside the
  Backrooms remain unchanged; its random 30% partial-loot retention stays off.
  Restart Minecraft after installing the JAR and config. Multiplayer requires
  the corresponding server update; the client alone changes only singleplayer.
- Vanilla Backport: preserve disabled natural zombie horses to avoid duplicating
  Zombie Horse Spawn.

Common gameplay settings match `server-config/config/`;
Chunky's server admin config is not included.
The Supplementaries config is a partial profile for cages, sacks and goblets.
Merge those sections into an existing customized config to retain other
settings; overwriting the file lets Supplementaries regenerate other defaults.

Back up existing saves before changing configs used in singleplayer. Keep the
client mod list aligned with the server, including previously disabled mods.
This overlay adds Quark Oddities and the bundled compatibility add-ons; it does not
re-enable disabled JARs.

## Cross-mod gameplay compatibility

Install **all** add-ons from [`mods/`](./mods/), merge the supplied
[`kubejs/`](./kubejs/) and [`config/`](./config/) folders, and restart Minecraft.
Keep these files aligned with the server; `/reload` cannot install the new
hooks, custom juice fluids, or carcass stack sizes.

- Cooking compatibility moves juice preparation to Farmer's Respite kettles
  and Ender's Delight crafted foods to the Dungeons Delight Monster Pot.
  The recipe viewer shows stations and ingredients. New cutting recipes and shared
  tentacle ingredients are supplied by the server.
- Jade season compatibility shows server-authoritative crop preferences,
  greenhouse/humidity information, and sapling growth requirements. Hold Shift
  for details. Out-of-season crop bonemeal passes its season gate 25% of the
  time; failed attempts consume it, and native environmental checks remain.
  Dynamic Trees is still installed to protect existing saved trees.
- Hydration compatibility purifies prepared drinks and heated kettle contents
  without removing potion effects or other item data. Pot and kettle water
  purification recipes are included. Dog water bowls cannot refill bottles.
  SCP water coolers are unchanged. Replace the hydration add-on with the current
  overlay copy; it requires Thirst version `1.20.1-1.4.0` as reported by Forge.
  When empty, kettles choose the smallest matching bottle serving rather than
  an arbitrary alternate brewing fluid: purchased melon juice registers as
  250 mB, not 1000 mB. Nonempty kettles retain their fluid-specific recipes and
  brewing yields are unchanged. Kettle, pot and Create drinks that are not water
  containers no longer carry purity or empty tags, so they stack with villager
  or crafted copies. Update the server JAR too and restart both sides.
- Inventory/carcass compatibility stops duplicate harvest drops during Carry On
  pickup checks, stacks all carcass forms to 16, and saves Better Inventory
  mutations so removed items do not return as stale pages. It also transfers
  Butcher's Delight animal/hoglin and carcass mechanics to all ten Dungeons
  Delight cleavers, retaining NBT when they take crafting damage. The old
  Butcher cleaver is retired from recipes/JEI and migrates to the Dungeons
  iron cleaver when saved items load. Install the included cleaver script too.
- Mob loot compatibility keeps blood extraction exclusive to Sons of Sins
  sickles, adds evil-bat wings and occasional zombie crops, and reduces skeleton
  quivers to a Looting-independent 1% with ordinary arrows only. Additional
  thematic zombie/skeleton drops have 2% chances and spider/creeper drops 1%.
  Sons of Sins weapon Ether Ash chances are 5% osseous/sinful and 15% flesh,
  at most one ash; other ash sources remain unchanged.
- Bounty/backport compatibility adds 12 decrees with cross-mod item pools and
  goblin hunts, shared backported-animal tags, warm/cold egg cooking, and three
  additional farmer trades. Existing trades and bounty pools are preserved.
- Planter compatibility (`mods/planter-compat-1.20.1-1.0.0.jar`) lets any seed,
  crop, sapling, flower, bush, mushroom or fungus be placed on and survive on
  Supplementaries planters. Crimson and warped fungi on rich soil or a planter
  become My Nether's Delight fungus colonies, and colonies grow on planters.
  Clients need the JAR so seed placement is not rejected locally.
- `mods/emi-jei-compat-1.20.1-1.0.0.jar` (client only) adds the Skillet recipe
  category and fixes EMI's kettle tooltip and JEI bridge recipe-page errors.
  Upgraded drinks show the Thirst Nourishment duration on their item tooltips.
- `mods/lunar-events-compat-1.20.1-1.0.0.jar` runs the moon gameplay (Chaos
  fights, Peaceful, Horde, Baby Horde, Ender shulkers) and makes moons rise at
  7pm and set at 7am. Servers and clients both need it;
  without it a client's moon sky keeps vanilla night times. Delete the old
  `kubejs/server_scripts/lunar_events_compat.js` if present.
- `mods/scp-ultimate-compat-1.20.1-1.0.0.jar` stops SCP Ultimate from
  re-sending its global variables every dimension tick. Servers need it;
  clients only need it for singleplayer.
- Extra lunar events need `kubejs/assets/lunar_events_compat/lang/en_us.json`
  and `kubejs/assets/enhancedcelestials2defaultlunarevents/lang/en_us.json` for
  moon names and rise/set messages; without them clients show raw text keys.
- The Season Growth Compatibility JAR (`jade-season-compat-1.20.1-1.0.0.jar`)
  no longer adds Jade tooltip lines; right-click plants with the Growth Detector
  instead.

See the [server compatibility and rollout notes](../README.md#cross-mod-gameplay-compatibility)
for coverage, build/test commands, and required in-game validation.

## Storage and enchanting overhaul

Install `mods/pack-overhaul-compat-1.20.1-1.0.0.jar`, the supplied
`kubejs/startup_scripts/bulk_storage.js` and
`kubejs/server_scripts/storage_drinks.js`, and both new common/server configs.
Restart; these changes cannot be installed with `/reload`.

- Craft nine Ether Ashes into an Ether Ash Sack; unpack it for nine ashes.
- Right-click items onto a Supplementaries Sack in the inventory to insert
  them; right-click with an empty cursor to extract. Placement is unnecessary.
  Capacity, nesting protection and encumbrance still apply. Other disabled
  Quark inventory interactions stay disabled.
- Cages detect small modded mobs and babies without requiring taming. Large
  adult mobs are not universally capturable.
- Goblets support registered Delight-addon drinks, retaining their food
  values and effects. Missing drink mappings are generated and validated at
  server/singleplayer startup.
- Enchanting-table offers use equal enchantment weights, include suitable
  modded treasure enchants, and show every offered enchant in Easy Magic.
  The level-30 option makes otherwise unreachable modded level-I enchants
  available; incompatibilities and gear/book restrictions remain.
  Rerolls cost one lapis and five XP points; repeated offers remain possible.

## Delights & Thirst update

Close Minecraft, then merge the overlay into the **existing** Forge 1.20.1
instance. When updating a previously aligned instance, make sure to replace the
skillet, hydration, and EMI/JEI compatibility JARs even though their filenames
have not changed. The container-label JAR remains client-only. Copy the
updated `config/thirst/` and `kubejs/` files, including `kubejs/assets/` for the
new item art and the 18×18 Thirst and Thirst Nourishment icons. Keep the updated
`kubejs/server_scripts/skillet_recipes.js` so the skillet can route recipes in
singleplayer. Do not copy any server datapacks over existing local saves.
Restart the client and join after the server has been updated.

### Food, honey drinks and cooking XP

The updated cooking scripts and hydration compatibility JAR apply the new
food-tier nutrition and saturation targets. Configured Thirst drinks restore
thirst only; teas and matcha lattes also grant Farmer's Delight Comfort for
60 seconds. Dungeons Delight non-drink foods have an 80% chance to apply
Hunger for 30 seconds. Tea/juice recipes (including Christmas Tea) use kettles,
and Farmer's Delight rice integrates with Doggy Talents recipes, bowls and feeding.

Honey bottles are not Thirst drinks. They keep their hunger restoration, add
2 saturation, and apply harmful Thirst for 45 seconds. Kettle upgrades use
cinnamon powder for tea and sugar for juice, producing distinct drink variants
that grant Thirst Nourishment for 90 seconds. Thirst Nourishment stops thirst
exhaustion without reducing hunger exhaustion. The thirst bar uses dark green
drops for Thirst and blue drops with gold sparkles for Thirst Nourishment.
Skillet cooks award 0.25, 0.75,
1.25 or 1.75 XP points
based on the output tier for eligible foods cooked on the skillet, Cooking Pot,
Monster Pot or kettle. Simple foods keep their native point-XP rewards. Drinks
have no food tier, so kettle drinks retain the legacy 0.35/0.70 XP per regular
or big serving. Fractional XP persists until a whole point can be awarded.
The heated 3×3 skillet drops its XP when a cook finishes. Ordinary placed
skillet searing rewards the last manual loader, and handheld skillets reward their user.
Existing feasts still award 0.70 points on fresh placement; the BBQ Ribs Feast
earns Tier 4 XP when collected from its Cooking Pot recipe. Broken drops carry
a spent marker to prevent ordinary break/re-place farming. Pot/Monster Pot/kettle
rewards consume production credits, so re-inserting meals or re-pouring prepared
drinks cannot farm XP. Restart both sides.

The BBQ ingredients use the updated client scripts, textures, and matching
hydration compatibility JAR. In the smoker, click the unbottled result with
an empty glass bottle on your cursor. Click once per bottle of Liquid Smoke.
Unbottled smoke already in your inventory can also be crafted with an empty bottle.
The updated skillet compatibility JAR adds the four-serving BBQ Ribs Feast.
Chicken Alfredo is cooked in the Cooking Pot from Ad Astra cheese, raw pasta,
milk, chicken, and Mekanism salt; the milk bucket is returned, and the bowl
returns when the meal is eaten. The nut-butter bottle and salted rice ball
recipes explicitly use Mekanism salt.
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

Available Abnormals chocolate/banana cake slices have fallback recipes.
As selected, this overlay adds no dependency mods or alternative full
cakes/soda: full cakes require Neapolitan, and Cherry Cream Soda is a later
Minecraft 1.21.1 feature absent from the installed Abnormals Delight version.

## Contracts & Feasts, Bountiful and Butcher's Delight

Install `mods/farmerscontracts-1.0.3-forge-1.20.1.jar` and
`mods/contracts-compat-1.20.1-1.0.0.jar`, plus the updated
`bounty-backport-compat`, `cravings-compat` and `inventory-carcass-compat`
JARs and `kubejs/server_scripts/craving_foods.js`. Restart Minecraft.

- Village contract boards request prepared foods and drinks from all Delight
  addons. Rewards favour emeralds; contract XP is reduced because cooking
  already awards XP.
- Bountiful no longer asks for food, so it does not overlap contract boards.
- Raw meat and fish (including all Butcher's Delight cuts) satisfy Raw
  cravings only.
- Finishing a hoglin carcass drops a Cold Sweat hoglin hide; finishing goat
  hide shearing on the leather rack drops Cold Sweat goat fur
  (Cold Sweat 2.4.5 is required).

## Lunch basket food compatibility

`mods/lunch-basket-compat-1.20.1-1.0.0.jar` must be installed on clients as well
as the server. It allows all registered edible items and the pack's placeable
cakes, pies, feasts, pancakes and plated foods in Supplementaries lunch baskets.
Whole meals must still be removed and placed/served normally; the add-on does
not make them directly edible or change food effects and container returns.
It requires Supplementaries 1.20-3.1.44, Forge 1.20.1 and the existing KubeJS.
The included `kubejs/server_scripts/lunch_basket_foods.js` also generates the
food tag for singleplayer. Restart Minecraft after installing the JAR.

If Minecraft reports that the add-on failed to load a valid `resourcePackInfo`,
replace its older JAR with the current overlay copy, even though the filename is
unchanged. The updated JAR includes the missing Minecraft 1.20.1 pack metadata.

## Cravings food compatibility and feedback

Install `mods/cravings-compat-1.20.1-1.0.0.jar` alongside the lunch basket
add-on, and merge all included `kubejs/` files. Restart Minecraft and the
server. This targets the pack's Cravings 1.2.1 and placeable-food mod versions;
the new startup hooks cannot be installed with a script reload.

All eligible edible items, supported placeable foods and non-potion drinks
receive audited native craving categories and meal tiers. Raw animal foods,
uncooked dishes and inedible ingredients are excluded; Raw lists/tags are
empty. Cravings has no separate Drink/Savory categories, so beverages are
sorted by contents and savory foods use the appropriate native categories.
Candy satisfies Sweet; placed
pancakes satisfy Hearty when eaten (they are not edible from the hand).
If you installed an earlier overlay, delete
`kubejs/startup_scripts/craving_pancakes.js` from your instance.
Simple foods grant 2.5-minute buffs, regular foods 5 minutes, and big meals
10 minutes at the default settings; the XP orb scales the same way (0.5x, 1x,
2x). The unused Raw reward implementation stays unchanged, as do saturation, effect levels,
streak bonuses and container returns.

Hovering or holding a food matching your current craving plays the new-craving
amethyst chime, with a shared two-second cooldown and no repeated ringing
while stationary. Matching tooltips show the craving and reward multiplier.
These checks use the server's synchronized tags and craving state; the
included server scripts also generate coverage for singleplayer.
