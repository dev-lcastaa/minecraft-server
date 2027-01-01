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
  const block = event.block
  event.server.runCommandSilent('execute in ' + block.level.dimension + ' run playsound ' + sound +
    ' block @a ' + block.x + ' ' + block.y + ' ' + block.z)
}

function setSinkWater(block, level) {
  // Sink counters have only these two properties.
  const properties = { facing: String(block.properties.facing), blockstate: String(level) }
  block.set(block.id, properties)
}

BlockEvents.rightClicked(['scp_ultimate:water_cooler', 'scp_ultimate:water_cooler_upper'], event => {
  if (String(event.item.id) !== 'minecraft:glass_bottle') return
  exchangeHeld(event, fixtureWaterBottle())
  fixtureSound(event, 'minecraft:item.bottle.fill')
  event.cancel()
})

BlockEvents.rightClicked(SINK_WOODS.map(wood => 'cozy_home:' + wood + '_sink_counter'), event => {
  const held = String(event.item.id)
  const level = Number(String(event.block.properties.blockstate))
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
