// Routes every Farmer's Respite brew duration through KettleTimes.
function initializeCoreMod() {
  var O = Java.type('org.objectweb.asm.Opcodes');
  var InsnList = Java.type('org.objectweb.asm.tree.InsnList');
  var Insn = Java.type('org.objectweb.asm.tree.InsnNode');
  var Var = Java.type('org.objectweb.asm.tree.VarInsnNode');
  var Field = Java.type('org.objectweb.asm.tree.FieldInsnNode');
  var Call = Java.type('org.objectweb.asm.tree.MethodInsnNode');
  var recipe = 'umpaz/farmersrespite/common/crafting/KettleRecipe';
  var fluid = 'Lnet/minecraftforge/fluids/FluidStack;';
  return {
    kettle_brew_time: {
      target: {type: 'METHOD', class: 'umpaz.farmersrespite.common.crafting.KettleRecipe',
        methodName: 'getBrewTime', methodDesc: '()I'},
      transformer: function(method) {
        var code = new InsnList();
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, recipe, 'fluidOut', fluid));
        code.add(new Var(O.ALOAD, 0));
        code.add(new Field(O.GETFIELD, recipe, 'brewTime', 'I'));
        code.add(new Call(O.INVOKESTATIC, 'serverfixes/hydration/KettleTimes', 'brewTime',
          '(' + fluid + 'I)I', false));
        code.add(new Insn(O.IRETURN));
        method.instructions.clear();
        method.tryCatchBlocks.clear();
        method.instructions.add(code);
        method.localVariables = null;
        method.maxStack = 2;
        return method;
      }
    }
  };
}
