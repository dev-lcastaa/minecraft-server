function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var IntInsn = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var HELPER = 'serverfixes/hydration/SugarWater';
  return {
    sugar_water_container: {
      target: {type: 'METHOD', class: 'dev.ghen.thirst.content.purity.WaterPurity',
        methodName: 'registerContainers', methodDesc: '()V'},
      transformer: function(method) {
        var count = 0;
        var nodes = method.instructions.toArray();
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i].getOpcode() !== O.RETURN) continue;
          method.instructions.insertBefore(nodes[i], new Call(O.INVOKESTATIC, HELPER, 'register', '()V', false));
          count++;
        }
        if (count !== 1) throw new Error('Sugar water: Thirst container registration changed: ' + count);
        return method;
      }
    },
    sugar_water_fill: {
      target: {type: 'METHOD', class: 'com.telepathicgrunt.the_bumblezone.items.GlassBottleBehavior',
        methodName: 'useBottleOnSugarWater',
        methodDesc: '(Lnet/minecraft/world/item/BottleItem;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/item/ItemStack;'},
      transformer: function(method) {
        var count = 0;
        var nodes = method.instructions.toArray();
        var getDefault = ASMAPI.mapMethod('m_7968_');
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEVIRTUAL || node.owner !== 'net/minecraft/world/item/Item' || node.name !== getDefault) continue;
          var patch = new List();
          patch.add(new Var(O.ALOAD, 1));
          patch.add(new Var(O.ALOAD, 4));
          patch.add(new Call(O.INVOKESTATIC, HELPER, 'filled',
            '(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/item/ItemStack;', false));
          method.instructions.insert(node, patch);
          count++;
        }
        if (count !== 1) throw new Error('Sugar water: Bumblezone bottle filling changed: ' + count);
        return method;
      }
    },
    sugar_water_haste: {
      target: {type: 'METHOD', class: 'com.telepathicgrunt.the_bumblezone.modinit.BzItems',
        methodName: 'lambda$static$101', methodDesc: '()Lnet/minecraft/world/effect/MobEffectInstance;'},
      transformer: function(method) {
        var count = 0;
        var haste = ASMAPI.mapField('f_19598_');
        var nodes = method.instructions.toArray();
        for (var i = 0; i + 1 < nodes.length; i++) {
          if (nodes[i].getOpcode() !== O.GETSTATIC || nodes[i].owner !== 'net/minecraft/world/effect/MobEffects'
              || nodes[i].name !== haste) continue;
          var duration = nodes[i + 1];
          if (duration.getOpcode() !== O.SIPUSH || duration.operand !== 600) continue;
          method.instructions.set(duration, new IntInsn(O.SIPUSH, 300));
          count++;
        }
        if (count !== 1) throw new Error('Sugar water: Bumblezone sugar water Haste changed: ' + count);
        return method;
      }
    }
  };
}
