// Runtime hooks live in hydration-compat; this registry entry is shared by both sides.
StartupEvents.registry('mob_effect', event => {
  event.create('kubejs:liquid_nourishment').displayName('Liquid Nourishment').beneficial().color(0xE8B44B)
})

const CookingRuntime = Java.loadClass('serverfixes.hydration.Cooking')
ForgeEvents.onEvent('net.minecraftforge.event.entity.living.LivingEntityUseItemEvent$Finish', event => {
  if (event.getEntity() instanceof Java.loadClass('net.minecraft.world.entity.player.Player')) {
    CookingRuntime.finishedDrink(event.getEntity(), event.getItem())
  }
})
