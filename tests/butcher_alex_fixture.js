// Drives the generated server script against a minimal stand-in for KubeJS.
const fs = require('fs')
const vm = require('vm')
const assert = require('assert')

const handlers = {drops: {}}
const world = {}
const data = new Map()
const popped = []
const context = {
  Java: {loadClass: () => ({UP: 'up'})},
  Ingredient: {of: tag => ({test: item => tag === '#forge:tools/knives' && item.id === 'test:knife'})},
  Item: {of: (id, count = 1) => ({id, count})},
  BlockEvents: {rightClicked: fn => { handlers.click = fn }},
  ServerEvents: {recipes: fn => { handlers.recipes = fn }, tags: (type, fn) => { handlers.tags = fn }},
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
    get properties() { return {get: () => here().facing} },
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
      getInt: k => data.get(k) || 0, putInt: (k, v) => data.set(k, v), remove: k => data.delete(k)}},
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
