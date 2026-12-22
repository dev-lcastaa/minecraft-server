function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  return {
    forgescale_readiness: {
      target: {type: 'CLASS', name: 'net.minecraft.server.level.ServerChunkCache'},
      transformer: function(owner) {
        var Method = Java.type('org.objectweb.asm.tree.MethodNode');
        var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
        var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
        var status = 'net/minecraft/world/level/chunk/ChunkStatus';
        var future = 'Ljava/util/concurrent/CompletableFuture;';
        var desc = '(IIL' + status + ';Z)' + future;
        var found = false;
        for (var i = 0; i < owner.methods.size(); i++) {
          var m = owner.methods.get(i);
          if (m.name === 'm_8456_' && m.desc === desc) found = true;
        }
        if (!found) throw new Error('ForgeScale: missing nonblocking chunk request');
        var method = new Method(O.ACC_PUBLIC | O.ACC_SYNTHETIC, 'forgescale$requestFull', '(II)' + future, null, null);
        var code = method.instructions;
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new VarInsnNode(O.ILOAD, 1));
        code.add(new VarInsnNode(O.ILOAD, 2));
        code.add(new Field(O.GETSTATIC, status, 'f_62326_', 'L' + status + ';'));
        // false: never force a distance-manager update or create an UNKNOWN ticket.
        code.add(new Insn(O.ICONST_0));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, owner.name, 'm_8456_', desc, false));
        code.add(new Insn(O.ARETURN));
        method.maxStack = 5;
        method.maxLocals = 3;
        owner.interfaces.add('serverfixes/forgescale/ChunkReadiness');
        owner.methods.add(method);
        return owner;
      }
    },
    forgescale_level_random: {
      target: {
        type: 'METHOD', class: 'net.minecraft.world.level.Level', methodName: '<init>',
        methodDesc: '(Lnet/minecraft/world/level/storage/WritableLevelData;Lnet/minecraft/resources/ResourceKey;' +
          'Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/core/Holder;Ljava/util/function/Supplier;ZZJI)V'
      },
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        for (var i = 1; i < nodes.length; i++) {
          var field = nodes[i], factory = nodes[i - 1];
          if (field.getOpcode() !== O.PUTFIELD || field.name !== 'f_46441_' ||
              field.owner !== 'net/minecraft/world/level/Level') continue;
          if (factory.getOpcode() !== O.INVOKESTATIC || factory.owner !== 'net/minecraft/util/RandomSource' ||
              factory.name !== 'm_216327_' || factory.desc !== '()Lnet/minecraft/util/RandomSource;')
            throw new Error('ForgeScale: unexpected shared level random source');
          method.instructions.insertBefore(factory, new VarInsnNode(O.ILOAD, 6));
          method.instructions.set(factory, new MethodInsnNode(O.INVOKESTATIC,
            'serverfixes/forgescale/LevelRandom', 'create', '(Z)Lnet/minecraft/util/RandomSource;', false));
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: missing shared level random source');
        return method;
      }
    },
    forgescale_chunk_wait: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.server.level.ServerChunkCache',
        methodName: 'm_7587_',
        methodDesc: '(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;'
      },
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var wait = null;
        var future = -1;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.name === 'm_8456_' &&
              nodes[i + 1].getOpcode() === O.ASTORE) future = nodes[i + 1].var;
          if (node.getOpcode() !== O.INVOKEVIRTUAL ||
              node.owner !== 'net/minecraft/server/level/ServerChunkCache$MainThreadExecutor' ||
              node.name !== 'm_18701_' || node.desc !== '(Ljava/util/function/BooleanSupplier;)V') continue;
          if (wait !== null) throw new Error('ForgeScale: ambiguous chunk wait');
          wait = node;
        }
        if (wait === null || future < 0) throw new Error('ForgeScale: missing chunk wait');
        var time = method.maxLocals;
        method.maxLocals += 6;
        method.maxStack += 9;
        var before = new InsnList();
        before.add(new VarInsnNode(O.ALOAD, 0));
        before.add(new VarInsnNode(O.ILOAD, 1));
        before.add(new VarInsnNode(O.ILOAD, 2));
        before.add(new VarInsnNode(O.ALOAD, future));
        before.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkPriority', 'await',
          '(Lnet/minecraft/server/level/ServerChunkCache;IILjava/util/concurrent/CompletableFuture;)V', false));
        before.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkPipeline', 'workerTime', '()J', false));
        before.add(new VarInsnNode(O.LSTORE, time + 2));
        before.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkPipeline', 'worldgenTime', '()J', false));
        before.add(new VarInsnNode(O.LSTORE, time + 4));
        before.add(new MethodInsnNode(O.INVOKESTATIC, 'java/lang/System', 'nanoTime', '()J', false));
        before.add(new VarInsnNode(O.LSTORE, time));
        method.instructions.insertBefore(wait, before);
        var after = new InsnList();
        after.add(new VarInsnNode(O.LLOAD, time));
        after.add(new VarInsnNode(O.LLOAD, time + 2));
        after.add(new VarInsnNode(O.LLOAD, time + 4));
        after.add(new VarInsnNode(O.ALOAD, 0));
        after.add(new VarInsnNode(O.ILOAD, 1));
        after.add(new VarInsnNode(O.ILOAD, 2));
        after.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkWait', 'record',
          '(JJJLnet/minecraft/server/level/ServerChunkCache;II)V', false));
        method.instructions.insert(wait, after);
        return method;
      }
    }
  };
}
