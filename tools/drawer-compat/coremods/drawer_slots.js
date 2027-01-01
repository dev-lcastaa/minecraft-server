function initializeCoreMod() {
  // Cozy Home drawers go from one row of five slots to two. Item positions match
  // assets/drawer_compat/textures/gui/drawer_gui.png. Old drawers keep slots 0-4.
  var OLD = 5;
  var SLOTS = 10;
  var LEFT = 44;
  var TOP_ROW = 26;
  var BOTTOM_ROW = 44;
  var WOODS = ['Oak', 'Spruce', 'Birch', 'Jungle', 'Acacia', 'DarkOak', 'Mangrove',
    'Cherry', 'Crimson', 'Warped', 'Quartz'];
  var MENU = 'net/mcreator/cozyhome/world/inventory/DrawerGUIMenu';
  var TEXTURE = 'cozy_home:textures/screens/drawer_gui.png';

  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');

  function method(node, name) {
    for (var i = 0; i < node.methods.size(); i++) {
      if (node.methods.get(i).name === name) return node.methods.get(i);
    }
    throw new Error('drawer_compat: ' + node.name + ' has no ' + name);
  }

  function isInt(insn, value) {
    if (value === 5) return insn.getOpcode() === Opcodes.ICONST_5;
    return insn.getOpcode() === Opcodes.BIPUSH && insn.operand === value;
  }

  // Swaps one int constant for another and insists on the expected number of uses.
  function replaceInt(target, from, to, expected) {
    var insns = target.instructions.toArray();
    var count = 0;
    for (var i = 0; i < insns.length; i++) {
      if (!isInt(insns[i], from)) continue;
      target.instructions.set(insns[i], new IntInsnNode(Opcodes.BIPUSH, to));
      count++;
    }
    if (count !== expected) {
      throw new Error('drawer_compat: expected ' + expected + ' x ' + from + ' in ' + target.name + ', saw ' + count);
    }
  }

  function addSlot(patch, index) {
    var load = function(opcode, owner, name, desc) {
      patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
      patch.add(new FieldInsnNode(opcode, owner, name, desc));
    };
    load(Opcodes.GETFIELD, MENU, 'customSlots', 'Ljava/util/Map;');
    patch.add(new IntInsnNode(Opcodes.BIPUSH, index));
    patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, 'java/lang/Integer', 'valueOf', '(I)Ljava/lang/Integer;', false));
    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
    patch.add(new TypeInsnNode(Opcodes.NEW, 'net/minecraftforge/items/SlotItemHandler'));
    patch.add(new InsnNode(Opcodes.DUP));
    load(Opcodes.GETFIELD, MENU, 'internal', 'Lnet/minecraftforge/items/IItemHandler;');
    patch.add(new IntInsnNode(Opcodes.BIPUSH, index));
    patch.add(new IntInsnNode(Opcodes.BIPUSH, LEFT + 18 * (index - OLD)));
    patch.add(new IntInsnNode(Opcodes.BIPUSH, BOTTOM_ROW));
    patch.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, 'net/minecraftforge/items/SlotItemHandler',
      '<init>', '(Lnet/minecraftforge/items/IItemHandler;III)V', false));
    patch.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, MENU, 'm_38897_',
      '(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;', false));
    patch.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, 'java/util/Map', 'put',
      '(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;', true));
    patch.add(new InsnNode(Opcodes.POP));
  }

  function patchMenu(node) {
    var init = null;
    for (var i = 0; i < node.methods.size(); i++) {
      var candidate = node.methods.get(i);
      if (candidate.name === '<init>') init = candidate;
    }
    replaceInt(init, 5, SLOTS, 1);
    replaceInt(init, 36, TOP_ROW, OLD);
    // The new slots go right after the fifth one, ahead of the player's inventory.
    var insns = init.instructions.toArray();
    var puts = 0;
    for (var j = 0; j < insns.length; j++) {
      if (insns[j].getOpcode() !== Opcodes.INVOKEINTERFACE || insns[j].name !== 'put') continue;
      if (++puts < OLD) continue;
      var patch = new InsnList();
      for (var index = OLD; index < SLOTS; index++) addSlot(patch, index);
      init.instructions.insert(insns[j].getNext(), patch); // after the POP
      break;
    }
    if (puts !== OLD) throw new Error('drawer_compat: expected five drawer slots, saw ' + puts);
    // Shift-click ranges: drawer 0-9, inventory 10-36, hotbar 37-45.
    var quickMove = method(node, 'm_7648_');
    replaceInt(quickMove, 5, SLOTS, 4);
    replaceInt(quickMove, 32, 32 + SLOTS - OLD, 3);
    return node;
  }

  function patchTile(node) {
    replaceInt(method(node, '<init>'), 5, SLOTS, 1);
    return node;
  }

  function patchScreen(node) {
    var count = 0;
    for (var i = 0; i < node.methods.size(); i++) {
      var insns = node.methods.get(i).instructions.toArray();
      for (var j = 0; j < insns.length; j++) {
        if (insns[j] instanceof LdcInsnNode && TEXTURE.equals(insns[j].cst)) {
          insns[j].cst = 'drawer_compat:textures/gui/drawer_gui.png';
          count++;
        }
      }
    }
    if (count !== 1) throw new Error('drawer_compat: drawer texture not found');
    return node;
  }

  function transformer(name, patch) {
    return { target: { type: 'CLASS', name: name }, transformer: patch };
  }

  var result = {
    drawer_menu: transformer(MENU.split('/').join('.'), patchMenu),
    drawer_screen: transformer('net.mcreator.cozyhome.client.gui.DrawerGUIScreen', patchScreen)
  };
  for (var w = 0; w < WOODS.length; w++) {
    result['drawer_tile_' + WOODS[w]] = transformer(
      'net.mcreator.cozyhome.block.entity.' + WOODS[w] + 'DrawerBlockEntity', patchTile);
  }
  return result;
}
