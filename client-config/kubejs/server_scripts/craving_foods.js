var $CravingFoodConfig = Java.loadClass('net.dyrohc.cravings.ConfigFileFoods')
var CRAVING_REWARD_TIERS = JsonIO.read('kubejs/config/craving_reward_tiers.json')
var CRAVING_REWARD_UNKNOWN = []
// Cravings 1.2.1 has no "savory" or "drink" craving. Raw is the native raw meat/fish craving, never a meal category.
var CRAVING_CATEGORIES = ['sweet', 'healthy', 'meaty', 'fishy', 'gross', 'fancy', 'hearty']
var CRAVING_EXCLUDED = [
  'dungeonsdelight:logo_item', 'scp_ultimate:fine_syringe', 'scp_ultimate:scp_008_syringe',
  'scp_ultimate:scp_420_j', 'scp_ultimate:scp_500', 'scp_ultimate:syringe',
  'scp_ultimate:very_fine_syringe', 'supplementaries:soap',
  'minecraft:cod', 'minecraft:salmon', 'minecraft:tropical_fish', 'minecraft:pufferfish',
  'minecraft:rabbit', 'minecraft:porkchop', 'minecraft:mutton', 'minecraft:chicken', 'minecraft:beef',
  'minecraft:rotten_flesh', 'minecraft:spider_eye',
  // Disabled in Supplementaries config: placeable but inedible.
  'supplementaries:pancake',
  'delightful:venison_chops', 'delightful:aged_roe',
  'abnormals_delight:duck_fillet', 'abnormals_delight:perch_slice', 'abnormals_delight:pike_slice',
  'abnormals_delight:venison_shanks', 'alexsdelight:bison_mince', 'alexsdelight:kangaroo_shank',
  'alexsdelight:loose_moose_rib', 'endersdelight:shulker_mollusk',
  'dungeonsdelight:ghast_calamari', 'dungeonsdelight:ghast_tentacle', 'dungeonsdelight:silverfish_abdomen',
  'dungeonsdelight:sniffer_shank', 'dungeonsdelight:snifferwurst', 'dungeonsdelight:spider_meat',
  'dungeonsdelight:rotten_tripe', 'dungeonsdelight:spider_extract',
  'miners_delight:arthropod', 'miners_delight:bat_wing', 'miners_delight:glow_squid',
  'miners_delight:silverfish_eggs', 'miners_delight:spider_leg', 'miners_delight:squid',
  'miners_delight:tentacles', 'miners_delight:moss',
  'mynethersdelight:bleeding_tartar', 'mynethersdelight:hoglin_loin', 'mynethersdelight:hoglin_sausage',
  'mynethersdelight:strider_slice', 'oceanic_delight:ancient_fish_eggs',
  'oceanic_delight:glow_squid_tentacles', 'oceanic_delight:salmon_eggs',
  'oceanic_delight:shrimp', 'oceanic_delight:shrimp_slices', 'oceanic_delight:squid_tentacles',
  'farmersdelight:chicken_cuts', 'farmersdelight:bacon', 'farmersdelight:cod_slice',
  'farmersdelight:salmon_slice', 'farmersdelight:mutton_chops', 'farmersdelight:ham',
  'farmersdelight:tomato_sauce', 'farmersdelight:pie_crust', 'festive_delight:sugar_cane', 'delightful:green_tea_leaf',
  'alexsmobs:moose_ribs', 'alexsmobs:lobster_tail', 'alexsmobs:blobfish',
  'alexsmobs:flying_fish', 'alexsmobs:emu_egg', 'alexsmobs:fish_oil',
  'quark:crab_leg', 'alexscaves:trilocaris_tail', 'alexscaves:vesper_wing',
  'alexscaves:licoroot', 'alexscaves:licoroot_vine', 'alexscaves:peppermint_powder',
  'alexscaves:dinosaur_chop', 'alexscaves:lanternfish', 'alexscaves:radgill',
  'alexscaves:sea_pig', 'alexscaves:tripodfish', 'spawn:angler_fish', 'spawn:tuna_chunk',
  'mynethersdelight:ghasmati', 'mynethersdelight:ghasta'
]
var CRAVING_RAW_TAGS = ['forge:raw_meat', 'forge:raw_meats', 'forge:raw_fishes',
  'forge:raw_beef', 'forge:raw_pork', 'forge:raw_mutton', 'forge:raw_chicken',
  'forge:raw_rabbit', 'forge:raw_bacon', 'forge:raw_crab', 'forge:raw_crab_meat',
  'forge:pasta/raw_pasta', 'alexscaves:raw_meats', 'miners_delight:raw_insect_meat']
