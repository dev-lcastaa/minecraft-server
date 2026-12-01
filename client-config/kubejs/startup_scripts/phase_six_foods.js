StartupEvents.registry('item', event => {
  event.create('kubejs:chicken_alfredo').displayName('Chicken Alfredo')
    .texture('kubejs:item/chicken_alfredo')
    .maxStackSize(16)
    .containerItem('minecraft:bowl')
    .food(food => food.hunger(10).saturation(0.7))
})
