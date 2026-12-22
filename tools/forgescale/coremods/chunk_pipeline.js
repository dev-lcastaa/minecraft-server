function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var Const = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var helper = 'serverfixes/forgescale/ChunkPipeline';
  var lanes = 'serverfixes/forgescale/GenerationLane';
  var level = 'Lnet/minecraft/server/level/ServerLevel;';
  var map = 'net.minecraft.server.level.ChunkMap';
  var status = 'Lnet/minecraft/world/level/chunk/ChunkStatus;';
  var holder = 'Lnet/minecraft/server/level/ChunkHolder;';
  var future = 'Ljava/util/concurrent/CompletableFuture;';
  var executor = 'Ljava/util/concurrent/Executor;';

  function hook(owner, name, desc, stage, boundary, lane) {
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: desc + future},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var time = method.maxLocals;
        if (stage) {
          method.maxLocals += 2;
          var start = new List();
          start.add(new Call(O.INVOKESTATIC, helper, 'begin', '()J', false));
          start.add(new Var(O.LSTORE, time));
          method.instructions.insert(start);
        }
        method.maxStack += 5;
        var observed = 0;
        var wrapped = 0;
        var dependencies = -1;
        var routed = 0;
        var direct = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (stage === 'full' && node.getOpcode() === O.INVOKEVIRTUAL &&
              node.owner === 'net/minecraft/world/level/chunk/ChunkStatus' && node.name === 'm_223244_') {
            var load = new List();
            load.add(new Var(O.ALOAD, 2));
            load.add(new Call(O.INVOKESTATIC, 'serverfixes/forgescale/WorldgenDispatcher', 'directLoad',
              '(' + status + ')V', false));
            method.instructions.insert(node, load);
            direct++;
          }
          // Select parallel continuations separately from the captured level executor.
          if (lane === 'worker' && node.getOpcode() === O.INVOKEVIRTUAL &&
              node.owner === 'java/util/concurrent/CompletableFuture' && node.name === 'thenComposeAsync' &&
              node.desc === '(Ljava/util/function/Function;' + executor + ')' + future) {
            if (dependencies < 0) throw new Error('ForgeScale: missing generation dependencies');
            var route = new List();
            var generator = 'Lnet/minecraft/world/level/chunk/ChunkGenerator;';
            route.add(new Var(O.ALOAD, dependencies));
            route.add(new Var(O.ALOAD, 1));
            route.add(new Var(O.ALOAD, 2));
            route.add(new Var(O.ALOAD, 0));
            route.add(new Field(O.GETFIELD, 'net/minecraft/server/level/ChunkMap', 'f_140136_', generator));
            route.add(new Var(O.ALOAD, 0));
            route.add(new Field(O.GETFIELD, 'net/minecraft/server/level/ChunkMap', 'f_140133_',
              'Lnet/minecraft/server/level/ServerLevel;'));
            route.add(new Call(O.INVOKESTATIC, 'serverfixes/forgescale/WorldgenDispatcher', 'select',
              '(' + executor + future + holder + status + generator + 'Lnet/minecraft/server/level/ServerLevel;)' + executor, false));
            method.instructions.insertBefore(node, route);
            routed++;
          }
          if (lane && node.getOpcode() === O.INVOKEDYNAMIC && node.name === 'execute' &&
              node.desc === '(Lnet/minecraft/server/level/ChunkMap;' + holder + ')' + executor) {
            var wrap = new List();
            if (lane === 'worker') {
              wrap.add(new Var(O.ALOAD, 0));
              wrap.add(new Field(O.GETFIELD, 'net/minecraft/server/level/ChunkMap', 'f_140133_', level));
              wrap.add(new Var(O.ALOAD, 1));
              wrap.add(new Var(O.ALOAD, 2));
              wrap.add(new Call(O.INVOKESTATIC, lanes, 'route',
                '(' + executor + level + holder + status + ')' + executor, false));
            }
            wrap.add(new Const(lane));
            wrap.add(new Call(O.INVOKESTATIC, helper, 'dispatch',
              '(' + executor + 'Ljava/lang/String;)' + executor, false));
            if (lane === 'worker') {
              wrap.add(new Var(O.ALOAD, 1));
              wrap.add(new Var(O.ALOAD, 2));
              wrap.add(new Var(O.ALOAD, 0));
              wrap.add(new Field(O.GETFIELD, 'net/minecraft/server/level/ChunkMap', 'f_140133_',
                'Lnet/minecraft/server/level/ServerLevel;'));
              wrap.add(new Call(O.INVOKESTATIC, 'serverfixes/forgescale/ChunkWorkers', 'tag',
                '(' + executor + holder + status + 'Lnet/minecraft/server/level/ServerLevel;)' + executor, false));
            }
            method.instructions.insert(node, wrap);
            wrapped++;
          }
          if (!stage) continue;
          if (boundary) {
            if (node.getOpcode() !== O.INVOKEVIRTUAL || node.name !== boundary ||
                node.owner !== 'net/minecraft/server/level/ChunkMap' || !node.desc.endsWith(')' + future)) continue;
            if (lane === 'worker' && nodes[i + 1].getOpcode() === O.ASTORE)
              dependencies = nodes[i + 1].var;
          } else if (node.getOpcode() !== O.ARETURN) continue;
          var observe = new List();
          observe.add(new Insn(O.DUP));
          observe.add(new Var(O.LLOAD, time));
          if (boundary) {
            observe.add(new Const(stage));
            observe.add(new Call(O.INVOKESTATIC, helper, 'observe', '(' + future + 'JLjava/lang/String;)V', false));
            method.instructions.insert(node, observe);
          } else {
            observe.add(new Var(O.ALOAD, stage === 'full' ? 2 : 0));
            observe.add(new Call(O.INVOKESTATIC, helper, stage, '(' + future + 'J' + status + ')V', false));
            method.instructions.insertBefore(node, observe);
          }
          observed++;
        }
        if ((stage && !observed) || (boundary && observed !== 1) || (lane && wrapped !== 1) ||
            (lane === 'worker' && routed !== 1) || (stage === 'full' && direct !== 1))
          throw new Error('ForgeScale: unexpected chunk pipeline in ' + name);
        return method;
      }
    };
  }

  return {
    forgescale_lane_drain: {
      target: {type: 'METHOD', class: map, methodName: 'm_201907_', methodDesc: '()Z'},
      transformer: function(method) {
        var nodes = method.instructions.toArray(), found = 0;
        for (var i = 0; i < nodes.length; i++) {
          if (nodes[i].getOpcode() !== O.IRETURN) continue;
          var code = new List();
          code.add(new Var(O.ALOAD, 0));
          code.add(new Field(O.GETFIELD, 'net/minecraft/server/level/ChunkMap', 'f_140133_', level));
          code.add(new Call(O.INVOKESTATIC, lanes, 'busy', '(Z' + level + ')Z', false));
          method.instructions.insertBefore(nodes[i], code);
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: unexpected generation drain predicate');
        method.maxStack++;
        return method;
      }
    },
    forgescale_full: hook(map, 'm_140292_', '(' + holder + status + ')', 'full'),
    forgescale_read: hook(map, 'm_214963_', '(Lnet/minecraft/world/level/ChunkPos;)', 'read', 'm_223454_'),
    forgescale_dependencies: hook(map, 'm_140360_', '(' + holder + status + ')',
      'dependencies', 'm_280541_', 'worker'),
    forgescale_publish: hook(map, 'm_140383_', '(' + holder + ')', null, null, 'publish'),
    forgescale_generate: hook('net.minecraft.world.level.chunk.ChunkStatus', 'm_280308_',
      '(' + executor + 'Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkGenerator;' +
      'Lnet/minecraft/world/level/levelgen/structure/templatesystem/StructureTemplateManager;' +
      'Lnet/minecraft/server/level/ThreadedLevelLightEngine;Ljava/util/function/Function;Ljava/util/List;)', 'generate')
  };
}
