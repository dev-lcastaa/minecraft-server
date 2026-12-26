ServerEvents.recipes(event => {
  function item(id) { return { item: id } }
  function list(ids) {
    var out = []
    for (var i = 0; i < ids.length; i++) {
      var id = ids[i]
      if (id === 'water') out.push({ type: 'forge:partial_nbt', item: 'minecraft:potion', nbt: '{Potion:"minecraft:water"}' })
      else if (Array.isArray(id)) out.push(id.map(item))
      else out.push(item(id))
    }
    return out
  }
  function result(name, count) { return { item: 'kubejs:' + name, count: count || 1 } }
  function craft(name, ids, count) {
    event.custom({ type: 'minecraft:crafting_shapeless', ingredients: list(ids), result: result(name, count) })
      .id('kubejs:chef/' + name)
  }
  function pot(name, ids, container) {
    var recipe = {
      type: 'farmersdelight:cooking', ingredients: list(ids), result: result(name),
      cookingtime: 200, experience: 0, recipe_book_tab: 'meals'
    }
    if (container) recipe.container = item(container)
    event.custom(recipe).id('kubejs:chef/' + name)
  }
  function skillet(name, ids, count) {
    event.custom({
      type: 'skillet_compat:skillet_crafting',
      recipe: { type: 'minecraft:crafting_shapeless', ingredients: list(ids), result: result(name, count) },
      cook_time: 120, experience: 0
    }).id('kubejs:chef/' + name)
  }

  var bowl = 'minecraft:bowl'
  var bottle = 'minecraft:glass_bottle'
  var milk = 'minecraft:milk_bucket'
  var sugar = 'minecraft:sugar'
  var egg = 'minecraft:egg'
  var potato = 'minecraft:potato'
  var salt = 'mekanism:salt'
  var dough = 'farmersdelight:wheat_dough'
  var onion = 'farmersdelight:onion'
  var tomato = 'farmersdelight:tomato'
  var leaf = 'farmersdelight:cabbage_leaf'
  var rice = 'farmersdelight:cooked_rice'

  craft('banana_pine_nut_bread', ['alexsmobs:banana', 'alexscaves:pine_nuts', dough, sugar], 2)
  craft('surf_and_turf_platter', ['butchersdelightfoods:coockedbeeftenderloin', 'alexsmobs:cooked_lobster_tail',
    'minecraft:baked_potato', bowl])
  pot('seafood_chowder', ['oceanic_delight:shrimp', 'farmersdelight:cod_slice', potato, onion, milk], bowl)
  skillet('bison_tacos', ['alexsdelight:bison_mince', dough, tomato, leaf], 2)
  craft('pizza_dough', [dough, 'minecraft:wheat', salt])
  craft('meat_lovers_pizza', ['kubejs:pizza_dough', tomato, 'farmersdelight:bacon',
    'mynethersdelight:hoglin_sausage', 'ad_astra:cheese'])
  craft('trail_jerky', [['delightful:venison_chops', 'delightful:raw_goat', 'alexsmobs:kangaroo_meat'],
    salt, 'kubejs:liquid_smoke'], 3)
  craft('green_tea_mochi', ['delightful:green_tea_leaf', rice, sugar], 2)
  skillet('southern_fried_catfish_plate', ['alexsdelight:raw_catfish_slice', dough, potato, leaf, bowl])
  skillet('crab_cakes', ['quark:crab_leg', egg, dough], 2)
  craft('reef_poke_bowl', ['alexsmobs:flying_fish', rice, 'oceanic_delight:sea_pickle_slices',
    'oceanic_delight:sea_grape', bowl])
  pot('owlbear_pot_roast', ['fangs_n_claws:owlbear_meat', potato, 'minecraft:carrot', onion, salt], bowl)
  pot('bunfungus_ramen', ['alexsdelight:raw_bunfungus_drumstick', 'farmersdelight:raw_pasta', egg, onion], bowl)
  skillet('cactus_fajitas', ['delightful:cactus_flesh', 'mynethersdelight:bullet_pepper',
    'farmersdelight:chicken_cuts', dough], 2)
  skillet('primal_kebab', ['alexscaves:trilocaris_tail', 'alexsmobs:kangaroo_meat', onion, tomato,
    'minecraft:stick'])
  pot('moose_chili', ['alexsdelight:loose_moose_rib', tomato, onion, 'mynethersdelight:bullet_pepper', salt], bowl)
  pot('duck_dumpling_soup', ['abnormals_delight:duck_fillet', dough, leaf, onion], bowl)
  skillet('cave_fish_and_chips', ['alexscaves:tripodfish', potato, dough])
  skillet('minishrimp_fritters', ['betterfishtanks:raw_minishrimp', egg, dough], 2)
  skillet('ghast_tentacle_takoyaki', ['dungeonsdelight:ghast_tentacle', dough, egg], 2)
  craft('baobab_berry_parfait', ['biomeswevegone:baobab_fruit', 'biomeswevegone:blueberries', milk, sugar, bowl])
  event.custom({
    type: 'farmersdelight:cutting',
    ingredients: [item('biomeswevegone:yucca_fruit')],
    tool: { tag: 'forge:tools/knives' },
    result: [result('raw_yucca_fries', 2)]
  }).id('kubejs:chef/raw_yucca_fries')
  skillet('yucca_fries', ['kubejs:raw_yucca_fries', salt, 'delightful:animal_fat'])

  event.custom({
    type: 'minecraft:crafting_shaped',
    pattern: [' a ', 'bbb', 'ccc'],
    key: { a: item('oceanic_delight:ancient_fish_eggs'), b: item(rice), c: item('minecraft:dried_kelp') },
    result: result('ancient_fish_egg_roll')
  }).id('kubejs:chef/ancient_fish_egg_roll')

  event.custom({
    type: 'farmersdelight:cutting',
    ingredients: [item('kubejs:ancient_fish_egg_roll')],
    tool: { tag: 'forge:tools/knives' },
    result: [result('ancient_fish_egg_roll_slice', 3)]
  }).id('kubejs:chef/ancient_fish_egg_roll_slice')
})
