function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var owner = 'net/minecraft/network/syncher/SynchedEntityData';
  var item = owner + '$DataItem';
  var accessor = 'net/minecraft/network/syncher/EntityDataAccessor';
  var map = 'it/unimi/dsi/fastutil/ints/Int2ObjectMap';
  var openMap = 'it/unimi/dsi/fastutil/ints/Int2ObjectOpenHashMap';
  var ours = 'serverfixes/forgescale/EntityDataMap';
  function field() {
    return new FieldInsnNode(O.GETFIELD, owner, 'f_135345_', 'L' + map + ';');
  }
  return {
    forgescale_entity_data_create: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.network.syncher.SynchedEntityData',
        methodName: '<init>',
        methodDesc: '(Lnet/minecraft/world/entity/Entity;)V'
      },
      transformer: function(method) {
        var found = 0;
        var nodes = method.instructions.toArray();
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.NEW && node.desc === openMap) {
            // NEW, DUP, INVOKESPECIAL <init> becomes one factory call.
            var dup = node.getNext();
            var init = dup.getNext();
            if (dup.getOpcode() !== O.DUP || init.getOpcode() !== O.INVOKESPECIAL || init.owner !== openMap) break;
            method.instructions.insertBefore(node,
              new MethodInsnNode(O.INVOKESTATIC, ours, 'create', '()L' + map + ';', false));
            method.instructions.remove(node);
            method.instructions.remove(dup);
            method.instructions.remove(init);
            found++;
          }
        }
        if (found !== 1) throw new Error('ForgeScale: expected one entity data map, found ' + found);
        return method;
      }
    },
    forgescale_entity_data_read: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.network.syncher.SynchedEntityData',
        methodName: 'm_135379_',
        methodDesc: '(L' + accessor + ';)L' + item + ';'
      },
      transformer: function(method) {
        // Only our map is safe to read unlocked; anything else keeps the vanilla locked path.
        var vanilla = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(field());
        code.add(new TypeInsnNode(O.INSTANCEOF, ours));
        code.add(new JumpInsnNode(O.IFEQ, vanilla));
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(field());
        code.add(new VarInsnNode(O.ALOAD, 1));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, accessor, 'm_135015_', '()I', false));
        code.add(new MethodInsnNode(O.INVOKEINTERFACE, map, 'get', '(I)Ljava/lang/Object;', true));
        code.add(new TypeInsnNode(O.CHECKCAST, item));
        code.add(new InsnNode(O.ARETURN));
        code.add(vanilla);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    }
  };
}
