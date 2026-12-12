function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var data = 'tschipp/carryon/common/carry/CarryOnData';
  var entity = 'Lnet/minecraft/world/entity/Entity;';
  var tag = 'Lnet/minecraft/nbt/CompoundTag;';
  return {
    carried_entity_health: {
      target: {
        type: 'METHOD',
        class: 'tschipp.carryon.client.render.CarryRenderHelper',
        methodName: 'getRenderEntity',
        methodDesc: '(Lnet/minecraft/world/entity/player/Player;)' + entity
      },
      transformer: function(method) {
        var matches = [];
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (!(node instanceof MethodInsnNode)) continue;
          if (node.owner === 'serverfixes/overhaul/CarriedEntityHealth') {
            throw new Error('Carry On render health already patched');
          }
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.owner === data && node.name === 'getEntity' &&
              node.desc === '(Lnet/minecraft/world/level/Level;)' + entity) matches.push(node);
        }
        if (matches.length !== 1) throw new Error('Carry On render health: expected one entity load, got ' + matches.length);
        var patch = new InsnList();
        patch.add(new VarInsnNode(O.ALOAD, 1));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, data, 'getContentNbt', '()' + tag, false));
        patch.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/overhaul/CarriedEntityHealth',
          'restore', '(' + entity + tag + ')' + entity, false));
        method.instructions.insert(matches[0], patch);
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    }
  };
}
