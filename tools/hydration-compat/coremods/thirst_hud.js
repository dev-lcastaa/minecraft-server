function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var owner = 'serverfixes/hydration/Cooking';
  return {
    hydration_thirst_hud: {
      target: {
        type: 'METHOD',
        class: 'dev.ghen.thirst.foundation.gui.ThirstBarRenderer',
        methodName: 'render',
        methodDesc: '(Lnet/minecraftforge/client/gui/overlay/ForgeGui;IILnet/minecraft/client/gui/GuiGraphics;)V'
      },
      transformer: function(method) {
        var patch = new List();
        patch.add(new Call(O.INVOKESTATIC, 'net/minecraft/client/Minecraft', 'm_91087_',
          '()Lnet/minecraft/client/Minecraft;', false));
        patch.add(new Field(O.GETFIELD, 'net/minecraft/client/Minecraft', 'f_91074_',
          'Lnet/minecraft/client/player/LocalPlayer;'));
        patch.add(new Call(O.INVOKESTATIC, owner, 'thirstIcons',
          '(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/resources/ResourceLocation;', false));
        patch.add(new Field(O.PUTSTATIC, 'dev/ghen/thirst/foundation/gui/ThirstBarRenderer',
          'THIRST_ICONS', 'Lnet/minecraft/resources/ResourceLocation;'));
        method.instructions.insert(patch);
        return method;
      }
    }
  };
}
