// Alex's Mobs carcasses: one item, one floor block and one block per hook stage.
StartupEvents.registry('item', event => {
  for (var i = 0; i < bacAnimals.length; i++) {
    event.create('kubejs:dead_' + bacAnimals[i][0])
      .displayName(bacAnimals[i][1] + ' Carcass')
      .texture('kubejs:item/dead_' + bacAnimals[i][0])
      .maxStackSize(16)
  }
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
