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
})
