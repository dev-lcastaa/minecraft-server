function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  return {
    rare_weapon_ash: {
      target: {
        type: 'METHOD',
        class: 'net.mcreator.sonsofsins.procedures.WhenEntityDieProcedure',
        methodName: 'execute',
        methodDesc: '(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V'
      },
      transformer: function(method) {
        var ash = null, count = null, spawnEnd = null, matches = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node instanceof FieldInsnNode && node.owner === 'net/mcreator/sonsofsins/init/SonsOfSinsModItems' &&
              node.name === 'ETHER_ASHES') { ash = node; matches++; }
          if (ash !== null && count === null && node instanceof MethodInsnNode &&
              node.owner === 'net/minecraft/world/item/ItemStack' && node.name === ASMAPI.mapMethod('m_41764_')) count = node;
          if (count !== null && node instanceof TypeInsnNode &&
              node.getOpcode() === O.INSTANCEOF && node.desc === 'net/minecraft/server/level/ServerLevel') {
            var branch = node.getNext();
            while (branch !== null && branch.getOpcode() < 0) branch = branch.getNext();
            if (!(branch instanceof JumpInsnNode) || branch.getOpcode() !== O.IFEQ) {
              throw new Error('Mob loot compatibility: unexpected ash server branch');
            }
            spawnEnd = branch.label;
            break;
          }
        }
        if (matches !== 1 || count === null || spawnEnd === null) {
          throw new Error('Mob loot compatibility: native weapon ash path changed');
        }
        var start = ash.getPrevious();
        while (start !== null && !(start instanceof TypeInsnNode && start.getOpcode() === O.NEW &&
               start.desc === 'net/minecraft/world/item/ItemStack')) start = start.getPrevious();
        if (start === null) throw new Error('Mob loot compatibility: ash allocation changed');
        var osseous = new LabelNode(), roll = new LabelNode();
        var patch = new InsnList();
        patch.add(new VarInsnNode(O.ALOAD, 3));
        patch.add(new TypeInsnNode(O.CHECKCAST, 'net/minecraft/world/entity/LivingEntity'));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, 'net/minecraft/world/entity/LivingEntity',
          ASMAPI.mapMethod('m_21205_'), '()Lnet/minecraft/world/item/ItemStack;', false));
        patch.add(new TypeInsnNode(O.NEW, 'net/minecraft/resources/ResourceLocation'));
        patch.add(new InsnNode(O.DUP));
        patch.add(new LdcInsnNode('mob_loot_compat:flesh_ash_weapons'));
        patch.add(new MethodInsnNode(O.INVOKESPECIAL, 'net/minecraft/resources/ResourceLocation',
          '<init>', '(Ljava/lang/String;)V', false));
        patch.add(new MethodInsnNode(O.INVOKESTATIC, 'net/minecraft/tags/ItemTags', 'create',
          '(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/tags/TagKey;', false));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, 'net/minecraft/world/item/ItemStack',
          ASMAPI.mapMethod('m_204117_'), '(Lnet/minecraft/tags/TagKey;)Z', false));
        patch.add(new JumpInsnNode(O.IFEQ, osseous));
        patch.add(new LdcInsnNode(0.15));
        patch.add(new JumpInsnNode(O.GOTO, roll));
        patch.add(osseous);
        patch.add(new LdcInsnNode(0.05));
        patch.add(roll);
        patch.add(new MethodInsnNode(O.INVOKESTATIC, 'java/lang/Math', 'random', '()D', false));
        patch.add(new InsnNode(O.DCMPG));
        patch.add(new JumpInsnNode(O.IFLE, spawnEnd));
        method.instructions.insertBefore(start, patch);
        // Discard only the native ceil(maxHealth * 0.1) count; one ash maximum on a successful kill.
        var cap = new InsnList();
        cap.add(new InsnNode(O.POP));
        cap.add(new InsnNode(O.ICONST_1));
        method.instructions.insertBefore(count, cap);
        method.maxStack = Math.max(method.maxStack, 7);
        return method;
      }
    },
    blood_on_kill_only: {
      target: {
        type: 'METHOD',
        class: 'net.mcreator.sonsofsins.procedures.DamagesHurtProcedure',
        methodName: 'execute',
        methodDesc: '(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;D)V'
      },
      transformer: function(method) {
        var matches = 0;
        for (var insn = method.instructions.getFirst(); insn !== null; insn = insn.getNext()) {
          if (insn instanceof MethodInsnNode && insn.owner === 'net/minecraft/world/entity/player/Inventory' &&
              insn.name === ASMAPI.mapMethod('m_36063_')) {
            var branch = insn.getNext();
            while (branch !== null && branch.getOpcode() < 0) branch = branch.getNext();
            if (!(branch instanceof JumpInsnNode) || branch.getOpcode() !== O.IFEQ) {
              throw new Error('Mob loot compatibility: unexpected blood inventory branch');
            }
            // Skip only the native blood exchange, leaving slicing, combat and other hurt effects intact.
            var patch = new InsnList();
            patch.add(new InsnNode(O.POP));
            patch.add(new JumpInsnNode(O.GOTO, branch.label));
            method.instructions.insertBefore(branch, patch);
            method.instructions.remove(branch);
            matches++;
          }
        }
        if (matches !== 1) throw new Error('Mob loot compatibility: blood branch count ' + matches);
        return method;
      }
    },
    obtainable_quiver_arrows: {
      target: {
        type: 'METHOD',
        class: 'net.mehvahdjukaar.supplementaries.common.items.loot.RandomArrowFunction',
        methodName: 'setup',
        methodDesc: '()V'
      },
      transformer: function(method) {
        var owner = 'net/mehvahdjukaar/supplementaries/common/items/loot/RandomArrowFunction';
        var patch = new InsnList();
        patch.add(new FieldInsnNode(O.GETSTATIC, owner, 'RANDOM_ARROWS', 'Ljava/util/List;'));
        patch.add(new MethodInsnNode(O.INVOKEINTERFACE, 'java/util/List', 'clear', '()V', true));
        patch.add(new FieldInsnNode(O.GETSTATIC, owner, 'RANDOM_ARROWS', 'Ljava/util/List;'));
        patch.add(new TypeInsnNode(O.NEW, 'net/minecraft/world/item/ItemStack'));
        patch.add(new InsnNode(O.DUP));
        patch.add(new FieldInsnNode(O.GETSTATIC, 'net/minecraftforge/registries/ForgeRegistries', 'ITEMS',
          'Lnet/minecraftforge/registries/IForgeRegistry;'));
        patch.add(new TypeInsnNode(O.NEW, 'net/minecraft/resources/ResourceLocation'));
        patch.add(new InsnNode(O.DUP));
        patch.add(new LdcInsnNode('minecraft:arrow'));
        patch.add(new MethodInsnNode(O.INVOKESPECIAL, 'net/minecraft/resources/ResourceLocation', '<init>',
          '(Ljava/lang/String;)V', false));
        patch.add(new MethodInsnNode(O.INVOKEINTERFACE, 'net/minecraftforge/registries/IForgeRegistry',
          'getValue', '(Lnet/minecraft/resources/ResourceLocation;)Ljava/lang/Object;', true));
        patch.add(new TypeInsnNode(O.CHECKCAST, 'net/minecraft/world/level/ItemLike'));
        patch.add(new MethodInsnNode(O.INVOKESPECIAL, 'net/minecraft/world/item/ItemStack', '<init>',
          '(Lnet/minecraft/world/level/ItemLike;)V', false));
        patch.add(new MethodInsnNode(O.INVOKEINTERFACE, 'java/util/List', 'add', '(Ljava/lang/Object;)Z', true));
        patch.add(new InsnNode(O.POP));
        patch.add(new InsnNode(O.RETURN));
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        if (method.localVariables !== null) method.localVariables.clear();
        method.instructions.add(patch);
        method.maxStack = Math.max(method.maxStack, 7);
        return method;
      }
    }
  };
}
