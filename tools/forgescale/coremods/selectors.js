function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var lookup = 'net/minecraft/world/level/entity/EntityLookup';
  var map = 'it/unimi/dsi/fastutil/ints/Int2ObjectMap';
  var linked = 'it/unimi/dsi/fastutil/ints/Int2ObjectLinkedOpenHashMap';
  var typed = 'serverfixes/forgescale/TypedEntityMap';
  var test = 'Lnet/minecraft/world/level/entity/EntityTypeTest;';
  var consumer = 'Lnet/minecraft/util/AbortableIterationConsumer;';
  return {
    forgescale_typed_entities_create: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.entity.EntityLookup',
        methodName: '<init>', methodDesc: '()V' },
      transformer: function(method) {
        var found = 0;
        var nodes = method.instructions.toArray();
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.NEW && node.desc === linked) {
            var dup = node.getNext();
            var init = dup.getNext();
            if (dup.getOpcode() !== O.DUP || init.getOpcode() !== O.INVOKESPECIAL || init.owner !== linked) break;
            method.instructions.insertBefore(node,
              new MethodInsnNode(O.INVOKESTATIC, typed, 'create', '()L' + map + ';', false));
            method.instructions.remove(node);
            method.instructions.remove(dup);
            method.instructions.remove(init);
            found++;
          }
        }
        if (found !== 1) throw new Error('ForgeScale: expected one entity id map, found ' + found);
        return method;
      }
    },
    forgescale_typed_entities_scan: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.entity.EntityLookup',
        methodName: 'm_260822_', methodDesc: '(' + test + consumer + ')V' },
      transformer: function(method) {
        var vanilla = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new FieldInsnNode(O.GETFIELD, lookup, 'f_156807_', 'L' + map + ';'));
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new VarInsnNode(O.ALOAD, 2));
        code.add(new MethodInsnNode(O.INVOKESTATIC, typed, 'visit',
          '(Ljava/lang/Object;' + test + consumer + ')Z', false));
        code.add(new JumpInsnNode(O.IFEQ, vanilla));
        code.add(new InsnNode(O.RETURN));
        code.add(vanilla);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 3);
        return method;
      }
    },
    forgescale_alive_last: {
      target: { type: 'METHOD', class: 'net.minecraft.commands.arguments.selector.EntitySelectorParser',
        methodName: 'm_121281_', methodDesc: '()V' },
      transformer: function(method) {
        var found = 0;
        var nodes = method.instructions.toArray();
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEDYNAMIC || node.name !== 'test') continue;
          var handle = node.bsmArgs[1];
          if (String(handle.getName()) !== 'm_6084_') continue;
          method.instructions.set(node, new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/AliveLast',
            'create', '()Ljava/util/function/Predicate;', false));
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: expected one alive filter, found ' + found);
        return method;
      }
    }
  };
}
