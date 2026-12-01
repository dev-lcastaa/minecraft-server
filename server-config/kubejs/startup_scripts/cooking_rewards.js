// Runtime hooks live in hydration-compat; this registry entry is shared by both sides.
StartupEvents.registry('mob_effect', event => {
  event.create('kubejs:thirst').displayName('Thirst').harmful().color(0xB84C58)
  event.create('kubejs:thirst_nourishment').displayName('Thirst Nourishment').beneficial().color(0x57B9D2)
})

const CookingRuntime = Java.loadClass('serverfixes.hydration.Cooking')
ForgeEvents.onEvent('net.minecraftforge.event.entity.living.LivingEntityUseItemEvent$Finish', event => {
  if (event.getEntity() instanceof Java.loadClass('net.minecraft.world.entity.player.Player')) {
    CookingRuntime.finishedDrink(event.getEntity(), event.getItem())
  }
})
