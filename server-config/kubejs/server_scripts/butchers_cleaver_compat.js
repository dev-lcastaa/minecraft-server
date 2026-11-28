ServerEvents.recipes(event => {
  event.remove({output: 'butchersdelight:cleaver'})
})

ServerEvents.tags('item', event => {
  event.remove('forge:tools/knives', 'butchersdelight:cleaver')
  event.remove('farmersdelight:tools/knives', 'butchersdelight:cleaver')
  event.add('forge:tools/knives', '#dungeonsdelight:cleavers')
  event.add('farmersdelight:tools/knives', '#dungeonsdelight:cleavers')
})
