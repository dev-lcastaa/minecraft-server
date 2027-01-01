// Generated native coverage; avoid duplicate Moonlight item-to-fluid mappings.
var STORAGE_NATIVE_DRINKS = ["abundance:lavender_tea", "alexsmobs:fish_oil", "alexsmobs:komodo_spit_bottle", "alexsmobs:lava_bottle", "alexsmobs:mimicream", "alexsmobs:poison_bottle", "amendments:dye_bottle", "atmospheric:yucca_juice", "autumnity:sap_bottle", "autumnity:snail_goo", "autumnity:syrup_bottle", "betteranimalsplus:goatmilk", "betteranimalsplus:horseshoe_crab_blood", "betterendforge:umbrella_cluster_juice", "blue_skies:ventium_lava_bucket", "blue_skies:ventium_water_bucket", "caverns_and_chasms:golden_lava_bucket", "caverns_and_chasms:golden_powder_snow_bucket", "caverns_and_chasms:golden_water_bucket", "create:builders_tea", "create_central_kitchen:syrup_bucket", "farmersdelight:apple_cider", "farmersdelight:berry_custard", "farmersdelight:hot_cocoa", "farmersdelight:melon_juice", "farmersdelight:pumpkin_soup", "farmersrespite:black_tea", "farmersrespite:coffee", "farmersrespite:dandelion_tea", "farmersrespite:gamblers_tea", "farmersrespite:green_tea", "farmersrespite:long_apple_cider", "farmersrespite:long_black_tea", "farmersrespite:long_coffee", "farmersrespite:long_dandelion_tea", "farmersrespite:long_gamblers_tea", "farmersrespite:long_green_tea", "farmersrespite:long_purulent_tea", "farmersrespite:long_rose_hip_tea", "farmersrespite:long_yellow_tea", "farmersrespite:purulent_tea", "farmersrespite:rose_hip_tea", "farmersrespite:strong_apple_cider", "farmersrespite:strong_black_tea", "farmersrespite:strong_coffee", "farmersrespite:strong_gamblers_tea", "farmersrespite:strong_green_tea", "farmersrespite:strong_hot_cocoa", "farmersrespite:strong_melon_juice", "farmersrespite:strong_purulent_tea", "farmersrespite:strong_rose_hip_tea", "farmersrespite:strong_yellow_tea", "farmersrespite:yellow_tea", "gooseberry_jam:gooseberry_jam_bottle", "gooseberry_jam:gooseberry_juice_bottle", "iceandfire:fire_dragon_blood", "iceandfire:ice_dragon_blood", "iceandfire:lightning_dragon_blood", "iceandfire:siren_tear", "immersiveengineering:potion_bucket", "item.upgrade_aquatic:mulberry_jam_block", "malum:holy_sap", "malum:holy_syrup", "malum:unholy_sap", "malum:unholy_syrup", "minecraft:adzuki_milkshake", "minecraft:banana_milkshake", "minecraft:chocolate_milkshake", "minecraft:dragon_breath", "minecraft:ghast_tear", "minecraft:lava_bucket", "minecraft:lingering_potion", "minecraft:magma_cream", "minecraft:mint_milkshake", "minecraft:potion", "minecraft:powder_snow_bucket", "minecraft:slime_ball", "minecraft:slime_block", "minecraft:splash_potion", "minecraft:strawberry_banana_smoothie", "minecraft:strawberry_milkshake", "minecraft:vanilla_milkshake", "minecraft:water_bucket", "miners_delight:pumpkin_soup_cup", "miners_delight:water_cup", "promenade:maple_syrup_bottle", "simplefarming:beer", "simplefarming:cauim", "simplefarming:cider", "simplefarming:jam", "simplefarming:mead", "simplefarming:olive_oil", "simplefarming:sake", "simplefarming:tiswin", "simplefarming:vinegar", "simplefarming:vodka", "simplefarming:whiskey", "simplefarming:wine", "snowyspirit:eggnog", "supplementaries:lumisene_bottle", "supplementaries:lumisene_bucket", "tconstruct:blood_slime_ball", "tconstruct:ender_slime_ball", "tconstruct:ichor_slime_ball", "tconstruct:sky_slime_ball", "tea_kettle:water_kettle", "the_bumblezone:royal_jelly_block", "the_bumblezone:royal_jelly_bottle", "the_bumblezone:sugar_water_bottle", "thermal:sap_bucket", "upgrade_aquatic:mulberry_jam_bottle", "windswept:wild_berry_juice", "windswept:wooden_lava_bucket", "windswept:wooden_powder_snow_bucket", "windswept:wooden_water_bucket", "xercamod:item_glass_of_water"]

