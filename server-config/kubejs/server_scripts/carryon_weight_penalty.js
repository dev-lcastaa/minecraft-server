const CarryOnDataManager = Java.loadClass('tschipp.carryon.common.carry.CarryOnDataManager');
const CarryOnType = Java.loadClass('tschipp.carryon.common.carry.CarryOnData$CarryType');
const CarryOnThirst = Java.loadClass(
  'dev.ghen.thirst.foundation.common.capability.ModCapabilities'
).PLAYER_THIRST;
var CarryOnMissingThirst = {};

function carryOnWeightLevel(data, player) {
  if (data.isCarrying(CarryOnType.ENTITY)) {
    var entity = data.getEntity(player.level);
    return Math.min(4, Math.floor(entity.getBbWidth() * entity.getBbHeight()));
  }
  if (data.isCarrying(CarryOnType.BLOCK)) {
    return Math.min(4, Math.floor(data.getNbt().toString().length / 500));
  }
  return 1;
}

PlayerEvents.tick(event => {
  const player = event.player;
  if (player.level.isClientSide || player.tickCount % 20 !== 0) return;

  const data = CarryOnDataManager.getCarryData(player);
  if (!data.isCarrying()) return;

  const weightLevel = carryOnWeightLevel(data, player);
  if (weightLevel <= 1) return;

  const exhaustion = (weightLevel - 1) * 0.01;
  player.getFoodData().addExhaustion(exhaustion);

  const thirst = player.getCapability(CarryOnThirst).orElse(null);
  const playerId = String(player.getUUID());
  if (thirst === null) {
    if (!CarryOnMissingThirst[playerId]) {
      console.error('[Carry On] Thirst capability missing during heavy-carry exhaustion');
      CarryOnMissingThirst[playerId] = true;
    }
    return;
  }

  delete CarryOnMissingThirst[playerId];
  thirst.addExhaustion(player, exhaustion);
});
