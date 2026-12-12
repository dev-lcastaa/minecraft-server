function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var level = 'net/minecraft/world/level/Level';
  var pos = 'Lnet/minecraft/core/BlockPos;';
  var blockEntity = 'Lnet/minecraft/world/level/block/entity/BlockEntity;';

  // Item vaults and fluid tanks look up their controller with Level.getBlockEntity, which blocks the
  // server thread on a chunk load when the controller sits in a chunk that is still generating.
  function controllerLookup(owner, label) {
    return {
      target: {type: 'METHOD', class: owner.replace(/\//g, '.'), methodName: 'getControllerBE',
        methodDesc: '()L' + owner + ';'},
      transformer: function(method) {
        var matches = [];
        var lookup = ASMAPI.mapMethod('m_7702_');
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() === O.INVOKEVIRTUAL && node.owner === level &&
              node.name === lookup && node.desc === '(' + pos + ')' + blockEntity) matches.push(node);
        }
        if (matches.length !== 1) throw new Error('Create ' + label + ': expected one controller lookup, got ' + matches.length);
        method.instructions.set(matches[0], new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/overhaul/VaultController',
          'getBlockEntityIfLoaded', '(L' + level + ';' + pos + ')' + blockEntity, false));
        return method;
      }
    };
  }

  return {
    create_vault_controller: controllerLookup('com/simibubi/create/content/logistics/vault/ItemVaultBlockEntity', 'vault'),
    create_tank_controller: controllerLookup('com/simibubi/create/content/fluids/tank/FluidTankBlockEntity', 'tank')
  };
}
