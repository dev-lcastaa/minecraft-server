function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsn = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var level = 'net.minecraft.world.level.levelgen.';
  var helper = 'serverfixes/forgescale/TerrainMath';

  function search(method, nodes, owner, base, receiver) {
    var start = Java.from(nodes).filter(function(n) { return n.getOpcode() === O.ISTORE && n.var === 10; });
    if (start.length !== 1) throw new Error('ForgeScale: unknown aquifer grid origin');
    var code = new List(), original = new Label(), done = new Label();
    var packed = method.maxLocals;
    method.maxLocals += 2;
    method.maxStack = Math.max(8, method.maxStack);
    code.add(new Field(O.GETSTATIC, helper, 'AQUIFER_SEARCH', 'Z'));
    code.add(new Jump(O.IFEQ, original));
    code.add(new Var(O.ALOAD, 0));
    code.add(new Field(O.GETFIELD, owner, 'f_157999_', '[J'));
    code.add(new Var(O.ALOAD, 0));
    for (var i = 8; i <= 10; i++) code.add(new Var(O.ILOAD, i));
    code.add(new Call(O.INVOKEVIRTUAL, owner, 'm_158027_', '(III)I', false));
    code.add(new Var(O.ALOAD, 0));
    code.add(new Field(O.GETFIELD, owner, 'f_158005_', 'I'));
    code.add(new Var(O.ALOAD, 0));
    code.add(new Field(O.GETFIELD, owner, 'f_158006_', 'I'));
    for (var j = 4; j <= 6; j++) code.add(new Var(O.ILOAD, j));
    code.add(new Call(O.INVOKESTATIC, helper, 'nearest', '([JIIIIII)J', false));
    code.add(new Var(O.LSTORE, packed));
    code.add(new Var(O.LLOAD, packed));
    code.add(new Insn(O.LCONST_0));
    code.add(new Insn(O.LCMP));
    code.add(new Jump(O.IFLT, original));
    for (var rank = 0; rank < 3; rank++) {
      code.add(new Var(O.LLOAD, packed));
      code.add(new IntInsn(O.BIPUSH, rank * 21));
      code.add(new Insn(O.LUSHR));
      code.add(new Insn(O.L2I));
      code.add(new Insn(O.DUP));
      code.add(new IntInsn(O.BIPUSH, 10));
      code.add(new Insn(O.IUSHR));
      code.add(new IntInsn(O.SIPUSH, 2047));
      code.add(new Insn(O.IAND));
      code.add(new Var(O.ISTORE, 11 + rank));
      code.add(new IntInsn(O.SIPUSH, 1023));
      code.add(new Insn(O.IAND));
      code.add(new Var(O.ISTORE, base + rank));
      code.add(new Var(O.ALOAD, 0));
      code.add(new Field(O.GETFIELD, owner, 'f_157999_', '[J'));
      code.add(new Var(O.ILOAD, base + rank));
      code.add(new Insn(O.LALOAD));
      code.add(new Var(O.LSTORE, 14 + 2 * rank));
    }
    code.add(new Jump(O.GOTO, done));
    code.add(original);
    method.instructions.insert(start[0], code);
    method.instructions.insertBefore(receiver, done);
  }

  // Mirror vanilla's three nearest-position moves with their existing grid indices.
  // A miss still calls the original fluid computation, including all cache writes.
  function indices(method, nodes) {
    var owner = 'net/minecraft/world/level/levelgen/Aquifer$NoiseBasedAquifer';
    var fluid = 'Lnet/minecraft/world/level/levelgen/Aquifer$FluidStatus;';
    var base = method.maxLocals;
    method.maxLocals += 3;
    method.maxStack += 3;
    var moves = [];
    var hits = 0;
    var grid = false;
    for (var i = 0; i < nodes.length; i++) {
      var node = nodes[i];
      var prev = nodes[i - 1];
      if (node.getOpcode() === O.INVOKEVIRTUAL && node.owner === owner && node.name === 'm_158027_')
        grid = nodes[i + 1].getOpcode() === O.ISTORE && nodes[i + 1].var === 26;
      if (node.getOpcode() === O.LSTORE && (node.var === 14 || node.var === 16 || node.var === 18)) {
        var copy = new List();
        if (prev.getOpcode() === O.LCONST_0) {
          copy.add(new Insn(O.ICONST_0));
          moves.push(0);
        } else if (prev.getOpcode() === O.LLOAD) {
          copy.add(new Var(O.ILOAD, prev.var === 27 ? 26 : base + (prev.var - 14) / 2));
          moves.push(prev.var);
        } else throw new Error('ForgeScale: unknown aquifer candidate');
        moves.push(node.var);
        copy.add(new Var(O.ISTORE, base + (node.var - 14) / 2));
        method.instructions.insert(node, copy);
      }
      if (node.getOpcode() !== O.INVOKEVIRTUAL || node.owner !== owner || node.name !== 'm_188445_') continue;
      var receiver = nodes[i - 2];
      if (receiver.getOpcode() !== O.ALOAD || receiver.var !== 0 || prev.getOpcode() !== O.LLOAD ||
          prev.var !== 14 + 2 * hits || node.desc !== '(J)' + fluid)
        throw new Error('ForgeScale: unknown aquifer fluid lookup');
      var miss = new Label(), done = new Label();
      if (hits === 0) search(method, nodes, owner, base, receiver);
      var code = new List();
      code.add(new Field(O.GETSTATIC, helper, 'AQUIFER_INDICES', 'Z'));
      code.add(new Jump(O.IFEQ, miss));
      // At extreme build heights a neighboring cell can wrap BlockPos's signed 12-bit Y.
      code.add(new Var(O.ILOAD, 9));
      code.add(new IntInsn(O.SIPUSH, -169));
      code.add(new Jump(O.IF_ICMPLT, miss));
      code.add(new Var(O.ILOAD, 9));
      code.add(new IntInsn(O.SIPUSH, 168));
      code.add(new Jump(O.IF_ICMPGT, miss));
      code.add(new Var(O.ALOAD, 0));
      code.add(new Field(O.GETFIELD, owner, 'f_157998_', '[' + fluid));
      code.add(new Var(O.ILOAD, base + hits++));
      code.add(new Insn(O.AALOAD));
      code.add(new Insn(O.DUP));
      code.add(new Jump(O.IFNONNULL, done));
      code.add(new Insn(O.POP));
      code.add(miss);
      method.instructions.insertBefore(receiver, code);
      method.instructions.insert(node, done);
    }
    if (!grid || hits !== 3 || moves.join(',') !== '0,14,0,16,0,18,16,18,14,16,27,14,16,18,27,16,27,18')
      throw new Error('ForgeScale: unexpected aquifer nearest-cell layout');
  }

  function wrap() {
    return {
      target: {type: 'METHOD', class: level + 'synth.PerlinNoise', methodName: 'm_75406_', methodDesc: '(D)D'},
      transformer: function(method) {
        var Ldc = Java.type('org.objectweb.asm.tree.LdcInsnNode');
        var code = new List(), original = new Label();
        code.add(new Field(O.GETSTATIC, helper, 'FAST_WRAP', 'Z'));
        code.add(new Jump(O.IFEQ, original));
        // Inside this interval the vanilla 2^25 wrap subtracts zero. Leave rounding edges and NaN alone.
        code.add(new Var(O.DLOAD, 0));
        code.add(new Call(O.INVOKESTATIC, 'java/lang/Math', 'abs', '(D)D', false));
        code.add(new Ldc(16777215.5));
        code.add(new Insn(O.DCMPG));
        code.add(new Jump(O.IFGE, original));
        code.add(new Var(O.DLOAD, 0));
        code.add(new Insn(O.DRETURN));
        code.add(original);
        method.instructions.insert(code);
        method.maxStack = Math.max(4, method.maxStack);
        return method;
      }
    };
  }

  function fastPath(owner, name, desc, perlin) {
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: desc},
      transformer: function(method) {
        var original = new Label();
        var code = new List();
        code.add(new Field(O.GETSTATIC, helper, 'ENABLED', 'Z'));
        code.add(new Jump(O.IFEQ, original));
        if (perlin) {
          code.add(new Var(O.ILOAD, 0));
          code.add(new Var(O.DLOAD, 1));
          code.add(new Var(O.DLOAD, 3));
          code.add(new Var(O.DLOAD, 5));
          code.add(new Call(O.INVOKESTATIC, helper, 'dot', desc, false));
          code.add(new Insn(O.DRETURN));
          method.maxStack = Math.max(method.maxStack, 8);
        } else {
          code.add(new Var(O.ALOAD, 0));
          code.add(new Var(O.FLOAD, 1));
          code.add(new Call(O.INVOKESTATIC, helper, 'interval', desc, false));
          code.add(new Insn(O.IRETURN));
        }
        code.add(original);
        method.instructions.insert(code);
        return method;
      }
    };
  }

  function cells(name, desc, sizes) {
    return {
      target: {type: 'METHOD', class: level + 'Aquifer$NoiseBasedAquifer', methodName: name, methodDesc: desc},
      transformer: function(method) {
        var nodes = method.instructions.toArray();
        var found = 0;
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() !== O.INVOKESTATIC || node.owner !== 'java/lang/Math' ||
              node.name !== 'floorDiv' || node.desc !== '(II)I') continue;
          if (nodes[i - 1].getOpcode() !== O.BIPUSH || nodes[i - 1].operand !== sizes[found++])
            throw new Error('ForgeScale: unexpected aquifer cell size in ' + name);
          method.instructions.set(node, new Call(O.INVOKESTATIC, helper, 'cell', '(II)I', false));
        }
        if (found !== sizes.length) throw new Error('ForgeScale: unexpected aquifer grid in ' + name);
        if (sizes.length === 3) indices(method, nodes);
        return method;
      }
    };
  }

  return {
    forgescale_wrap: wrap(),
    forgescale_perlin: fastPath(level + 'synth.ImprovedNoise', 'm_75335_', '(IDDD)D', true),
    forgescale_interval: fastPath('net.minecraft.util.CubicSpline$Multipoint', 'm_216148_', '([FF)I', false),
    forgescale_aquifer: cells('m_207104_', '(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;D)' +
      'Lnet/minecraft/world/level/block/state/BlockState;', [16, 12, 16]),
    forgescale_grid_x: cells('m_158039_', '(I)I', [16]),
    forgescale_grid_y: cells('m_158045_', '(I)I', [12]),
    forgescale_grid_z: cells('m_158047_', '(I)I', [16])
  };
}