var CRAVING_RAW_MEAT_TAGS = CRAVING_RAW_TAGS.filter(tag => tag !== 'forge:pasta/raw_pasta')
var CRAVING_FISH = /(^|_)(fish|cod|salmon|trout|perch|pike|catfish|lanternfish|tripodfish|radgill|trilocaris|mussel|tuna|shrimp|prawn|crab|lobster|squid|tentacle|tentacles|calamari|caviar|roe|sushi|seafood)(_|$)/
// Spoiled food and non-meat ingredients never satisfy the Raw craving, even when tagged or named like fish.
var CRAVING_NOT_RAW = /rotten|(^|_)(oil|egg|dough|flour|batter|pasta|noodles?|sauce|crust|powder|extract|lea(f|ves))(_|$)/
// Amendments strips the food value from these whole pies after tags load so they are eaten once placed.
var CRAVING_PLACED_PIES = ['minecraft:pumpkin_pie', 'unusualend:chorus_pie',
  'biomeswevegone:blueberry_pie', 'biomeswevegone:green_apple_pie']
// Ingredient cannot see tags while they are being built, so the tag event collects the raw ones itself.
var CRAVING_BUILDING_RAW_TAGS = null
function cravingInRawTag(stack, tag) {
  return CRAVING_BUILDING_RAW_TAGS ? CRAVING_BUILDING_RAW_TAGS[tag][String(stack.id)] === true :
    Ingredient.of('#' + tag).test(stack)
}
var CRAVING_OVERRIDES = {
  'supplementaries:candy': ['sweet'],
  'minecraft:pumpkin_pie': ['sweet', 'hearty'],
  'delightful:nut_butter_and_jam_sandwich': ['sweet', 'hearty'],
  'delightful:mutton_pie_slice': ['meaty', 'hearty'],
  'delightful:cactus_flesh': ['healthy'],
  'farmersdelight:shepherds_pie': ['meaty', 'hearty'],
  'farmersdelight:honey_glazed_ham': ['meaty', 'hearty'],
  'farmersdelight:pumpkin_slice': ['healthy'],
  'farmersrespite:purulent_tea': ['gross'],
  'farmersrespite:long_purulent_tea': ['gross'],
  'farmersrespite:strong_purulent_tea': ['gross'],
  'oceanic_delight:nautilus_juice': ['fishy'],
  'abnormals_delight:pickerelweed_juice': ['healthy'],
  'biomeswevegone:aloe_vera_juice': ['healthy']
}
// Registry names conceal these foods' contents (native English names and ACFoods were audited).
;['red', 'green', 'yellow', 'blue', 'pink'].forEach(color => {
  CRAVING_OVERRIDES['alexscaves:sweetish_fish_' + color] = ['sweet']
})
CRAVING_OVERRIDES['alexscaves:slam'] = ['meaty', 'hearty']
CRAVING_OVERRIDES['alexscaves:alex_meal'] = ['meaty', 'hearty']
CRAVING_OVERRIDES['alexscaves:soylent_green'] = ['healthy']
CRAVING_OVERRIDES['alexscaves:spelunkie'] = ['sweet']
var CRAVING_SCP_DRINKS = {
  1: ['fancy'], 2: ['gross'], 3: ['fancy'], 4: ['gross'], 5: ['healthy'], 6: ['healthy'],
  7: ['healthy'], 8: ['fancy'], 9: ['gross'], 10: ['gross'], 11: ['meaty'], 12: ['gross'],
  13: ['gross'], 14: ['gross'], 15: ['meaty'], 16: ['gross'], 17: ['gross'], 18: ['gross'],
  19: ['gross'], 20: ['fishy'], 21: ['healthy', 'fancy'], 22: ['gross'], 23: ['gross']
}
Object.keys(CRAVING_SCP_DRINKS).forEach(number => {
  CRAVING_OVERRIDES['scp_ultimate:drink_' + number] = CRAVING_SCP_DRINKS[number]
})
var CRAVING_BIG_DISH = /stew|soup|pasta|noodle|curry|paella|risotto|stroganoff|lasagna|platter|feast|stuffed|shepherd|steak_and|steak_with|breakfast|sinigang|ghoulash|ossobuco|rubaboo|salmagundi|terrine/

