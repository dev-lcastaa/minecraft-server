const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const root = process.argv[2];
const rewardTiers = JSON.parse(fs.readFileSync(root + '/server-config/kubejs/config/craving_reward_tiers.json', 'utf8'));
const categories = ['sweet', 'healthy', 'meaty', 'fishy', 'gross', 'fancy', 'hearty', 'raw'];
const configured = {
  sweet: ['minecraft:cookie', 'farmersdelight:tomato_sauce', 'farmersdelight:honey_glazed_ham',
    'delightful:mutton_pie_slice', 'new_mod:inedible_candy'],
  fishy: ['minecraft:cod'],
  raw: ['minecraft:cod'],
  meaty: ['minecraft:cooked_beef'],
  hearty: ['minecraft:rabbit_stew']
};
const fd = {fishy: ['farmersdelight:fish_stew'], hearty: ['farmersdelight:fish_stew'],
  raw: ['farmersdelight:cod_slice']};
const config = {CFG_FD_toggle: {get: () => true}};
categories.forEach(category => {
  config['CFG_' + category + '_foods'] = {get: () => configured[category] || []};
  config['CFG_FD_' + category + '_foods'] = {get: () => fd[category] || []};
});
function food(nutrition, meat = false) {
  return {getNutrition: () => nutrition, isMeat: () => meat};
}
const items = {
  'minecraft:cookie': food(2),
  'minecraft:cod': food(2, true),
  'minecraft:cooked_cod': food(5, true),
  'minecraft:cooked_beef': food(8, true),
  'minecraft:rabbit_stew': food(10),
  'supplementaries:candy': food(2),
  'supplementaries:pancake': null,
  'farmersdelight:fish_stew': food(12),
  'farmersdelight:cod_slice': food(1),
  'miners_delight:fish_stew_cup': food(6),
  'new_mod:vegetable_soup': food(8),
  'new_mod:spider_stew': food(8),
  'new_mod:golden_truffle_platter': food(12),
  'new_mod:chocolate_pudding': food(10),
  'new_mod:hidden_food': food(3),
  'new_mod:unusual_animation_food': food(6),
  'new_mod:raw_trout': food(3),
  'new_mod:milk': null,
  'farmersrespite:coffee': null,
  'farmersrespite:purulent_tea': null,
  'farmersrespite:green_tea_cookie': food(2),
  'farmersrespite:coffee_cake_slice': food(3),
  'farmersrespite:green_tea_leaves': food(1),
  'abnormals_delight:cherry_cream_soda': null,
  'mekanismdelight:singular_shake': food(6),
  'delightful:mutton_pie_slice': food(5),
  'farmersdelight:honey_glazed_ham': null,
  'farmersdelight:tomato_sauce': food(3),
  'create:wheat_flour': food(2),
  'new_mod:cookie_dough': food(3),
  'new_mod:uncooked_chicken_stew': food(12),
  'new_mod:inedible_candy': null,
  'new_mod:donut': food(3),
  'alexscaves:sweetish_fish_red': food(3),
  'alexscaves:slam': food(6, true),
  'alexscaves:spelunkie': food(2),
  'alexscaves:frostmint': food(1),
  'alexscaves:cooked_lanternfish': food(5),
  'scp_ultimate:drink_4': null,
  'scp_ultimate:drink_6': null,
  'scp_ultimate:drink_20': null,
  'new_mod:fruit_glazed_duck': food(10, true),
  'new_mod:raw_tagged_fillet': food(4),
  'new_mod:untagged_haunch': food(4, true),
  'butchersdelightfoods:coockedbeeftenderloin': food(8, true),
  'butchersdelightfoods:beeftenderloin': food(5),
  'new_mod:rotten_meat': food(4, true),
  'alexsmobs:fish_oil': food(1),
  'minecraft:potion': null,
  'new_mod:warped_potion': null,
  'minecraft:cake': null,
  'new_mod:pie': null,
  'minecraft:pumpkin_pie': null,
  'minecraft:stone': null,
  'kubejs:chicken_alfredo': food(0),
  'new_mod:strong_tea': null,
  'new_mod:long_tea': null,
  'dungeonsdelight:logo_item': food(1),
  'scp_ultimate:fine_syringe': food(1),
  'scp_ultimate:scp_008_syringe': food(1),
  'scp_ultimate:scp_420_j': food(1),
  'scp_ultimate:scp_500': food(1),
  'scp_ultimate:syringe': food(1),
  'scp_ultimate:very_fine_syringe': food(1),
  'supplementaries:soap': food(1)
};
const placeable = new Set(['minecraft:cake', 'new_mod:pie', 'supplementaries:pancake', 'farmersdelight:honey_glazed_ham']);
const drinks = new Set(['new_mod:milk', 'farmersrespite:coffee', 'farmersrespite:purulent_tea',
  'abnormals_delight:cherry_cream_soda', 'scp_ultimate:drink_4', 'scp_ultimate:drink_6', 'scp_ultimate:drink_20',
  'new_mod:strong_tea', 'new_mod:long_tea']);
