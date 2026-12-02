ServerEvents.recipes(event => {
  event.custom({
    type: 'farmersdelight:cooking',
    ingredients: [
      { item: 'ad_astra:cheese' },
      { item: 'farmersdelight:raw_pasta' },
      { item: 'minecraft:milk_bucket' },
      { item: 'minecraft:chicken' },
      { item: 'mekanism:salt' }
    ],
    result: { item: 'kubejs:chicken_alfredo' },
    container: { item: 'minecraft:bowl' },
    cookingtime: 200,
    experience: 0,
    recipe_book_tab: 'meals'
  }).id('kubejs:chicken_alfredo')

  event.custom({
    type: 'farmersdelight:cooking',
    ingredients: [
      { item: 'butchersdelightfoods:cookedporkribs' },
      { item: 'butchersdelightfoods:cookedporkribs' },
      { item: 'butchersdelightfoods:cookedporkribs' },
      { item: 'butchersdelightfoods:cookedporkribs' },
      { item: 'kubejs:bbq_sauce' }
    ],
    result: { item: 'skillet_compat:bbq_ribs_feast' },
    cookingtime: 200,
    experience: 0,
    recipe_book_tab: 'meals'
  }).id('kubejs:bbq_ribs_feast')

  var ribCuts = [
    { item: 'butchersdelightfoods:cookedbeefribs' },
    { item: 'butchersdelightfoods:cookedporkribs' },
    { item: 'butchersdelightfoods:cooked_llama_ribs' },
    { item: 'butchersdelightfoods:cooked_goat_rack' },
    { item: 'butchersdelightfoods:cookedsheeprack' }
  ]
  var hams = [{ item: 'butchersdelightfoods:cooked_ham' }, { item: 'farmersdelight:smoked_ham' }]
  var onion = { item: 'farmersdelight:onion' }
  var salt = { item: 'mekanism:salt' }

  function potMeal(id, ingredients, bowl) {
    var recipe = {
      type: 'farmersdelight:cooking',
      ingredients: ingredients,
      result: { item: id },
      cookingtime: 200,
      experience: 0,
      recipe_book_tab: 'meals'
    }
    if (bowl) recipe.container = { item: 'minecraft:bowl' }
    event.custom(recipe).id(id)
  }

  function skilletMeal(id, result, ingredients) {
    event.custom({
      type: 'skillet_compat:skillet_crafting',
      recipe: { type: 'minecraft:crafting_shapeless', ingredients: ingredients, result: { item: result } },
      cook_time: 300,
      experience: 0
    }).id(id)
  }

  potMeal('kubejs:rack_roast', [ribCuts, { item: 'minecraft:potato' }, { item: 'minecraft:carrot' }, onion, salt], true)
  potMeal('kubejs:rib_mushroom_pot', [ribCuts, { item: 'minecraft:brown_mushroom' },
    { item: 'minecraft:red_mushroom' }, { item: 'minecraft:potato' }, onion, salt], true)
  potMeal('kubejs:lobster_mac_and_cheese', [{ item: 'alexsmobs:cooked_lobster_tail' },
    { item: 'farmersdelight:raw_pasta' }, { item: 'ad_astra:cheese' }, { item: 'minecraft:milk_bucket' }, salt], true)
  potMeal('kubejs:mushroom_stuffed_baked_potato', [{ item: 'minecraft:baked_potato' },
    { item: 'minecraft:brown_mushroom' }, { item: 'minecraft:red_mushroom' }, { item: 'ad_astra:cheese' }, onion, salt], false)
  potMeal('kubejs:brisket_mac_and_cheese', [{ item: 'minecraft:cooked_beef' }, { item: 'farmersdelight:raw_pasta' },
    { item: 'ad_astra:cheese' }, { item: 'minecraft:milk_bucket' }, salt, { item: 'kubejs:bbq_sauce' }], true)
  potMeal('kubejs:butter_chicken', [{ item: 'minecraft:chicken' }, { item: 'delightful:animal_fat' },
    onion, onion, { item: 'minecraft:potato' }, salt], true)

  skilletMeal('kubejs:ham_and_potato_hash', 'kubejs:ham_and_potato_hash',
    [hams, { item: 'minecraft:potato' }, { item: 'minecraft:egg' }, onion, salt])
  skilletMeal('kubejs:shrimp_fried_rice', 'alexsmobs:shrimp_fried_rice', [{ item: 'oceanic_delight:shrimp' },
    { item: 'farmersdelight:cooked_rice' }, { item: 'minecraft:egg' }, onion, { item: 'minecraft:carrot' }])
})
