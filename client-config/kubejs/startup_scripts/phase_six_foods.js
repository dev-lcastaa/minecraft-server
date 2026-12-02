StartupEvents.registry('item', event => {
  event.create('kubejs:chicken_alfredo').displayName('Chicken Alfredo')
    .texture('kubejs:item/chicken_alfredo')
    .maxStackSize(16)
    .containerItem('minecraft:bowl')
    .food(food => food.hunger(10).saturation(0.7))

  // Values mirror the tier targets in tools/hydration-compat/build.py (T2 4/3.0, T3 8/8.5, T4 10/14.0).
  var meals = [
    ['rack_roast', 'Rack Roast', 3, true],
    ['rib_mushroom_pot', 'Rib & Mushroom Pot', 4, true],
    ['lobster_mac_and_cheese', 'Lobster Mac and Cheese', 3, true],
    ['ham_and_potato_hash', 'Ham & Potato Hash', 3, false],
    ['mushroom_stuffed_baked_potato', 'Mushroom-Stuffed Baked Potato', 2, false],
    ['brisket_mac_and_cheese', 'Brisket Mac and Cheese', 3, true],
    ['butter_chicken', 'Butter Chicken', 4, true]
  ]
  var tiers = {
    2: { hunger: 4, saturation: 0.375, stack: 16 },
    3: { hunger: 8, saturation: 0.53125, stack: 8 },
    4: { hunger: 10, saturation: 0.7, stack: 4 }
  }
  function mealFood(tier) {
    return food => food.hunger(tier.hunger).saturation(tier.saturation)
  }
  for (var i = 0; i < meals.length; i++) {
    var meal = meals[i]
    var tier = tiers[meal[2]]
    var builder = event.create('kubejs:' + meal[0]).displayName(meal[1])
      .texture('kubejs:item/' + meal[0])
      .maxStackSize(tier.stack)
      .food(mealFood(tier))
    if (meal[3]) builder.containerItem('minecraft:bowl')
  }
})
