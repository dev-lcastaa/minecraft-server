function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  return {
    zombification_glint: {
      target: {type: 'METHOD', class: 'net.minecraft.world.item.Item', methodName: 'm_5812_',
        methodDesc: '(Lnet/minecraft/world/item/ItemStack;)Z'},
      transformer: function(method) {
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node instanceof MethodInsnNode && node.owner === 'serverfixes/overhaul/Zombification')
            throw new Error('Zombification glint already patched');
        }
        if (method.instructions.size() === 0) throw new Error('Missing Item glint implementation');
        var patch = new InsnList();
        var vanilla = new LabelNode();
        patch.add(new VarInsnNode(O.ALOAD, 1));
        patch.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/overhaul/Zombification', 'hasGlint',
          '(Lnet/minecraft/world/item/ItemStack;)Z', false));
        patch.add(new JumpInsnNode(O.IFEQ, vanilla));
        patch.add(new InsnNode(O.ICONST_1));
        patch.add(new InsnNode(O.IRETURN));
        patch.add(vanilla);
        method.instructions.insert(patch);
        method.maxStack = Math.max(method.maxStack, 1);
        return method;
      }
    }
  };
}
