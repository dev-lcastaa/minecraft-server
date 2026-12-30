// Alex's Mobs carcasses: one item, one floor block and one block per hook stage.
StartupEvents.registry('item', event => {
  for (var i = 0; i < bacAnimals.length; i++) {
    event.create('kubejs:dead_' + bacAnimals[i][0])
      .displayName(bacAnimals[i][1] + ' Carcass')
      .maxStackSize(16)
  }
})

// Each animal's cuts, raw and cooked, and their signature dishes.
StartupEvents.registry('item', event => {
  bacFoods.forEach(row => {
    var builder = event.create('kubejs:' + row.id)
      .displayName(row.name)
      .texture('kubejs:item/' + row.id)
      .maxStackSize(row.stack)
      .food(food => {
        food.hunger(row.hunger).saturation(row.saturation)
        if (row.meat) food.meat()
        if (row.container) food.eaten(e => { if (e.player) e.player.give(row.container) })
      })
    if (row.container) builder.containerItem(row.container)
  })
})

StartupEvents.registry('block', event => {
  function carcass(id, name, height) {
    event.create(id, 'cardinal')
      .displayName(name)
      .noItem()
      .woodSoundType()
      .hardness(1)
      .resistance(10)
      .opaque(false)
      .fullBlock(false)
      .notSolid()
      .renderType('cutout')
      .box(1, 0, 1, 15, height, 15)
  }

  for (var i = 0; i < bacAnimals.length; i++) {
    var animal = bacAnimals[i][0]
    var name = bacAnimals[i][1]
    carcass('kubejs:' + animal + '_carcass', name + ' Carcass', 10)
    for (var stage = 0; stage < bacAnimals[i][2]; stage++) {
      carcass('kubejs:hooked_' + animal + (stage ? '_' + stage : ''), 'Hooked ' + name, 16)
    }
  }
})

// The roaster with nothing on it, a raw carcass on it, and each carving stage.
StartupEvents.registry('block', event => {
  function spit(id, name) {
    return event.create(id, 'cardinal')
      .displayName(name)
      .noItem()
      .woodSoundType()
      .hardness(1)
      .resistance(10)
      .opaque(false)
      .fullBlock(false)
      .notSolid()
      .renderType('cutout')
      .box(0, 4, 4, 16, 13, 12)
  }

  spit('kubejs:roast_spit', 'Roaster')
  bacRoasts.forEach(row => {
    spit('kubejs:roasting_' + row[0], 'Roasting ' + row[1])
    for (var stage = 0; stage < row[2]; stage++) {
      spit('kubejs:roasted_' + row[0] + (stage ? '_' + stage : ''), 'Roast ' + row[1])
    }
  })

  bacCrates.forEach(row => {
    event.create('kubejs:' + row[0]).displayName(row[1]).woodSoundType().hardness(1.5).resistance(3)
      .tagBlock('minecraft:mineable/axe')
  })
})
