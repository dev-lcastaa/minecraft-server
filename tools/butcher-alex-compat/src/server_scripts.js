// Butchers Alex's Mobs the way Butcher's Delight butchers vanilla animals:
// a death gives a carcass, which is hung on the meat hook (or laid down) and cut
// with any knife, four cuts to a stage.
var $BacDirection = Java.loadClass('net.minecraft.core.Direction')
var bacCutsPerStage = 4

// Progress lives in the server's saved data: KubeJS blocks have no block entity.
function bacProgressKey(event) {
  var pos = event.block.pos
  return 'bac|' + event.level.dimension + '|' + pos.x + '|' + pos.y + '|' + pos.z
}

function bacSound(event) {
  event.server.runCommandSilent('execute in ' + event.level.dimension +
    ' run playsound minecraft:block.beehive.drip neutral @a ' +
    event.block.pos.x + ' ' + event.block.pos.y + ' ' + event.block.pos.z)
}

function bacPlace(event, carcass) {
  var block = event.block
  var target
  var facing
  if (block.id == 'butchersdelight:hook') {
    target = block
    facing = block.properties.get('facing') || 'north'
    target.set(carcass.hooked, {facing: String(facing)})
  } else {
    if (event.facing.getSerializedName() != 'up') return false
    target = block.up
    if (target.id != 'minecraft:air' ||
        !block.blockState.isFaceSturdy(event.level, block.pos, $BacDirection.UP)) return false
    target.set(carcass.floor, {facing: String(event.player.getDirection().getSerializedName())})
  }
  var pos = target.pos
  event.server.persistentData.remove('bac|' + event.level.dimension + '|' + pos.x + '|' + pos.y + '|' + pos.z)
  if (!event.player.isCreative()) event.item.shrink(1)
  return true
}

function bacCut(event, stage) {
  var key = bacProgressKey(event)
  var progress = event.server.persistentData
  var cuts = progress.getInt(key) + 1
  bacSound(event)
  if (cuts < bacCutsPerStage) {
    progress.putInt(key, cuts)
    return
  }
  progress.remove(key)
  var facing = String(event.block.properties.get('facing'))
  // Hanging cuts fall below the hook, as Butcher's Delight's do.
  var from = stage.wear == 1 ? event.block.down : event.block
  if (stage.next == 'minecraft:air') event.block.set('minecraft:air')
  else event.block.set(stage.next, {facing: facing})
  Object.keys(stage.drops).forEach(id => from.popItem(Item.of(id, stage.drops[id])))
  var knife = event.item
  if (!event.player.isCreative() && knife.isDamageableItem() &&
      knife.hurt(stage.wear, event.level.random, null)) {
    knife.shrink(1)
    knife.setDamageValue(0)
  }
}

BlockEvents.rightClicked(event => {
  if (String(event.hand) != 'MAIN_HAND') return
  var carcass = bacData.carcasses[String(event.item.id)]
  if (carcass) {
    if (!bacPlace(event, carcass)) return
  } else {
    var stage = bacData.stages[String(event.block.id)]
    // ItemStack.is(tag) is ambiguous to Rhino, so ask an ingredient instead.
    if (!stage || !Ingredient.of('#forge:tools/knives').test(event.item)) return
    bacCut(event, stage)
  }
  event.player.swing()
  event.cancel()
})

// Adults drop their carcass and nothing else but the gear they wore; the meat,
// hide and horns come from butchering. Tamed kangaroos keep their normal drops,
// which include the pouch's contents.
Object.keys(bacData.deaths).forEach(type => {
  EntityEvents.drops(type, event => {
    var entity = event.entity
    if (entity.isBaby() || (type == 'alexsmobs:kangaroo' && entity.isTame())) return
    event.drops.removeIf(drop => bacData.keeps.indexOf(String(drop.item.id)) < 0)
    event.addDrop(Item.of(bacData.deaths[type]))
  })
})

ServerEvents.recipes(event => {
  Object.keys(bacData.recipes).forEach(id => event.custom(bacData.recipes[id]).id(id))
})

ServerEvents.tags('item', event => {
  Object.keys(bacData.tags).forEach(tag => event.add(tag, bacData.tags[tag]))
})
