function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var entityName = 'com/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity';
  var handlerName = 'com/sammy/minersdelight/content/block/copper_pot/CopperPotItemHandler';
  var menuName = 'com/sammy/minersdelight/content/block/copper_pot/CopperPotMenu';
  var helper = 'serverfixes/overhaul/CopperPotInventory';
  var inventory = 'Lnet/minecraftforge/items/ItemStackHandler;';
  var recipeWrapper = 'Lnet/minecraftforge/items/wrapper/RecipeWrapper;';
  var compoundTag = 'Lnet/minecraft/nbt/CompoundTag;';

  function getMethod(clazz, name, desc) {
    var found = null;
    for (var i = 0; i < clazz.methods.size(); i++) {
      var method = clazz.methods.get(i);
      if (method.name !== name || method.desc !== desc) continue;
      if (found !== null) throw new Error('Copper Pot: duplicate method ' + name + desc);
      found = method;
    }
    if (found === null) throw new Error('Copper Pot: missing method ' + name + desc);
    return found;
  }

  function intValue(node) {
    var opcode = node.getOpcode();
    if (opcode >= O.ICONST_M1 && opcode <= O.ICONST_5) return opcode - O.ICONST_0;
    if (node instanceof IntInsnNode && (opcode === O.BIPUSH || opcode === O.SIPUSH)) return node.operand;
    return null;
  }

  function intNode(value) {
    if (value >= -1 && value <= 5) return new InsnNode(O.ICONST_0 + value);
    return new IntInsnNode(O.BIPUSH, value);
  }

  function replaceConstant(method, from, to, expected) {
    var count = 0;
    for (var node = method.instructions.getFirst(); node !== null;) {
      var next = node.getNext();
      if (intValue(node) === from) {
        method.instructions.set(node, intNode(to));
        count++;
      }
      node = next;
    }
    if (count !== expected)
      throw new Error('Copper Pot: expected ' + expected + ' constants ' + from + ' in ' +
        method.name + method.desc + ', got ' + count);
  }

  function replaceSelectedTwos(method) {
    var twos = [];
    for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (intValue(node) === 2) twos.push(node);
    }
    if (twos.length !== 3)
      throw new Error('Copper Pot: expected three grid constants in menu constructor, got ' + twos.length);
    method.instructions.set(twos[1], intNode(3));
    method.instructions.set(twos[2], intNode(3));
  }

  function replaceFirstConstant(method, from, to, expectedTotal) {
    var matches = [];
    for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (intValue(node) === from) matches.push(node);
    }
    if (matches.length !== expectedTotal)
      throw new Error('Copper Pot: expected ' + expectedTotal + ' constants ' + from + ' in ' +
        method.name + method.desc + ', got ' + matches.length);
    method.instructions.set(matches[0], intNode(to));
  }

  function setFieldConstant(clazz, name, before, after) {
    var count = 0;
    for (var i = 0; i < clazz.fields.size(); i++) {
      var field = clazz.fields.get(i);
      if (field.name !== name || field.desc !== 'I') continue;
      if (field.value !== before) throw new Error('Copper Pot: unexpected ' + name + ' constant ' + field.value);
      field.value = after;
      count++;
    }
    if (count !== 1) throw new Error('Copper Pot: expected one ' + name + ' field, got ' + count);
  }

  function injectBeforeDeserialize(method) {
    var count = 0;
    for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (!(node instanceof MethodInsnNode) || node.owner !== 'net/minecraftforge/items/ItemStackHandler' ||
          node.name !== 'deserializeNBT' || node.desc !== '(Lnet/minecraft/nbt/CompoundTag;)V') continue;
      var injected = new InsnList();
      injected.add(new InsnNode(O.DUP));
      injected.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'migrateLegacyInventory',
        '(' + compoundTag + ')V', false));
      method.instructions.insertBefore(node, injected);
      count++;
    }
    if (count !== 1) throw new Error('Copper Pot: expected one inventory NBT load in ' + method.name + ', got ' + count);
    method.maxStack++;
  }

  function patchEntity(clazz) {
    setFieldConstant(clazz, 'MEAL_DISPLAY_SLOT', 4, 6);
    setFieldConstant(clazz, 'CONTAINER_SLOT', 5, 7);
    setFieldConstant(clazz, 'OUTPUT_SLOT', 6, 8);
    setFieldConstant(clazz, 'INVENTORY_SIZE', 7, 9);

    replaceConstant(getMethod(clazz, 'getMealFromItem',
      '(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;'), 4, 6, 1);
    injectBeforeDeserialize(getMethod(clazz, 'getMealFromItem',
      '(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;'));
    replaceConstant(getMethod(clazz, 'takeServingFromItem', '(Lnet/minecraft/world/item/ItemStack;)V'), 4, 6, 1);
    injectBeforeDeserialize(getMethod(clazz, 'takeServingFromItem',
      '(Lnet/minecraft/world/item/ItemStack;)V'));

    var load = getMethod(clazz, 'm_142466_', '(' + compoundTag + ')V');
    var migrate = new InsnList();
    migrate.add(new VarInsnNode(O.ALOAD, 1));
    migrate.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'migrateLegacyInventory',
      '(' + compoundTag + ')V', false));
    load.instructions.insert(migrate);
    load.maxStack = Math.max(load.maxStack, 1);

    var save = getMethod(clazz, 'writeItems', '(' + compoundTag + ')' + compoundTag);
    var returns = 0;
    for (var node = save.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (node.getOpcode() !== O.ARETURN) continue;
      save.instructions.insertBefore(node, new MethodInsnNode(O.INVOKESTATIC, helper, 'markCurrentInventory',
        '(' + compoundTag + ')' + compoundTag, false));
      returns++;
    }
    if (returns !== 1) throw new Error('Copper Pot: expected one writeItems return, got ' + returns);

    replaceConstant(getMethod(clazz, 'createHandler', '()' + inventory), 7, 9, 1);
    var wrapper = getMethod(clazz, 'createFakeRecipeWrapper', '()' + recipeWrapper);
    wrapper.instructions.clear();
    wrapper.instructions.add(new VarInsnNode(O.ALOAD, 0));
    wrapper.instructions.add(new FieldInsnNode(O.GETFIELD, clazz.name, 'inventory', inventory));
    wrapper.instructions.add(new MethodInsnNode(O.INVOKESTATIC, helper, 'createRecipeWrapper',
      '(' + inventory + ')' + recipeWrapper, false));
    wrapper.instructions.add(new InsnNode(O.ARETURN));
    wrapper.maxStack = 1;
    wrapper.maxLocals = 1;

    replaceConstant(getMethod(clazz, 'hasInput', '()Z'), 4, 6, 1);
    replaceConstant(getMethod(clazz, 'canCook',
      '(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;)Z'), 4, 6, 2);
    replaceConstant(getMethod(clazz, 'processCooking',
      '(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;' +
      'Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;)Z'), 4, 6, 3);
    replaceConstant(getMethod(clazz, 'getMeal', '()Lnet/minecraft/world/item/ItemStack;'), 4, 6, 1);
    var droppable = getMethod(clazz, 'getDroppableInventory', '()Lnet/minecraft/core/NonNullList;');
    replaceConstant(droppable, 7, 9, 1);
    replaceConstant(droppable, 4, 6, 1);
    var output = getMethod(clazz, 'moveMealToOutput', '()V');
    replaceConstant(output, 6, 8, 2);
    replaceConstant(output, 4, 6, 1);
    var containers = getMethod(clazz, 'useStoredContainersOnMeal', '()V');
    replaceConstant(containers, 6, 8, 2);
    replaceConstant(containers, 4, 6, 1);
    replaceConstant(containers, 5, 7, 1);
    return clazz;
  }

  function patchMenu(clazz) {
    var constructor = getMethod(clazz, '<init>',
      '(ILnet/minecraft/world/entity/player/Inventory;' +
      'Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;' +
      'Lnet/minecraft/world/inventory/ContainerData;)V');
    replaceConstant(constructor, 40, 21, 1);
    replaceSelectedTwos(constructor);
    replaceConstant(constructor, 6, 8, 1);
    replaceFirstConstant(constructor, 4, 6, 2);
    replaceConstant(constructor, 5, 7, 1);

    var quickMove = getMethod(clazz, 'm_7648_',
      '(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;');
    replaceConstant(quickMove, 6, 8, 1);
    replaceConstant(quickMove, 4, 6, 1);
    replaceConstant(quickMove, 5, 7, 1);

    replaceConstant(getMethod(clazz, 'm_6650_', '()V'), 4, 6, 1);
    replaceConstant(getMethod(clazz, 'm_6636_', '()I'), 5, 7, 1);
    replaceConstant(getMethod(clazz, 'm_6635_', '()I'), 2, 3, 1);
    replaceConstant(getMethod(clazz, 'm_6653_', '()I'), 5, 7, 1);
    return clazz;
  }

  function patchItemHandler(clazz) {
    setFieldConstant(clazz, 'SLOTS_INPUT', 4, 6);
    setFieldConstant(clazz, 'SLOT_CONTAINER_INPUT', 5, 7);
    setFieldConstant(clazz, 'SLOT_MEAL_OUTPUT', 6, 8);
    var insert = getMethod(clazz, 'insertItem',
      '(ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;');
    replaceConstant(insert, 4, 6, 1);
    replaceConstant(insert, 5, 7, 1);
    var extract = getMethod(clazz, 'extractItem',
      '(IIZ)Lnet/minecraft/world/item/ItemStack;');
    replaceConstant(extract, 6, 8, 1);
    replaceConstant(extract, 4, 6, 1);
    return clazz;
  }

  function patchInventoryHandler(clazz) {
    replaceConstant(getMethod(clazz, 'onContentsChanged', '(I)V'), 4, 6, 1);
    return clazz;
  }

  return {
    copper_pot_entity: {
      target: {type: 'CLASS', name: entityName.replace(/\//g, '.')},
      transformer: patchEntity
    },
    copper_pot_menu: {
      target: {type: 'CLASS', name: menuName.replace(/\//g, '.')},
      transformer: patchMenu
    },
    copper_pot_item_handler: {
      target: {type: 'CLASS', name: handlerName.replace(/\//g, '.')},
      transformer: patchItemHandler
    },
    copper_pot_inventory_handler: {
      target: {type: 'CLASS', name: (entityName + '$1').replace(/\//g, '.')},
      transformer: patchInventoryHandler
    }
  };
}
