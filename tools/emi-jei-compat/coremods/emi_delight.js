function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  return {
    emidelight_duplicate_tabs: {
      target: {
        type: 'METHOD',
        class: 'dev.mayo.emidelight.client.emi.EmiDelightPlugin',
        methodName: 'register',
        methodDesc: '(Ldev/emi/emi/api/EmiRegistry;)V'
      },
      transformer: function(method) {
        var first = method.instructions.getFirst();
        while (first !== null && first.getOpcode() < 0) first = first.getNext();
        if (!(first instanceof MethodInsnNode) || first.getOpcode() !== O.INVOKESTATIC ||
            first.owner !== 'dev/mayo/emidelight/client/emi/EmiDelightCategories' ||
            first.name !== 'all' || first.desc !== '()Ljava/util/List;') {
          throw new Error('EMI Delight categories changed; refusing to suppress registration');
        }
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        if (method.localVariables !== null) method.localVariables.clear();
        method.instructions.add(new InsnNode(O.RETURN));
        method.maxStack = 0;
        return method;
      }
    }
  };
}
