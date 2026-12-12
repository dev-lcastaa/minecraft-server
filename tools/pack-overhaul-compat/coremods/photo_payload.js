function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var packet = 'net/minecraft/network/protocol/game/ServerboundCustomPayloadPacket';
  return {
    photo_payload_limit: {
      target: {
        type: 'METHOD', class: packet.replace(/\//g, '.'), methodName: '<init>',
        methodDesc: '(Lnet/minecraft/network/FriendlyByteBuf;)V'
      },
      transformer: function(method) {
        var matches = [];
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node instanceof IntInsnNode && node.getOpcode() === O.SIPUSH && node.operand === 32767 &&
              node.getNext() !== null && node.getNext().getOpcode() === O.IF_ICMPGT) matches.push(node);
        }
        if (matches.length !== 1) throw new Error('Photo payload: expected one size check, got ' + matches.length);
        var patch = new InsnList();
        patch.add(new VarInsnNode(O.ALOAD, 0));
        patch.add(new FieldInsnNode(O.GETFIELD, packet, ASMAPI.mapField('f_133980_'),
          'Lnet/minecraft/resources/ResourceLocation;'));
        patch.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/overhaul/PhotoPayload', 'limit',
          '(Lnet/minecraft/resources/ResourceLocation;)I', false));
        method.instructions.insertBefore(matches[0], patch);
        method.instructions.remove(matches[0]);
        method.maxStack = Math.max(method.maxStack, 2);
        return method;
      }
    }
  };
}