function cravingRewardTier(id, drink, raw) {
  if (raw) return 'tier_1'
  if (drink) return /(^|_)strong(_|$)/.test(id.split(':')[1]) ? 'tier_2' : 'tier_1'
  var tier = CRAVING_REWARD_TIERS.get(String(id))
  if (['tier_1', 'tier_2', 'tier_3', 'tier_4'].indexOf(String(tier)) >= 0) return String(tier)
  if (CRAVING_REWARD_UNKNOWN.indexOf(String(id)) < 0) CRAVING_REWARD_UNKNOWN.push(String(id))
  return 'tier_1'
}

function cravingFoodRules(id, food, configured, drink) {
  var path = id.split(':')[1]
  var categories = []
  var nutrition = food ? food.getNutrition() : 0
  var fishy = CRAVING_FISH.test(path)
  var savory = CRAVING_BIG_DISH.test(path) || /sandwich|burger|wrap|hotdog|chilidog|meat|mutton|ham|bacon|venison|duck|chicken|sausage|steak|patty/.test(path) || fishy
  var dessert = /cookie|candy|gummy|chocolate|cocoa|cake|ice_cream|milkshake|shake$|pudding|custard|muffin|popsicle|jelly|gelatin|eclair|smore|slicorice|donut|doughnut|cream_cone|sweet_puff|sugar|caramel|frosting|peppermint|frostmint|lollipop|gumball|gingerbread|sundae|sprinkles|sundrop/.test(path) ||
    (/pie/.test(path) && !savory)
  var beverage = !CRAVING_BIG_DISH.test(path) &&
    (drink || /(^|_)(tea|coffee|juice|cider|milk|latte|soda|beer|wine|shake)(_|$)/.test(path))
  var fruit = /berries|berry|fruit|apple|melon|chorus|grape|cherry|banana|peach|pear|jam|honey/.test(path)
  function add(category) { if (categories.indexOf(category) < 0) categories.push(category) }
  if (dessert || (fruit && !savory)) add('sweet')
  if (/rotten|poison|purulent|spider|insect|arthropod|silverfish|maggot|eyeball|slime|mold|moss|bat_wing|bubblegunk/.test(path)) add('gross')
  if (/golden|enchanted|caviar|truffle|deluxe|royal/.test(path)) add('fancy')
  if (!dessert && !beverage && /salad|vegetable|carrot|potato|beetroot|cabbage|tomato|onion|kelp|rice|mushroom|(^|_)nut(_|$)|acorn/.test(path)) add('healthy')
  if (beverage && !savory) {
    if (dessert || fruit || /soda/.test(path)) add('sweet')
    else if (categories.indexOf('gross') < 0) add('healthy')
  }
  if (!dessert && !beverage && !fishy &&
      ((food && food.isMeat()) || /meat|mutton|ham|bacon|venison|duck|chicken|sausage|steak|beef|pork|hoglin|bison|kangaroo|snifferwurst|snuffledog|gyudon|ossobuco/.test(path))) add('meaty')
  if (fishy && !dessert) add('fishy')
  if (!beverage && !dessert && (CRAVING_BIG_DISH.test(path) || /bread|sandwich|burger|wrap|pancake|hotdog|chilidog/.test(path))) add('hearty')
  // Native lists supply dish knowledge, not permission for inedible ingredients or misleading names.
  configured.forEach(category => {
    if (category === 'raw' || CRAVING_CATEGORIES.indexOf(category) < 0) return
    if (category === 'sweet' && savory && !dessert) return
    if ((dessert || beverage) && ['hearty', 'meaty', 'healthy'].indexOf(category) >= 0) return
    add(category)
  })
  if (CRAVING_OVERRIDES[id]) categories = CRAVING_OVERRIDES[id].slice()
  var fallback = categories.length === 0
  if (fallback) categories.push(nutrition >= 6 ? 'hearty' : 'healthy')
  var cup = /_cup$/.test(path)
  return {
    categories: categories,
    tier: cravingRewardTier(id, drink, false),
    fallback: fallback
  }
}