let tagHandler;
// As in game, Ingredient cannot see item tags while the tag event is still building them.
let building = false;
const inRawFishes = id => id === 'new_mod:raw_tagged_fillet';
let loaded;
let tooltip;
let tick;
const tags = {};
const logs = [];
const stacks = {};
Object.keys(items).forEach(id => {
  stacks[id] = {
    id, isEmpty: () => false,
    getUseAnimation: () => drinks.has(id) || id.includes('potion') ? 'DRINK' : 'EAT',
    item: {
      id, isEdible: () => items[id] !== null,
      getFoodProperties: () => items[id]
    }
  };
});
let craving = 'Fishy';
let main = stacks['minecraft:stone'];
let offhand = main;
const chimes = [];
const context = {
  JsonIO: {read: path => {
    assert.equal(String(path), 'kubejs/config/craving_reward_tiers.json');
    return new Map(Object.entries(rewardTiers));
  }},
  global: {lunchBasketPlaceableFood: item => placeable.has(item.id)},
  Java: {loadClass: name => {
    if (name.endsWith('ConfigFileFoods')) return {SERVER: config};
    if (name.endsWith('CravingsModVariables')) return {PLAYER_VARIABLES: 'capability'};
    if (name.endsWith('ForgeRegistries')) return {SOUND_EVENTS: {getValue: location => {
      assert.equal(location.id, 'minecraft:block.amethyst_block.resonate');
      return location.id;
    }}};
    if (name.endsWith('ResourceLocation')) return function(id) { this.id = id; };
    throw Error(name);
  }},
  ServerEvents: {
    tags: (type, callback) => { assert.equal(type, 'item'); tagHandler = callback; },
    loaded: callback => { loaded = callback; }
  },
  ItemEvents: {
    tooltip: callback => callback({addAdvancedToAll: handler => { tooltip = handler; }})
  },
  Item: {getTypeList: () => Object.keys(items), of: id => stacks[id]},
  Ingredient: {of: tag => ({
    test: stack => !building && ((tag === '#forge:raw_fishes' && inRawFishes(stack.id)) ||
      (tags[tag.slice(1)] || []).includes(stack.id)),
    itemIds: {
      forEach: callback => (tags[tag.slice(1)] || []).forEach(callback),
      size: () => (tags[tag.slice(1)] || []).length
    }
  })},
  Client: {player: {
    getProfile: () => ({getId: () => 'player-one'}),
    getCapability: () => ({orElse: () => ({current_craving: craving})}),
    getMainHandItem: () => main,
    getOffhandItem: () => offhand,
    playSound: (sound, volume, pitch) => { chimes.push(sound); assert.equal(volume, 1); assert.equal(pitch, 1); }
  }},
  ClientEvents: {tick: callback => { tick = callback; }},
  Text: {translate: (...values) => ({values, green() { return this; }, gray() { return this; }})},
  console: {info: message => logs.push(message), warn: message => logs.push(message)}
};
vm.createContext(context);
function run(path) { vm.runInContext(fs.readFileSync(root + '/' + path, 'utf8'), context); }
run('server-config/kubejs/server_scripts/craving_foods.js');
function reload() {
  Object.keys(tags).forEach(tag => delete tags[tag]);
  tags['cravings:raw'] = ['minecraft:cod'];
  tags['cravings:sweet'] = ['new_mod:inedible_candy'];
  building = true;
  tagHandler({
    get: tag => ({getObjectIds: () => Object.keys(items).filter(id => tag === 'forge:raw_fishes' && inRawFishes(id))}),
    removeAll: tag => { tags[tag] = []; },
    add: (tag, ids) => { tags[tag] = [...(tags[tag] || []), ...Array.from(ids)]; }
  });
  building = false;
  loaded();
}
reload();
assert.ok(tags['cravings:foods'].includes('minecraft:pumpkin_pie'), 'Place-to-eat whole pies stay meals');
const excluded = ['minecraft:stone', 'supplementaries:pancake', 'minecraft:potion', 'new_mod:warped_potion', 'minecraft:cod',
  'farmersdelight:cod_slice', 'new_mod:raw_trout', 'farmersrespite:green_tea_leaves',
  'farmersdelight:tomato_sauce', 'create:wheat_flour', 'new_mod:cookie_dough',
  'new_mod:uncooked_chicken_stew', 'new_mod:inedible_candy', 'new_mod:raw_tagged_fillet',
  'new_mod:untagged_haunch', 'butchersdelightfoods:beeftenderloin', 'new_mod:rotten_meat', 'alexsmobs:fish_oil',
  'dungeonsdelight:logo_item', 'scp_ultimate:fine_syringe', 'scp_ultimate:scp_008_syringe',
  'scp_ultimate:scp_420_j', 'scp_ultimate:scp_500', 'scp_ultimate:syringe',
  'scp_ultimate:very_fine_syringe', 'supplementaries:soap'];
