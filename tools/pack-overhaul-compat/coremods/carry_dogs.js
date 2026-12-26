// Carry On refuses pets owned by someone else; let CarryDogs decide for Doggy Talents dogs.
function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var entity = 'Lnet/minecraft/world/entity/Entity;';
  return {
    carry_other_players_dogs: {
      target: {type: 'METHOD', class: 'tschipp.carryon.common.carry.PickupHandler', methodName: 'tryPickupEntity',
        methodDesc: '(Lnet/minecraft/server/level/ServerPlayer;' + entity + 'Ljava/util/function/Function;)Z'},
      transformer: function(method) {
        var matches = [];
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node instanceof Call && node.owner === 'java/util/UUID' && node.name === 'equals') matches.push(node);
        }
        if (matches.length !== 1) throw new Error('Carry dogs: expected one owner check, got ' + matches.length);
        method.instructions.insertBefore(matches[0], new Var(O.ALOAD, 1));
        method.instructions.set(matches[0], new Call(O.INVOKESTATIC, 'serverfixes/overhaul/CarryDogs', 'mayCarry',
          '(Ljava/util/UUID;Ljava/util/UUID;' + entity + ')Z', false));
        method.maxStack += 1;
        return method;
      }
    }
  };
}
