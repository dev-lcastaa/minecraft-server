// Drives the generated server script against a minimal stand-in for KubeJS.
const fs = require('fs')
const vm = require('vm')
const assert = require('assert')

const handlers = {drops: {}}
let loaded = true
const world = {}
const data = new Map()
const popped = []
const context = {
  Java: {loadClass: () => ({UP: 'up'})},
  Ingredient: {of: tag => ({test: item => tag === '#forge:tools/knives' && item.id === 'test:knife'})},
  Item: {of: (id, count = 1) => ({id, count})},
  BlockEvents: {rightClicked: fn => { handlers.click = fn }, placed: (id, fn) => { handlers.placed = fn }},
  ServerEvents: {tick: fn => { handlers.tick = fn }, recipes: fn => { handlers.recipes = fn }, tags: (type, fn) => { handlers.tags = fn }},
  EntityEvents: {drops: (type, fn) => { handlers.drops[type] = fn }},
}
vm.runInNewContext(fs.readFileSync(process.argv[2], 'utf8'), context)
const config = context.bacData

const key = (x, y, z) => `${x},${y},${z}`
function block(x, y, z) {
  const here = () => world[key(x, y, z)] || {id: 'minecraft:air', facing: null}
  return {
    pos: {x, y, z},
    get id() { return here().id },
    get properties() { return {get: name => name == 'lit' ? here().lit : here().facing} },
    get up() { return block(x, y + 1, z) },
    get down() { return block(x, y - 1, z) },
    blockState: {isFaceSturdy: () => true},
    set: (id, props) => { world[key(x, y, z)] = {id, facing: props ? props.facing : null} },
    popItem: stack => popped.push(stack),
  }
}

function click(target, itemId, {creative = false, face = 'up', hand = 'MAIN_HAND'} = {}) {
  const item = {id: itemId, count: 2, damage: 0,
    is: () => { throw new Error('ItemStack.is is ambiguous in Rhino') },
    isDamageableItem: () => true, hurt: amount => { item.damage += amount; return false },
    shrink: n => { item.count -= n }, setDamageValue: () => {}}
  const event = {
    hand, item, block: target, cancelled: false,
    facing: {getSerializedName: () => face},
    level: {dimension: 'minecraft:overworld', random: null},
    player: {isCreative: () => creative, swing: () => {}, getDirection: () => ({getSerializedName: () => 'east'})},
    server: {runCommandSilent: () => {}, persistentData: {
      getInt: k => data.get(k) || 0, putInt: (k, v) => data.set(k, v), remove: k => data.delete(k),
      putString: (k, v) => data.set(k, v), getString: k => data.get(k) || ''}},
    cancel: () => { event.cancelled = true },
  }
  handlers.click(event)
  return event
}

const totals = {}
for (const [carcass, blocks] of Object.entries(config.carcasses)) {
  // Hang it, then cut every stage until only the hook is left.
  world[key(0, 5, 0)] = {id: 'butchersdelight:hook', facing: 'west'}
  const hung = click(block(0, 5, 0), carcass, {face: 'north'})
  assert(hung.cancelled)
  assert.strictEqual(hung.item.count, 1, 'hanging uses one carcass')
  assert.deepStrictEqual(world[key(0, 5, 0)], {id: blocks.hooked, facing: 'west'})
  popped.length = 0
  let stages = 0
  while (block(0, 5, 0).id !== 'butchersdelight:hook') {
    const before = block(0, 5, 0).id
    for (let cut = 1; cut < 4; cut++) {
      click(block(0, 5, 0), 'test:knife')
      assert.strictEqual(block(0, 5, 0).id, before, 'three cuts do not finish a stage')
    }
    const last = click(block(0, 5, 0), 'test:knife')
    assert.strictEqual(last.item.damage, 1)
    assert(++stages <= 5)
  }
  assert.strictEqual(block(0, 5, 0).properties.get(), 'west', 'the hook keeps its facing')
  assert.strictEqual(data.size, 0)
  totals[carcass] = popped.reduce((sum, s) => (sum[s.id] = (sum[s.id] || 0) + s.count, sum), {})

  // Lay it on the ground and cut it once through.
  delete world[key(3, 0, 0)]
  delete world[key(3, 1, 0)]
  world[key(3, 0, 0)] = {id: 'minecraft:stone'}
  assert(!click(block(3, 0, 0), carcass, {face: 'north'}).cancelled, 'only the top face places')
  assert(click(block(3, 0, 0), carcass).cancelled)
  assert.deepStrictEqual(world[key(3, 1, 0)], {id: blocks.floor, facing: 'east'})
  popped.length = 0
  for (let cut = 0; cut < 4; cut++) click(block(3, 1, 0), 'test:knife', {creative: true})
  assert.strictEqual(block(3, 1, 0).id, 'minecraft:air')
  assert(popped.length > 0)
}

