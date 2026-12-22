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
  return {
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
    forgescale_structure_corners: {
      target: {type: 'METHOD', class: 'net.minecraft.world.level.levelgen.structure.Structure',
        methodName: 'm_226613_', methodDesc: corners},
      transformer: function(method) {
        var code = new List();
        var original = new Label();
        code.add(new Var(O.ALOAD, 0));
        for (var i = 1; i <= 4; i++) code.add(new Var(O.ILOAD, i));
        code.add(new Call(O.INVOKESTATIC, helper, 'corners', corners, false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, original));
        code.add(new Insn(O.ARETURN));
        code.add(original);
        code.add(new Insn(O.POP));
        method.instructions.insert(code);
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
