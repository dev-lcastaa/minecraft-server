// Totems in any of Better Inventory's four off-hand slots can trigger. The mod
// only puts the selected one in the real off hand, so when a hit may set off a
// stored totem, select that slot for the moment and switch back afterwards.
// This runs on LivingHurtEvent (before armour), ahead of every totem's own check.
const $TotemLoadout = Java.loadClass('dev.fallingcloud.betterinventory.inv.PlayerLoadout')
const $TotemServerPlayer = Java.loadClass('net.minecraft.server.level.ServerPlayer')
const $TotemHand = Java.loadClass('net.minecraft.world.InteractionHand')

// The share of maximum health at or below which each totem acts; 0 means on death.
const OFFHAND_TOTEMS = {
  'minecraft:totem_of_undying': 0,
  'moretotems:explosive_totem_of_undying': 0,
  'moretotems:stinging_totem_of_undying': 0,
  'moretotems:teleporting_totem_of_undying': 0,
  'moretotems:ghastly_totem_of_undying': 0,
  'moretotems:skeletal_totem_of_undying': 0,
  'moretotems:tentacled_totem_of_undying': 0,
  'moretotems:rotting_totem_of_undying': 0,
  'unusualend:linked_totem_undying': 0,
  'immersive_pillagers:crude_totem_of_undying': 0,
  // Friends and Foes' freezing and illusion totems act too early for this swap; the
  // backpack_tabs mod shows them the stored slots instead.
  'fangs_n_claws:totem_of_frost': 0.25
}
const switchedOffhands = {}

function triggersTotem(id, healthAfter, maxHealth) {
  const share = OFFHAND_TOTEMS[id]
  if (share === undefined) return false
  return share === 0 ? healthAfter <= 0 : healthAfter <= maxHealth * share
}

function selectOffhand(player, loadout, index) {
  loadout.activeOffhand = index
  player.setItemInHand($TotemHand.OFF_HAND, loadout.offhandStore.getStackInSlot(index))
  loadout.dirty = true
}

ForgeEvents.onEvent('net.minecraftforge.event.entity.living.LivingHurtEvent', event => {
  const player = event.entity
  if (!(player instanceof $TotemServerPlayer)) return
  const uuid = String(player.stringUUID)
  if (switchedOffhands[uuid]) return

  const after = player.health + player.absorptionAmount - event.amount
  const max = player.maxHealth
  // A totem already in either hand acts by itself.
  if (triggersTotem(String(player.mainHandItem.id), after, max) ||
      triggersTotem(String(player.offhandItem.id), after, max)) return

  const loadout = $TotemLoadout.of(player)
  const previous = loadout.activeOffhand
  let found = -1
  for (let i = 0; i < 4 && found < 0; i++) {
    if (i !== previous && triggersTotem(String(loadout.offhandStore.getStackInSlot(i).id), after, max)) found = i
  }
  if (found < 0) return

  loadout.offhandStore.setStackInSlot(previous, player.offhandItem)
  selectOffhand(player, loadout, found)
  switchedOffhands[uuid] = true
  // Two ticks, so the totem-penalty script's one-tick check still sees the hand.
  player.server.scheduleInTicks(2, () => {
    delete switchedOffhands[uuid]
    if (!player.isAlive() || player.isRemoved() || loadout.activeOffhand !== found) return
    loadout.offhandStore.setStackInSlot(found, player.offhandItem)
    selectOffhand(player, loadout, previous)
  })
})
