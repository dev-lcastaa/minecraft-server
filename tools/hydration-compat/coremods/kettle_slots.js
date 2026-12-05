// Expands the Farmer's Respite kettle from a 1x2 to a 2x2 ingredient grid (see KettleSlots for slot numbering).
function initializeCoreMod() {
  var ASM = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsn = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Ldc = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var Jump = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var slots = 'serverfixes/hydration/KettleSlots';
  var handler = 'net/minecraftforge/items/ItemStackHandler';
  var stack = 'Lnet/minecraft/world/item/ItemStack;';
  var fr = 'umpaz.farmersrespite.';
  var category = fr + 'integration.jei.category.BrewingRecipeCategory';

  function helper(name, desc) { return new Call(O.INVOKESTATIC, slots, name, desc, false); }
  function real(node) {
    while (node !== null && node.getOpcode() < 0) node = node.getNext();
    return node;
  }
  function intOf(node) {
    if (node === null) return null;
    var op = node.getOpcode();
    if (op >= O.ICONST_M1 && op <= O.ICONST_5) return op - O.ICONST_0;
    if (op === O.BIPUSH || op === O.SIPUSH) return node.operand;
    return null;
  }
  function push(value) {
    if (value >= -1 && value <= 5) return new Insn(O.ICONST_0 + value);
    return new IntInsn(value >= -128 && value <= 127 ? O.BIPUSH : O.SIPUSH, value);
  }
  function isLoad(node, index) {
    return node !== null && node.getOpcode() === O.ILOAD && node['var'] === index;
  }
  function isCall(node, owner, name) {
    return node instanceof Call && node.owner === owner && node.name === name;
  }
  function check(method, what, count, expected) {
    if (count !== expected) throw new Error('Kettle slots: ' + method.name + ' changed (' + what + '): ' + count);
    return method;
  }
  // Replaces the int constant in `ILOAD index; <from>; <jump>`.
  function loopBound(method, index, from, to, jump, expected) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!isLoad(nodes[i], index)) continue;
      var value = real(nodes[i].getNext());
      if (intOf(value) !== from) continue;
      var next = real(value.getNext());
      if (next === null || next.getOpcode() !== jump) continue;
      method.instructions.set(value, push(to)); count++;
    }
    return check(method, 'bound ' + index, count, expected);
  }
  // `ILOAD index; ICONST_2; IF_ICMPGE skip` (slot is an input) becomes `ILOAD index; isInput; IFEQ skip`.
  function inputCheck(method, index) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!isLoad(nodes[i], index)) continue;
      var value = real(nodes[i].getNext());
      if (intOf(value) !== 2) continue;
      var jump = real(value.getNext());
      if (jump === null || jump.getOpcode() !== O.IF_ICMPGE) continue;
      method.instructions.set(value, helper('isInput', '(I)Z'));
      method.instructions.set(jump, new Jump(O.IFEQ, jump.label)); count++;
    }
    return check(method, 'input check', count, 1);
  }
  // Routes `<inventory>.<call>(ILOAD index)` through a KettleSlots helper taking the same stack.
  function mapCall(method, index, owner, name, replacement, desc, expected) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!isLoad(nodes[i], index)) continue;
      var call = real(nodes[i].getNext());
      if (!isCall(call, owner, name)) continue;
      method.instructions.set(call, helper(replacement, desc)); count++;
    }
    return check(method, name, count, expected);
  }
  // Replaces the first constant of each adjacent `<first>; <second>` int pair.
  function pair(method, first, second, to, expected) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (intOf(nodes[i]) !== first || intOf(real(nodes[i].getNext())) !== second) continue;
      method.instructions.set(nodes[i], push(to)); count++;
    }
    return check(method, first + ',' + second, count, expected);
  }
  function constantReturn(method, from, to) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (intOf(nodes[i]) !== from || real(nodes[i].getNext()).getOpcode() !== O.IRETURN) continue;
      method.instructions.set(nodes[i], push(to)); count++;
    }
    return check(method, 'return ' + from, count, 1);
  }
  function target(cls, name, desc, transformer) {
    return {target: {type: 'METHOD', class: cls, methodName: name, methodDesc: desc}, transformer: transformer};
  }

  var hooks = {};
  var entity = fr + 'common.block.entity.KettleBlockEntity';
  hooks.kettle_slots_handler = target(entity, 'createHandler', '()L' + handler + ';', function(m) {
    var nodes = m.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      var call = real(nodes[i].getNext());
      if (intOf(nodes[i]) !== 5 || !(call instanceof Call) || call.name !== '<init>') continue;
      m.instructions.set(nodes[i], push(7)); count++;
    }
    return check(m, 'handler size', count, 1);
  });
  hooks.kettle_slots_changed = target(entity + '$1', 'onContentsChanged', '(I)V', function(m) {
    return inputCheck(m, 1);
  });
  hooks.kettle_slots_has_input = target(entity, 'hasInput', '()Z', function(m) {
    loopBound(m, 1, 2, 4, O.IF_ICMPGE, 1);
    return mapCall(m, 1, handler, 'getStackInSlot', 'input', '(L' + handler + ';I)' + stack, 1);
  });
  hooks.kettle_slots_brew = target(entity, 'processBrewing',
    '(Lumpaz/farmersrespite/common/crafting/KettleRecipe;Lumpaz/farmersrespite/common/block/entity/KettleBlockEntity;)Z',
    function(m) {
      loopBound(m, 3, 2, 4, O.IF_ICMPGE, 1);
      return mapCall(m, 3, handler, 'getStackInSlot', 'input', '(L' + handler + ';I)' + stack, 2);
    });
  hooks.kettle_slots_drops = target(entity, 'getDroppableInventory', '()Lnet/minecraft/core/NonNullList;', function(m) {
    return loopBound(m, 2, 5, 7, O.IF_ICMPGE, 1);
  });
  hooks.kettle_slots_load = target(entity, 'm_142466_', '(Lnet/minecraft/nbt/CompoundTag;)V', function(m) {
    var nodes = m.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!(nodes[i] instanceof Ldc) || nodes[i].cst !== 'Inventory') continue;
      var get = real(nodes[i].getNext());
      if (!isCall(get, 'net/minecraft/nbt/CompoundTag', ASM.mapMethod('m_128469_'))) continue;
      if (!isCall(real(get.getNext()), handler, 'deserializeNBT')) continue;
      m.instructions.insert(get, helper('inventoryTag', '(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;'));
      count++;
    }
    return check(m, 'inventory load', count, 1);
  });

  hooks.kettle_slots_matches = target(fr + 'common.crafting.KettleRecipe', 'matches',
    '(Lnet/minecraftforge/items/wrapper/RecipeWrapper;Lnet/minecraft/world/level/Level;)Z', function(m) {
      loopBound(m, 5, 2, 4, O.IF_ICMPGE, 1);
      return mapCall(m, 5, 'net/minecraftforge/items/wrapper/RecipeWrapper', ASM.mapMethod('m_8020_'), 'input',
        '(Lnet/minecraftforge/items/wrapper/RecipeWrapper;I)' + stack, 1);
    });
  hooks.kettle_slots_json = target(fr + 'common.crafting.KettleRecipe$Serializer', 'fromJson',
    '(Lnet/minecraft/resources/ResourceLocation;Lcom/google/gson/JsonObject;)Lumpaz/farmersrespite/common/crafting/KettleRecipe;',
    function(m) {
      var nodes = m.instructions.toArray(), count = 0, messages = 0;
      for (var i = 0; i < nodes.length; i++) {
        if (nodes[i] instanceof Ldc && nodes[i].cst === 'Too many ingredients for brewing recipe! The max is 2') {
          nodes[i].cst = 'Too many ingredients for brewing recipe! The max is 4'; messages++;
        }
        if (!isCall(nodes[i], 'net/minecraft/core/NonNullList', 'size')) continue;
        var value = real(nodes[i].getNext());
        if (intOf(value) !== 2 || real(value.getNext()).getOpcode() !== O.IF_ICMPLE) continue;
        m.instructions.set(value, push(4)); count++;
      }
      check(m, 'max message', messages, 1);
      return check(m, 'max ingredients', count, 1);
    });

  var items = fr + 'common.block.entity.inventory.KettleItemHandler';
  hooks.kettle_slots_insert = target(items, 'insertItem', '(I' + stack + 'Z)' + stack, function(m) {
    return inputCheck(m, 1);
  });
  hooks.kettle_slots_extract = target(items, 'extractItem', '(IIZ)' + stack, function(m) {
    return inputCheck(m, 1);
  });

  var menu = fr + 'common.block.entity.container.KettleMenu';
  hooks.kettle_slots_menu = target(menu, '<init>',
    '(ILnet/minecraft/world/entity/player/Inventory;Lumpaz/farmersrespite/common/block/entity/KettleBlockEntity;Lnet/minecraft/world/inventory/ContainerData;)V',
    function(m) {
      var nodes = m.instructions.toArray(), startX = 0, index = 0;
      for (var i = 0; i < nodes.length; i++) {
        var next = real(nodes[i].getNext());
        if (intOf(nodes[i]) === 42 && next !== null && next.getOpcode() === O.ISTORE && next['var'] === 7) {
          m.instructions.set(nodes[i], push(24)); startX++;
        }
        // inventory slot = inputSlot(row * 2 + column)
        if (!isLoad(nodes[i], 10) || intOf(real(nodes[i].getNext())) !== 1) continue;
        var one = real(nodes[i].getNext()), mul = real(one.getNext());
        if (mul.getOpcode() !== O.IMUL || !isLoad(real(mul.getNext()), 11)) continue;
        var add = real(real(mul.getNext()).getNext());
        if (add.getOpcode() !== O.IADD) continue;
        m.instructions.set(one, push(2));
        m.instructions.insert(add, helper('inputSlot', '(I)I')); index++;
      }
      check(m, 'input x', startX, 1);
      check(m, 'input index', index, 1);
      return loopBound(m, 11, 1, 2, O.IF_ICMPGE, 1);
    });
  hooks.kettle_slots_quick_move = target(menu, 'm_7648_',
    '(Lnet/minecraft/world/entity/player/Player;I)' + stack, function(m) {
      var nodes = m.instructions.toArray(), locals = 0, container = 0;
      for (var i = 0; i < nodes.length; i++) {
        var next = real(nodes[i].getNext());
        if (next !== null && next.getOpcode() === O.ISTORE && (next['var'] === 3 || next['var'] === 4)
            && intOf(nodes[i]) === next['var'] - 1) {
          m.instructions.set(nodes[i], push(next['var'] + 1)); locals++;
        }
        // Farmer's Respite reads kettle inventory slot 2 here; keep that slot now that the menu index moved.
        if (isLoad(nodes[i], 3) && isCall(next, handler, 'getStackInSlot')) {
          m.instructions.set(nodes[i], push(2)); container++;
        }
      }
      check(m, 'menu indexes', locals, 2);
      return check(m, 'container lookup', container, 1);
    });
  hooks.kettle_slots_clear = target(menu, 'm_6650_', '()V', function(m) {
    loopBound(m, 1, 2, 4, O.IF_ICMPGE, 1);
    var nodes = m.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!isCall(nodes[i], handler, 'setStackInSlot')) continue;
      m.instructions.set(nodes[i], helper('setInput', '(L' + handler + ';I' + stack + ')V')); count++;
    }
    return check(m, 'clear', count, 1);
  });
  hooks.kettle_slots_result_index = target(menu, 'm_6636_', '()I', function(m) { return constantReturn(m, 3, 5); });
  hooks.kettle_slots_grid_width = target(menu, 'm_6635_', '()I', function(m) { return constantReturn(m, 1, 2); });
  hooks.kettle_slots_menu_size = target(menu, 'm_6653_', '()I', function(m) { return constantReturn(m, 3, 5); });

  hooks.kettle_slots_screen = target(fr + 'client.gui.KettleScreen', '<clinit>', '()V', function(m) {
    var nodes = m.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      var y = real(nodes[i].getNext());
      if (intOf(nodes[i]) !== 41 || intOf(y) !== 55 || intOf(real(y.getNext())) !== 17) continue;
      m.instructions.set(nodes[i], push(32));
      m.instructions.set(y, push(56)); count++;
    }
    return check(m, 'heat icon', count, 1);
  });
  hooks.kettle_slots_recipe_book = target(fr + 'client.gui.KettleRecipeBookComponent', 'm_7173_',
    '(Lnet/minecraft/world/item/crafting/Recipe;Ljava/util/List;)V', function(m) {
      var nodes = m.instructions.toArray(), count = 0;
      for (var i = 0; i < nodes.length; i++) {
        if (intOf(nodes[i]) !== 2 || !isCall(real(nodes[i].getNext()), 'java/util/List', 'get')) continue;
        m.instructions.set(nodes[i], push(4)); count++;
      }
      return check(m, 'container slot', count, 3);
    });

  hooks.kettle_slots_jei_transfer = target(fr + 'integration.jei.JEIFRPlugin', 'registerRecipeTransferHandlers',
    '(Lmezz/jei/api/registration/IRecipeTransferRegistration;)V', function(m) {
      var nodes = m.instructions.toArray(), count = 0;
      for (var i = 0; i < nodes.length; i++) {
        var count2 = real(nodes[i].getNext()), start = count2 && real(count2.getNext());
        if (intOf(nodes[i]) !== 0 || intOf(count2) !== 2 || intOf(start) !== 3
            || intOf(real(start.getNext())) !== 36) continue;
        m.instructions.set(count2, push(4));
        m.instructions.set(start, push(6)); count++;
      }
      return check(m, 'transfer slots', count, 1);
    });
  hooks.kettle_slots_jei_background = target(category, '<init>',
    '(Lmezz/jei/api/helpers/IGuiHelper;Lmezz/jei/api/helpers/IModIdHelper;)V', function(m) {
      return pair(m, 117, 57, 135, 1);
    });
  hooks.kettle_slots_jei_layout = target(category, 'setRecipe',
    '(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lumpaz/farmersrespite/integration/jei/KettleUnionRecipe;Lmezz/jei/api/recipe/IFocusGroup;)V',
    function(m) {
      loopBound(m, 7, 1, 2, O.IF_ICMPGE, 1);
      var nodes = m.instructions.toArray(), count = 0;
      for (var i = 0; i < nodes.length; i++) {
        var one = real(nodes[i].getNext());
        if (!isLoad(nodes[i], 6) || intOf(one) !== 1 || real(one.getNext()).getOpcode() !== O.IMUL) continue;
        m.instructions.set(one, push(2)); count++;
      }
      check(m, 'input index', count, 1);
      pair(m, 76, 1, 94, 1);
      pair(m, 57, 39, 75, 1);
      pair(m, 89, 39, 107, 1);
      return pair(m, 123, 43, 141, 1);
    });
  hooks.kettle_slots_jei_draw = target(category, 'draw',
    '(Lumpaz/farmersrespite/integration/jei/KettleUnionRecipe;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lnet/minecraft/client/gui/GuiGraphics;DD)V',
    function(m) {
      pair(m, 33, 9, 51, 1);
      pair(m, 13, 40, 22, 1);
      pair(m, 53, 2, 71, 1);
      return pair(m, 52, 21, 70, 1);
    });
  hooks.kettle_slots_jei_tooltip = target(category, 'getTooltipStrings',
    '(Lumpaz/farmersrespite/integration/jei/KettleUnionRecipe;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;DD)Ljava/util/List;',
    function(m) {
      pair(m, 34, 2, 52, 1);
      return pair(m, 76, 39, 94, 1);
    });
  return hooks;
}
