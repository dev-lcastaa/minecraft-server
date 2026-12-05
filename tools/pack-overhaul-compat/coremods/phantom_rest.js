function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var helper = 'serverfixes/overhaul/PhantomRest';
  var player = 'net/minecraft/world/entity/player/Player';
  var location = 'net/minecraft/resources/ResourceLocation';

  return {
    awake_rest_timer: {
      target: {type: 'METHOD', class: 'net.minecraft.world.entity.player.Player',
        methodName: ASMAPI.mapMethod('m_8119_'), methodDesc: '()V'},
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() !== O.INVOKEVIRTUAL || node.owner !== player ||
              node.name !== ASMAPI.mapMethod('m_36220_') || node.desc !== '(L' + location + ';)V') continue;
          var stat = node.getPrevious();
          while (stat !== null && stat.getOpcode() < 0) stat = stat.getPrevious();
          if (stat !== null && stat.getOpcode() === O.GETSTATIC && stat.owner === 'net/minecraft/stats/Stats' &&
              stat.name === ASMAPI.mapField('f_12992_')) {
            method.instructions.set(node, new MethodInsnNode(O.INVOKESTATIC, helper, 'tickAwake',
              '(L' + player + ';L' + location + ';)V', false));
            count++;
            break;
          }
        }
        if (count !== 1) throw new Error('Phantom rest: expected one time-since-rest increment, got ' + count);
        return method;
      }
    },
    sleep_finished_rest: {
      target: {type: 'METHOD', class: 'net.minecraftforge.event.ForgeEventFactory',
        methodName: 'onSleepFinished', methodDesc: '(Lnet/minecraft/server/level/ServerLevel;JJ)J'},
      transformer: function(method) {
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'sleepFinished',
          '(Lnet/minecraft/server/level/ServerLevel;)V', false));
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 1);
        return method;
      }
    }
  };
}
