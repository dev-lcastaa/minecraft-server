function initializeCoreMod() {
  var SLOTS = 18;
  // Top-left item position of the 6x3 basket grid in textures/gui/lunch_basket.png.
  var GRID_X = 32;
  var GRID_Y = 16;
  var TILE = 'net/mehvahdjukaar/supplementaries/common/block/tiles/LunchBoxBlockTile';
  var MENU = 'net/mehvahdjukaar/supplementaries/common/inventories/VariableSizeContainerMenu';
  var TEXTURE = 'lunch_basket_compat:textures/gui/lunch_basket.png';

  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var IntInsnNode = Java.type('org.objectweb.asm.tree.IntInsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');

  function returnConstant(method) {
    var patch = new InsnList();
    patch.add(new IntInsnNode(Opcodes.BIPUSH, SLOTS));
    patch.add(new InsnNode(Opcodes.IRETURN));
    method.instructions.insert(patch);
    return method;
  }

  // Pushes `menu.inventory instanceof LunchBoxBlockTile` given code that loads the menu.
  function isBasket(patch, loadMenu) {
    loadMenu(patch);
    patch.add(new FieldInsnNode(Opcodes.GETFIELD, MENU, 'inventory', 'Lnet/minecraft/world/Container;'));
    patch.add(new TypeInsnNode(Opcodes.INSTANCEOF, TILE));
  }

  function screenMenu(patch) {
    patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
    patch.add(new FieldInsnNode(Opcodes.GETFIELD, 'net/minecraft/client/gui/screens/inventory/AbstractContainerScreen',
      ASMAPI.mapField('f_97732_'), 'Lnet/minecraft/world/inventory/AbstractContainerMenu;'));
    patch.add(new TypeInsnNode(Opcodes.CHECKCAST, MENU));
  }

  // After the first ISTORE that follows `BIPUSH anchor`, overwrite that local with `value` for baskets.
  function overrideLocal(method, anchor, value) {
    var insns = method.instructions.toArray();
    for (var i = 0; i < insns.length; i++) {
      if (insns[i].getOpcode() !== Opcodes.BIPUSH || insns[i].operand !== anchor) continue;
      for (var j = i + 1; j < insns.length; j++) {
        if (insns[j].getOpcode() !== Opcodes.ISTORE) continue;
        var skip = new LabelNode();
        var patch = new InsnList();
        isBasket(patch, function(p) { p.add(new VarInsnNode(Opcodes.ALOAD, 0)); });
        patch.add(new JumpInsnNode(Opcodes.IFEQ, skip));
        patch.add(new IntInsnNode(Opcodes.BIPUSH, value));
        patch.add(new VarInsnNode(Opcodes.ISTORE, insns[j]['var']));
        patch.add(skip);
        method.instructions.insert(insns[j], patch);
        return;
      }
    }
    throw new Error('Lunch basket layout anchor ' + anchor + ' not found in VariableSizeContainerMenu');
  }

  return {
    lunch_basket_tile_slots: {
      target: { type: 'METHOD', class: TILE.replace(/\//g, '.'), methodName: 'getUnlockedSlots', methodDesc: '()I' },
      transformer: returnConstant
    },
    lunch_basket_item_slots: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.common.items.LunchBoxItem',
        methodName: 'getMaxSlots', methodDesc: '()I'
      },
      transformer: returnConstant
    },
    // Baskets saved with fewer slots store that size in NBT; grow them so existing contents keep their slots.
    lunch_basket_item_resize: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.common.items.forge.LunchBoxItemImpl$Cap',
        methodName: 'deserializeNBT', methodDesc: '(Lnet/minecraft/nbt/CompoundTag;)V'
      },
      transformer: function(method) {
        var done = new LabelNode();
        var patch = new InsnList();
        patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
        patch.add(new LdcInsnNode('Size'));
        patch.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, 'net/minecraft/nbt/CompoundTag',
          ASMAPI.mapMethod('m_128451_'), '(Ljava/lang/String;)I', false));
        patch.add(new IntInsnNode(Opcodes.BIPUSH, SLOTS));
        patch.add(new JumpInsnNode(Opcodes.IF_ICMPGE, done));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
        patch.add(new LdcInsnNode('Size'));
        patch.add(new IntInsnNode(Opcodes.BIPUSH, SLOTS));
        patch.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, 'net/minecraft/nbt/CompoundTag',
          ASMAPI.mapMethod('m_128405_'), '(Ljava/lang/String;I)V', false));
        patch.add(done);
        method.instructions.insert(patch);
        return method;
      }
    },
    lunch_basket_menu_layout: {
      target: {
        type: 'METHOD', class: MENU.replace(/\//g, '.'), methodName: '<init>',
        methodDesc: '(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/Container;I)V'
      },
      transformer: function(method) {
        overrideLocal(method, 44, GRID_Y);
        overrideLocal(method, 89, GRID_X);
        return method;
      }
    },
    // Shift-click used the sack's slot setting for every container; use this menu's own slot count.
    lunch_basket_menu_shift_click: {
      target: {
        type: 'METHOD', class: MENU.replace(/\//g, '.'), methodName: ASMAPI.mapMethod('m_7648_'),
        methodDesc: '(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;'
      },
      transformer: function(method) {
        var insns = method.instructions.toArray();
        for (var i = 0; i < insns.length; i++) {
          if (insns[i].getOpcode() !== Opcodes.GETSTATIC || insns[i].name !== 'SACK_SLOTS') continue;
          // Replace `SACK_SLOTS.get()` and its unboxing (get, checkcast Integer, intValue).
          var read = [insns[i]];
          for (var j = i + 1; read.length < 4 && j < insns.length; j++) {
            if (insns[j].getOpcode() >= 0) read.push(insns[j]);
          }
          if (read.length < 4 || read[3].getOpcode() !== Opcodes.INVOKEVIRTUAL || read[3].name !== 'intValue') break;
          var patch = new InsnList();
          patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
          patch.add(new FieldInsnNode(Opcodes.GETFIELD, MENU, 'unlockedSlots', 'I'));
          method.instructions.insert(read[3], patch);
          read.forEach(function(insn) { method.instructions.remove(insn); });
          return method;
        }
        throw new Error('SACK_SLOTS read not found in VariableSizeContainerMenu.quickMoveStack');
      }
    },
    lunch_basket_screen_texture: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.client.screens.VariableSizeContainerScreen',
        methodName: 'renderBack', methodDesc: '(Lnet/minecraft/client/gui/GuiGraphics;FII)V'
      },
      transformer: function(method) {
        var original = new LabelNode();
        var patch = new InsnList();
        isBasket(patch, screenMenu);
        patch.add(new JumpInsnNode(Opcodes.IFEQ, original));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
        patch.add(new TypeInsnNode(Opcodes.NEW, 'net/minecraft/resources/ResourceLocation'));
        patch.add(new InsnNode(Opcodes.DUP));
        patch.add(new LdcInsnNode(TEXTURE));
        patch.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, 'net/minecraft/resources/ResourceLocation',
          '<init>', '(Ljava/lang/String;)V', false));
        var screen = 'net/minecraft/client/gui/screens/Screen';
        var container = 'net/minecraft/client/gui/screens/inventory/AbstractContainerScreen';
        [['f_96543_', 'f_97726_'], ['f_96544_', 'f_97727_']].forEach(function(axis) {
          patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
          patch.add(new FieldInsnNode(Opcodes.GETFIELD, screen, ASMAPI.mapField(axis[0]), 'I'));
          patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
          patch.add(new FieldInsnNode(Opcodes.GETFIELD, container, ASMAPI.mapField(axis[1]), 'I'));
          patch.add(new InsnNode(Opcodes.ISUB));
          patch.add(new InsnNode(Opcodes.ICONST_2));
          patch.add(new InsnNode(Opcodes.IDIV));
        });
        patch.add(new InsnNode(Opcodes.ICONST_0));
        patch.add(new InsnNode(Opcodes.ICONST_0));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
        patch.add(new FieldInsnNode(Opcodes.GETFIELD, container, ASMAPI.mapField('f_97726_'), 'I'));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
        patch.add(new FieldInsnNode(Opcodes.GETFIELD, container, ASMAPI.mapField('f_97727_'), 'I'));
        patch.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, 'net/minecraft/client/gui/GuiGraphics',
          ASMAPI.mapMethod('m_280218_'), '(Lnet/minecraft/resources/ResourceLocation;IIIIII)V', false));
        patch.add(new InsnNode(Opcodes.RETURN));
        patch.add(original);
        method.instructions.insert(patch);
        return method;
      }
    },
    // The basket texture already contains its slot frames.
    lunch_basket_screen_slots: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.client.screens.VariableSizeContainerScreen',
        methodName: 'renderSlots', methodDesc: '(Lnet/minecraft/client/gui/GuiGraphics;)V'
      },
      transformer: function(method) {
        var original = new LabelNode();
        var patch = new InsnList();
        isBasket(patch, screenMenu);
        patch.add(new JumpInsnNode(Opcodes.IFEQ, original));
        patch.add(new InsnNode(Opcodes.RETURN));
        patch.add(original);
        method.instructions.insert(patch);
        return method;
      }
    },
    // The in-hand selection bar is a single row whose background runs out past ~9 slots; draw rows of 6 instead.
    lunch_basket_hud: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.client.hud.SelectableContainerItemHud',
        methodName: 'render', methodDesc: '(Lnet/minecraft/client/gui/GuiGraphics;FII)V'
      },
      transformer: function(method) {
        var insns = method.instructions.toArray();
        var slots = null, rejoin = null;
        for (var i = 0; i < insns.length; i++) {
          var insn = insns[i];
          if (slots === null && insn.getOpcode() === Opcodes.INVOKEINTERFACE && insn.owner === 'java/util/List'
              && insn.name === 'size') {
            for (var j = i + 1; j < insns.length && slots === null; j++) {
              if (insns[j].getOpcode() === Opcodes.ISTORE) slots = insns[j];
            }
          }
          if (insn.getOpcode() === Opcodes.INVOKESTATIC && insn.name === 'disableBlend') rejoin = insn;
        }
        if (slots === null || rejoin === null) throw new Error('SelectableContainerItemHud.render layout changed');
        // Supplementaries 3.1.44 locals: 3 screenWidth, 4 screenHeight, 8 selected, 9 items, 14 py (read by drawHighlight).
        var resume = new LabelNode();
        var original = new LabelNode();
        var patch = new InsnList();
        patch.add(new VarInsnNode(Opcodes.ILOAD, slots['var']));
        patch.add(new IntInsnNode(Opcodes.BIPUSH, 9));
        patch.add(new JumpInsnNode(Opcodes.IF_ICMPLE, original));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 1));
        patch.add(new VarInsnNode(Opcodes.ILOAD, 3));
        patch.add(new VarInsnNode(Opcodes.ILOAD, 4));
        patch.add(new VarInsnNode(Opcodes.ILOAD, 8));
        patch.add(new VarInsnNode(Opcodes.ALOAD, 9));
        patch.add(new MethodInsnNode(Opcodes.INVOKESTATIC, 'serverfixes/lunchbasket/BasketHud', 'render',
          '(Lnet/minecraft/client/gui/GuiGraphics;IIILjava/util/List;)I', false));
        patch.add(new VarInsnNode(Opcodes.ISTORE, 14));
        patch.add(new JumpInsnNode(Opcodes.GOTO, resume));
        patch.add(original);
        method.instructions.insert(slots, patch);
        method.instructions.insertBefore(rejoin, resume);
        return method;
      }
    },
    // The hover tooltip is a single row; wrap containers above 9 slots into rows of 6.
    lunch_basket_tooltip_columns: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.client.tooltip.QuiverTooltipComponent',
        methodName: 'gridSizeX', methodDesc: '()I'
      },
      transformer: function(method) { return tooltipGrid(method, false); }
    },
    lunch_basket_tooltip_rows: {
      target: {
        type: 'METHOD', class: 'net.mehvahdjukaar.supplementaries.client.tooltip.QuiverTooltipComponent',
        methodName: 'gridSizeY', methodDesc: '()I'
      },
      transformer: function(method) { return tooltipGrid(method, true); }
    }
  };

  function tooltipGrid(method, rows) {
    var original = new LabelNode();
    var patch = new InsnList();
    function size() {
      patch.add(new VarInsnNode(Opcodes.ALOAD, 0));
      patch.add(new FieldInsnNode(Opcodes.GETFIELD, 'net/mehvahdjukaar/supplementaries/client/tooltip/QuiverTooltipComponent',
        'items', 'Ljava/util/List;'));
      patch.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, 'java/util/List', 'size', '()I', true));
    }
    size();
    patch.add(new IntInsnNode(Opcodes.BIPUSH, 9));
    patch.add(new JumpInsnNode(Opcodes.IF_ICMPLE, original));
    if (rows) {
      size();
      patch.add(new IntInsnNode(Opcodes.BIPUSH, 5));
      patch.add(new InsnNode(Opcodes.IADD));
      patch.add(new IntInsnNode(Opcodes.BIPUSH, 6));
      patch.add(new InsnNode(Opcodes.IDIV));
    } else {
      patch.add(new IntInsnNode(Opcodes.BIPUSH, 6));
    }
    patch.add(new InsnNode(Opcodes.IRETURN));
    patch.add(original);
    method.instructions.insert(patch);
    return method;
  }
}
