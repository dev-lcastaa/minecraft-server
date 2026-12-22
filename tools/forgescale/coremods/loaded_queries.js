function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var level = 'net/minecraft/world/level/Level';
  var context = 'Lnet/minecraft/world/level/ClipContext;';
  var hit = 'Lnet/minecraft/world/phys/BlockHitResult;';
  var helper = 'serverfixes/forgescale/LoadedQueries';

  function query(owner, waystone) {
    return {
      target: {type: 'METHOD', class: owner, methodName: 'execute',
        methodDesc: '(' + (waystone ? '' : 'Lnet/minecraftforge/eventbus/api/Event;') +
          'Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/Entity;)' + (waystone ? 'Z' : 'V')},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var slot = method.maxLocals++;
        var count = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEVIRTUAL || node.owner !== level ||
              node.name !== 'm_45547_' || node.desc !== '(' + context + ')' + hit) continue;
          var code = new List();
          if (count++ === 0) {
            code.add(new Insn(waystone ? O.ICONST_1 : O.ICONST_0));
            code.add(new Call(O.INVOKESTATIC, helper, 'clip', '(L' + level + ';' + context + 'Z)' + hit, false));
            var present = new Label();
            code.add(new Insn(O.DUP));
            code.add(new Jump(O.IFNONNULL, present));
            code.add(new Insn(O.POP));
            if (waystone) {
              // The overlay has already pushed the world and two uninitialized BlockPos references.
              code.add(new Insn(O.POP2));
              code.add(new Insn(O.POP));
              code.add(new Insn(O.ICONST_0));
            }
            code.add(new Insn(waystone ? O.IRETURN : O.RETURN));
            code.add(present);
            code.add(new Insn(O.DUP));
            code.add(new Var(O.ASTORE, slot));
          } else {
            code.add(new Var(O.ALOAD, slot));
            code.add(new Call(O.INVOKESTATIC, helper, 'repeat', '(L' + level + ';' + context + hit + ')' + hit, false));
          }
          method.instructions.insertBefore(node, code);
          method.instructions.remove(node);
        }
        if (count !== 4) throw new Error('ForgeScale expected four look checks in ' + owner + ', got ' + count);
        method.maxStack += 1;
        return method;
      }
    };
  }
  return {
    forgescale_scp151: query('net.mcreator.scpultimate.procedures.Scp151look1Procedure', false),
    forgescale_waystone: query('net.mcreator.unusualend.procedures.DisplayOverlayWaystoneProcedure', true)
  };
}
