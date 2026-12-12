function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');

  return {
    raid_horn_volume: {
      target: {
        type: 'METHOD',
        class: 'net.conczin.immersive_pillagers.hordes.HordeSpawnUtil',
        methodName: 'soundAlarm',
        methodDesc: '(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V'
      },
      transformer: function(method) {
        var count = 0;
        var instructions = method.instructions.toArray();
        for (var i = 0; i < instructions.length; i++) {
          var node = instructions[i];
          if (!(node instanceof LdcInsnNode) || Number(node.cst) !== 128.0 ||
              node.getNext() === null || node.getNext().getOpcode() !== O.FCONST_1) continue;
          method.instructions.set(node, new InsnNode(O.FCONST_1));
          count++;
        }
        if (count !== 1) throw new Error('Raid horn volume: expected one 128x alarm volume, got ' + count);
        return method;
      }
    }
  };
}
