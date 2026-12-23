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
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var refs = 'serverfixes/forgescale/PredicateRefs';
  var cached = refs + '$Cached';
  var entry = 'L' + refs + '$Entry;';
  var reference = 'net/minecraft/world/level/storage/loot/predicates/ConditionReference';
  var visited = 'net/minecraft/world/level/storage/loot/LootContext$VisitedEntry';
  var dataType = 'Lnet/minecraft/world/level/storage/loot/LootDataType;';
  var object = 'Ljava/lang/Object;';

  function list(nodes) {
    var code = new InsnList();
    for (var i = 0; i < nodes.length; i++) code.add(nodes[i]);
    return code;
  }
  function call(name, desc) { return new MethodInsnNode(O.INVOKESTATIC, refs, name, desc, false); }
  function load(index) { return new VarInsnNode(O.ALOAD, index); }
  function op(code) { return new InsnNode(code); }

  function patchTest(method) {
    var found = 0;
    var nodes = method.instructions.toArray();
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      if (node.getOpcode() !== O.INVOKEINTERFACE || node.name !== 'm_278789_') continue;
      // Stack before the lookup arguments is the resolver: GETSTATIC type, ALOAD 0, GETFIELD name.
      var type = node.getPrevious().getPrevious().getPrevious();
      if (type.getOpcode() !== O.GETSTATIC) continue;
      var miss = new LabelNode();
      var done = new LabelNode();
      method.instructions.insertBefore(type, list([
        op(O.DUP), load(0), op(O.SWAP),
        call('cached', '(L' + cached + ';' + object + ')' + object),
        op(O.DUP), new JumpInsnNode(O.IFNULL, miss),
        op(O.SWAP), op(O.POP), new JumpInsnNode(O.GOTO, done),
        miss, op(O.POP), op(O.DUP)]));
      // resolver, value -> value, resolver, this
      method.instructions.insert(node, list([
        op(O.SWAP), load(0),
        call('remember', '(' + object + object + 'L' + cached + ';)' + object),
        done]));
      found++;
    }
    if (found !== 1) throw new Error('ForgeScale: expected one predicate lookup, found ' + found);
    method.maxStack += 4;
  }

  function guard(rest) {
    return [new FieldInsnNode(O.GETSTATIC, refs, 'ENABLED', 'Z'), new JumpInsnNode(O.IFEQ, rest)];
  }

  return {
    forgescale_predicate_reference: {
      target: { type: 'CLASS', name: 'net.minecraft.world.level.storage.loot.predicates.ConditionReference' },
      transformer: function(node) {
        var field = 'forgescale$entry';
        node.interfaces.add(cached);
        node.fields.add(new FieldNode(O.ACC_PRIVATE | O.ACC_VOLATILE | O.ACC_SYNTHETIC, field, entry, null, null));
        var get = new MethodNode(O.ACC_PUBLIC, 'forgescale$get', '()' + entry, null, null);
        get.instructions.add(list([load(0), new FieldInsnNode(O.GETFIELD, reference, field, entry), op(O.ARETURN)]));
        get.maxStack = 1;
        get.maxLocals = 1;
        var set = new MethodNode(O.ACC_PUBLIC, 'forgescale$set', '(' + entry + ')V', null, null);
        set.instructions.add(list([load(0), load(1), new FieldInsnNode(O.PUTFIELD, reference, field, entry),
          op(O.RETURN)]));
        set.maxStack = 2;
        set.maxLocals = 2;
        var tests = 0;
        for (var i = 0; i < node.methods.size(); i++) {
          var method = node.methods.get(i);
          if (method.desc === '(Lnet/minecraft/world/level/storage/loot/LootContext;)Z') {
            patchTest(method);
            tests++;
          }
        }
        if (tests !== 1) throw new Error('ForgeScale: expected one predicate test, found ' + tests);
        node.methods.add(get);
        node.methods.add(set);
        return node;
      }
    },
    forgescale_visited_hash: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.storage.loot.LootContext$VisitedEntry',
        methodName: 'hashCode', methodDesc: '()I' },
      transformer: function(method) {
        var vanilla = new LabelNode();
        method.instructions.insert(list(guard(vanilla).concat([
          load(0), new FieldInsnNode(O.GETFIELD, visited, 'f_278478_', dataType),
          load(0), new FieldInsnNode(O.GETFIELD, visited, 'f_278374_', object),
          call('hash', '(' + object + object + ')I'), op(O.IRETURN), vanilla])));
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    },
    forgescale_visited_equals: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.storage.loot.LootContext$VisitedEntry',
        methodName: 'equals', methodDesc: '(Ljava/lang/Object;)Z' },
      transformer: function(method) {
        var vanilla = new LabelNode();
        var different = new LabelNode();
        function other(name, desc) {
          return [load(0), new FieldInsnNode(O.GETFIELD, visited, name, desc),
            load(1), new TypeInsnNode(O.CHECKCAST, visited), new FieldInsnNode(O.GETFIELD, visited, name, desc),
            new JumpInsnNode(O.IF_ACMPNE, different)];
        }
        method.instructions.insert(list(guard(vanilla).concat(
          [load(1), new TypeInsnNode(O.INSTANCEOF, visited), new JumpInsnNode(O.IFEQ, different)],
          other('f_278478_', dataType), other('f_278374_', object),
          [op(O.ICONST_1), op(O.IRETURN), different, op(O.ICONST_0), op(O.IRETURN), vanilla])));
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    }
  };
}