// Drunk from the shell, with no vessel to give back, so a goblet cannot pour it.
var STORAGE_UNPOURABLE_DRINKS = ['mynethersdelight:strider_egg']

ServerEvents.recipes(event => {
  event.shaped('kubejs:ether_ash_sack', ['AAA', 'AAA', 'AAA'], {
    A: 'sons_of_sins:ether_ashes'
  }).id('serverfixes:ether_ash_sack')
  event.shapeless('9x sons_of_sins:ether_ashes', ['kubejs:ether_ash_sack'])
    .id('serverfixes:unpack_ether_ash_sack')
})

ServerEvents.highPriorityData(event => {
  var registry = Java.loadClass('net.minecraftforge.registries.ForgeRegistries').ITEMS
  var DrinkAnimation = Java.loadClass('net.minecraft.world.item.UseAnim').DRINK
  var ids = registry.getKeys().iterator()
  var count = 0
  while (ids.hasNext()) {
    var key = ids.next()
    var id = String(key)
    if (!/^[^:]*delight[^:]*:|^farmersrespite:/.test(id)) continue
    if (STORAGE_NATIVE_DRINKS.indexOf(id) >= 0 || STORAGE_UNPOURABLE_DRINKS.indexOf(id) >= 0) continue
    var stack = Item.of(id)
    var item = stack.item
    if (stack.getUseAnimation() !== DrinkAnimation) continue
    var container = item.hasCraftingRemainingItem(stack) ? item.getCraftingRemainingItem(stack) : null
    var empty = null
    if (container === null || container.isEmpty()) {
      // Some MCreator drinks return containers only in finishUsingItem.
      if (id === 'oceanic_delight:nautilus_juice') {
        empty = 'minecraft:nautilus_shell'
      } else if (/tea|juice|cider|coffee|cocoa|soda|milkshake|eggnog|smoothie/.test(id)) {
        empty = 'minecraft:glass_bottle'
      } else {
        console.warn('[Storage drinks] No return container for ' + id + '; goblet definition skipped')
        continue
      }
    } else {
      empty = String(registry.getKey(container.getItem()))
    }
    event.addJson('serverfixes:moonlight/soft_fluids/drink_' + id.replace(':', '/') + '.json', {
      color: '#a76b47',
      containers: [{filled: [id], empty: empty, capacity: 1}],
      still_texture: 'minecraft:block/water_still',
      flowing_texture: 'minecraft:block/water_flow',
      food: {item: id, divider: 1},
      preserved_tags_from_item: ['Purity', 'Potion', 'CustomPotionEffects', 'CustomPotionColor'],
      translation_key: 'item.' + id.replace(':', '.')
    })
    count++
  }
  console.info('[Storage drinks] Registered ' + count + ' drink definitions for goblets and jars')
})

ServerEvents.loaded(() => {
  var fluids = Java.loadClass('net.mehvahdjukaar.moonlight.api.fluids.SoftFluidStack')
  var missing = []
  Item.getTypeList().forEach(id => {
    id = String(id)
    if (!/^[^:]*delight[^:]*:|^farmersrespite:/.test(id)) return
    if (STORAGE_UNPOURABLE_DRINKS.indexOf(id) >= 0) return
    var stack = Item.of(id)
    if (String(stack.getUseAnimation()) !== 'DRINK') return
    var fluid = fluids.fromItem(stack)
    if (fluid === null || fluid.getFirst().isEmpty() || fluid.getFirst().getFoodProvider().isEmpty()) missing.push(id)
  })
  if (missing.length > 0) throw new Error('Goblet drink coverage failed: ' + missing.join(', '))
  console.info('[Storage drinks] Validated all registered Delight drink mappings')
})
