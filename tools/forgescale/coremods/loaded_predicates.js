function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var desc = '(Lcom/mojang/brigadier/context/CommandContext;)Z';
  return {
    forgescale_loaded_predicates: {
      target: {type: 'METHOD', class: 'net.minecraft.server.commands.ExecuteCommand',
        methodName: 'm_137053_', methodDesc: desc},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var count = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKESTATIC || node.owner !== 'net/minecraft/server/commands/ExecuteCommand' ||
              node.name !== 'm_137104_' || node.desc !== '(Lnet/minecraft/commands/CommandSourceStack;Lnet/minecraft/world/level/storage/loot/predicates/LootItemCondition;)Z') continue;
          // Resolve the named predicate normally, then skip the whole check, never an inverted child.
          var code = new List();
          var evaluate = new Label();
          code.add(new Var(O.ALOAD, 0));
          code.add(new Call(O.INVOKESTATIC, 'serverfixes/forgescale/LoadedPredicates', 'allow', desc, false));
          code.add(new Jump(O.IFNE, evaluate));
          code.add(new Insn(O.POP2));
          code.add(new Insn(O.ICONST_0));
          code.add(new Insn(O.IRETURN));
          code.add(evaluate);
          method.instructions.insertBefore(node, code);
          count++;
        }
        if (count !== 1) throw new Error('ForgeScale expected one named predicate evaluation, got ' + count);
        method.maxStack += 1;
        return method;
      }
    }
  };
}
