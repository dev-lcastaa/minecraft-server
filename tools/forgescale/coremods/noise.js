function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var heights = 'serverfixes/forgescale/StructureHeights';
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var level = 'net/minecraft/world/level/levelgen/';
  var density = 'L' + level + 'DensityFunction;';
  var visitor = 'L' + level + 'DensityFunction$Visitor;';
  var coordinate = 'L' + level + 'DensityFunctions$Spline$Coordinate;';
  var splineVisitor = 'Lnet/minecraft/util/CubicSpline$CoordinateVisitor;';
  var graph = 'serverfixes/forgescale/NoiseGraph';
  var cache = 'serverfixes/forgescale/HeightCache';
  var key = 'L' + cache + '$Key;';
  var inputs = 'IIL' + level + 'Heightmap$Types;Lnet/minecraft/world/level/LevelHeightAccessor;L' + level + 'RandomState;';

  function fluid(name, desc) {
    return {
      target: target('Aquifer$NoiseBasedAquifer', name, desc),
      transformer: function(method) {
        var context = 'L' + level + 'DensityFunction$FunctionContext;';
        var nodes = method.instructions.toArray(), found = 0;
        for (var i = 0; i < nodes.length; i++) {
          var call = nodes[i];
          if (call.getOpcode() !== O.INVOKEINTERFACE || call.owner !== level + 'DensityFunction' ||
              call.name !== 'm_207386_' || call.desc !== '(' + context + ')D') continue;
          method.instructions.set(call, new Call(O.INVOKESTATIC, 'serverfixes/forgescale/ColumnNoise',
            'fluid', '(' + density + context + ')D', false));
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: unexpected fluid density lookup in ' + name);
        return method;
      }
    };
  }

  function target(owner, name, desc) {
    return {type: 'METHOD', class: 'net.minecraft.world.level.levelgen.' + owner, methodName: name, methodDesc: desc};
  }

  function biome(method) {
    var nodes = method.instructions.toArray();
    var slot = method.maxLocals++;
    var found = 0;
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      if (node.getOpcode() !== O.INVOKEDYNAMIC || node.name !== 'm_214017_' ||
          node.desc !== '(L' + level + 'NoiseChunk;)' + visitor) continue;
      var next = nodes[i + 1];
      if (next.getOpcode() !== O.INVOKEINTERFACE || next.owner !== level + 'DensityFunction' ||
          next.name !== 'm_207456_' || next.desc !== '(' + visitor + ')' + density ||
          nodes[i - 1].getOpcode() !== O.ALOAD || nodes[i - 1].var !== 0)
        throw new Error('ForgeScale: unexpected climate mapping');
      // All six climate roots use the same NoiseChunk binding within this sampler only.
      if (found === 0) {
        var code = new List();
        code.add(new Call(O.INVOKESTATIC, graph, 'biome', '(' + visitor + ')' + visitor, false));
        code.add(new Insn(O.DUP));
        code.add(new Var(O.ASTORE, slot));
        method.instructions.insert(node, code);
      } else {
        method.instructions.remove(nodes[i - 1]);
        method.instructions.set(node, new Var(O.ALOAD, slot));
      }
      method.instructions.set(next, new Call(O.INVOKESTATIC, graph, 'map',
        '(' + density + visitor + ')' + density, false));
      found++;
    }
    if (found !== 6) throw new Error('ForgeScale: unexpected climate roots');
    method.maxStack++;
    return method;
  }

  function edges(owner, count, name, result) {
    return {
      target: target(owner, name || 'm_207456_', '(' + visitor + ')' + (result || density)),
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEINTERFACE || node.owner !== level + 'DensityFunction' ||
              node.name !== 'm_207456_' || node.desc !== '(' + visitor + ')' + density) continue;
          method.instructions.set(node, new Call(O.INVOKESTATIC, graph, 'map',
            '(' + density + visitor + ')' + density, false));
          found++;
        }
        if (found !== count) throw new Error('ForgeScale: unexpected density traversal in ' + owner);
        return method;
      }
    };
  }

  return {
    forgescale_slice: {
      target: target('NoiseChunk', 'm_209220_', '(ZI)V'),
      transformer: function(method) {
        var code = new List(), original = new Label();
        code.add(new Field(O.GETSTATIC, heights, 'DENSITY', 'Z'));
        code.add(new Jump(O.IFEQ, original));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, level + 'NoiseChunk', 'f_209171_', 'I'));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, level + 'NoiseChunk', 'f_188720_', 'I'));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, level + 'NoiseChunk', 'f_188719_', 'I'));
        code.add(new Call(O.INVOKESTATIC, heights, 'beginSlice', '(III)V', false));
        code.add(original);
        method.instructions.insert(code);
        return method;
      }
    },
    forgescale_blend: {
      target: target('synth.BlendedNoise', 'm_207386_', '(L' + level + 'DensityFunction$FunctionContext;)D'),
      transformer: function(method) {
        var code = new List(), miss = new Label(), original = new Label();
        code.add(new Field(O.GETSTATIC, heights, 'DENSITY', 'Z'));
        code.add(new Jump(O.IFEQ, original));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Var(O.ALOAD, 1));
        code.add(new Call(O.INVOKESTATIC, heights, 'blend',
          '(L' + level + 'synth/BlendedNoise;L' + level + 'DensityFunction$FunctionContext;)Ljava/lang/Double;', false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, miss));
        code.add(new Call(O.INVOKEVIRTUAL, 'java/lang/Double', 'doubleValue', '()D', false));
        code.add(new Insn(O.DRETURN));
        code.add(miss);
        code.add(new Insn(O.POP));
        code.add(original);
        method.instructions.insert(code);
        return method;
      }
    },
    forgescale_spread: fluid('m_223898_', '(IIII)I'),
    forgescale_lava: fluid('m_223903_', '(IIIL' + level + 'Aquifer$FluidStatus;I)Lnet/minecraft/world/level/block/state/BlockState;'),
    forgescale_column_noise: {
      target: target('DensityFunction$NoiseHolder', 'm_224006_', '(DDD)D'),
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        var noise = level + 'synth/NormalNoise';
        for (var i = 0; i < nodes.length; i++) {
          var call = nodes[i];
          if (call.getOpcode() !== O.INVOKEVIRTUAL || call.owner !== noise ||
              call.name !== 'm_75380_' || call.desc !== '(DDD)D') continue;
          method.instructions.set(call, new Call(O.INVOKESTATIC, 'serverfixes/forgescale/ColumnNoise',
            'sample', '(L' + noise + ';DDD)D', false));
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: unexpected density noise lookup');
        return method;
      }
    },
    forgescale_biome_graph: {
      target: target('NoiseChunk', 'm_224359_', '(L' + level + 'NoiseRouter;Ljava/util/List;)' +
        'Lnet/minecraft/world/level/biome/Climate$Sampler;'),
      transformer: biome
    },
    forgescale_noise_chunk: {
      target: target('NoiseChunk', '<init>', '(IL' + level + 'RandomState;IIL' + level + 'NoiseSettings;L' +
        level + 'DensityFunctions$BeardifierOrMarker;L' + level + 'NoiseGeneratorSettings;L' + level +
        'Aquifer$FluidPicker;L' + level + 'blending/Blender;)V'),
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        var surface = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.PUTFIELD && node.owner === level + 'NoiseChunk' && node.name === 'f_198238_') {
            var map = 'it/unimi/dsi/fastutil/longs/Long2IntOpenHashMap';
            if (nodes[i - 3].getOpcode() !== O.NEW || nodes[i - 3].desc !== map ||
                nodes[i - 2].getOpcode() !== O.DUP || nodes[i - 1].getOpcode() !== O.INVOKESPECIAL ||
                nodes[i - 1].owner !== map || nodes[i - 1].desc !== '()V' ||
                node.desc !== 'Lit/unimi/dsi/fastutil/longs/Long2IntMap;')
              throw new Error('ForgeScale: unexpected preliminary surface map');
            method.instructions.remove(nodes[i - 3]);
            method.instructions.remove(nodes[i - 2]);
            method.instructions.set(nodes[i - 1], new Call(O.INVOKESTATIC,
              'serverfixes/forgescale/AquiferSurface', 'create', '()' + node.desc, false));
            surface++;
          }
          if (node.getOpcode() !== O.INVOKEDYNAMIC || node.name !== 'm_214017_' ||
              node.desc !== '(L' + level + 'NoiseChunk;)' + visitor) continue;
          method.instructions.insert(node, new Call(O.INVOKESTATIC, graph, 'wrap', '(' + visitor + ')' + visitor, false));
          found++;
        }
        if (found !== 2 || surface !== 1) throw new Error('ForgeScale: unexpected NoiseChunk layout');
        return method;
      }
    },
    forgescale_router: edges('NoiseRouter', 15, 'm_224412_', 'L' + level + 'NoiseRouter;'),
    forgescale_spline: {
      target: target('DensityFunctions$Spline', 'm_207456_', '(' + visitor + ')' + density),
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEDYNAMIC || node.desc !== '(' + visitor + ')' + splineVisitor) continue;
          var code = new List();
          code.add(new Var(O.ALOAD, 1));
          code.add(new Call(O.INVOKESTATIC, graph, 'coordinates', '(' + splineVisitor + visitor + ')' + splineVisitor, false));
          method.instructions.insert(node, code);
          found++;
        }
        if (found !== 1) throw new Error('ForgeScale: unexpected spline visitor');
        method.maxStack++;
        return method;
      }
    },
    forgescale_spline_children: {
      target: {type: 'METHOD', class: 'net.minecraft.util.CubicSpline$Multipoint', methodName: 'm_211396_',
        methodDesc: '(' + splineVisitor + ')Lnet/minecraft/util/CubicSpline;'},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var start = null;
        var end = null;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKEINTERFACE) continue;
          if (node.owner === 'java/util/List' && node.name === 'stream') start = node;
          if (node.owner === 'java/util/stream/Stream' && node.name === 'toList') end = node;
        }
        if (!start || !end) throw new Error('ForgeScale: unexpected spline list traversal');
        // Keep vanilla coordinate mapping, bounds recomputation and the entire unmarked path.
        var code = new List();
        var original = new Label();
        var done = new Label();
        code.add(new Insn(O.DUP));
        code.add(new Var(O.ALOAD, 1));
        code.add(new Call(O.INVOKESTATIC, graph, 'children', '(Ljava/util/List;' + splineVisitor + ')Ljava/util/List;', false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, original));
        code.add(new Insn(O.SWAP));
        code.add(new Insn(O.POP));
        code.add(new Jump(O.GOTO, done));
        code.add(original);
        code.add(new Insn(O.POP));
        method.instructions.insertBefore(start, code);
        method.instructions.insert(end, done);
        method.maxStack += 2;
        return method;
      }
    },
    forgescale_spline_coordinate: edges('DensityFunctions$Spline$Coordinate', 1, 'm_224127_', coordinate),
    forgescale_binary: edges('DensityFunctions$Ap2', 2),
    forgescale_marker: edges('DensityFunctions$MarkerOrMarked', 1),
    forgescale_clamp: edges('DensityFunctions$Clamp', 1),
    forgescale_holder: edges('DensityFunctions$HolderHolder', 1),
    forgescale_base_height: {
      target: target('NoiseBasedChunkGenerator', 'm_214096_', '(' + inputs + ')I'),
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var slot = method.maxLocals++;
        var code = new List();
        var miss = new Label();
        for (var i = 0; i <= 5; i++) code.add(new Var(i === 1 || i === 2 ? O.ILOAD : O.ALOAD, i));
        code.add(new Call(O.INVOKESTATIC, cache, 'key', '(L' + level + 'NoiseBasedChunkGenerator;' + inputs + ')' + key, false));
        code.add(new Insn(O.DUP));
        code.add(new Var(O.ASTORE, slot));
        code.add(new Call(O.INVOKESTATIC, cache, 'lookup', '(' + key + ')Ljava/lang/Integer;', false));
        code.add(new Insn(O.DUP));
        code.add(new Jump(O.IFNULL, miss));
        code.add(new Call(O.INVOKEVIRTUAL, 'java/lang/Integer', 'intValue', '()I', false));
        code.add(new Insn(O.IRETURN));
        code.add(miss);
        code.add(new Insn(O.POP));
        method.instructions.insert(code);
        method.maxStack = Math.max(6, method.maxStack);
        var returns = 0;
        for (var j = 0; j < nodes.length; j++) {
          if (nodes[j].getOpcode() !== O.IRETURN) continue;
          var save = new List();
          save.add(new Var(O.ALOAD, slot));
          save.add(new Call(O.INVOKESTATIC, cache, 'store', '(I' + key + ')I', false));
          method.instructions.insertBefore(nodes[j], save);
          returns++;
        }
        if (returns !== 1) throw new Error('ForgeScale: unexpected base height result');
        return method;
      }
    }
  };
}
