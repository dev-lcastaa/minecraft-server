function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var owner = 'net/minecraft/world/entity/ai/navigation/PathNavigation';
  var path = 'Lnet/minecraft/world/level/pathfinder/Path;';
  function field() {
    return new FieldInsnNode(O.GETFIELD, owner, 'f_26496_', path);
  }
  return {
    forgescale_path_budget: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.world.entity.ai.navigation.PathNavigation',
        methodName: 'm_148222_',
        methodDesc: '(Ljava/util/Set;IZIF)' + path
      },
      transformer: function(method) {
        // Insert after vanilla's own early returns and path reuse, just before "pathfind" profiling.
        var nodes = method.instructions.toArray();
        var anchor = null;
        var found = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.name === 'm_46473_') {
            var load = node.getPrevious().getPrevious();
            if (load.getOpcode() !== O.ALOAD || load.var !== 0 || node.getNext().getOpcode() !== O.LDC) continue;
            if (anchor === null) anchor = load;
            found++;
          }
        }
        if (found < 1) throw new Error('ForgeScale: missing path search profiler push');
        var search = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(field());
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new VarInsnNode(O.ILOAD, 3));
        code.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/PathBudget', 'keep',
          '(' + path + 'Ljava/util/Set;Z)Z', false));
        code.add(new JumpInsnNode(O.IFEQ, search));
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(field());
        code.add(new InsnNode(O.ARETURN));
        code.add(search);
        method.instructions.insertBefore(anchor, code);
        method.maxStack = Math.max(method.maxStack, 3);
        return method;
      }
    }
  };
}
