StartupEvents.registry('item', event => {
  event.create('kubejs:unbottled_liquid_smoke').displayName('Unbottled Liquid Smoke')
    .texture('kubejs:item/unbottled_liquid_smoke')
    .tooltip(Text.gray('Craft with an empty glass bottle, or click the smoker output with one on the cursor.'))
  event.create('kubejs:liquid_smoke').displayName('Liquid Smoke')
    .texture('kubejs:item/liquid_smoke').containerItem('minecraft:glass_bottle')
  event.create('kubejs:bbq_sauce').displayName('BBQ Sauce')
    .texture('kubejs:item/bbq_sauce').containerItem('minecraft:glass_bottle')
})
