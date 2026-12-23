function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var status = 'net/minecraft/world/level/chunk/ChunkStatus';
  return {
    forgescale_release_noise: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.chunk.ProtoChunk',
        methodName: 'm_7150_', methodDesc: '(L' + status + ';)V' },
      transformer: function(method) {
        var keep = new LabelNode();
        var code = new InsnList();
        code.add(new FieldInsnNode(O.GETSTATIC, 'serverfixes/forgescale/NoiseRelease', 'ENABLED', 'Z'));
        code.add(new JumpInsnNode(O.IFEQ, keep));
        code.add(new VarInsnNode(O.ALOAD, 1));
        // status.isOrAfter(FEATURES)
        code.add(new FieldInsnNode(O.GETSTATIC, status, 'f_62322_', 'L' + status + ';'));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, status, 'm_62427_', '(L' + status + ';)Z', false));
        code.add(new JumpInsnNode(O.IFEQ, keep));
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new InsnNode(O.ACONST_NULL));
        code.add(new FieldInsnNode(O.PUTFIELD, 'net/minecraft/world/level/chunk/ProtoChunk', 'f_187605_',
          'Lnet/minecraft/world/level/levelgen/NoiseChunk;'));
        code.add(keep);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    }
  };
}
