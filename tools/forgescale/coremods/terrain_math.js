function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var level = 'net.minecraft.world.level.levelgen.';
  var helper = 'serverfixes/forgescale/TerrainMath';

  function fastPath(owner, name, desc, perlin) {
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: desc},
      transformer: function(method) {
        var original = new Label();
        var code = new List();
        code.add(new Field(O.GETSTATIC, helper, 'ENABLED', 'Z'));
        code.add(new Jump(O.IFEQ, original));
        if (perlin) {
          code.add(new Field(O.GETSTATIC, 'net/minecraft/world/level/levelgen/synth/SimplexNoise', 'f_75453_', '[[I'));
          code.add(new Var(O.ILOAD, 0));
          code.add(new Var(O.DLOAD, 1));
          code.add(new Var(O.DLOAD, 3));
          code.add(new Var(O.DLOAD, 5));
          code.add(new Call(O.INVOKESTATIC, helper, 'dot', '([[IIDDD)D', false));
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
        return method;
      }
    };
  }

  return {
    forgescale_perlin: fastPath(level + 'synth.ImprovedNoise', 'm_75335_', '(IDDD)D', true),
    forgescale_interval: fastPath('net.minecraft.util.CubicSpline$Multipoint', 'm_216148_', '([FF)I', false),
    forgescale_aquifer: cells('m_207104_', '(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;D)' +
      'Lnet/minecraft/world/level/block/state/BlockState;', [16, 12, 16]),
    forgescale_grid_x: cells('m_158039_', '(I)I', [16]),
    forgescale_grid_y: cells('m_158045_', '(I)I', [12]),
    forgescale_grid_z: cells('m_158047_', '(I)I', [16])
  };
}
