function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var level = 'net/minecraft/server/level/ServerLevel';
  var getter = 'Lnet/minecraft/world/level/entity/LevelEntityGetter;';
  var args = 'Lnet/minecraft/world/level/entity/EntityTypeTest;Ljava/util/function/Predicate;Ljava/util/List;I';
  return {
    forgescale_parallel_select: {
      target: { type: 'METHOD', class: 'net.minecraft.server.level.ServerLevel',
        methodName: 'm_261178_', methodDesc: '(' + args + ')V' },
      transformer: function(method) {
        var vanilla = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, level, 'm_142646_', '()' + getter, false));
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new VarInsnNode(O.ALOAD, 2));
        code.add(new VarInsnNode(O.ALOAD, 3));
        code.add(new VarInsnNode(O.ILOAD, 4));
        code.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/ParallelSelect', 'query',
          '(' + getter + args + ')Z', false));
        code.add(new JumpInsnNode(O.IFEQ, vanilla));
        code.add(new InsnNode(O.RETURN));
        code.add(vanilla);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 5);
        return method;
      }
    }
  };
}
