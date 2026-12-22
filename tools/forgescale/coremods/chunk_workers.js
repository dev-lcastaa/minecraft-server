function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var executor = 'Ljava/util/concurrent/Executor;';
  var chunk = 'Lnet/minecraft/world/level/chunk/ChunkAccess;';
  var future = 'Ljava/util/concurrent/CompletableFuture;';
  var random = 'Lnet/minecraft/world/level/levelgen/RandomState;';
  var blender = 'Lnet/minecraft/world/level/levelgen/blending/Blender;';

  function stage(name, noise) {
    return {
      target: {
        type: 'METHOD', class: 'net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator',
        methodName: name, methodDesc: '(' + executor + (noise ? blender + random : random + blender) +
          'Lnet/minecraft/world/level/StructureManager;' + chunk + ')' + future
      },
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var suppliers = 0;
        var releases = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.owner !== 'java/util/concurrent/CompletableFuture') continue;
          var release = node.getOpcode() === O.INVOKEVIRTUAL && node.name === 'whenCompleteAsync' &&
            node.desc === '(Ljava/util/function/BiConsumer;' + executor + ')' + future;
          if (release) releases++;
          else if (node.getOpcode() === O.INVOKESTATIC && node.name === 'supplyAsync' &&
                   node.desc === '(Ljava/util/function/Supplier;' + executor + ')' + future) suppliers++;
          else continue;
          // Change only the executor. Keep the original supplier, completion and section locks.
          var code = new List();
          code.add(new Var(O.ALOAD, 1));
          code.add(new Var(O.ALOAD, 5));
          code.add(new Insn(release ? O.ICONST_1 : O.ICONST_0));
          code.add(new Call(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkWorkers', 'route',
            '(' + executor + executor + chunk + 'Z)' + executor, false));
          method.instructions.insertBefore(node, code);
        }
        if (suppliers !== 1 || releases !== (noise ? 1 : 0))
          throw new Error('ForgeScale: unexpected terrain task layout in ' + name);
        method.maxStack += 3;
        return method;
      }
    };
  }

  return {
    forgescale_biomes: stage('m_213908_', false),
    forgescale_noise: stage('m_213974_', true)
  };
}
