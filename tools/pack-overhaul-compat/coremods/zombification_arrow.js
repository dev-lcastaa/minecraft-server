// Makes the tipped arrow tooltip show the Zombification arrow's real duration.
function initializeCoreMod() {
  var ASM = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Ldc = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  return {
    zombification_arrow_tooltip: {
      target: {type: 'METHOD', class: 'net.minecraft.world.item.TippedArrowItem',
        methodName: ASM.mapMethod('m_7373_'),
        methodDesc: '(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Ljava/util/List;Lnet/minecraft/world/item/TooltipFlag;)V'},
      transformer: function(method) {
        var matches = [];
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node instanceof Ldc && Number(node.cst) === 0.125) matches.push(node);
        }
        if (matches.length !== 1) throw new Error('Zombification arrow: expected one duration scale, got ' + matches.length);
        var patch = new InsnList();
        patch.add(new Var(O.ALOAD, 1));
        patch.add(new Call(O.INVOKESTATIC, 'serverfixes/overhaul/Zombification', 'arrowTooltipScale',
          '(Lnet/minecraft/world/item/ItemStack;)F', false));
        method.instructions.insertBefore(matches[0], patch);
        method.instructions.remove(matches[0]);
        method.maxStack += 1;
        return method;
      }
    }
  };
}
