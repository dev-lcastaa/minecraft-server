function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var helper = 'serverfixes/forgescale/StructureHeights';
  var batch = 'L' + helper + '$Batch;';
  var structure = 'net/minecraft/world/level/levelgen/structure/';
  var placer = structure + 'pools/JigsawPlacement$Placer';
  var corners = '(L' + structure + 'Structure$GenerationContext;IIII)[I';
  var generator = 'net/minecraft/world/level/chunk/ChunkGenerator';
  var inputs = 'Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/levelgen/RandomState;';
  var sample = 'IILnet/minecraft/world/level/levelgen/Heightmap$Types;' + inputs;
  var context = 'L' + structure + 'Structure$GenerationContext;';
  var valhelsia = 'com.stal111.valhelsia_structures.';

  function cornerHook(owner, name, probe) {
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: corners},
      transformer: function(method) {
        var code = new List();
        var original = new Label();
        code.add(new Var(O.ALOAD, 0));
        for (var i = 1; i <= 4; i++) code.add(new Var(O.ILOAD, i));
        code.add(new Call(O.INVOKESTATIC, helper, probe, corners, false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, original));
        code.add(new Insn(O.ARETURN));
        code.add(original);
        code.add(new Insn(O.POP));
        method.instructions.insert(code);
        method.maxStack = Math.max(5, method.maxStack);
        return method;
      }
    };
  }

  function spawnerHook(provider) {
    return {
      target: {type: 'METHOD', class: valhelsia + 'common.world.structures.height.' + provider,
        methodName: 'sample', methodDesc: '(Lnet/minecraft/core/BlockPos;' + context +
          'Lnet/minecraft/world/level/levelgen/Heightmap$Types;)Ljava/util/OptionalInt;'},
      transformer: function(method) {
        var nodes = method.instructions.toArray(), column = null, finish = null;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEVIRTUAL) continue;
          if (node.owner === generator && node.name === 'm_214184_' && nodes[i + 1].getOpcode() === O.ASTORE)
            column = nodes[i + 1];
          if (node.name === 'maxY' && column && nodes[i + 1].getOpcode() === O.ISTORE)
            finish = nodes[i + 1];
        }
        if (!finish) throw new Error('ForgeScale: unexpected spawner column layout');
        // Overlap the detached column with maxY, resolving once before the vertical scan.
        method.instructions.set(column.getPrevious(), new Call(O.INVOKESTATIC, helper, 'spawnerColumn',
          '(L' + generator + ';II' + inputs + ')Ljava/util/function/Supplier;', false));
        var code = new List();
        code.add(new Var(O.ALOAD, column.var));
        code.add(new Call(O.INVOKEINTERFACE, 'java/util/function/Supplier', 'get', '()Ljava/lang/Object;', true));
        var Type = Java.type('org.objectweb.asm.tree.TypeInsnNode');
        code.add(new Type(O.CHECKCAST, 'net/minecraft/world/level/NoiseColumn'));
        code.add(new Var(O.ASTORE, column.var));
        method.instructions.insert(finish, code);
        return method;
      }
    };
  }

  return {
    forgescale_structure_corners: cornerHook('net.minecraft.world.level.levelgen.structure.Structure',
      'm_226613_', 'corners'),
    forgescale_flat_corners: cornerHook(valhelsia + 'utils.StructureUtils', 'getCornerHeights', 'flatCorners'),
    forgescale_spawner: spawnerHook('SpawnerRoomHeightProvider'),
    forgescale_deep_spawner: spawnerHook('DeepSpawnerRoomHeightProvider'),
    forgescale_grid: {
      target: {type: 'METHOD', class: 'com.finndog.moogs_structures.world.structures.GenericJigsawStructure',
        methodName: 'extraSpawningChecks', methodDesc: '(' + context + 'Lnet/minecraft/core/BlockPos;)Z'},
      transformer: function(method) {
        var nodes = method.instructions.toArray(), radius = null, height = null, owner;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.GETFIELD && node.name === 'terrainHeightCheckRadius' &&
              nodes[i + 1].name === 'get' && nodes[i + 3].name === 'intValue' && nodes[i + 4].getOpcode() === O.ISTORE) {
            radius = nodes[i + 4];
            owner = node.owner;
          }
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.owner === generator &&
              node.name === 'm_214096_' && node.desc === '(' + sample + ')I') {
            if (!radius || height) throw new Error('ForgeScale: unexpected terrain grid order');
            height = node;
          }
        }
        if (!height) throw new Error('ForgeScale: missing terrain grid');
        var grid = 'L' + helper + '$Grid;', slot = method.maxLocals++;
        var code = new List();
        code.add(new Var(O.ALOAD, 1));
        code.add(new Var(O.ILOAD, radius.var));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, owner, 'projectStartToHeightmap', 'Ljava/util/Optional;'));
        code.add(new Call(O.INVOKESTATIC, helper, 'grid', '(' + context + 'ILjava/util/Optional;)' + grid, false));
        code.add(new Var(O.ASTORE, slot));
        method.instructions.insert(radius, code);
        method.instructions.insertBefore(height, new Var(O.ALOAD, slot));
        method.instructions.set(height, new Call(O.INVOKESTATIC, helper, 'gridHeight',
          '(L' + generator + ';' + sample + grid + ')I', false));
        method.maxStack++;
        return method;
      }
    },
    forgescale_portal_columns: {
      target: {type: 'METHOD', class: 'net.minecraft.world.level.levelgen.structure.structures.RuinedPortalStructure',
        methodName: 'm_229266_', methodDesc: '(Lnet/minecraft/util/RandomSource;L' + generator + ';L' +
          structure + 'structures/RuinedPortalPiece$VerticalPlacement;ZIIL' + structure + 'BoundingBox;' + inputs + ')I'},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var start = null, finish = null;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEINTERFACE || node.owner !== 'java/util/List' || node.name !== 'stream') continue;
          var lambda = nodes[i + 4];
          if (lambda.getOpcode() !== O.INVOKEDYNAMIC || lambda.bsmArgs[1].getName() !== 'm_229276_' ||
              nodes[i + 5].name !== 'map' || nodes[i + 7].name !== 'collect' ||
              nodes[i + 8].getOpcode() !== O.CHECKCAST || nodes[i + 8].desc !== 'java/util/List' || start)
            throw new Error('ForgeScale: unexpected portal column stream');
          start = node;
          finish = nodes[i + 8];
        }
        if (!start) throw new Error('ForgeScale: missing portal column stream');
        var code = new List(), vanilla = new Label(), done = new Label();
        code.add(new Insn(O.DUP));
        code.add(new Var(O.ALOAD, 1));
        code.add(new Var(O.ALOAD, 7));
        code.add(new Var(O.ALOAD, 8));
        code.add(new Call(O.INVOKESTATIC, helper, 'columns',
          '(Ljava/util/List;L' + generator + ';' + inputs + ')Ljava/util/List;', false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, vanilla));
        code.add(new Insn(O.SWAP));
        code.add(new Insn(O.POP));
        code.add(new Jump(O.GOTO, done));
        code.add(vanilla);
        code.add(new Insn(O.POP));
        method.instructions.insertBefore(start, code);
        method.instructions.insert(finish, done);
        method.maxStack = Math.max(5, method.maxStack);
        return method;
      }
    },
    forgescale_jigsaw_heights: {
      target: {type: 'METHOD', class: 'net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement$Placer',
        methodName: 'm_227264_', methodDesc: '(L' + structure + 'PoolElementStructurePiece;' +
          'Lorg/apache/commons/lang3/mutable/MutableObject;IZ' + inputs + ')V'},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var slot = method.maxLocals;
        method.maxLocals += 1;
        var lists = 0;
        var heights = 0;
        var rigid = -1;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.GETSTATIC && node.name === 'RIGID' && lists === 0) rigid = -2;
          if (node.getOpcode() === O.ISTORE && rigid === -2) rigid = node.var;
          if (node.getOpcode() !== O.INVOKEVIRTUAL) continue;
          if (node.owner === structure + 'pools/StructurePoolElement' && node.name === 'm_213638_') {
            // Only the first list contains parent connectors; the second is inside the child loop.
            if (++lists !== 1) continue;
            if (rigid < 0) throw new Error('ForgeScale: missing parent projection local');
            var code = new List();
            code.add(new Insn(O.DUP));
            code.add(new Var(O.ILOAD, rigid));
            code.add(new Var(O.ALOAD, 0));
            code.add(new Field(O.GETFIELD, placer, 'f_210317_', 'L' + generator + ';'));
            code.add(new Var(O.ALOAD, 5));
            code.add(new Var(O.ALOAD, 6));
            code.add(new Call(O.INVOKESTATIC, helper, 'prepare',
              '(Ljava/util/List;ZL' + generator + ';' + inputs + ')' + batch, false));
            code.add(new Var(O.ASTORE, slot));
            method.instructions.insert(node, code);
          } else if (node.owner === generator && node.name === 'm_223221_' && node.desc === '(' + sample + ')I') {
            method.instructions.insertBefore(node, new Var(O.ALOAD, slot));
            method.instructions.set(node, new Call(O.INVOKESTATIC, helper, 'height',
              '(L' + generator + ';' + sample + batch + ')I', false));
            heights++;
          }
        }
        if (lists !== 2 || heights !== 2) throw new Error('ForgeScale: unexpected jigsaw height layout');
        method.maxStack += 5;
        return method;
      }
    }
  };
}
