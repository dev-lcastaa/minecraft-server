var $FoodCatalogBlockItem = Java.loadClass('net.minecraft.world.item.BlockItem')
var FOOD_CATALOG_PLACEABLE_BLOCKS = [
  'net.minecraft.world.level.block.CakeBlock',
  'vectorwing.farmersdelight.common.block.FeastBlock',
  'vectorwing.farmersdelight.common.block.PieBlock',
  'net.mcreator.oceanicdelight.block.SpongeCakeBlock',
  'com.axedgaming.endersdelight.block.PieBlock',
  'com.soytutta.mynethersdelight.common.block.MagmaCakeBlock',
  'net.mehvahdjukaar.supplementaries.common.block.blocks.PancakeBlock',
  'com.jkvin114.displaydelight.block.FoodBlock',
  'com.jkvin114.displaydelight.block.SmallPlatedFoodBlock',
  'com.jkvin114.displaydelight.block.AbstractStackablePlatedFoodBlock'
]
var foodCatalogRows = []

function foodCatalogPlaceableFood(item) {
  if (!(item instanceof $FoodCatalogBlockItem)) return false
  for (var type = item.getBlock().getClass(); type !== null; type = type.getSuperclass()) {
    if (FOOD_CATALOG_PLACEABLE_BLOCKS.indexOf(String(type.getName())) >= 0) return true
  }
  return false
}

Item.getTypeList().forEach(value => {
  var id = String(value)
  var stack = Item.of(id)
  var item = stack.item
  var food = item.getFoodProperties()
  var placeable = foodCatalogPlaceableFood(item)
  var useAnimation = String(stack.getUseAnimation())
  if (!item.isEdible() && !placeable && useAnimation !== 'DRINK') return

  var nutrition = food ? food.getNutrition() : null
  var saturation = food ? nutrition * food.getSaturationModifier() : null
  foodCatalogRows.push({
    id: id,
    nutrition: nutrition,
    saturation: saturation,
    has_food_properties: food !== null,
    edible: item.isEdible(),
    placeable: placeable,
    use_animation: useAnimation,
    item_class: String(item.getClass().getName()),
    block_class: placeable
      ? String(item.getBlock().getClass().getName())
      : ''
  })
})

foodCatalogRows.sort((left, right) => left.id.localeCompare(right.id))
foodCatalogRows.forEach(row => console.info('[FOOD_CATALOG_EXPORT_V3]' + JSON.stringify(row)))
console.info('[FOOD_CATALOG_EXPORT_V3_DONE] ' + foodCatalogRows.length)
