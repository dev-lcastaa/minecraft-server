function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var villager = 'net.minecraft.world.entity.npc.Villager';

  return {
    villager_restock_limit: {
      target: {type: 'CLASS', name: villager},
      transformer: function(clazz) {
        var limits = [
          {name: ASMAPI.mapMethod('m_35521_'), desc: '()Z'},
          {name: ASMAPI.mapMethod('m_35522_'), desc: '()V'}
        ];
        for (var i = 0; i < limits.length; i++) {
          var target = limits[i];
          var method = null;
          for (var j = 0; j < clazz.methods.size(); j++) {
            var candidate = clazz.methods.get(j);
            if (candidate.name === target.name && candidate.desc === target.desc) {
              method = candidate;
              break;
            }
          }
          if (method === null) throw new Error('Villager restock: missing ' + target.name + target.desc);

          var count = 0;
          for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
            if (node.getOpcode() !== O.ICONST_2) continue;
            method.instructions.set(node, new IntInsnNode(O.BIPUSH, 6));
            count++;
          }
          if (count !== 1)
            throw new Error('Villager restock: expected one daily limit in ' + target.name + ', got ' + count);
        }
        return clazz;
      }
    }
  };
}
