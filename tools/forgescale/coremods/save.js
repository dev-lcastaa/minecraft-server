function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  return {
    forgescale_save: {
      target: {
        type: 'METHOD',
        class: 'net.minecraft.world.level.storage.LevelStorageSource$LevelStorageAccess',
        methodName: 'm_78290_',
        methodDesc: '(Lnet/minecraft/core/RegistryAccess;Lnet/minecraft/world/level/storage/WorldData;Lnet/minecraft/nbt/CompoundTag;)V'
      },
      transformer: function(method) {
        var calls = 0;
        var nodes = method.instructions.toArray();
        for (var i = 0; i < nodes.length; i++) {
          var node = nodes[i];
          if (node.getOpcode() === O.INVOKESTATIC && node.owner === 'net/minecraft/nbt/NbtIo' &&
              node.name === 'm_128944_' && node.desc === '(Lnet/minecraft/nbt/CompoundTag;Ljava/io/File;)V') {
            node.owner = 'serverfixes/forgescale/LevelSave';
            node.name = 'write';
            calls++;
          }
        }
        if (calls !== 1) throw new Error('ForgeScale: expected one level save, found ' + calls);
        return method;
      }
    }
  };
}
