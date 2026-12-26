function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var InsnNode = Java.type('org.objectweb.asm.tree.InsnNode');
  var VarInsnNode = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var TypeInsnNode = Java.type('org.objectweb.asm.tree.TypeInsnNode');
  var JumpInsnNode = Java.type('org.objectweb.asm.tree.JumpInsnNode');
  var LabelNode = Java.type('org.objectweb.asm.tree.LabelNode');
  var MethodNode = Java.type('org.objectweb.asm.tree.MethodNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var probe = 'net/serverfixes/inventory/CarryOnPermissionProbeEvent';
  var breakEvent = 'net/minecraftforge/event/level/BlockEvent$BreakEvent';
  var handler = 'dev/fallingcloud/betterinventory/inv/handler/';
  var cleaver = 'net/yirmiri/dungeonsdelight/common/item/CleaverItem';
  var stack = 'net/minecraft/world/item/ItemStack';
  var living = 'net/minecraft/world/entity/LivingEntity';
  var result = {
    dungeons_butchering: {
      target: {type: 'CLASS', name: cleaver.replace(/\//g, '.')},
      transformer: function(clazz) {
        var hits = 0;
        for (var i = 0; i < clazz.methods.size(); i++) {
          var method = clazz.methods.get(i);
          if (method.name === 'hasCraftingRemainingItem' || method.name === 'getCraftingRemainingItem') {
            throw new Error('Dungeons Delight now implements crafting remainders; review compatibility');
          }
          if (method.name !== ASMAPI.mapMethod('m_7579_') ||
              method.desc !== '(L' + stack + ';L' + living + ';L' + living + ';)Z') continue;
          for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
            if (node.getOpcode() !== O.IRETURN) continue;
            var end = new LabelNode(), patch = new InsnList();
            patch.add(new VarInsnNode(O.ALOAD, 2));
            patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, living, ASMAPI.mapMethod('m_9236_'),
              '()Lnet/minecraft/world/level/Level;', false));
            patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, 'net/minecraft/world/level/Level',
              ASMAPI.mapMethod('m_5776_'), '()Z', false));
            patch.add(new JumpInsnNode(O.IFNE, end));
            patch.add(new VarInsnNode(O.ALOAD, 2));
            patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, living, ASMAPI.mapMethod('m_9236_'),
              '()Lnet/minecraft/world/level/Level;', false));
            patch.add(new VarInsnNode(O.ALOAD, 2));
            patch.add(new MethodInsnNode(O.INVOKESTATIC,
              'net/mcreator/butchersdelight/procedures/CleaverLivingEntityIsHitWithToolProcedure',
              'execute', '(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/Entity;)V', false));
            patch.add(end);
            method.instructions.insertBefore(node, patch);
            hits++;
          }
          method.maxStack = Math.max(method.maxStack, 4);
        }
        if (hits !== 1) throw new Error('Dungeons Delight melee hook changed: ' + hits);
        var has = new MethodNode(O.ACC_PUBLIC, 'hasCraftingRemainingItem', '(L' + stack + ';)Z', null, null);
        has.instructions.add(new InsnNode(O.ICONST_1));
        has.instructions.add(new InsnNode(O.IRETURN));
        has.maxStack = 1;
        has.maxLocals = 2;
        clazz.methods.add(has);
        var remainder = new MethodNode(O.ACC_PUBLIC, 'getCraftingRemainingItem',
          '(L' + stack + ';)L' + stack + ';', null, null);
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 1));
        remainder.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, stack, ASMAPI.mapMethod('m_41777_'),
          '()L' + stack + ';', false));
        remainder.instructions.add(new VarInsnNode(O.ASTORE, 2));
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 2));
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 1));
        remainder.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, stack, ASMAPI.mapMethod('m_41773_'), '()I', false));
        remainder.instructions.add(new InsnNode(O.ICONST_1));
        remainder.instructions.add(new InsnNode(O.IADD));
        remainder.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, stack, ASMAPI.mapMethod('m_41721_'), '(I)V', false));
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 2));
        remainder.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, stack, ASMAPI.mapMethod('m_41773_'), '()I', false));
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 2));
        remainder.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, stack, ASMAPI.mapMethod('m_41776_'), '()I', false));
        var intact = new LabelNode();
        remainder.instructions.add(new JumpInsnNode(O.IF_ICMPLT, intact));
        remainder.instructions.add(new FieldInsnNode(O.GETSTATIC, stack, ASMAPI.mapField('f_41583_'), 'L' + stack + ';'));
        remainder.instructions.add(new InsnNode(O.ARETURN));
        remainder.instructions.add(intact);
        remainder.instructions.add(new VarInsnNode(O.ALOAD, 2));
        remainder.instructions.add(new InsnNode(O.ARETURN));
        remainder.maxStack = 3;
        remainder.maxLocals = 3;
        clazz.methods.add(remainder);
        return clazz;
      }
    },
    saved_cleaver_migration: {
      target: {type: 'METHOD', class: 'net.minecraft.world.item.ItemStack',
        methodName: 'm_41712_', methodDesc: '(Lnet/minecraft/nbt/CompoundTag;)L' + stack + ';'},
      transformer: function(method) {
        var tag = 'net/minecraft/nbt/CompoundTag', end = new LabelNode(), patch = new InsnList();
        patch.add(new LdcInsnNode('butchersdelight:cleaver'));
        patch.add(new VarInsnNode(O.ALOAD, 0));
        patch.add(new LdcInsnNode('id'));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, tag, ASMAPI.mapMethod('m_128461_'),
          '(Ljava/lang/String;)Ljava/lang/String;', false));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, 'java/lang/String', 'equals', '(Ljava/lang/Object;)Z', false));
        patch.add(new JumpInsnNode(O.IFEQ, end));
        patch.add(new VarInsnNode(O.ALOAD, 0));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, tag, ASMAPI.mapMethod('m_6426_'), '()L' + tag + ';', false));
        patch.add(new VarInsnNode(O.ASTORE, 0));
        patch.add(new VarInsnNode(O.ALOAD, 0));
        patch.add(new LdcInsnNode('id'));
        patch.add(new LdcInsnNode('dungeonsdelight:iron_cleaver'));
        patch.add(new MethodInsnNode(O.INVOKEVIRTUAL, tag, ASMAPI.mapMethod('m_128359_'),
          '(Ljava/lang/String;Ljava/lang/String;)V', false));
        patch.add(end);
        method.instructions.insert(patch);
        method.maxStack = Math.max(method.maxStack, 3);
        return method;
      }
    },
    carry_permission_probe: {
      target: {type: 'METHOD', class: 'tschipp.carryon.events.CommonEvents',
        methodName: 'lambda$onBlockClick$0',
        methodDesc: '(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)Ljava/lang/Boolean;'},
      transformer: function(method) {
        var allocations = 0;
        var constructors = 0;
        for (var i = 0; i < method.instructions.size(); i++) {
          var node = method.instructions.get(i);
          if (node instanceof TypeInsnNode && node.getOpcode() === O.NEW && node.desc === breakEvent) {
            node.desc = probe;
            allocations++;
          }
          if (node instanceof MethodInsnNode && node.owner === breakEvent && node.name === '<init>') {
            node.owner = probe;
            constructors++;
          }
        }
        if (allocations !== 1 || constructors !== 1) throw new Error('Carry On permission callback changed');
        return method;
      }
    },
    inventory_slot_dirty: {
      target: {type: 'CLASS', name: 'dev.fallingcloud.betterinventory.inv.handler.SlotItemHandler'},
      transformer: function(clazz) {
        var name = ASMAPI.mapMethod('m_6654_');
        for (var i = 0; i < clazz.methods.size(); i++) {
          if (clazz.methods.get(i).name === name && clazz.methods.get(i).desc === '()V') {
            throw new Error('Better Inventory now implements Slot.setChanged; review this compatibility patch');
          }
        }
        // Slot's empty-container notification misses in-place stack mutations (partial shift-click).
        // Use the modifiable handler API so PageView delegates to writeBack and its native dirty listener.
        var method = new MethodNode(O.ACC_PUBLIC, name, '()V', null, null);
        var end = new LabelNode();
        method.instructions.add(new VarInsnNode(O.ALOAD, 0));
        method.instructions.add(new MethodInsnNode(O.INVOKEVIRTUAL, handler + 'SlotItemHandler',
          'getItemHandler', '()L' + handler + 'IItemHandler;', false));
        method.instructions.add(new VarInsnNode(O.ASTORE, 1));
        method.instructions.add(new VarInsnNode(O.ALOAD, 1));
        method.instructions.add(new TypeInsnNode(O.INSTANCEOF, handler + 'IItemHandlerModifiable'));
        method.instructions.add(new JumpInsnNode(O.IFEQ, end));
        method.instructions.add(new VarInsnNode(O.ALOAD, 1));
        method.instructions.add(new TypeInsnNode(O.CHECKCAST, handler + 'IItemHandlerModifiable'));
        method.instructions.add(new VarInsnNode(O.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(O.GETFIELD, handler + 'SlotItemHandler', 'index', 'I'));
        method.instructions.add(new VarInsnNode(O.ALOAD, 1));
        method.instructions.add(new VarInsnNode(O.ALOAD, 0));
        method.instructions.add(new FieldInsnNode(O.GETFIELD, handler + 'SlotItemHandler', 'index', 'I'));
        method.instructions.add(new MethodInsnNode(O.INVOKEINTERFACE, handler + 'IItemHandler',
          'getStackInSlot', '(I)Lnet/minecraft/world/item/ItemStack;', true));
        method.instructions.add(new MethodInsnNode(O.INVOKEINTERFACE, handler + 'IItemHandlerModifiable',
          'setStackInSlot', '(ILnet/minecraft/world/item/ItemStack;)V', true));
        method.instructions.add(end);
        method.instructions.add(new InsnNode(O.RETURN));
        method.maxStack = 4;
        method.maxLocals = 2;
        clazz.methods.add(method);
        return clazz;
      }
    }
  };
  // Native creative tab/icon and JEI info explicitly reference the retired registry item.
  ['ButchersdelightModTabs', 'ButchersdelightModJeiInformation'].forEach(function(name) {
    result['retire_cleaver_' + name] = {
      target: {type: 'CLASS', name: 'net.mcreator.butchersdelight.init.' + name},
      transformer: function(clazz) {
        var matches = 0;
        for (var i = 0; i < clazz.methods.size(); i++) {
          for (var node = clazz.methods.get(i).instructions.getFirst(); node !== null; node = node.getNext()) {
            if (node instanceof FieldInsnNode &&
                node.owner === 'net/mcreator/butchersdelight/init/ButchersdelightModItems' && node.name === 'CLEAVER') {
              node.owner = 'net/yirmiri/dungeonsdelight/core/registry/DDItems';
              node.name = 'IRON_CLEAVER';
              matches++;
            }
          }
        }
        if (matches !== (name === 'ButchersdelightModTabs' ? 2 : 1)) {
          throw new Error('Butchers Delight creative/JEI cleaver references changed: ' + name);
        }
        return clazz;
      }
    };
  });
  var procedures = [
    'HookedchickenBlock', 'HookedcowBlock', 'Hookedgoatblock', 'HookedhoglinBlock',
    'Hookedllamablock', 'HookedpigBlock', 'HookedsheepBlock',
    'RackcowBlock', 'RackgoatBlock', 'RackhoglinBlock', 'RacksheepBlock'
  ];
  procedures.forEach(function(prefix) {
    result['carcass_probe_' + prefix] = {
      target: {type: 'METHOD',
        class: 'net.mcreator.butchersdelight.procedures.' + prefix + 'DestroyedByPlayerProcedure',
        methodName: 'onBlockBreak', methodDesc: '(L' + breakEvent + ';)V'},
      transformer: function(method) {
        var harvest = new LabelNode();
        var patch = new InsnList();
        patch.add(new VarInsnNode(O.ALOAD, 0));
        patch.add(new TypeInsnNode(O.INSTANCEOF, probe));
        patch.add(new JumpInsnNode(O.IFEQ, harvest));
        patch.add(new InsnNode(O.RETURN));
        patch.add(harvest);
        method.instructions.insert(patch);
        return method;
      }
    };
  });
  var blocks = 'net/mcreator/butchersdelight/init/ButchersdelightModBlocks';
  var executeDesc = '(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;)V';
  // Spawns one Cold Sweat item at the native drop position (procedure locals: world=1, x=2, y=4, z=6).
  function coldSweatDrop(id, offset) {
    var patch = new InsnList();
    patch.add(new VarInsnNode(O.ALOAD, 1));
    patch.add(new VarInsnNode(O.DLOAD, 2));
    patch.add(new VarInsnNode(O.DLOAD, 4));
    patch.add(new InsnNode(O.DCONST_1));
    patch.add(new InsnNode(offset));
    patch.add(new VarInsnNode(O.DLOAD, 6));
    patch.add(new LdcInsnNode(id));
    patch.add(new MethodInsnNode(O.INVOKESTATIC, 'net/serverfixes/inventory/ButcherDrops', 'drop',
      '(Lnet/minecraft/world/level/LevelAccessor;DDDLjava/lang/String;)V', false));
    return patch;
  }
  function requireUnpatched(method) {
    for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (node instanceof MethodInsnNode && node.owner === 'net/serverfixes/inventory/ButcherDrops') {
        throw new Error('Butchers Delight drop procedure already patched');
      }
    }
  }
  function isBlock(node, name) {
    return node instanceof FieldInsnNode && node.getOpcode() === O.GETSTATIC && node.owner === blocks && node.name === name;
  }
  result.rack_goat_fur = {
    target: {type: 'METHOD', class: 'net.mcreator.butchersdelight.procedures.ProRackProcedure',
      methodName: 'execute', methodDesc: executeDesc},
    transformer: function(method) {
      requireUnpatched(method);
      var shears = ASMAPI.mapField('f_42574_'), spawn = ASMAPI.mapMethod('m_7967_');
      var starts = [];
      for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
        if (!isBlock(node, 'RACKGOAT')) continue;
        for (var next = node.getNext(); next !== null; next = next.getNext()) {
          if (next instanceof FieldInsnNode && next.owner === blocks) break;
          if (next instanceof FieldInsnNode && next.owner === 'net/minecraft/world/item/Items' && next.name === shears) {
            starts.push(node);
            break;
          }
        }
      }
      if (starts.length !== 1) throw new Error('Butchers Delight goat rack shearing changed: ' + starts.length);
      var spawns = [];
      for (var cursor = starts[0].getNext(); cursor !== null && !isBlock(cursor, 'RACKHOGLIN'); cursor = cursor.getNext()) {
        if (cursor instanceof MethodInsnNode && cursor.name === spawn) spawns.push(cursor);
      }
      var last = spawns[spawns.length - 1];
      if (spawns.length !== 5 || last.getNext().getOpcode() !== O.POP) {
        throw new Error('Butchers Delight goat rack drops changed: ' + spawns.length);
      }
      method.instructions.insert(last.getNext(), coldSweatDrop('cold_sweat:goat_fur', O.DADD));
      method.maxStack = Math.max(method.maxStack, 8);
      return method;
    }
  };
  // Butcher's Delight only gives hoglin and strider cuts when Nether's Delight is installed. This pack uses
  // My Nether's Delight, so point each mod check and summon command at its items.
  function useMyNethersDelight(method, drops) {
    var checks = 0, commands = 0;
    for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
      if (!(node instanceof LdcInsnNode)) continue;
      var text = String(node.cst);
      if (text === 'nethersdelight') {
        node.cst = 'mynethersdelight';
        checks++;
      } else if (text.indexOf('{id:"nethersdelight:') >= 0) {
        var command = text.replace('{id:"nethersdelight:', '{id:"mynethersdelight:');
        // One slice for a whole carcass would be less than killing the strider outright.
        node.cst = command.replace('strider_slice",Count:1b', 'strider_slice",Count:4b');
        commands++;
      }
    }
    if (checks !== drops || commands !== drops) {
      throw new Error('Butchers Delight Nether drops changed in ' + method.name + ': ' + checks + '/' + commands);
    }
  }
  result.strider_slice = {
    target: {type: 'METHOD', class: 'net.mcreator.butchersdelight.procedures.ProhookedstriderProcedure',
      methodName: 'execute', methodDesc: executeDesc},
    transformer: function(method) {
      useMyNethersDelight(method, 1);
      return method;
    }
  };
  result.hoglin_hide = {
    target: {type: 'METHOD', class: 'net.mcreator.butchersdelight.procedures.ProhookedhoglinProcedure',
      methodName: 'execute', methodDesc: executeDesc},
    transformer: function(method) {
      requireUnpatched(method);
      var anchors = [];
      for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
        if (!(node instanceof LdcInsnNode) || String(node.cst).indexOf('nethersdelight:hoglin_hide') < 0) continue;
        var check = node.getPrevious();
        while (check !== null && !(check instanceof LdcInsnNode && String(check.cst) === 'nethersdelight')) {
          check = check.getPrevious();
        }
        var modList = check === null ? null : check.getPrevious();
        if (!(modList instanceof MethodInsnNode) || modList.owner !== 'net/minecraftforge/fml/ModList' ||
            modList.name !== 'get') throw new Error('Butchers Delight hoglin hide branch changed');
        anchors.push(modList);
      }
      // Dead hoglin block knife completion and final hooked hoglin stage each own one native hide drop.
      if (anchors.length !== 2) throw new Error('Butchers Delight hoglin hide drops changed: ' + anchors.length);
      anchors.forEach(function(anchor) {
        method.instructions.insertBefore(anchor, coldSweatDrop('cold_sweat:hoglin_hide', O.DSUB));
      });
      useMyNethersDelight(method, 4);
      method.maxStack = Math.max(method.maxStack, 8);
      return method;
    }
  };
  return result;
}
