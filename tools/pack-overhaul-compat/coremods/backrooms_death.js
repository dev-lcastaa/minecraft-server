function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var helper = 'serverfixes/overhaul/BackroomsDeath';
  var player = 'net/minecraft/world/entity/player/Player';
  var serverPlayer = 'net/minecraft/server/level/ServerPlayer';
  var rules = 'net/minecraft/world/level/GameRules';
  var ruleDescriptor = '(L' + rules + '$Key;)Z';

  function keepInventoryTarget(owner, name, descriptor, playerLocal) {
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: descriptor},
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null;) {
          var next = node.getNext();
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.owner === rules &&
              node.name === ASMAPI.mapMethod('m_46207_') && node.desc === ruleDescriptor) {
            var field = node.getPrevious();
            while (field !== null && field.getOpcode() < 0) field = field.getPrevious();
            if (field !== null && field.getOpcode() === O.GETSTATIC && field.owner === rules &&
                field.name === ASMAPI.mapField('f_46133_')) {
              method.instructions.insertBefore(node, new VarInsnNode(O.ALOAD, playerLocal));
              method.instructions.set(node, new MethodInsnNode(O.INVOKESTATIC, helper, 'keepInventory',
                '(L' + rules + ';L' + rules + '$Key;L' + player + ';)Z', false));
              count++;
            }
          }
          node = next;
        }
        if (count !== 1) throw new Error('Backrooms death: expected one keepInventory check in ' + name + ', got ' + count);
        method.maxStack++;
        return method;
      }
    };
  }

  return {
    inventory_drops: keepInventoryTarget(player.replace(/\//g, '.'), ASMAPI.mapMethod('m_5907_'), '()V', 0),
    xp_drops: keepInventoryTarget(player.replace(/\//g, '.'), ASMAPI.mapMethod('m_213860_'), '()I', 0),
    respawn_inventory_xp: keepInventoryTarget(serverPlayer.replace(/\//g, '.'), ASMAPI.mapMethod('m_9015_'),
      '(L' + serverPlayer + ';Z)V', 1),
    extra_inventory_drops: keepInventoryTarget('dev.fallingcloud.betterinventory.logic.PlayerHooks', 'collectDrops',
      '(L' + serverPlayer + ';Ljava/util/function/Consumer;)V', 0),
    extra_inventory_clone: keepInventoryTarget('dev.fallingcloud.betterinventory.logic.PlayerHooks', 'onClone',
      '(L' + player + ';L' + player + ';Z)V', 0),
    respawn_destination: {
      target: {type: 'METHOD', class: 'net.minecraft.server.players.PlayerList',
        methodName: ASMAPI.mapMethod('m_11236_'), methodDesc: '(L' + serverPlayer + ';Z)L' + serverPlayer + ';'},
      transformer: function(method) {
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new VarInsnNode(O.ILOAD, 2));
        code.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'prepareRespawn', '(L' + serverPlayer + ';Z)V', false));
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    },
    death_totem: {
      target: {type: 'METHOD', class: 'org.violetmoon.quark.addons.oddities.module.TotemOfHoldingModule',
        methodName: 'onPlayerDrops', methodDesc: '(Lorg/violetmoon/zeta/event/play/entity/living/ZLivingDrops$Lowest;)V'},
      transformer: function(method) {
        var resume = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new MethodInsnNode(O.INVOKEINTERFACE, 'org/violetmoon/zeta/event/play/entity/living/ZLivingDrops',
          'getEntity', '()Lnet/minecraft/world/entity/LivingEntity;', true));
        code.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'protectedPlayer', '(Lnet/minecraft/world/entity/Entity;)Z', false));
        code.add(new JumpInsnNode(O.IFEQ, resume));
        code.add(new InsnNode(O.RETURN));
        code.add(resume);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 1);
        return method;
      }
    }
  };
}
