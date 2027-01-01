// Runs the water fixture and off-hand totem KubeJS scripts against small stubs.
const fs = require('fs')
const assert = require('assert')
const root = __dirname + '/../server-config/kubejs/'

const stack = (id, count = 1, potion) => ({
  id, count, nbt: potion ? { getString: () => potion } : null, shrink(n) { this.count -= n }
})

// --- sinks and water cooler ---
const handlers = []
const BlockEvents = { rightClicked: (ids, fn) => handlers.push({ ids: [].concat(ids), fn }) }
const Item = { of: (id, nbt) => Object.assign(stack(id), { tag: nbt }) }
class Waterloggable {}
new Function('BlockEvents', 'Item', 'Java', fs.readFileSync(root + 'server_scripts/water_fixtures.js', 'utf8'))(
  BlockEvents, Item, { loadClass: () => Waterloggable })

function click(blockId, level, held, potion, creative = false) {
  const block = { id: blockId, x: 0, y: 0, z: 0, level: { dimension: 'minecraft:overworld' },
    properties: { facing: 'north', blockstate: String(level) },
    set(id, properties) { assert.strictEqual(properties.facing, 'north'); this.properties = properties } }
  const item = stack(held, 1, potion)
  const given = []
  const event = { block, item, cancelled: false, cancel() { this.cancelled = true },
    player: { isCreative: () => creative, give: s => given.push(s) }, server: { runCommandSilent() {} } }
  handlers.filter(h => h.ids.includes(blockId)).forEach(h => h.fn(event))
  return { level: Number(block.properties.blockstate), given, left: item.count, cancelled: event.cancelled }
}

const sink = 'cozy_home:oak_sink_counter'
let r = click(sink, 3, 'minecraft:glass_bottle')
assert.deepStrictEqual([r.level, r.left, r.given[0].id], [2, 0, 'minecraft:potion'])
assert(r.given[0].tag.includes('Purity:2'))
r = click(sink, 0, 'minecraft:glass_bottle')
assert.deepStrictEqual([r.level, r.left, r.given.length, r.cancelled], [0, 1, 0, true])
r = click(sink, 3, 'minecraft:bucket')
assert.deepStrictEqual([r.level, r.given[0].id], [0, 'minecraft:water_bucket'])
r = click(sink, 2, 'minecraft:bucket')
assert.deepStrictEqual([r.level, r.given.length], [2, 0])
r = click(sink, 0, 'minecraft:water_bucket')
assert.deepStrictEqual([r.level, r.given[0].id], [3, 'minecraft:bucket'])
r = click(sink, 1, 'minecraft:potion', 'minecraft:water')
assert.deepStrictEqual([r.level, r.given[0].id], [2, 'minecraft:glass_bottle'])
assert.strictEqual(click(sink, 1, 'minecraft:potion', 'minecraft:healing').cancelled, false)
assert.strictEqual(click(sink, 1, 'minecraft:air').cancelled, false)
r = click(sink, 3, 'minecraft:glass_bottle', null, true)
assert.deepStrictEqual([r.level, r.left, r.given.length], [2, 1, 0])
r = click('scp_ultimate:water_cooler_upper', 0, 'minecraft:glass_bottle')
assert.deepStrictEqual([r.given[0].id, r.left, r.cancelled], ['minecraft:potion', 0, true])

// The tap on a wood the mod left without one.
function tap(id, below) {
  const data = {}
  const queue = []
  const block = { id, x: 0, y: 0, z: 0, properties: { facing: 'north', blockstate: '0' },
    down: { id: below, blockState: { block: {} } },
    entity: { setChanged() {}, persistentData: {
      getBoolean: k => !!data[k], putBoolean: (k, v) => { data[k] = v },
      getInt: k => data[k] || 0, putInt: (k, v) => { data[k] = v } } },
    set(unused, properties) { this.properties = properties } }
  block.level = { dimension: 'minecraft:overworld', getBlock: () => block }
  const event = { block, item: stack('minecraft:air'), hand: 'MAIN_HAND', cancelled: false,
    cancel() { this.cancelled = true }, player: {},
    server: { runCommandSilent() {}, scheduleInTicks: (t, fn) => queue.push(fn) } }
  handlers.filter(h => h.ids.includes(id)).forEach(h => h.fn(event))
  // Bamboo's own tap turns the flag on after the script has seen the click.
  if (id.includes('bamboo')) data.on = true
  for (let i = 0; i < 100 && queue.length; i++) queue.shift()()
  return { level: Number(block.properties.blockstate), hidden: data.water || 0, cancelled: event.cancelled, on: !!data.on }
}
assert.deepStrictEqual(tap('cozy_home:spruce_sink_counter', 'minecraft:water'),
  { level: 3, hidden: 0, cancelled: true, on: false })
assert.strictEqual(tap('cozy_home:spruce_sink_counter', 'minecraft:stone').level, 0)
assert.strictEqual(tap('cozy_home:oak_sink_counter', 'minecraft:water').cancelled, false)
assert.strictEqual(tap('cozy_home:bamboo_sink_counter', 'minecraft:water').hidden, 3)

// --- off-hand totems ---
let hurt
const scheduled = []
const slots = []
const loadout = { activeOffhand: 0, dirty: false, offhandStore: {
  getStackInSlot: i => slots[i], setStackInSlot: (i, s) => { slots[i] = s } } }
class Player {
  constructor(offhand) {
    this.stringUUID = 'p'; this.health = 20; this.maxHealth = 20; this.absorptionAmount = 0
    this.mainHandItem = stack('minecraft:air'); this.offhandItem = offhand
    this.server = { scheduleInTicks: (ticks, fn) => scheduled.push(fn) }
  }
  setItemInHand(hand, s) { this.offhandItem = s }
  isAlive() { return true }
  isRemoved() { return false }
}
const classes = {
  'dev.fallingcloud.betterinventory.inv.PlayerLoadout': { of: () => loadout },
  'net.minecraft.server.level.ServerPlayer': Player,
  'net.minecraft.world.InteractionHand': { OFF_HAND: 'off' }
}
new Function('Java', 'ForgeEvents', fs.readFileSync(root + 'startup_scripts/offhand_totems.js', 'utf8'))(
  { loadClass: name => classes[name] }, { onEvent: (name, fn) => { hurt = fn } })

function hit(totem, amount, use) {
  const lantern = stack('minecraft:lantern')
  slots.splice(0, 4, lantern, stack('minecraft:air'), stack(totem), stack('minecraft:air'))
  loadout.activeOffhand = 0
  const player = new Player(lantern)
  hurt({ entity: player, amount })
  const during = player.offhandItem.id
  if (use) player.offhandItem = slots[2] = stack('minecraft:air')
  scheduled.splice(0).forEach(fn => fn())
  assert.strictEqual(loadout.activeOffhand, 0)
  assert.strictEqual(player.offhandItem, lantern)
  return [during, slots[2].id]
}

const totem = 'minecraft:totem_of_undying'
assert.deepStrictEqual(hit(totem, 30, true), [totem, 'minecraft:air'])
assert.deepStrictEqual(hit(totem, 30, false), [totem, totem])
assert.deepStrictEqual(hit(totem, 5, false), ['minecraft:lantern', totem])
const freezing = 'friendsandfoes:totem_of_freezing'
assert.deepStrictEqual(hit(freezing, 12, false), [freezing, freezing])
console.log('ok')
