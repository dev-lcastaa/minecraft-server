function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var entity = 'Lnet/minecraft/world/entity/Entity;';
  var box = 'Lnet/minecraft/world/phys/AABB;';
  return {
    forgescale_solid_entities: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.EntityGetter',
        methodName: 'm_183134_', methodDesc: '(' + entity + box + ')Ljava/util/List;' },
      transformer: function(method) {
        var vanilla = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new VarInsnNode(O.ALOAD, 2));
        code.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/SolidEntities', 'none',
          '(Ljava/lang/Object;' + entity + box + ')Z', false));
        code.add(new JumpInsnNode(O.IFEQ, vanilla));
        code.add(new MethodInsnNode(O.INVOKESTATIC, 'java/util/List', 'of', '()Ljava/util/List;', true));
        code.add(new InsnNode(O.ARETURN));
        code.add(vanilla);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 3);
        return method;
      }
    }
  };
}
