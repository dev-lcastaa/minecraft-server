// Stops Backrooms teleporting on suffocation damage (BackroomsSuffocation handles the death instead) and
// salts each Backrooms level's seed with the reset generation.
function initializeCoreMod() {
  var ASM = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var level = 'Lnet/minecraft/server/level/ServerLevel;';
  var random = 'net/minecraft/world/level/levelgen/RandomState';
  return {
    backrooms_damage_teleport: {
      target: {type: 'METHOD',
        class: 'fr.meulti.mbackrooms.event.BackroomsEnteringHandler.SuffocationEventHandler',
        methodName: 'onEntityAttacked',
        methodDesc: '(Lnet/minecraftforge/event/entity/living/LivingHurtEvent;)V'},
      transformer: function(method) {
        method.instructions.insert(new Insn(O.RETURN));
        return method;
      }
    },
    backrooms_level_seed: {
      target: {type: 'CLASS', name: 'net.minecraft.server.level.ChunkMap'},
      transformer: function(clazz) {
        var create = ASM.mapMethod('m_255302_');
        var count = 0;
        for (var i = 0; i < clazz.methods.size(); i++) {
          var method = clazz.methods.get(i);
          if (method.name !== '<init>') continue;
          var nodes = method.instructions.toArray();
          for (var n = 0; n < nodes.length; n++) {
            var node = nodes[n];
            if (!(node instanceof Call) || node.owner !== random || node.name !== create ||
                node.desc.indexOf('J)') < 0) continue;
            var patch = new InsnList();
            patch.add(new Var(O.ALOAD, 1));
            patch.add(new Call(O.INVOKESTATIC, 'serverfixes/overhaul/BackroomsReset', 'seed',
              '(J' + level + ')J', false));
            method.instructions.insertBefore(node, patch);
            count++;
          }
          method.maxStack += 1;
        }
        if (count !== 2) throw new Error('Backrooms seed: expected two random states, got ' + count);
        return clazz;
      }
    }
  };
}
