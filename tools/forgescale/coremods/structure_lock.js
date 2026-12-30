function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');

  function synchronize(owner, name, desc) {
    return {
      target: { type: 'METHOD', class: owner, methodName: name, methodDesc: desc },
      transformer: function(method) {
        method.access = method.access | O.ACC_SYNCHRONIZED;
        return method;
      }
    };
  }

  var check = 'net.minecraft.world.level.levelgen.structure.StructureCheck';
  var chunk = 'Lnet/minecraft/world/level/ChunkPos;';
  var structure = 'Lnet/minecraft/world/level/levelgen/structure/Structure;';
  return {
    // StructureCheck keeps unguarded hash maps. A second thread writing one while the server thread
    // records a loaded chunk's structures corrupts it and stops the server (2026-12-30).
    forgescale_structure_check: synchronize(check, 'm_226729_', '(' + chunk + structure + 'Z)'
      + 'Lnet/minecraft/world/level/levelgen/structure/StructureCheckResult;'),
    forgescale_structure_check_load: synchronize(check, 'm_197282_', '(' + chunk + 'Ljava/util/Map;)V'),
    forgescale_structure_check_reference: synchronize(check, 'm_226722_', '(' + chunk + structure + ')V'),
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
