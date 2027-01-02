// Carry On turns every right-click into "put it down" and closes container screens. Doors, gates, buttons,
// levers, bells and waystones are used instead, and waystone screens stay open (CarryInteract, CarryScreens).
function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var Label = Java.type('org.objectweb.asm.tree.LabelNode');

  function returnEarly(owner, name, event, helper, check) {
    var descriptor = '(L' + event + ';)';
    return {
      target: {type: 'METHOD', class: owner, methodName: name, methodDesc: descriptor + 'V'},
      transformer: function(method) {
        var resume = new Label();
        var code = new InsnList();
        code.add(new Var(O.ALOAD, 0));
        code.add(new Call(O.INVOKESTATIC, helper, check, descriptor + 'Z', false));
        code.add(new Jump(O.IFEQ, resume));
        code.add(new Insn(O.RETURN));
        code.add(resume);
        method.instructions.insert(code);
        method.maxStack = Math.max(method.maxStack, 1);
        return method;
      }
    };
  }

  return {
    carry_use_blocks: returnEarly('tschipp.carryon.events.CommonEvents', 'onBlockClick',
      'net/minecraftforge/event/entity/player/PlayerInteractEvent$RightClickBlock',
      'serverfixes/overhaul/CarryInteract', 'useBlock'),
    carry_keep_screens: returnEarly('tschipp.carryon.events.ClientEvents', 'onGuiInit',
      'net/minecraftforge/client/event/ScreenEvent$Init$Pre',
      'serverfixes/overhaul/CarryScreens', 'allowed')
  };
}
