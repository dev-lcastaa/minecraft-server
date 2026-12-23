function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  return {
    // Pieces are shared by every chunk of a structure and may keep state while placing. Vanilla runs
    // features one at a time; the concurrent pipeline can run two distant chunks of one structure.
    forgescale_structure_lock: {
      target: { type: 'METHOD', class: 'net.minecraft.world.level.levelgen.structure.StructureStart',
        methodName: 'm_226850_',
        methodDesc: '(Lnet/minecraft/world/level/WorldGenLevel;Lnet/minecraft/world/level/StructureManager;'
          + 'Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/util/RandomSource;'
          + 'Lnet/minecraft/world/level/levelgen/structure/BoundingBox;Lnet/minecraft/world/level/ChunkPos;)V' },
      transformer: function(method) {
        method.access = method.access | O.ACC_SYNCHRONIZED;
        return method;
      }
    }
  };
}
