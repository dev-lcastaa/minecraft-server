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
  var from = stage.below ? event.block.down : event.block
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

// Butcher's Delight's roaster only takes its own animals and hands the whole
// roast over at once, so ours stands in for it.
function bacToSpit(block) {
  block.set(bacData.roast.spit, {facing: String(block.properties.get('facing') || 'north')})
}

// The roasts on the fire, kept in the server's saved data so a restart keeps them.
function bacRoasting(server) {
  var saved = String(server.persistentData.getString('bacRoasting'))
  return saved ? JSON.parse(saved) : []
}

function bacSpit(event, raw) {
  var block = event.block
  var pos = block.pos
  block.set(raw, {facing: String(block.properties.get('facing') || 'north')})
  var roasting = bacRoasting(event.server).filter(r =>
    r.d != String(event.level.dimension) || r.x != pos.x || r.y != pos.y || r.z != pos.z)
  roasting.push({d: String(event.level.dimension), x: pos.x, y: pos.y, z: pos.z, id: raw, t: 0})
  event.server.persistentData.putString('bacRoasting', JSON.stringify(roasting))
  event.server.persistentData.remove(bacProgressKey(event))
  if (!event.player.isCreative()) event.item.shrink(1)
  bacSound(event)
}

function bacFire(block) {
  var id = String(block.id)
  return (id == 'minecraft:campfire' || id == 'minecraft:soul_campfire') &&
    String(block.properties.get('lit')) == 'true'
}

ServerEvents.tick(event => {
  var server = event.server
  if (server.tickCount % 20 != 0) return
  var roasting = bacRoasting(server)
  if (!roasting.length) return
  var left = []
  roasting.forEach(roast => {
    // server.getLevel(string) is ambiguous to Rhino, so look the level up.
    var level = null
    server.getAllLevels().forEach(found => { if (String(found.dimension) == roast.d) level = found })
    if (!level) return left.push(roast)
    var block = level.getBlock(roast.x, roast.y, roast.z)
    // An unloaded roast waits, as a campfire does.
    if (!level.isLoaded(block.pos)) return left.push(roast)
    if (String(block.id) != roast.id) return
    if (bacFire(block.down)) roast.t += 20
    if (roast.t < bacData.roast.ticks) return left.push(roast)
    block.set(bacData.roast.raw[roast.id], {facing: String(block.properties.get('facing'))})
    server.runCommandSilent('execute in ' + roast.d + ' run playsound minecraft:block.lava.extinguish block @a ' +
      roast.x + ' ' + roast.y + ' ' + roast.z)
  })
  server.persistentData.putString('bacRoasting', JSON.stringify(left))
})

BlockEvents.placed('butchersdelight:roaster', event => bacToSpit(event.block))

BlockEvents.rightClicked(event => {
  if (String(event.hand) != 'MAIN_HAND') return
  var raw = bacData.roast.carcasses[String(event.item.id)]
  var id = String(event.block.id)
  // A roaster placed before this still belongs to Butcher's Delight: swap it
  // first, and take the carcass on the next click.
  if (id == 'butchersdelight:roaster') {
    bacToSpit(event.block)
    if (raw) {
      event.player.swing()
      event.cancel()
    }
    return
  }
  if (id == bacData.roast.spit) {
    if (!raw) return
    bacSpit(event, raw)
    event.player.swing()
    event.cancel()
    return
  }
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
