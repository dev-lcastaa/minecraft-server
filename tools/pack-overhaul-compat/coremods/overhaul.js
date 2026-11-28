function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  return {
    table_rolls: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.world.inventory.EnchantmentMenu',
        methodName: ASMAPI.mapMethod('m_39471_'),
        methodDesc: '(Lnet/minecraft/world/item/ItemStack;II)Ljava/util/List;'
      },
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() === Opcodes.INVOKESTATIC &&
              node.owner === 'net/minecraft/world/item/enchantment/EnchantmentHelper' &&
              node.name === ASMAPI.mapMethod('m_220297_')) {
            node.owner = 'serverfixes/overhaul/Compat';
            node.name = 'select';
            count++;
          }
        }
        if (count !== 1) throw new Error('Pack overhaul: expected one enchanting-table selection call, got ' + count);
        return method;
      }
    },
    sack_clicks: {
      target: {type: 'CLASS', name: 'net.mehvahdjukaar.supplementaries.common.items.SackItem'},
      transformer: function(clazz) {
        var count = 0;
        for (var i = 0; i < clazz.methods.size(); i++) {
          var method = clazz.methods.get(i);
          for (var node = method.instructions.getFirst(); node !== null;) {
            var next = node.getNext();
            if (node.getOpcode() === Opcodes.INVOKESTATIC &&
                node.owner === 'net/mehvahdjukaar/supplementaries/integration/QuarkCompat' &&
                node.name === 'isShulkerDropInOn') {
              // Enable the native sack clicks without re-enabling unrelated Quark interactions.
              method.instructions.set(node, new InsnNode(Opcodes.ICONST_1));
              count++;
            }
            node = next;
          }
        }
        if (count !== 2) throw new Error('Pack overhaul: expected two sack inventory gates, got ' + count);
        return clazz;
      }
    }
  };
}