const raw = ['minecraft:cod', 'farmersdelight:cod_slice', 'new_mod:raw_trout', 'new_mod:raw_tagged_fillet',
  'new_mod:untagged_haunch', 'butchersdelightfoods:beeftenderloin'];
const edible = Object.keys(items).filter(id => !excluded.includes(id));
assert.deepEqual([...tags['cravings:foods']].sort(), edible.sort());
assert.ok(tags['cravings:sweet'].includes('supplementaries:candy'));
assert.ok(!tags['cravings:foods'].includes('supplementaries:pancake'));
assert.ok(tags['cravings:reward_tier_1'].includes('minecraft:cooked_cod'));
assert.equal(tags['cravings:reward_tier_3'].includes('farmersdelight:fish_stew'),
  rewardTiers['farmersdelight:fish_stew'] === 'tier_3');
assert.equal(tags['cravings:reward_tier_1'].includes('minecraft:cooked_beef'),
  rewardTiers['minecraft:cooked_beef'] === 'tier_1');
assert.equal(tags['cravings:reward_tier_1'].includes('miners_delight:fish_stew_cup'),
  rewardTiers['miners_delight:fish_stew_cup'] === 'tier_1');
assert.ok(tags['cravings:fishy'].includes('minecraft:cooked_cod'));
assert.ok(!tags['cravings:meaty'].includes('new_mod:raw_trout'));
for (const id of edible) {
  assert.ok(categories.some(category => tags['cravings:' + category].includes(id)), id);
  assert.equal(['tier_1', 'tier_2', 'tier_3', 'tier_4']
    .filter(tier => tags['cravings:reward_' + tier].includes(id)).length, 1);
}
assert.ok(tags['cravings:gross'].includes('new_mod:spider_stew'));
assert.ok(tags['cravings:fancy'].includes('new_mod:golden_truffle_platter'));
assert.ok(tags['cravings:sweet'].includes('new_mod:chocolate_pudding'));
assert.deepEqual([...tags['cravings:raw']].sort(), [...raw].sort(), 'Raw meat and fish satisfy only the Raw craving');
assert.ok(raw.every(id => tags['cravings:reward_tier_1'].includes(id)), 'Raw foods receive T1 reward scaling');
assert.equal(context.cravingRewardTier('minecraft:cookie', false, false), rewardTiers['minecraft:cookie']);
assert.equal(context.cravingRewardTier('new_mod:strong_tea', true, false), 'tier_2');
assert.equal(context.cravingRewardTier('new_mod:long_tea', true, false), 'tier_1');
assert.equal(context.cravingRewardTier('new_mod:unlisted_meal', false, false), 'tier_1');
for (const id of excluded) {
  assert.ok(!Object.entries(tags).some(([tag, values]) => values.includes(id) &&
    !(raw.includes(id) && (tag === 'cravings:raw' || tag === 'cravings:reward_tier_1'))),
  id + ' must have no meal craving tags');
}
for (const id of ['farmersrespite:green_tea_cookie', 'farmersrespite:coffee_cake_slice',
  'abnormals_delight:cherry_cream_soda', 'mekanismdelight:singular_shake', 'new_mod:donut']) {
  assert.ok(tags['cravings:sweet'].includes(id), id);
  assert.ok(!tags['cravings:healthy'].includes(id), id + ' is dessert, not a vegetable');
}
assert.ok(tags['cravings:healthy'].includes('farmersrespite:coffee'));
assert.ok(tags['cravings:healthy'].includes('new_mod:milk'));
assert.ok(tags['cravings:gross'].includes('farmersrespite:purulent_tea'));
for (const id of ['delightful:mutton_pie_slice', 'farmersdelight:honey_glazed_ham', 'new_mod:fruit_glazed_duck']) {
  assert.ok(tags['cravings:meaty'].includes(id), id);
  assert.ok(!tags['cravings:sweet'].includes(id), id + ' is savory despite its garnish');
}
assert.ok(tags['cravings:meaty'].includes('butchersdelightfoods:coockedbeeftenderloin'));
assert.ok(tags['cravings:sweet'].includes('alexscaves:sweetish_fish_red'));
assert.ok(!tags['cravings:fishy'].includes('alexscaves:sweetish_fish_red'));
assert.ok(tags['cravings:sweet'].includes('alexscaves:frostmint'));
assert.ok(tags['cravings:sweet'].includes('alexscaves:spelunkie'));
assert.ok(tags['cravings:meaty'].includes('alexscaves:slam'));
assert.ok(tags['cravings:fishy'].includes('alexscaves:cooked_lanternfish'));
assert.ok(tags['cravings:gross'].includes('scp_ultimate:drink_4'));
assert.ok(!tags['cravings:healthy'].includes('scp_ultimate:drink_4'));
assert.ok(tags['cravings:healthy'].includes('scp_ultimate:drink_6'));
assert.ok(tags['cravings:fishy'].includes('scp_ultimate:drink_20'));
assert.ok(logs.some(message => message.includes('uncategorized') && message.includes('hidden_food')));
const first = JSON.stringify(tags);
reload();
assert.equal(JSON.stringify(tags), first);
tags['cravings:foods'] = tags['cravings:foods'].filter(id => id !== 'new_mod:hidden_food');
assert.throws(loaded, /not in food tag/);
reload();
tags['cravings:reward_tier_2'].push('minecraft:cooked_cod');
assert.throws(loaded, /coverage validation failed/);
reload();
tags['cravings:raw'].push('minecraft:cooked_cod');
assert.throws(loaded, /cooked_cod \(raw tag mismatch\), minecraft:cooked_cod \(raw item in a meal tag\)/);
reload();
tags['cravings:raw'] = tags['cravings:raw'].filter(id => id !== 'butchersdelightfoods:beeftenderloin');
assert.throws(loaded, /beeftenderloin \(raw tag mismatch\)/);
reload();
tags['cravings:raw'] = [];
assert.throws(loaded, /empty raw registry/);
reload();
tags['cravings:foods'] = [];
assert.throws(loaded, /empty food registry/);
reload();
run('client-config/kubejs/client_scripts/craving_feedback.js');
function hover(id) {
  const lines = [];
  tooltip(stacks[id], false, {add: line => lines.push(line)});
  return lines;
}
tick();
main = stacks['minecraft:cooked_cod'];
tick();
assert.equal(chimes.length, 1);
for (let i = 0; i < 100; i++) tick();
assert.equal(chimes.length, 1, 'Holding a food must not ring every tick');
assert.equal(hover('farmersdelight:fish_stew').length, 2);
assert.equal(chimes.length, 2);
for (let i = 0; i < 100; i++) { hover('farmersdelight:fish_stew'); tick(); }
assert.equal(chimes.length, 2, 'Stationary hover must not repeat');
hover('minecraft:stone');
hover('minecraft:cooked_cod');
assert.equal(chimes.length, 3);
hover('farmersdelight:fish_stew');
assert.equal(chimes.length, 3, 'Shared cooldown applies to hover and held notifications');
craving = 'None';
assert.equal(hover('minecraft:cooked_cod').length, 0);
for (let i = 0; i < 41; i++) tick();
craving = 'Sweet';
main = stacks['minecraft:stone'];
offhand = stacks['supplementaries:candy'];
tick();
assert.equal(chimes.length, 4, 'Offhand matching food must ring');
craving = 'Raw';
const rawTooltip = hover('minecraft:cod');
assert.equal(rawTooltip.length, 2, 'Raw meat shows its XP multiplier without scaling nausea duration');
assert.equal(rawTooltip[1].values[0], 'serverfixes.craving.xp', 'Raw tooltip labels the multiplier as XP');
assert.equal(hover('farmersdelight:tomato_sauce').length, 0, 'Non-meat ingredients must not match Raw');
assert.equal(hover('minecraft:cooked_cod').length, 0, 'Meals must not match Raw');
tags['cravings:fishy'].push('kubejs:chicken_alfredo');
tags['cravings:fancy'].push('kubejs:chicken_alfredo');
tags['cravings:sweet'].push('kubejs:chicken_alfredo');
for (const category of ['Fishy', 'Fancy']) {
  craving = category;
  assert.equal(hover('kubejs:chicken_alfredo').length, 2, category + ' has no level-II effect');
}
craving = 'Sweet';
const tierFourTooltip = hover('kubejs:chicken_alfredo');
assert.equal(tierFourTooltip.length, 3);
assert.equal(tierFourTooltip[2].values[0], 'serverfixes.craving.level_two');
context.Client.player = null;
tick();
assert.equal(hover('minecraft:cod').length, 0, 'Disconnected and menu tooltips must not ring');
console.log('Craving registry and client feedback fixtures passed');
