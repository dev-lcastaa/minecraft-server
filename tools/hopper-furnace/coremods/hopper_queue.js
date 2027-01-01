function initializeCoreMod() {
  var SIZE = 7;
  var MOD = 'dev/fallingcloud/betterinventory/';
  var STATE = MOD + 'inv/FurnaceState';
  var SERVICE = MOD + 'logic/FurnaceService';
  var MENU = MOD + 'menu/BetterInventoryMenu';
  var SCREEN = MOD + 'client/screen/BetterInventoryScreen';
  var HANDLER = MOD + 'inv/handler/ItemStackHandler';
  var HOOKS = 'serverfixes/hopperfurnace/Hooks';
  var SCREEN_HOOKS = 'serverfixes/hopperfurnace/ScreenHooks';

  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');

  function fail(what) {
    throw new Error('hopper_furnace: ' + what);
  }

  function method(node, name) {
    for (var i = 0; i < node.methods.size(); i++) {
      if (node.methods.get(i).name === name) return node.methods.get(i);
    }
    fail(node.name + ' has no ' + name);
  }

  function call(owner, name, desc) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, owner, name, desc, false);
  }

  // Every literal 3 in these methods is the furnace's slot count.
  function widen(target, expected) {
    var insns = target.instructions.toArray();
    var count = 0;
    for (var i = 0; i < insns.length; i++) {
      if (insns[i].getOpcode() !== Opcodes.ICONST_3) continue;
      target.instructions.set(insns[i], new IntInsnNode(Opcodes.BIPUSH, SIZE));
      count++;
    }
    if (count !== expected) fail('expected ' + expected + ' slot counts in ' + target.name + ', saw ' + count);
  }

  function patchState(node) {
    widen(method(node, '<init>'), 1);
    widen(method(node, 'isEmpty'), 1);
    var load = method(node, 'load');
    widen(load, 2);
    var insns = load.instructions.toArray();
    var swapped = 0;
    for (var i = 0; i < insns.length; i++) {
      if (insns[i].getOpcode() === Opcodes.INVOKEVIRTUAL && insns[i].name === 'setSize') {
        load.instructions.set(insns[i], call(HOOKS, 'grow', '(L' + HANDLER + ';I)V'));
        swapped++;
      }
    }
    if (swapped !== 1) fail('furnace load does not resize once');
    return node;
  }

  function patchService(node) {
    widen(method(node, 'eject'), 1);
    var patch = new InsnList();
    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
    patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
    patch.add(call(HOOKS, 'tick', '(Lnet/minecraft/server/level/ServerPlayer;L' + MOD + 'inv/PlayerLoadout;)V'));
    method(node, 'tick').instructions.insert(patch);
    return node;
  }

  function patchMenu(node) {
    var quickMove = method(node, 'm_7648_');
    var original = new LabelNode();
    var head = new InsnList();
    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
    head.add(new VarInsnNode(Opcodes.ILOAD, 2));
    head.add(call(HOOKS, 'quickMove', '(L' + MENU + ';Lnet/minecraft/world/entity/player/Player;I)'
      + 'Lnet/minecraft/world/item/ItemStack;'));
    head.add(new InsnNode(Opcodes.DUP));
    head.add(new JumpInsnNode(Opcodes.IFNULL, original));
    head.add(new InsnNode(Opcodes.ARETURN));
    head.add(original);
    head.add(new InsnNode(Opcodes.POP));
    quickMove.instructions.insert(head);

    // The new slots are appended last, so every existing slot keeps its number.
    var patched = 0;
    for (var m = 0; m < node.methods.size(); m++) {
      var init = node.methods.get(m);
      if (init.name !== '<init>') continue;
      var inventory = init.desc.indexOf('Lnet/minecraft/world/entity/player/Inventory;') >= 0;
      var insns = init.instructions.toArray();
      var adds = false;
      for (var i = 0; i < insns.length; i++) {
        if (insns[i].getOpcode() === Opcodes.NEW && insns[i].desc === MENU + '$FurnaceSlot') adds = true;
      }
      if (!adds) continue;
      if (!inventory) fail('menu constructor has no inventory argument: ' + init.desc);
      for (var j = 0; j < insns.length; j++) {
        if (insns[j].getOpcode() !== Opcodes.RETURN) continue;
        var tail = new InsnList();
        tail.add(new VarInsnNode(Opcodes.ALOAD, 0));
        tail.add(new VarInsnNode(Opcodes.ALOAD, 2)); // the Inventory argument
        tail.add(new org_FieldInsnNode(Opcodes.GETFIELD, 'net/minecraft/world/entity/player/Inventory',
          'f_35978_', 'Lnet/minecraft/world/entity/player/Player;'));
        tail.add(call(HOOKS, 'extraSlots', '(L' + MENU + ';Lnet/minecraft/world/entity/player/Player;)'
          + '[Lnet/minecraft/world/inventory/Slot;'));
        for (var s = 0; s < 4; s++) {
          tail.add(new InsnNode(Opcodes.DUP));
          tail.add(new IntInsnNode(Opcodes.BIPUSH, s));
          tail.add(new InsnNode(Opcodes.AALOAD));
          tail.add(new VarInsnNode(Opcodes.ALOAD, 0));
          tail.add(new InsnNode(Opcodes.SWAP));
          tail.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, MENU, 'm_38897_',
            '(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;', false));
          tail.add(new InsnNode(Opcodes.POP));
        }
        tail.add(new InsnNode(Opcodes.POP));
        init.instructions.insertBefore(insns[j], tail);
        patched++;
      }
    }
    if (patched !== 1) fail('expected one menu constructor with furnace slots, patched ' + patched);
    return node;
  }

  var org_FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');

  function patchScreen(node) {
    var render = method(node, 'renderFurnace');
    var insns = render.instructions.toArray();
    var arrows = 0;
    for (var i = 0; i < insns.length; i++) {
      if (insns[i].getOpcode() !== Opcodes.BIPUSH || insns[i].operand !== 66) continue;
      var arrow = new InsnList();
      arrow.add(new VarInsnNode(Opcodes.ALOAD, 0));
      arrow.add(call(SCREEN_HOOKS, 'arrowTop', '(L' + SCREEN + ';)I'));
      render.instructions.insert(insns[i], arrow);
      render.instructions.remove(insns[i]);
      arrows++;
    }
    if (arrows !== 1) fail('progress arrow not found');
    var head = new InsnList();
    head.add(new VarInsnNode(Opcodes.ALOAD, 0));
    head.add(new VarInsnNode(Opcodes.ALOAD, 1));
    head.add(new VarInsnNode(Opcodes.ILOAD, 2));
    head.add(new VarInsnNode(Opcodes.ILOAD, 3));
    head.add(call(SCREEN_HOOKS, 'panel', '(L' + SCREEN + ';Lnet/minecraft/client/gui/GuiGraphics;II)V'));
    render.instructions.insert(head);
    return node;
  }

  function transformer(owner, patch) {
    return { target: { type: 'CLASS', name: owner.split('/').join('.') }, transformer: patch };
  }

  return {
    hopper_state: transformer(STATE, patchState),
    hopper_service: transformer(SERVICE, patchService),
    hopper_menu: transformer(MENU, patchMenu),
    hopper_screen: transformer(SCREEN, patchScreen)
  };
}
