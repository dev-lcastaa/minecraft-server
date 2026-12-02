ServerEvents.recipes(event => {
  event.custom({
    type: 'minecraft:smoking',
    ingredient: { tag: 'minecraft:planks' },
    result: 'kubejs:unbottled_liquid_smoke',
    experience: 0,
    cookingtime: 100
  }).id('kubejs:unbottled_liquid_smoke')

  event.custom({
    type: 'minecraft:crafting_shapeless',
    ingredients: [
      { item: 'kubejs:unbottled_liquid_smoke' },
      { item: 'minecraft:glass_bottle' }
    ],
    result: { item: 'kubejs:liquid_smoke' }
  }).id('kubejs:bottle_liquid_smoke')

  event.custom({
    type: 'farmersdelight:cooking',
    ingredients: [
      { item: 'kubejs:liquid_smoke' },
      { item: 'minecraft:sugar' },
      { item: 'mekanism:salt' },
      { item: 'minecraft:honey_bottle' }
    ],
    result: { item: 'kubejs:bbq_sauce', count: 3 },
    container: { item: 'minecraft:glass_bottle' },
    cookingtime: 100,
    experience: 0,
    recipe_book_tab: 'misc'
  }).id('kubejs:bbq_sauce')
})
