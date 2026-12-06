function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var MethodNode = Java.type('org.objectweb.asm.tree.MethodNode');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var helper = 'serverfixes/overhaul/GrinderHoppers';
  var base = 'net/minecraft/world/level/block/entity/BaseContainerBlockEntity';
  var entity = 'net/minecraft/world/level/block/entity/BlockEntity';
  var capability = 'Lnet/minecraftforge/common/capabilities/Capability;';
  var direction = 'Lnet/minecraft/core/Direction;';
  var optional = 'Lnet/minecraftforge/common/util/LazyOptional;';
  var getDesc = '(' + capability + direction + ')' + optional;

  return {
    grinder_hoppers: {
      target: {type: 'CLASS', name: 'com.lion.villagersplus.blockentities.OreGrinderBlockEntity'},
      transformer: function(clazz) {
        if (clazz.superName !== base) throw new Error('Grinder hoppers: unexpected superclass ' + clazz.superName);
        for (var i = 0; i < clazz.methods.size(); i++) {
          var existing = clazz.methods.get(i);
          if ((existing.name === 'getCapability' && existing.desc === getDesc) ||
              (existing.name === 'invalidateCaps' && existing.desc === '()V'))
            throw new Error('Grinder hoppers: ' + existing.name + ' already overridden');
        }
        var sides = 0;
        for (var j = 0; j < clazz.methods.size(); j++) {
          var init = clazz.methods.get(j);
          if (init.name !== '<clinit>') continue;
          for (var node = init.instructions.getFirst(); node !== null; node = node.getNext()) {
            if (node.getOpcode() !== O.PUTSTATIC || node.owner !== clazz.name || node.name !== 'SIDE_SLOTS') continue;
            init.instructions.insertBefore(node, new MethodInsnNode(O.INVOKESTATIC, helper, 'sideSlots', '([I)[I', false));
            sides++;
          }
        }
        if (sides !== 1) throw new Error('Grinder hoppers: expected one SIDE_SLOTS initializer, got ' + sides);

        var get = new MethodNode(O.ACC_PUBLIC, 'getCapability', getDesc,
          '<T:Ljava/lang/Object;>(Lnet/minecraftforge/common/capabilities/Capability<TT;>;' + direction +
          ')Lnet/minecraftforge/common/util/LazyOptional<TT;>;', null);
        get.instructions.add(new VarInsnNode(O.ALOAD, 0));
        get.instructions.add(new VarInsnNode(O.ALOAD, 1));
        get.instructions.add(new VarInsnNode(O.ALOAD, 2));
        get.instructions.add(new VarInsnNode(O.ALOAD, 0));
        get.instructions.add(new VarInsnNode(O.ALOAD, 1));
        get.instructions.add(new VarInsnNode(O.ALOAD, 2));
        get.instructions.add(new MethodInsnNode(O.INVOKESPECIAL, base, 'getCapability', getDesc, false));
        get.instructions.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'capability',
          '(L' + entity + ';' + capability + direction + optional + ')' + optional, false));
        get.instructions.add(new InsnNode(O.ARETURN));
        get.maxStack = 7;
        get.maxLocals = 3;
        clazz.methods.add(get);

        var invalidate = new MethodNode(O.ACC_PUBLIC, 'invalidateCaps', '()V', null, null);
        invalidate.instructions.add(new VarInsnNode(O.ALOAD, 0));
        invalidate.instructions.add(new MethodInsnNode(O.INVOKESPECIAL, base, 'invalidateCaps', '()V', false));
        invalidate.instructions.add(new VarInsnNode(O.ALOAD, 0));
        invalidate.instructions.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'invalidate', '(L' + entity + ';)V', false));
        invalidate.instructions.add(new InsnNode(O.RETURN));
        invalidate.maxStack = 1;
        invalidate.maxLocals = 1;
        clazz.methods.add(invalidate);
        return clazz;
      }
    }
  };
}
