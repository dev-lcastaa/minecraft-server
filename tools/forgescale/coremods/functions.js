function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var FieldNode = Java.type('org.objectweb.asm.tree.FieldNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodNode = Java.type('org.objectweb.asm.tree.MethodNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var runner = 'serverfixes/forgescale/FunctionRunner';
  var line = runner + '$Line';
  var entry = 'net/minecraft/commands/CommandFunction$CommandEntry';
  var manager = 'net/minecraft/server/ServerFunctionManager';
  var source = 'Lnet/minecraft/commands/CommandSourceStack;';
  var dispatcher = 'Lcom/mojang/brigadier/CommandDispatcher;';
  var parse = 'Lcom/mojang/brigadier/ParseResults;';
  var object = 'Ljava/lang/Object;';

  function list(nodes) {
    var code = new InsnList();
    for (var i = 0; i < nodes.length; i++) code.add(nodes[i]);
    return code;
  }
  function load(index) { return new VarInsnNode(O.ALOAD, index); }
  function op(code) { return new InsnNode(code); }
  function dispatch() {
    return new MethodInsnNode(O.INVOKEVIRTUAL, manager, 'm_136127_', '()' + dispatcher, false);
  }
  function parsed() { return new FieldInsnNode(O.GETFIELD, entry, 'f_78004_', parse); }

  return {
    forgescale_compiled_functions: {
      target: { type: 'CLASS', name: 'net.minecraft.commands.CommandFunction$CommandEntry' },
      transformer: function(node) {
        var field = 'forgescale$chain';
        node.interfaces.add(line);
        node.fields.add(new FieldNode(O.ACC_PRIVATE | O.ACC_VOLATILE | O.ACC_SYNTHETIC, field, object, null, null));
        var get = new MethodNode(O.ACC_PUBLIC, field, '()' + object, null, null);
        get.instructions.add(list([load(0), new FieldInsnNode(O.GETFIELD, entry, field, object), op(O.ARETURN)]));
        get.maxStack = 1;
        get.maxLocals = 1;
        var set = new MethodNode(O.ACC_PUBLIC, field, '(' + object + ')V', null, null);
        set.instructions.add(list([load(0), load(1), new FieldInsnNode(O.PUTFIELD, entry, field, object),
          op(O.RETURN)]));
        set.maxStack = 2;
        set.maxLocals = 2;

        var found = 0;
        for (var i = 0; i < node.methods.size(); i++) {
          var method = node.methods.get(i);
          if (method.desc !== '(L' + manager + ';' + source + ')I') continue;
          var vanilla = new LabelNode();
          method.instructions.insert(list([
            load(1), dispatch(), load(0), parsed(),
            new MethodInsnNode(O.INVOKESTATIC, runner, 'handles', '(' + dispatcher + parse + ')Z', false),
            new JumpInsnNode(O.IFEQ, vanilla),
            load(0), load(1), dispatch(), load(0), parsed(), load(2),
            new MethodInsnNode(O.INVOKESTATIC, runner, 'run',
              '(L' + line + ';' + dispatcher + parse + object + ')I', false),
            op(O.IRETURN), vanilla]));
          method.maxStack = Math.max(method.maxStack, 4);
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: expected one function line runner, found ' + found);
        node.methods.add(get);
        node.methods.add(set);
        return node;
      }
    }
  };
}