function cravingConsumable(stack) {
  var id = String(stack.id)
  var path = id.split(':')[1]
  var food = stack.item.getFoodProperties()
  var prepared = !!CRAVING_OVERRIDES[id] || String(stack.getUseAnimation()) === 'DRINK' ||
    /cooked|coocked|smoked|roasted|baked|grilled|fried|steamed|boiled|seared|candied|glazed|dried|jerky/.test(path) ||
    CRAVING_BIG_DISH.test(path) || /sandwich|burger|wrap|pie|cookie|bar$|roll|sushi|skewer|barbecue|hotdog|chilidog|snuffledog|rangoon|takoyaki|tokayaki|meatloaf|meatball|nugget|cutlet/.test(path)
  if (CRAVING_EXCLUDED.indexOf(id) >= 0 ||
      /(^|_)(raw|uncooked|minced|mince|dough|flour|batter)(_|$)/.test(path) ||
      /tea_lea(f|ves)$/.test(path) ||
      (id.indexOf('butchersdelightfoods:') === 0 && !/^(cooked|coocked)/.test(path)) ||
      (!prepared && ((food && food.isMeat()) ||
        CRAVING_RAW_TAGS.some(tag => cravingInRawTag(stack, tag))))) return false
  // Potions cleanse the palate rather than acting as a meal, including modded potions.
  var drink = String(stack.getUseAnimation()) === 'DRINK' && !/potion|^cravings:/.test(id)
  return stack.item.isEdible() || global.lunchBasketPlaceableFood(stack.item) || drink ||
    CRAVING_PLACED_PIES.indexOf(id) >= 0
}

// Raw meat and fish (including every Butcher's Delight cut) are excluded from meals but satisfy the Raw craving.
function cravingRaw(stack) {
  var id = String(stack.id)
  var path = id.split(':')[1]
  if (!stack.item.isEdible() || CRAVING_NOT_RAW.test(path) || cravingConsumable(stack)) return false
  var food = stack.item.getFoodProperties()
  return (food && food.isMeat()) || CRAVING_FISH.test(path) || /^butchersdelight(foods)?:/.test(id) ||
    CRAVING_RAW_MEAT_TAGS.some(tag => cravingInRawTag(stack, tag))
}

