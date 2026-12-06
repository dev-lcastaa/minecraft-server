function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var builder = 'com/lgow/endofherobrine/entity/herobrine/Builder';

  function real(node) {
    while (node !== null && node.getOpcode() < 0) node = node.getNext();
    return node;
  }

  return {
    herobrine_letters: {
      target: {type: 'METHOD', class: 'com.lgow.endofherobrine.entity.herobrine.Builder',
        methodName: 'build', methodDesc: '()V'},
      transformer: function(method) {
        // build(): if (random.nextInt(5) != 0) { place the next HEROBRINE letter } else { place a trap }
        var matches = [];
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() !== O.INVOKEINTERFACE || node.owner !== 'net/minecraft/util/RandomSource' ||
              node.desc !== '(I)I') continue;
          var branch = real(node.getNext());
          if (branch === null || branch.getOpcode() !== O.IFEQ) continue;
          var letter = real(branch.getNext());
          for (var scan = letter; scan !== null && scan !== branch.label; scan = scan.getNext()) {
            if (scan.getOpcode() === O.INVOKEVIRTUAL && scan.owner === builder && scan.name === 'getLetterToBuild') {
              matches.push(branch);
              break;
            }
          }
        }
        if (matches.length !== 1) throw new Error('Herobrine letters: expected one letter branch, got ' + matches.length);
        var keep = new LabelNode();
        var code = new InsnList();
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new MethodInsnNode(O.INVOKESTATIC, 'serverfixes/overhaul/HerobrineLetters', 'skipLetter',
          '(Lnet/minecraft/world/entity/LivingEntity;)Z', false));
        code.add(new JumpInsnNode(O.IFEQ, keep));
        code.add(new VarInsnNode(O.ALOAD, 0));
        code.add(new MethodInsnNode(O.INVOKEVIRTUAL, builder, 'buildSign', '()V', false));
        code.add(new InsnNode(O.RETURN));
        code.add(keep);
        method.instructions.insert(matches[0], code);
        method.maxStack = Math.max(method.maxStack, 1);
        return method;
      }
    }
  };
}
