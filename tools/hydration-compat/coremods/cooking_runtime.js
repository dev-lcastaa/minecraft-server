function initializeCoreMod() {
  var ASM = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var O = Java.type('org.objectweb.asm.Opcodes');
  var List = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var owner = 'serverfixes/hydration/Cooking';
  var stack = 'Lnet/minecraft/world/item/ItemStack;';
  var player = 'Lnet/minecraft/world/entity/player/Player;';
  var blockEntity = 'Lnet/minecraft/world/level/block/entity/BlockEntity;';
  var kettle = 'Lumpaz/farmersrespite/common/block/entity/KettleBlockEntity;';
  var context = 'Lnet/minecraft/world/item/context/BlockPlaceContext;';
  var result = 'Lnet/minecraft/world/InteractionResult;';
  function helper(name, desc) { return new Call(O.INVOKESTATIC, owner, name, desc, false); }
  function virtual(cls, name, desc) { return new Call(O.INVOKEVIRTUAL, cls, ASM.mapMethod(name), desc, false); }
  function target(cls, name, desc, transformer) {
    return {target: {type: 'METHOD', class: cls, methodName: name, methodDesc: desc}, transformer: transformer};
  }
  function returns(method, opcode, patcher) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (nodes[i].getOpcode() !== opcode) continue;
      method.instructions.insertBefore(nodes[i], patcher()); count++;
    }
    if (!count) throw new Error('Cooking hook has no returns: ' + method.name);
    return method;
  }
  function afterCall(method, name, patcher) {
    var nodes = method.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!(nodes[i] instanceof Call) || nodes[i].name !== ASM.mapMethod(name)) continue;
      method.instructions.insert(nodes[i], patcher()); count++;
    }
    if (count !== 1) throw new Error('Cooking call changed: ' + method.name + '/' + name + ': ' + count);
    return method;
  }
  var hooks = {};
  hooks.cooking_food = target('net.minecraft.world.item.Item', 'm_41473_', '()Lnet/minecraft/world/food/FoodProperties;', function(m) {
    return returns(m, O.ARETURN, function() {
      var p = new List(); p.add(new Var(O.ALOAD, 0));
      p.add(helper('food', '(Lnet/minecraft/world/food/FoodProperties;Lnet/minecraft/world/item/Item;)Lnet/minecraft/world/food/FoodProperties;'));
      return p;
    });
  });
  hooks.cooking_exhaustion = target('net.minecraft.world.entity.player.Player', 'm_36399_', '(F)V', function(m) {
    var p = new List(); p.add(new Var(O.ALOAD, 0)); p.add(new Var(O.FLOAD, 1));
    p.add(helper('exhaustion', '(' + player + 'F)F')); p.add(new Var(O.FSTORE, 1));
    m.instructions.insert(p); return m;
  });
  // Natural healing adds exhaustion directly to FoodData, bypassing Player.
  hooks.cooking_regen_exhaustion = target('net.minecraft.world.food.FoodData', 'm_38710_', '(' + player + ')V', function(m) {
    var nodes = m.instructions.toArray(), count = 0;
    for (var i = 0; i < nodes.length; i++) {
      if (!(nodes[i] instanceof Call) || nodes[i].name !== ASM.mapMethod('m_38703_')) continue;
      var p = new List(); p.add(new Var(O.ALOAD, 1)); p.add(new Insn(O.SWAP));
      p.add(helper('exhaustion', '(' + player + 'F)F')); m.instructions.insertBefore(nodes[i], p); count++;
    }
    if (count !== 2) throw new Error('Cooking natural healing changed: ' + count);
    return m;
  });
  hooks.cooking_pot_hand = target('vectorwing.farmersdelight.common.block.CookingPotBlock', 'm_6227_',
    '(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;' + player + 'Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)' + result,
    function(m) {
      return afterCall(m, 'useHeldItemOnMeal', function() {
        var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 8));
        p.add(new Var(O.ALOAD, 4)); p.add(new Insn(O.ICONST_1));
        p.add(helper('potServing', '(' + stack + blockEntity + player + 'I)V')); return p;
      });
    });
  hooks.cooking_pot_slot = target('vectorwing.farmersdelight.common.block.entity.container.CookingPotResultSlot',
    'm_5845_', '(' + stack + ')V', function(m) {
      var p = new List(); p.add(new Var(O.ALOAD, 1)); p.add(new Var(O.ALOAD, 0));
      p.add(new Field(O.GETFIELD, 'vectorwing/farmersdelight/common/block/entity/container/CookingPotResultSlot',
        'cookingPot', 'Lvectorwing/farmersdelight/common/block/entity/CookingPotBlockEntity;'));
      p.add(new Var(O.ALOAD, 0));
      p.add(new Field(O.GETFIELD, 'vectorwing/farmersdelight/common/block/entity/container/CookingPotResultSlot', 'player', player));
      p.add(new Var(O.ALOAD, 0));
      p.add(new Field(O.GETFIELD, 'vectorwing/farmersdelight/common/block/entity/container/CookingPotResultSlot', 'removeCount', 'I'));
      p.add(helper('potServing', '(' + stack + blockEntity + player + 'I)V')); m.instructions.insert(p); return m;
    });
  hooks.cooking_skillet_owner = target('vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity',
    'addItemToCook', '(' + stack + player + ')' + stack, function(m) {
      var before = m.maxLocals++;
      var p = new List(); p.add(new Var(O.ALOAD, 1));
      p.add(virtual('net/minecraft/world/item/ItemStack', 'm_41613_', '()I')); p.add(new Var(O.ISTORE, before));
      m.instructions.insert(p);
      return returns(m, O.ARETURN, function() {
        var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 0)); p.add(new Var(O.ALOAD, 2));
        p.add(new Var(O.ILOAD, before)); p.add(helper('skilletOwner', '(' + stack + blockEntity + player + 'I)V')); return p;
      });
    });
  hooks.cooking_skillet_output = target('vectorwing.farmersdelight.common.block.entity.SkilletBlockEntity',
    'cookAndOutputItems', '(' + stack + 'Lnet/minecraft/world/level/Level;)V', function(m) {
      return afterCall(m, 'm_5874_', function() {
        var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 0));
        p.add(helper('skilletOutput', '(' + stack + blockEntity + ')V')); return p;
      });
    });
  hooks.cooking_skillet_hand = target('vectorwing.farmersdelight.common.item.SkilletItem',
    'lambda$finishUsingItem$1', '(Lnet/minecraft/world/level/Level;' + player + stack + 'Lnet/minecraft/world/item/crafting/CampfireCookingRecipe;)V',
    function(m) {
      return afterCall(m, 'm_5874_', function() {
        var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 1)); p.add(new Insn(O.ICONST_1));
        p.add(helper('serving', '(' + stack + player + 'I)V')); return p;
      });
    });
  hooks.cooking_kettle_brew = target('umpaz.farmersrespite.common.block.entity.KettleBlockEntity',
    'processBrewing', '(Lumpaz/farmersrespite/common/crafting/KettleRecipe;' + kettle + ')Z', function(m) {
      return returns(m, O.IRETURN, function() {
        var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 2)); p.add(new Insn(O.SWAP));
        p.add(helper('brewed', '(' + kettle + 'Z)V')); return p;
      });
    });
  hooks.cooking_kettle_pour_credit = target('umpaz.farmersrespite.common.block.entity.KettleBlockEntity',
      'fluidExtract', '(' + kettle + stack + stack + ')' + stack, function(m) {
        var before = m.maxLocals++;
        var p = new List(); p.add(new Var(O.ALOAD, 1));
        p.add(virtual('umpaz/farmersrespite/common/block/entity/KettleBlockEntity', 'getFluidTank', '()Lnet/minecraftforge/fluids/capability/templates/FluidTank;'));
        p.add(virtual('net/minecraftforge/fluids/capability/templates/FluidTank', 'getFluidAmount', '()I'));
        p.add(new Var(O.ISTORE, before)); m.instructions.insert(p);
        return returns(m, O.ARETURN, function() {
          var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 1)); p.add(new Var(O.ILOAD, before));
          p.add(helper('pourCompleted', '(' + stack + kettle + 'I)V')); return p;
        });
      });
  hooks.cooking_kettle_slot = target('umpaz.farmersrespite.common.block.entity.container.KettleResultSlot',
      'm_5845_', '(' + stack + ')V', function(m) {
        var cls = 'umpaz/farmersrespite/common/block/entity/container/KettleResultSlot';
        var p = new List(); p.add(new Var(O.ALOAD, 1)); p.add(new Var(O.ALOAD, 0));
        p.add(new Field(O.GETFIELD, cls, 'tileEntity', kettle)); p.add(new Var(O.ALOAD, 0));
        p.add(new Field(O.GETFIELD, cls, 'player', player)); p.add(new Var(O.ALOAD, 0));
        p.add(new Field(O.GETFIELD, cls, 'removeCount', 'I'));
        p.add(helper('kettleServing', '(' + stack + kettle + player + 'I)V')); m.instructions.insert(p); return m;
      });
  hooks.cooking_kettle_hand = target('umpaz.farmersrespite.common.block.KettleBlock', 'm_6227_',
    hooks.cooking_pot_hand.target.methodDesc, function(m) {
      var before = m.maxLocals++;
      var nodes = m.instructions.toArray(), count = 0;
      for (var i = 0; i < nodes.length; i++) {
        if (!(nodes[i] instanceof Call) || nodes[i].name !== 'fluidExtract') continue;
        var p = new List(); p.add(new Var(O.ALOAD, 9));
        p.add(virtual('umpaz/farmersrespite/common/block/entity/KettleBlockEntity', 'getFluidTank', '()Lnet/minecraftforge/fluids/capability/templates/FluidTank;'));
        p.add(virtual('net/minecraftforge/fluids/capability/templates/FluidTank', 'getFluidAmount', '()I'));
        p.add(new Var(O.ISTORE, before)); m.instructions.insertBefore(nodes[i], p);
        var q = new List(); q.add(new Var(O.ALOAD, 9)); q.add(new Var(O.ALOAD, 4)); q.add(new Var(O.ILOAD, before));
        q.add(helper('poured', '(' + stack + kettle + player + 'I)' + stack));
        m.instructions.insert(nodes[i], q); count++;
      }
      if (count !== 1) throw new Error('Cooking kettle pour changed: ' + count);
      return m;
    });
  hooks.cooking_feast_place = target('net.minecraft.world.item.BlockItem', 'm_40576_', '(' + context + ')' + result, function(m) {
    var before = m.maxLocals++;
    var p = new List(); p.add(new Var(O.ALOAD, 1));
    p.add(virtual('net/minecraft/world/item/context/BlockPlaceContext', 'm_43722_', '()' + stack));
    p.add(virtual('net/minecraft/world/item/ItemStack', 'm_41777_', '()' + stack));
    p.add(new Var(O.ASTORE, before)); m.instructions.insert(p);
    return returns(m, O.ARETURN, function() {
      var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 1)); p.add(new Insn(O.SWAP));
      p.add(new Var(O.ALOAD, before)); p.add(new Insn(O.SWAP));
      p.add(helper('placed', '(' + context + stack + result + ')V')); return p;
    });
  });
  hooks.cooking_feast_drops = target('net.minecraft.world.level.block.Block', 'm_49874_',
    '(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;' + blockEntity + 'Lnet/minecraft/world/entity/Entity;' + stack + ')Ljava/util/List;',
    function(m) {
      return returns(m, O.ARETURN, function() {
        var p = new List(); p.add(new Var(O.ALOAD, 0));
        p.add(helper('drops', '(Ljava/util/List;Lnet/minecraft/world/level/block/state/BlockState;)Ljava/util/List;')); return p;
      });
    });
  hooks.cooking_feast_drops_simple = target('net.minecraft.world.level.block.Block', 'm_49869_',
    '(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;' + blockEntity + ')Ljava/util/List;',
    hooks.cooking_feast_drops.transformer);
  function pointXp(m) {
    return afterCall(m, 'getExperience', function() {
      var p = new List(); p.add(new Var(O.ALOAD, 4)); p.add(new Var(O.ALOAD, 1));
      p.add(helper('pointExperience', '(FLnet/minecraft/world/item/crafting/Recipe;Lnet/minecraft/world/level/Level;)F'));
      return p;
    });
  }
  var pointDesc = '(Ljava/util/List;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;Lit/unimi/dsi/fastutil/objects/Object2IntMap$Entry;Lnet/minecraft/world/item/crafting/Recipe;)V';
  hooks.cooking_pot_points = target('vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity',
    'lambda$getUsedRecipesAndPopExperience$3', pointDesc, pointXp);
  hooks.cooking_kettle_points = target('umpaz.farmersrespite.common.block.entity.KettleBlockEntity',
    'lambda$getUsedRecipesAndPopExperience$6', pointDesc, pointXp);
  hooks.cooking_monster_points = target('net.yirmiri.dungeonsdelight.common.block.entity.MonsterPotBlockEntity',
    'lambda$getUsedRecipesAndPopExperience$3', pointDesc, pointXp);
  hooks.cooking_monster_hand = target('net.yirmiri.dungeonsdelight.common.block.MonsterPotBlock',
    'm_6227_', hooks.cooking_pot_hand.target.methodDesc, hooks.cooking_pot_hand.transformer);
  hooks.cooking_monster_slot = target('net.yirmiri.dungeonsdelight.common.block.entity.container.MonsterPotResultSlot',
    'm_5845_', '(' + stack + ')V', function(m) {
      hooks.cooking_pot_slot.transformer(m);
      var nodes = m.instructions.toArray();
      for (var i = 0; i < nodes.length; i++)
        if (nodes[i] instanceof Field && nodes[i].owner === 'vectorwing/farmersdelight/common/block/entity/container/CookingPotResultSlot') {
          nodes[i].owner = 'net/yirmiri/dungeonsdelight/common/block/entity/container/MonsterPotResultSlot';
          if (nodes[i].name === 'cookingPot') {
            nodes[i].name = 'tileEntity';
            nodes[i].desc = 'Lnet/yirmiri/dungeonsdelight/common/block/entity/MonsterPotBlockEntity;';
          }
        }
      return m;
    });
  function potCredit(m) {
    return returns(m, O.IRETURN, function() {
      var p = new List(); p.add(new Insn(O.DUP)); p.add(new Var(O.ALOAD, 0)); p.add(new Var(O.ALOAD, 1));
      p.add(helper('cooked', '(Z' + blockEntity + 'Lnet/minecraft/world/item/crafting/Recipe;)V')); return p;
    });
  }
  function savePotCredits(m) {
    return returns(m, O.ARETURN, function() {
      var p = new List(); p.add(new Var(O.ALOAD, 0));
      p.add(helper('savedPotCredits', '(Lnet/minecraft/nbt/CompoundTag;' + blockEntity + ')Lnet/minecraft/nbt/CompoundTag;')); return p;
    });
  }
  hooks.cooking_pot_credit = target('vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity',
    'processCooking', '(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;Lvectorwing/farmersdelight/common/block/entity/CookingPotBlockEntity;)Z', potCredit);
  hooks.cooking_monster_credit = target('net.yirmiri.dungeonsdelight.common.block.entity.MonsterPotBlockEntity',
    'processCooking', '(Lnet/yirmiri/dungeonsdelight/common/block/entity/container/MonsterPotRecipe;Lnet/yirmiri/dungeonsdelight/common/block/entity/MonsterPotBlockEntity;)Z', potCredit);
  hooks.cooking_pot_save_credit = target('vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity',
    'writeMeal', '(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;', savePotCredits);
  hooks.cooking_monster_save_credit = target('net.yirmiri.dungeonsdelight.common.block.entity.MonsterPotBlockEntity',
    'writeMeal', '(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;', savePotCredits);
  return hooks;
}