ServerEvents.tags('item', event => {
  var config = $CravingFoodConfig.SERVER
  var configured = {}
  CRAVING_CATEGORIES.forEach(category => {
    var lists = [config['CFG_' + category + '_foods'].get()]
    if (config.CFG_FD_toggle.get()) lists.push(config['CFG_FD_' + category + '_foods'].get())
    lists.forEach(list => list.forEach(id => {
      id = String(id)
      if (!configured[id]) configured[id] = []
      if (configured[id].indexOf(category) < 0) configured[id].push(category)
    }))
  })
  var foods = []
  var raw = []
  var fallback = []
  var rewardTags = {tier_1: [], tier_2: [], tier_3: [], tier_4: []}
  var tags = {}
  CRAVING_CATEGORIES.forEach(category => { tags[category] = [] })
  CRAVING_BUILDING_RAW_TAGS = {}
  CRAVING_RAW_TAGS.forEach(tag => {
    var members = {}
    event.get(tag).getObjectIds().forEach(id => { members[String(id)] = true })
    CRAVING_BUILDING_RAW_TAGS[tag] = members
  })
  Item.getTypeList().forEach(value => {
    var id = String(value)
    var stack = Item.of(id)
    var item = stack.item
    if (cravingRaw(stack)) {
      raw.push(id)
      rewardTags.tier_1.push(id)
    }
    if (!cravingConsumable(stack)) return
    var rules = cravingFoodRules(id, item.getFoodProperties(), configured[id] || [],
      String(stack.getUseAnimation()) === 'DRINK')
    foods.push(id)
    rules.categories.forEach(category => tags[category].push(id))
    rewardTags[rules.tier].push(id)
    if (rules.fallback) fallback.push(id)
  })
  CRAVING_BUILDING_RAW_TAGS = null
  event.removeAll('cravings:foods')
  event.removeAll('cravings:raw')
  event.add('cravings:foods', foods)
  event.add('cravings:raw', raw)
  Object.keys(tags).forEach(tag => {
    event.removeAll('cravings:' + tag)
    event.add('cravings:' + tag, tags[tag])
  })
  Object.keys(rewardTags).forEach(tier => {
    event.removeAll('cravings:reward_' + tier)
    event.add('cravings:reward_' + tier, rewardTags[tier])
  })
  if (fallback.length > 0) console.warn('Cravings: assigned uncategorized foods by nutrition: ' + fallback.join(', '))
  if (CRAVING_REWARD_UNKNOWN.length > 0) {
    console.warn('Cravings: assigned unlisted reward tiers as T1: ' + CRAVING_REWARD_UNKNOWN.join(', '))
  }
  console.info('Cravings: categorized ' + foods.length + ' foods; reward tiers=' +
    Object.keys(rewardTags).map(tier => tier.replace('tier_', 'T') + ':' + rewardTags[tier].length).join(', ') +
    '; raw=' + raw.length)
})

ServerEvents.loaded(() => {
  var missing = []
  var foods = Ingredient.of('#cravings:foods').itemIds
  var categories = CRAVING_CATEGORIES.map(category => Ingredient.of('#cravings:' + category))
  var tiers = ['tier_1', 'tier_2', 'tier_3', 'tier_4']
    .map(tier => Ingredient.of('#cravings:reward_' + tier))
  var foodTag = Ingredient.of('#cravings:foods')
  var rawTag = Ingredient.of('#cravings:raw')
  var raw = rawTag.itemIds
  Item.getTypeList().forEach(id => {
    var stack = Item.of(id)
    if (cravingConsumable(stack) && !foodTag.test(stack)) missing.push(String(id) + ' (not in food tag)')
    if (cravingRaw(stack) !== rawTag.test(stack)) missing.push(String(id) + ' (raw tag mismatch)')
  })
  raw.forEach(id => {
    var stack = Item.of(id)
    if (foodTag.test(stack) || categories.some(tag => tag.test(stack)) ||
        !tiers[0].test(stack) || tiers.slice(1).some(tag => tag.test(stack))) {
      missing.push(String(id) + ' (raw item in a meal tag)')
    }
  })
  foods.forEach(id => {
    var stack = Item.of(id)
    if (!cravingConsumable(stack) || !categories.some(category => category.test(stack)) ||
        tiers.filter(tier => tier.test(stack)).length !== 1) missing.push(String(id))
  })
  raw.forEach(id => {
    var stack = Item.of(id)
    if (tiers.filter(tier => tier.test(stack)).length !== 1) {
      missing.push(String(id) + ' (raw reward tier mismatch)')
    }
  })
  if (foods.size() === 0 || raw.size() === 0 || missing.length > 0) {
    throw new Error('Cravings coverage validation failed: ' + (foods.size() === 0 ? 'empty food registry' :
      raw.size() === 0 ? 'empty raw registry' : missing.join(', ')))
  }
  console.info('Cravings: validated categories and one duration tier for all ' + foods.size() + ' foods and ' +
    raw.size() + ' raw-only meats')
})
