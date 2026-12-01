function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var owner = 'serverfixes/skillet/SkilletRuntime';
  var level = 'Lnet/minecraft/world/level/Level;';
  var pos = 'Lnet/minecraft/core/BlockPos;';
  var state = 'Lnet/minecraft/world/level/block/state/BlockState;';
  var skillet = 'Lvectorwing/farmersdelight/common/block/entity/SkilletBlockEntity;';

  return {
    skillet_cooking_tick: {
      target: {
        type: 'METHOD',
        class: 'vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity',
        methodName: 'cookingTick',
        methodDesc: '(' + level + pos + state + skillet + ')V'
      },
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var returnNode = null;
        var returnCount = 0;
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i].getOpcode() !== O.RETURN) continue;
          returnNode = nodes[i];
          returnCount++;
        }
        if (returnCount !== 1) throw new Error('Skillet cooking tick changed: ' + returnCount);
        var patch = new List();
        patch.add(new Var(O.ALOAD, 0));
        patch.add(new Var(O.ALOAD, 1));
        patch.add(new Var(O.ALOAD, 2));
        patch.add(new Var(O.ALOAD, 3));
        patch.add(new Call(O.INVOKESTATIC, owner, 'tick',
          '(' + level + pos + state + skillet + ')V', false));
        method.instructions.insertBefore(returnNode, patch);
        return method;
      }
    }
  };
}
