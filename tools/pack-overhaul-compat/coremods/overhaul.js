function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  return {
    sound_tick_snapshot: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.client.sounds.SoundEngine',
        methodName: ASMAPI.mapMethod('m_120326_'),
        methodDesc: '()V'
      },
      transformer: function(method) {
        var ticking = ASMAPI.mapField('f_120228_');
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          var next = node.getNext();
          if (node.getOpcode() === Opcodes.GETFIELD && node.owner === 'net/minecraft/client/sounds/SoundEngine' &&
              node.name === ticking && next !== null && next.getOpcode() === Opcodes.INVOKEINTERFACE &&
              next.owner === 'java/util/List' && next.name === 'iterator') {
            // Iterate a copy: mods can add tickable sounds mid-loop (or off-thread), which threw CME.
            var copy = new InsnList();
            copy.add(new TypeInsnNode(Opcodes.NEW, 'java/util/ArrayList'));
            copy.add(new InsnNode(Opcodes.DUP_X1));
            copy.add(new InsnNode(Opcodes.SWAP));
            copy.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, 'java/util/ArrayList', '<init>',
              '(Ljava/util/Collection;)V', false));
            method.instructions.insert(node, copy);
            count++;
          }
        }
        if (count !== 1) throw new Error('Pack overhaul: expected one ticking-sound loop, got ' + count);
        method.maxStack = Math.max(method.maxStack, 4);
        return method;
      }
    },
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
