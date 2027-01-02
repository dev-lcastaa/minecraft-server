function initializeCoreMod() {
  var ASMAPI = Java.type('net.minecraftforge.coremod.api.ASMAPI');
  var Opcodes = Java.type('org.objectweb.asm.Opcodes');
  var MethodInsnNode = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var FieldInsnNode = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var LdcInsnNode = Java.type('org.objectweb.asm.tree.LdcInsnNode');
  var COMPAT = 'serverfixes/contracts/Compat';
  var SOLVER = 'dev/flomik/farmerscontracts/contract/RecipeCostSolver';
  return {
    contracts_recipe_reload: {
      target: {
        type: 'METHOD',
        class: 'dev.flomik.farmerscontracts.contract.ContractDataReloadListener',
        methodName: 'apply',
        methodDesc: '(Ldev/flomik/farmerscontracts/contract/ContractDataReloadListener$LoadedData;' +
          'Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V'
      },
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() === Opcodes.INVOKESTATIC && node.owner === SOLVER &&
              node.name === 'reload' && node.desc === '(Ljava/util/Map;)V') {
            // Station recipes (kettle, Monster Pot) are translated before the solver indexes them.
            node.owner = COMPAT;
            count++;
          }
        }
        if (count !== 1) throw new Error('Contracts compat: expected one recipe-cost reload, got ' + count);
        return method;
      }
    },
    contracts_live_recipes: {
      target: {
        type: 'METHOD',
        class: 'dev.flomik.farmerscontracts.contract.RecipeCostSolver',
        methodName: 'costOf',
        methodDesc: '(Lnet/minecraft/resources/ResourceLocation;)D'
      },
      transformer: function(method) {
        var solves = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() === Opcodes.INVOKESTATIC && node.owner === COMPAT)
            throw new Error('Contracts compat: recipe refresh already installed');
          if (node.getOpcode() === Opcodes.INVOKESTATIC && node.owner === SOLVER && node.name === 'solve') solves++;
        }
        if (solves !== 1) throw new Error('Contracts compat: expected one recipe-cost solve, got ' + solves);
        // Prices follow the live RecipeManager, so KubeJS removals/replacements are honoured.
        method.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, 'refresh', '()V', false));
        return method;
      }
    },
    contracts_xp: {
      target: {
        type: 'METHOD',
        class: 'dev.flomik.farmerscontracts.contract.ContractGenerator',
        methodName: 'simulate',
        methodDesc: '(Ldev/flomik/farmerscontracts/contract/Customer;Ldev/flomik/farmerscontracts/contract/ContractRarity;' +
          'Lnet/minecraft/util/RandomSource;)Ljava/util/Optional;'
      },
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          var multiply = node.getNext();
          var round = multiply === null ? null : multiply.getNext();
          if (node.getOpcode() === Opcodes.DCONST_1 && multiply !== null && multiply.getOpcode() === Opcodes.DMUL &&
              round !== null && round.getOpcode() === Opcodes.INVOKESTATIC &&
              round.owner === 'java/lang/Math' && round.name === 'round' && round.desc === '(D)J') {
            // XP_PER_WORTH: players already earn cooking levels per serving, so contracts pay mostly emeralds.
            method.instructions.set(node, new FieldInsnNode(Opcodes.GETSTATIC, COMPAT, 'XP_PER_WORTH', 'D'));
            count++;
            node = round;
          }
        }
        if (count !== 1) throw new Error('Contracts compat: expected one contract XP multiplier, got ' + count);
        return method;
      }
    },
    contracts_tier_pay: {
      target: {
        type: 'METHOD',
        class: 'dev.flomik.farmerscontracts.contract.ContractGenerator',
        methodName: 'simulate',
        methodDesc: '(Ldev/flomik/farmerscontracts/contract/Customer;Ldev/flomik/farmerscontracts/contract/ContractRarity;' +
          'Lnet/minecraft/util/RandomSource;)Ljava/util/Optional;'
      },
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() !== Opcodes.ARETURN) continue;
          // Every generated contract is repriced by the tier of food it asks for.
          method.instructions.insertBefore(node, new MethodInsnNode(Opcodes.INVOKESTATIC, COMPAT, 'payByTier',
            '(Ljava/util/Optional;)Ljava/util/Optional;', false));
          count++;
        }
        if (count === 0) throw new Error('Contracts compat: no generated contract to reprice');
        return method;
      }
    },
    contracts_village_pool: {
      target: {
        type: 'METHOD',
        class: 'dev.flomik.farmerscontracts.worldgen.VillagePoolInjector',
        methodName: 'inject',
        methodDesc: '(Lnet/minecraft/core/RegistryAccess;Ljava/lang/String;Ljava/lang/String;)V'
      },
      transformer: function(method) {
        var count = 0;
        for (var node = method.instructions.getFirst(); node !== null; node = node.getNext()) {
          if (node.getOpcode() === Opcodes.LDC && node.cst === 'templates') {
            // Reflection used the Mojang name, which does not exist in the SRG production runtime.
            method.instructions.set(node, new LdcInsnNode(ASMAPI.mapField('f_210560_')));
            count++;
            break;
          }
        }
        if (count !== 1) throw new Error('Contracts compat: expected one village template field lookup, got ' + count);
        return method;
      }
    }
  };
}
