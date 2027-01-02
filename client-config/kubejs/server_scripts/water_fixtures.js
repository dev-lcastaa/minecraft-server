// SCP water cooler fills glass bottles, and Cozy Home sink counters hold water
// like a cauldron: three bottles or one bucket, in or out. An empty hand still
// works the sink's tap. Purity 2 is Thirst's "Acceptable".
const FIXTURE_PURITY = 2
const SINK_WOODS = ['oak', 'spruce', 'birch', 'jungle', 'acacia', 'dark_oak', 'mangrove',
  'cherry', 'bamboo', 'crimson', 'warped', 'quartz']

function fixtureWaterBottle() {
  return Item.of('minecraft:potion', '{Potion:"minecraft:water",Purity:' + FIXTURE_PURITY + '}')
}

function isWaterBottle(stack) {
  return String(stack.id) === 'minecraft:potion' && stack.nbt != null &&
    String(stack.nbt.getString('Potion')) === 'minecraft:water'
}

// Swaps one held container for another; creative players keep what they hold.
function exchangeHeld(event, result) {
  if (event.player.isCreative()) return
  event.item.shrink(1)
  event.player.give(result)
}

function fixtureSound(event, sound) {
  var block = event.block
  event.server.runCommandSilent('execute in ' + block.level.dimension + ' run playsound ' + sound +
    ' block @a ' + block.x + ' ' + block.y + ' ' + block.z)
}

// The bamboo sink has no water model, so its level is kept on the block entity.
const HIDDEN_SINK = 'cozy_home:bamboo_sink_counter'

function getSinkWater(block) {
  if (String(block.id) === HIDDEN_SINK) return block.entity.persistentData.getInt('water')
  return Number(String(block.properties.blockstate))
}

function setSinkWater(block, level) {
  if (String(block.id) === HIDDEN_SINK) {
    block.entity.persistentData.putInt('water', level)
    block.entity.setChanged()
    return
  }
  // The other sink counters have only these two properties.
  const properties = { facing: String(block.properties.facing), blockstate: String(level) }
  block.set(block.id, properties)
}

// Cozy Home's own tap needs water or a waterloggable block under the sink and says
// nothing without it, and most woods have no tap at all. This script runs every tap
// that the mod can't: one level every three seconds until full or turned off. The
// oak sink with water under it keeps the mod's own tap.
const $Waterloggable = Java.loadClass('net.minecraft.world.level.block.SimpleWaterloggedBlock')
const OAK_SINK = 'cozy_home:oak_sink_counter'
const fillingSinks = {}
const SINK_STEP_TICKS = 10
const SINK_STEPS_PER_LEVEL = 6

function hasWaterBelow(block) {
  var below = block.down
  return String(below.id) === 'minecraft:water' || below.blockState.block instanceof $Waterloggable
}

// A flag of its own: the mod's tick switches its 'on' flag off when there is no water below.
function isTapOn(block) {
  return block.entity.persistentData.getBoolean('tap')
}

function setTap(block, on) {
  block.entity.persistentData.putBoolean('tap', on)
  block.entity.setChanged()
}

function fillFromTap(server, level, x, y, z, id, key) {
  if (fillingSinks[key]) return
  fillingSinks[key] = true
  var steps = 0
  var step = () => {
    var block = level.getBlock(x, y, z)
    if (String(block.id) !== id || !isTapOn(block) || getSinkWater(block) >= 3) {
      if (String(block.id) === id) setTap(block, false)
      delete fillingSinks[key]
      return
    }
    server.runCommandSilent('execute in ' + level.dimension + ' run particle minecraft:falling_water ' +
      (x + 0.5) + ' ' + (y + 1.1) + ' ' + (z + 0.5) + ' 0.05 0.05 0.05 0 4')
    if (++steps % SINK_STEPS_PER_LEVEL === 0) setSinkWater(block, getSinkWater(block) + 1)
    server.scheduleInTicks(SINK_STEP_TICKS, step)
  }
  server.scheduleInTicks(SINK_STEP_TICKS, step)
}

function useTap(event) {
  var block = event.block
  var id = String(block.id)
  if (id === OAK_SINK && hasWaterBelow(block)) return
  var level = block.level
  var x = block.x
  var y = block.y
  var z = block.z
  var key = level.dimension + ' ' + x + ' ' + y + ' ' + z
  var on = !isTapOn(block)
  setTap(block, on)
  fixtureSound(event, 'cozy_home:sink_turned_on')
  if (on) fillFromTap(event.server, level, x, y, z, id, key)
  event.cancel()
}

BlockEvents.rightClicked(['scp_ultimate:water_cooler', 'scp_ultimate:water_cooler_upper'], event => {
  if (String(event.item.id) !== 'minecraft:glass_bottle') return
  exchangeHeld(event, fixtureWaterBottle())
  fixtureSound(event, 'minecraft:item.bottle.fill')
  event.cancel()
})

BlockEvents.rightClicked(SINK_WOODS.map(wood => 'cozy_home:' + wood + '_sink_counter'), event => {
  var held = String(event.item.id)
  if (held === 'minecraft:air') {
    if (String(event.hand) === 'MAIN_HAND') useTap(event)
    return
  }
  var level = getSinkWater(event.block)
  if (held === 'minecraft:glass_bottle') {
    if (level > 0) {
      setSinkWater(event.block, level - 1)
      exchangeHeld(event, fixtureWaterBottle())
      fixtureSound(event, 'minecraft:item.bottle.fill')
    }
  } else if (held === 'minecraft:bucket') {
    if (level === 3) {
      setSinkWater(event.block, 0)
      exchangeHeld(event, Item.of('minecraft:water_bucket'))
      fixtureSound(event, 'minecraft:item.bucket.fill')
    }
  } else if (held === 'minecraft:water_bucket') {
    if (level < 3) {
      setSinkWater(event.block, 3)
      exchangeHeld(event, Item.of('minecraft:bucket'))
      fixtureSound(event, 'minecraft:item.bucket.empty')
    }
  } else if (isWaterBottle(event.item)) {
    if (level < 3) {
      setSinkWater(event.block, level + 1)
      exchangeHeld(event, Item.of('minecraft:glass_bottle'))
      fixtureSound(event, 'minecraft:item.bottle.empty')
    }
  } else {
    return
  }
  // A container never also toggles the tap or places water beside the sink.
  event.cancel()
})
