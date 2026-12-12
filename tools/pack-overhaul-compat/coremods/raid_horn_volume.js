function initializeCoreMod() {
  var Float = Java.type('java.lang.Float');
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
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (!(node instanceof LdcInsnNode) || !(node.cst instanceof Float) || node.cst.floatValue() !== 128.0) continue;
          method.instructions.set(node, new LdcInsnNode(Float.valueOf(1.0)));
          count++;
        }
        if (count !== 1) throw new Error('Raid horn volume: expected one 128x alarm volume, got ' + count);
        return method;
      }
    }
  };
}
