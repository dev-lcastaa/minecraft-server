function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var button = 'com/lion/graveyard/chronicle/client/ChronicleButton';
  var accessor = 'com/lion/graveyard/mixin/client/HandledScreenAccessor';
  return {
    chronicle_button_left: {
      target: {
        type: 'METHOD',
        class: button.replace(/\//g, '.'),
        methodName: 'followInventory',
        methodDesc: '()V'
      },
      // The button sits just left of the inventory, level with its top edge.
      transformer: function(method) {
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        if (method.localVariables !== null) method.localVariables.clear();
        var code = method.instructions;
        function inventory(getter) {
          code.add(new VarInsnNode(O.ALOAD, 0));
          code.add(new FieldInsnNode(O.GETFIELD, button, 'inventory', 'L' + accessor + ';'));
          code.add(new MethodInsnNode(O.INVOKEINTERFACE, accessor, getter, '()I', true));
        }
        code.add(new VarInsnNode(O.ALOAD, 0));
        inventory('graveyard$getX');
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, button, ASMAPI.mapMethod('m_5711_'), '()I', false));
        code.add(new InsnNode(O.ISUB));
        code.add(new InsnNode(O.ICONST_2));
        code.add(new InsnNode(O.ISUB));
        inventory('graveyard$getY');
        code.add(new InsnNode(O.ICONST_4));
        code.add(new InsnNode(O.IADD));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, button, ASMAPI.mapMethod('m_264152_'), '(II)V', false));
        code.add(new InsnNode(O.RETURN));
        method.maxStack = 4;
        method.maxLocals = 1;
        return method;
      }
    }
  };
}
