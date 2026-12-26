// Tiers mirror PHASE_SIX_MEAL_TIERS in tools/hydration-compat/build.py.
StartupEvents.registry('item', event => {
  var tiers = {
    1: { hunger: 2, saturation: 0.375, stack: 64 },
    2: { hunger: 4, saturation: 0.375, stack: 16 },
    3: { hunger: 8, saturation: 0.53125, stack: 8 },
    4: { hunger: 10, saturation: 0.7, stack: 4 }
  }

  function add(id, name, settings, container, effect, drink) {
    var builder = event.create('kubejs:' + id).displayName(name)
      .texture('kubejs:item/' + id)
      .maxStackSize(settings.stack)
      .food(food => {
        food.hunger(settings.hunger).saturation(settings.saturation)
        if (effect) food.effect(effect[0], effect[1] * 20, 0, 1.0)
        if (drink) food.alwaysEdible()
        if (container) food.eaten(e => { if (e.player) e.player.give(container) })
      })
    if (container) builder.containerItem(container)
    if (drink) builder.useAnimation('drink')
  }

  event.create('kubejs:pizza_dough').displayName('Pizza Dough').texture('kubejs:item/pizza_dough')

  event.create('kubejs:raw_yucca_fries').displayName('Raw Yucca Fries').texture('kubejs:item/raw_yucca_fries')

  // [id, name, tier, returned container]
  var foods = [
    ['banana_pine_nut_bread', 'Banana Pine Nut Bread', 2],
    ['surf_and_turf_platter', 'Surf and Turf Platter', 4, 'minecraft:bowl'],
    ['seafood_chowder', 'Seafood Chowder', 3, 'minecraft:bowl'],
    ['bison_tacos', 'Bison Tacos', 2],
    ['meat_lovers_pizza', "Meat Lover's Pizza", 4],
    ['trail_jerky', 'Trail Jerky', 1],
    ['green_tea_mochi', 'Green Tea Mochi', 1],
    ['southern_fried_catfish_plate', 'Southern Fried Catfish Plate', 3, 'minecraft:bowl'],
    ['crab_cakes', 'Crab Cakes', 2],
    ['reef_poke_bowl', 'Reef Poke Bowl', 3, 'minecraft:bowl'],
    ['owlbear_pot_roast', 'Owlbear Pot Roast', 4, 'minecraft:bowl'],
    ['bunfungus_ramen', 'Bunfungus Ramen', 3, 'minecraft:bowl'],
    ['cactus_fajitas', 'Cactus Fajitas', 2],
    ['primal_kebab', 'Primal Kebab', 2, 'minecraft:stick'],
    ['moose_chili', 'Moose Chili', 4, 'minecraft:bowl'],
    ['duck_dumpling_soup', 'Duck Dumpling Soup', 3, 'minecraft:bowl'],
    ['cave_fish_and_chips', 'Cave Fish and Chips', 2],
    ['minishrimp_fritters', 'Minishrimp Fritters', 2],
    ['ghast_tentacle_takoyaki', 'Ghast Tentacle Takoyaki', 3],
    ['baobab_berry_parfait', 'Baobab Berry Parfait', 2, 'minecraft:bowl'],
    ['yucca_fries', 'Yucca Fries', 1]
  ]
  for (var i = 0; i < foods.length; i++) {
    add(foods[i][0], foods[i][1], tiers[foods[i][2]], foods[i][3], null, false)
  }

  // [id, name, effect, effect seconds]
  var drinks = [
    ['prickly_peach_smoothie', 'Prickly Peach Smoothie', 'minecraft:regeneration', 8],
    ['bolloom_fizz', 'Bolloom Fizz', 'minecraft:jump_boost', 60],
    ['acorn_mocha', 'Acorn Mocha', 'minecraft:haste', 90],
    ['banana_milkshake', 'Banana Milkshake', 'minecraft:speed', 90],
    ['cantaloupe_cooler', 'Cantaloupe Cooler'],
    ['salmonberry_lemonade', 'Salmonberry Lemonade', 'minecraft:haste', 60],
    ['glow_berry_spritz', 'Glow Berry Spritz', 'minecraft:night_vision', 90],
    ['spiced_apple_cider', 'Spiced Apple Cider'],
    ['green_apple_iced_tea', 'Green Apple Iced Tea'],
    ['blueberry_pine_nut_milk', 'Blueberry Pine Nut Milk', 'minecraft:regeneration', 8],
    ['chorus_fizz', 'Chorus Fizz', 'minecraft:slow_falling', 60],
    ['rice_horchata', 'Rice Horchata', 'minecraft:saturation', 1],
    ['cactus_agua_fresca', 'Cactus Agua Fresca'],
    ['sweet_berry_soda', 'Sweet Berry Soda', 'minecraft:jump_boost', 90],
    ['carrot_apple_tonic', 'Carrot Apple Tonic', 'minecraft:night_vision', 90],
    ['roasted_acorn_latte', 'Roasted Acorn Latte', 'minecraft:haste', 90],
    ['yucca_root_beer', 'Yucca Root Beer', 'minecraft:strength', 60],
    ['honey_green_tea', 'Honey Green Tea'],
    ['sea_grape_refresher', 'Sea Grape Refresher', 'minecraft:water_breathing', 90]
  ]
  var drinkFood = { hunger: 2, saturation: 0.375, stack: 16 }
  for (var j = 0; j < drinks.length; j++) {
    var effect = drinks[j][2] ? [drinks[j][2], drinks[j][3]] : null
    add(drinks[j][0], drinks[j][1], drinkFood, 'minecraft:glass_bottle', effect, true)
  }

  // Raw ancient fish eggs give 45 seconds of Conduit Power; the roll gives two minutes.
  add('ancient_fish_egg_roll', 'Ancient Fish Egg Roll', tiers[2], null, ['minecraft:conduit_power', 120], false)
  add('ancient_fish_egg_roll_slice', 'Ancient Fish Egg Roll Slice', tiers[1], null, ['minecraft:conduit_power', 40], false)

  // [id, name, seconds added to every effect]. Kettle-only; see tools/cooking-compat/build.py.
  var goldenTonics = [
    ['golden_carrot_apple_tonic', 'Golden Carrot Apple Tonic', 0],
    ['sweetened_golden_carrot_apple_tonic', 'Sweetened Golden Carrot Apple Tonic', 60]
  ]
  goldenTonics.forEach(tonic => {
    event.create('kubejs:' + tonic[0]).displayName(tonic[1])
      .texture('kubejs:item/golden_carrot_apple_tonic')
      .maxStackSize(16).rarity('rare').glow(true)
      .useAnimation('drink')
      .containerItem('minecraft:glass_bottle')
      .food(food => {
        food.hunger(0).saturation(0).alwaysEdible()
          .effect('minecraft:night_vision', (180 + tonic[2]) * 20, 0, 1.0)
          .effect('minecraft:regeneration', (5 + tonic[2]) * 20, 1, 1.0)
          .effect('minecraft:absorption', (120 + tonic[2]) * 20, 0, 1.0)
          .eaten(e => { if (e.player) e.player.give('minecraft:glass_bottle') })
      })
  })
})