// The roaster: Butcher's Delight's is swapped for ours as it is placed.
world[key(9, 1, 0)] = {id: 'butchersdelight:roaster', facing: 'south'}
handlers.placed({block: block(9, 1, 0)})
assert.deepStrictEqual(world[key(9, 1, 0)], {id: config.roast.spit, facing: 'south'})

// One placed earlier is swapped on the first click, which keeps the carcass.
world[key(9, 1, 0)] = {id: 'butchersdelight:roaster', facing: 'south'}
const swapped = click(block(9, 1, 0), 'butchersdelight:dead_cow')
assert(swapped.cancelled)
assert.strictEqual(swapped.item.count, 2)
assert.strictEqual(block(9, 1, 0).id, config.roast.spit)
assert(!click(block(9, 1, 0), 'test:knife').cancelled, 'nothing to carve on an empty spit')

const server = {tickCount: 20, runCommandSilent: () => {}, persistentData: {
  getString: k => data.get(k) || '', putString: (k, v) => data.set(k, v)},
  getAllLevels: () => [{dimension: "minecraft:overworld", getBlock: (x, y, z) => block(x, y, z), isLoaded: () => loaded}]}
const tick = times => { for (let i = 0; i < times; i++) handlers.tick({server}) }
const roasts = {}
for (const [carcass, raw] of Object.entries(config.roast.carcasses)) {
  data.clear()
  world[key(9, 1, 0)] = {id: config.roast.spit, facing: 'north'}
  world[key(9, 0, 0)] = {id: 'minecraft:campfire', facing: 'north', lit: 'false'}
  const put = click(block(9, 1, 0), carcass)
  assert(put.cancelled)
  assert.strictEqual(put.item.count, 1)
  assert.strictEqual(block(9, 1, 0).id, raw)
  assert(!click(block(9, 1, 0), 'test:knife').cancelled, 'raw roasts are not carved')
  tick(20)
  assert.strictEqual(block(9, 1, 0).id, raw, 'no fire, no roast')
  world[key(9, 0, 0)].lit = 'true'
  loaded = false
  tick(20)
  assert.strictEqual(block(9, 1, 0).id, raw, 'unloaded roasts wait')
  loaded = true
  tick(config.roast.ticks / 20 - 1)
  assert.strictEqual(block(9, 1, 0).id, raw)
  tick(1)
  assert.strictEqual(block(9, 1, 0).id, config.roast.raw[raw])
  popped.length = 0
  let cuts = 0
  while (block(9, 1, 0).id !== config.roast.spit) {
    assert(click(block(9, 1, 0), 'test:knife').cancelled)
    assert(++cuts <= 20)
  }
  roasts[carcass] = popped.reduce((sum, s) => (sum[s.id] = (sum[s.id] || 0) + s.count, sum), {})
  tick(1)
  assert.strictEqual(data.get('bacRoasting'), '[]')
}
assert(roasts['butchersdelight:dead_cow']['minecraft:cooked_beef'] > 0)
assert(roasts['butchersdelight:deadstrider']['kubejs:cooked_strider_slice'] === 3)

// Other items and the off hand are ignored.
world[key(0, 5, 0)] = {id: 'kubejs:hooked_bison', facing: 'north'}
assert(!click(block(0, 5, 0), 'minecraft:stick').cancelled)
assert(!click(block(0, 5, 0), 'test:knife', {hand: 'OFF_HAND'}).cancelled)

function die(type, ids, {baby = false, tame = false} = {}) {
  const drops = ids.map(id => ({item: {id}}))
  drops.removeIf = test => { for (let i = drops.length - 1; i >= 0; i--) if (test(drops[i])) drops.splice(i, 1) }
  handlers.drops[type]({entity: {isBaby: () => baby, isTame: () => tame}, drops,
    addDrop: stack => drops.push({item: stack})})
  return drops.map(d => d.item.id)
}
assert.deepStrictEqual(die('alexsmobs:bison', ['alexsdelight:raw_bison', 'alexsmobs:bison_fur', 'minecraft:saddle']),
  ['minecraft:saddle', 'kubejs:dead_bison'])
assert.deepStrictEqual(die('alexsmobs:gazelle', ['minecraft:mutton', 'alexsmobs:gazelle_horn', 'mod:anything']),
  ['kubejs:dead_gazelle'])
assert.deepStrictEqual(die('alexsmobs:moose', ['alexsmobs:moose_ribs'], {baby: true}), ['alexsmobs:moose_ribs'])
assert.deepStrictEqual(die('alexsmobs:kangaroo', ['alexsmobs:kangaroo_meat'], {tame: true}), ['alexsmobs:kangaroo_meat'])
assert(totals['kubejs:dead_gazelle']['alexsmobs:gazelle_horn'] === 1)

const made = []
handlers.recipes({custom: json => ({id: id => made.push([id, json])})})
assert.strictEqual(made.length, Object.keys(config.recipes).length)
handlers.tags({add: (tag, ids) => assert(ids.length > 0, tag)})

console.log(JSON.stringify(totals))
