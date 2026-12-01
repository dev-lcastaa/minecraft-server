function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var component = 'net/minecraft/network/chat/Component';
  var targets = __TARGETS__;
  var patches = {};

  function emptyComponent() {
    var code = new List();
    code.add(new Insn(O.POP));
    code.add(new Call(O.INVOKESTATIC, component, 'm_237119_',
      '()Lnet/minecraft/network/chat/MutableComponent;', true));
    return code;
  }

  function patchClass(node) {
    var methods = targets[node.name];
    var changed = 0;
    for (var i = 0; i < node.methods.size(); i++) {
      var method = node.methods.get(i);
      if (methods.indexOf(method.name) === -1) continue;
      var instructions = method.instructions.toArray();
      for (var j = 0; j < instructions.length; j++) {
        var instruction = instructions[j];
        if (instruction.getOpcode() === O.GETFIELD
            && (instruction.name === 'f_96539_' || instruction.name === 'f_169604_')) {
          // Consume the receiver, not the field: the screen's real title remains intact.
          method.instructions.insertBefore(instruction, emptyComponent());
          method.instructions.remove(instruction);
          changed++;
        } else if (instruction.getOpcode() === O.INVOKEVIRTUAL
            && ((instruction.name === 'm_96636_'
                && instruction.desc === '()Lnet/minecraft/network/chat/Component;')
              || (instruction.owner === 'net/minecraft/world/item/CreativeModeTab'
                && instruction.name === 'm_40786_'))) {
          method.instructions.insert(instruction, emptyComponent());
          changed++;
        } else if (instruction.getOpcode() === O.INVOKESTATIC
            && instruction.owner === component && instruction.name === 'm_237115_'
            && instruction.desc === '(Ljava/lang/String;)Lnet/minecraft/network/chat/MutableComponent;') {
          var previous = instruction.getPrevious();
          if (previous !== null && previous.getOpcode() === O.LDC
              && (previous.cst === 'container.inventory' || previous.cst === 'container.crafting')) {
            method.instructions.insert(instruction, emptyComponent());
            changed++;
          }
        }
      }
    }
    if (changed === 0) throw new Error('Container label drawing changed: ' + node.name);
    return node;
  }

  Object.keys(targets).forEach(function(name, index) {
    patches['container_labels_' + index] = {
      target: {type: 'CLASS', name: name.replace(/\//g, '.')},
      transformer: patchClass
    };
  });
  return patches;
}
