function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var path = 'Lnet/minecraft/world/level/pathfinder/Path;';
  var mob = 'Lnet/minecraft/world/entity/Mob;';
  return {
    forgescale_path_trace: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.world.level.pathfinder.PathFinder',
        methodName: 'm_77427_',
        methodDesc: '(Lnet/minecraft/world/level/PathNavigationRegion;' + mob + 'Ljava/util/Set;FIF)' + path
      },
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var time = method.maxLocals;
        method.maxLocals += 2;
        method.maxStack += 5;
        var returns = 0;
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i].getOpcode() !== O.ARETURN) continue;
          var after = new InsnList();
          after.add(new InsnNode(O.DUP));
          after.add(new VarInsnNode(O.ALOAD, 2));
          after.add(new VarInsnNode(O.LLOAD, time));
          after.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/PathTrace', 'end',
            '(' + path + mob + 'J)V', false));
          method.instructions.insertBefore(nodes[i], after);
          returns++;
        }
        if (returns === 0) throw new Error('ForgeScale: missing path search return');
        var before = new InsnList();
        before.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/PathTrace', 'begin', '()J', false));
        before.add(new VarInsnNode(O.LSTORE, time));
        method.instructions.insert(before);
        return method;
      }
    }
  };
}
