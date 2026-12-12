import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.AbstractInsnNode;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import serverfixes.overhaul.CopperPotInventory;
import org.openjdk.nashorn.api.scripting.NashornScriptEngineFactory;

class PackOverhaulCoremodTest {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var engine = new NashornScriptEngineFactory().getScriptEngine();
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/overhaul.js")));
        String libraries = System.getenv("MC_LIBRARIES");
        if (libraries == null) libraries = System.getProperty("user.home") + "/.local/share/ModrinthApp/meta/libraries";
        Path minecraft = Path.of(libraries).resolve(
            "net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");
        Path forge = Path.of(libraries).resolve(
            "net/minecraftforge/forge/1.20.1-47.4.28/forge-1.20.1-47.4.28-client.jar");
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/zombification_glint.js")));
        ClassNode item = read(minecraft, "net/minecraft/world/item/Item.class");
        var foil = item.methods.stream().filter(m -> m.name.equals("m_5812_")).findFirst().orElseThrow();
        var originalFoil = foil.instructions.toArray();
        engine.put("method", foil);
        engine.eval("initializeCoreMod().zombification_glint.transformer(method)");
        if (foil.instructions.getFirst().getOpcode() != Opcodes.ALOAD
                || !(foil.instructions.getFirst().getNext() instanceof MethodInsnNode hook)
                || !hook.owner.equals("serverfixes/overhaul/Zombification") || !hook.name.equals("hasGlint"))
            throw new AssertionError("Zombification glint not applied");
        for (var node : originalFoil) {
            if (!foil.instructions.contains(node)) throw new AssertionError("Original item glint removed");
        }
        boolean duplicateGlintRejected = false;
        try { engine.eval("initializeCoreMod().zombification_glint.transformer(method)"); }
        catch (javax.script.ScriptException expected) { duplicateGlintRejected = true; }
        if (!duplicateGlintRejected) throw new AssertionError("Duplicate glint patch accepted");
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/overhaul.js")));
        ClassNode menu = read(minecraft, "net/minecraft/world/inventory/EnchantmentMenu.class");
        var method = menu.methods.stream().filter(m -> m.name.equals("m_39471_")).findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("initializeCoreMod().table_rolls.transformer(method)");
        int calls = 0;
        for (var node : method.instructions) {
            if (node instanceof MethodInsnNode call && call.owner.equals("serverfixes/overhaul/Compat")) {
                if (!call.name.equals("select") || !call.desc.equals(
                        "(Lnet/minecraft/util/RandomSource;Lnet/minecraft/world/item/ItemStack;IZ)Ljava/util/List;"))
                    throw new AssertionError("Wrong selection descriptor");
                calls++;
            }
        }
        if (calls != 1) throw new AssertionError("Table call not redirected");
        ClassNode sack = read(root.resolve("mods/supplementaries-1.20-3.1.44-forge.jar"),
            "net/mehvahdjukaar/supplementaries/common/items/SackItem.class");
        Map<String, Integer> sizes = new java.util.HashMap<>();
        for (var m : sack.methods) sizes.put(m.name + m.desc, m.instructions.size());
        engine.put("clazz", sack);
        engine.eval("initializeCoreMod().sack_clicks.transformer(clazz)");
        int interactions = 0;
        for (var m : sack.methods) {
            if (m.instructions.size() != sizes.get(m.name + m.desc))
                throw new AssertionError("Native inventory code was removed");
            for (var node : m.instructions) {
                if (node instanceof MethodInsnNode call) {
                    if (call.name.equals("isShulkerDropInOn")) throw new AssertionError("Sack gate remains");
                    if (call.name.equals("tryInteractingWithContainerItem")) interactions++;
                }
            }
            if (m.name.equals("m_142095_") && m.instructions.getFirst().getOpcode() == Opcodes.ICONST_1)
                throw new AssertionError("Sack nesting protection changed");
        }
        if (interactions != 2) throw new AssertionError("Both native click handlers must remain");
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().sack_clicks.transformer(clazz)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Missing targets silently accepted");
        ClassNode sounds = read(minecraft, "net/minecraft/client/sounds/SoundEngine.class");
        var tick = sounds.methods.stream().filter(m -> m.name.equals("m_120326_")).findFirst().orElseThrow();
        engine.put("method", tick);
        engine.eval("initializeCoreMod().sound_tick_snapshot.transformer(method)");
        int copies = 0;
        for (var node : tick.instructions) {
            if (node instanceof org.objectweb.asm.tree.FieldInsnNode field && field.name.equals("f_120228_")) {
                var created = node.getNext();
                if (created instanceof MethodInsnNode direct && direct.name.equals("iterator"))
                    throw new AssertionError("Ticking sounds iterated without a copy");
                if (!(created instanceof org.objectweb.asm.tree.TypeInsnNode type) || !type.desc.equals("java/util/ArrayList"))
                    continue;
                var init = created.getNext().getNext().getNext();
                if (!(init instanceof MethodInsnNode call) || !call.name.equals("<init>")
                        || !(init.getNext() instanceof MethodInsnNode it) || !it.name.equals("iterator"))
                    throw new AssertionError("Copy must feed the original iterator call");
                copies++;
            }
        }
        if (copies != 1) throw new AssertionError("Expected exactly one ticking-sound copy");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(sounds.name, tick);
        rejected = false;
        try { engine.eval("initializeCoreMod().sound_tick_snapshot.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Sound loop guard accepted an already patched method");
        verifyVaultLookup(root, engine);
        verifyVillagerRestock(root, minecraft, engine);
        verifyRaidHornVolume(root);
        verifyCopperPotSlots(root, engine);
        verifyCarriedHealth(root);
        verifyPhotoPayload(root, forge);
        System.out.println("Installed pack-overhaul coremod targets and fail-fast guards passed");
    }

    static void verifyPhotoPayload(Path root, Path forge) throws Exception {
        var allowed = java.util.Set.of("net.minecraftforge.coremod.api.ASMAPI", "org.objectweb.asm.Opcodes",
            "org.objectweb.asm.tree.InsnList", "org.objectweb.asm.tree.IntInsnNode",
            "org.objectweb.asm.tree.VarInsnNode", "org.objectweb.asm.tree.FieldInsnNode",
            "org.objectweb.asm.tree.MethodInsnNode");
        var engine = new NashornScriptEngineFactory().getScriptEngine(allowed::contains);
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/photo_payload.js")));
        var packet = read(forge, "net/minecraft/network/protocol/game/ServerboundCustomPayloadPacket.class");
        engine.eval("var photoTarget = initializeCoreMod().photo_payload_limit");
        engine.put("packetClass", packet.name.replace('/', '.'));
        if (!Boolean.TRUE.equals(engine.eval("photoTarget.target.class === packetClass")))
            throw new AssertionError("Wrong photo packet class");
        var name = engine.eval("photoTarget.target.methodName");
        var desc = engine.eval("photoTarget.target.methodDesc");
        var method = packet.methods.stream().filter(m -> m.name.equals(name)
            && m.desc.equals(desc)).findFirst().orElseThrow();
        engine.put("method", method);
        engine.eval("photoTarget.transformer(method)");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(packet.name, method);
        boolean rejected = false;
        try { engine.eval("photoTarget.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Photo limit accepted a repeated patch");

        var payload = read(root.resolve("mods/old_glass_photograph-0.1.5-forge-1.20.1.jar"),
            "com/kuronami/oldglassphotograph/network/PhotoMapPixelsPayload.class");
        var writer = new org.objectweb.asm.ClassWriter(0);
        packet.accept(writer);
        var payloadWriter = new org.objectweb.asm.ClassWriter(0);
        payload.accept(payloadWriter);
        Map<String, byte[]> definitions = Map.of(packet.name.replace('/', '.'), writer.toByteArray(),
            payload.name.replace('/', '.'), payloadWriter.toByteArray());
        var loader = new ClassLoader(PackOverhaulCoremodTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!definitions.containsKey(name)) return super.loadClass(name, resolve);
                var clazz = findLoadedClass(name);
                if (clazz == null) {
                    byte[] bytes = definitions.get(name);
                    clazz = defineClass(name, bytes, 0, bytes.length);
                }
                if (resolve) resolveClass(clazz);
                return clazz;
            }
        };
        var decode = loader.loadClass(packet.name.replace('/', '.'))
            .getConstructor(net.minecraft.network.FriendlyByteBuf.class);
        var photoClass = loader.loadClass(payload.name.replace('/', '.'));
        byte[] pixels = new byte[65536];
        new java.util.Random(42).nextBytes(pixels);
        var photo = photoClass.getConstructor(int.class, int.class, int.class, byte[].class)
            .newInstance(-1, -1, -1, pixels);
        var encoded = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            encoded.m_130130_(1);
            photoClass.getMethod("write", net.minecraft.network.FriendlyByteBuf.class).invoke(photo, encoded);
            if (encoded.readableBytes() <= 32767) throw new AssertionError("Photo must reproduce vanilla overflow");
            var wire = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            try {
                wire.m_130085_(new net.minecraft.resources.ResourceLocation("old_glass_photograph:main"));
                wire.writeBytes(encoded);
                var decodedPacket = decode.newInstance(wire);
                var data = (net.minecraft.network.FriendlyByteBuf)
                    decodedPacket.getClass().getMethod("m_179590_").invoke(decodedPacket);
                try {
                    if (data.m_130242_() != 1) throw new AssertionError("Forge message ID changed");
                    var decodedPhoto = photoClass.getMethod("read", net.minecraft.network.FriendlyByteBuf.class)
                        .invoke(null, data);
                    if (!java.util.Arrays.equals(pixels, (byte[]) photoClass.getMethod("gray").invoke(decodedPhoto))
                            || data.readableBytes() != 0)
                        throw new AssertionError("Camera pixels did not survive the packet round trip");
                } finally {
                    data.release();
                }
            } finally {
                wire.release();
            }
        } finally {
            encoded.release();
        }
        checkPhotoPacket(decode, "old_glass_photograph:main", 65555, true);
        checkPhotoPacket(decode, "old_glass_photograph:main", 65556, false);
        checkPhotoPacket(decode, "other:main", 32767, true);
        checkPhotoPacket(decode, "other:main", 32768, false);
        checkPhotoPacket(decode, "old_glass_photograph:other", 32768, false);
    }

    static void checkPhotoPacket(java.lang.reflect.Constructor<?> decode, String channel, int size,
                                 boolean accepted) throws Exception {
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            buffer.m_130085_(new net.minecraft.resources.ResourceLocation(channel));
            buffer.writeZero(size);
            try {
                var packet = decode.newInstance(buffer);
                var data = (net.minecraft.network.FriendlyByteBuf) packet.getClass().getMethod("m_179590_").invoke(packet);
                try {
                    if (!accepted || data.readableBytes() != size)
                        throw new AssertionError("Wrong packet acceptance: " + channel + " / " + size);
                } finally {
                    data.release();
                }
            } catch (java.lang.reflect.InvocationTargetException exception) {
                if (accepted || !(exception.getCause() instanceof IllegalArgumentException)) throw exception;
            }
        } finally {
            buffer.release();
        }
    }

    static void verifyCarriedHealth(Path root) throws Exception {
        var allowed = java.util.Set.of("org.objectweb.asm.Opcodes", "org.objectweb.asm.tree.InsnList",
            "org.objectweb.asm.tree.MethodInsnNode", "org.objectweb.asm.tree.VarInsnNode");
        var engine = new NashornScriptEngineFactory().getScriptEngine(allowed::contains);
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/carried_entity_health.js")));
        var clazz = read(root.resolve("mods/carryon-forge-1.20.1-2.1.2.7.jar"),
            "tschipp/carryon/client/render/CarryRenderHelper.class");
        engine.put("targetClass", clazz.name.replace('/', '.'));
        if (!Boolean.TRUE.equals(engine.eval("initializeCoreMod().carried_entity_health.target.class === targetClass")))
            throw new AssertionError("Wrong carried health target");
        var name = engine.eval("initializeCoreMod().carried_entity_health.target.methodName");
        var desc = engine.eval("initializeCoreMod().carried_entity_health.target.methodDesc");
        var method = clazz.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow();
        int originalSize = method.instructions.size();
        engine.put("method", method);
        engine.eval("initializeCoreMod().carried_entity_health.transformer(method)");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(clazz.name, method);
        assertCalls(method, "serverfixes/overhaul/CarriedEntityHealth", "restore", 1);
        if (method.instructions.size() != originalSize + 3)
            throw new AssertionError("Carry On script/render logic changed");
        for (var node : method.instructions) {
            if (!(node instanceof MethodInsnNode call) || !call.name.equals("getEntity")) continue;
            var data = (org.objectweb.asm.tree.VarInsnNode) node.getNext();
            if (data.getOpcode() != Opcodes.ALOAD || data.var != 1
                    || !(data.getNext() instanceof MethodInsnNode nbt) || !nbt.name.equals("getContentNbt")
                    || !(nbt.getNext() instanceof MethodInsnNode restore) || !restore.name.equals("restore")
                    || restore.getNext().getOpcode() != Opcodes.ASTORE)
                throw new AssertionError("Health must be restored immediately after reconstruction, before scripted overrides");
        }
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().carried_entity_health.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Carried health accepted a repeated patch");
        engine.put("method", new org.objectweb.asm.tree.MethodNode());
        rejected = false;
        try { engine.eval("initializeCoreMod().carried_entity_health.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Carried health accepted a missing reconstruction");
    }

    static void verifyCopperPotSlots(Path root, javax.script.ScriptEngine engine) throws Exception {
        Path minerJar = root.resolve("mods/miners_delight-1.20.1-1.4.5-backport.jar");
        Path script = root.resolve("tools/pack-overhaul-compat/coremods/copper_pot_slots.js");
        engine.eval(Files.readString(script));

        ClassNode entity = read(minerJar,
            "com/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity.class");
        engine.put("clazz", entity);
        engine.eval("initializeCoreMod().copper_pot_entity.transformer(clazz)");
        for (String[] field : new String[][] {
                {"MEAL_DISPLAY_SLOT", "6"}, {"CONTAINER_SLOT", "7"}, {"OUTPUT_SLOT", "8"},
                {"INVENTORY_SIZE", "9"}}) {
            var value = entity.fields.stream().filter(f -> f.name.equals(field[0])).findFirst().orElseThrow().value;
            if (!Integer.valueOf(field[1]).equals(value))
                throw new AssertionError("Wrong Copper Pot field value: " + field[0] + "=" + value);
        }
        assertCalls(method(entity, "m_142466_", "(Lnet/minecraft/nbt/CompoundTag;)V"),
            "serverfixes/overhaul/CopperPotInventory", "migrateLegacyInventory", 1);
        assertCalls(method(entity, "writeItems", "(Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/nbt/CompoundTag;"),
            "serverfixes/overhaul/CopperPotInventory", "markCurrentInventory", 1);
        assertCalls(method(entity, "createFakeRecipeWrapper", "()Lnet/minecraftforge/items/wrapper/RecipeWrapper;"),
            "serverfixes/overhaul/CopperPotInventory", "createRecipeWrapper", 1);
        assertCalls(method(entity, "getMealFromItem",
            "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"),
            "serverfixes/overhaul/CopperPotInventory", "migrateLegacyInventory", 1);
        assertCalls(method(entity, "takeServingFromItem", "(Lnet/minecraft/world/item/ItemStack;)V"),
            "serverfixes/overhaul/CopperPotInventory", "migrateLegacyInventory", 1);
        assertHasInt(method(entity, "hasInput", "()Z"), 6);
        assertCountInt(method(entity, "canCook",
            "(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;)Z"), 6, 2);
        assertCountInt(method(entity, "processCooking",
            "(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;" +
            "Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;)Z"), 6, 3);
        assertCountInt(method(entity, "getDroppableInventory", "()Lnet/minecraft/core/NonNullList;"), 9, 1);
        assertHasInt(method(entity, "getDroppableInventory", "()Lnet/minecraft/core/NonNullList;"), 6);
        analyze(entity, "m_142466_", "(Lnet/minecraft/nbt/CompoundTag;)V");
        analyze(entity, "getMealFromItem",
            "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;");
        analyze(entity, "takeServingFromItem", "(Lnet/minecraft/world/item/ItemStack;)V");
        analyze(entity, "createFakeRecipeWrapper", "()Lnet/minecraftforge/items/wrapper/RecipeWrapper;");
        analyze(entity, "canCook", "(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;)Z");
        analyze(entity, "processCooking",
            "(Lvectorwing/farmersdelight/common/crafting/CookingPotRecipe;" +
            "Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;)Z");
        analyze(entity, "getDroppableInventory", "()Lnet/minecraft/core/NonNullList;");
        analyze(entity, "moveMealToOutput", "()V");
        analyze(entity, "useStoredContainersOnMeal", "()V");

        ClassNode itemHandler = read(minerJar,
            "com/sammy/minersdelight/content/block/copper_pot/CopperPotItemHandler.class");
        engine.put("clazz", itemHandler);
        engine.eval("initializeCoreMod().copper_pot_item_handler.transformer(clazz)");
        for (String[] field : new String[][] {
                {"SLOTS_INPUT", "6"}, {"SLOT_CONTAINER_INPUT", "7"}, {"SLOT_MEAL_OUTPUT", "8"}}) {
            var value = itemHandler.fields.stream().filter(f -> f.name.equals(field[0])).findFirst().orElseThrow().value;
            if (!Integer.valueOf(field[1]).equals(value))
                throw new AssertionError("Wrong Copper Pot handler field value: " + field[0] + "=" + value);
        }
        assertHasInt(method(itemHandler, "insertItem",
            "(ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"), 6);
        assertHasInt(method(itemHandler, "insertItem",
            "(ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;"), 7);
        assertHasInt(method(itemHandler, "extractItem",
            "(IIZ)Lnet/minecraft/world/item/ItemStack;"), 8);

        ClassNode inventoryHandler = read(minerJar,
            "com/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity$1.class");
        engine.put("clazz", inventoryHandler);
        engine.eval("initializeCoreMod().copper_pot_inventory_handler.transformer(clazz)");
        assertHasInt(method(inventoryHandler, "onContentsChanged", "(I)V"), 6);

        ClassNode menu = read(minerJar, "com/sammy/minersdelight/content/block/copper_pot/CopperPotMenu.class");
        engine.put("clazz", menu);
        engine.eval("initializeCoreMod().copper_pot_menu.transformer(clazz)");
        var constructor = method(menu, "<init>",
            "(ILnet/minecraft/world/entity/player/Inventory;" +
            "Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;" +
            "Lnet/minecraft/world/inventory/ContainerData;)V");
        assertHasInt(constructor, 21);
        assertCountInt(constructor, 2, 1);
        assertCountInt(constructor, 3, 3);
        assertContainsInt(constructor, 6);
        assertContainsInt(constructor, 7);
        assertContainsInt(constructor, 8);
        var quickMove = method(menu, "m_7648_",
            "(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;");
        assertHasInt(quickMove, 6);
        assertHasInt(quickMove, 7);
        assertHasInt(quickMove, 8);
        assertHasInt(method(menu, "m_6650_", "()V"), 6);
        assertHasInt(method(menu, "m_6636_", "()I"), 7);
        assertHasInt(method(menu, "m_6635_", "()I"), 3);
        assertHasInt(method(menu, "m_6653_", "()I"), 7);
        analyze(menu, "<init>",
            "(ILnet/minecraft/world/entity/player/Inventory;" +
            "Lcom/sammy/minersdelight/content/block/copper_pot/CopperPotBlockEntity;" +
            "Lnet/minecraft/world/inventory/ContainerData;)V");
        analyze(itemHandler, "insertItem",
            "(ILnet/minecraft/world/item/ItemStack;Z)Lnet/minecraft/world/item/ItemStack;");
        analyze(menu, "m_7648_",
            "(Lnet/minecraft/world/entity/player/Player;I)Lnet/minecraft/world/item/ItemStack;");

        verifyCopperPotInventoryMigration();
    }

    static void verifyCopperPotInventoryMigration() {
        CompoundTag root = new CompoundTag();
        CompoundTag inventory = new CompoundTag();
        ListTag items = new ListTag();
        for (int slot = 0; slot < 7; slot++) {
            CompoundTag stack = new CompoundTag();
            stack.m_128344_("Slot", (byte) slot);
            items.add(stack);
        }
        inventory.m_128405_("Size", 7);
        inventory.m_128365_("Items", items);
        root.m_128365_("Inventory", inventory);

        CopperPotInventory.migrateLegacyInventory(root);
        int[] expected = {0, 1, 2, 3, 6, 7, 8};
        ListTag migrated = root.m_128469_("Inventory").m_128437_("Items", 10);
        if (root.m_128451_("CopperPotInventoryVersion") != 1
                || root.m_128469_("Inventory").m_128451_("Size") != 9)
            throw new AssertionError("Legacy Copper Pot inventory metadata not upgraded");
        for (int i = 0; i < expected.length; i++) {
            if ((migrated.m_128728_(i).m_128445_("Slot") & 0xFF) != expected[i])
                throw new AssertionError("Wrong migrated Copper Pot slot at " + i);
        }
        CopperPotInventory.migrateLegacyInventory(root);
        migrated = root.m_128469_("Inventory").m_128437_("Items", 10);
        if ((migrated.m_128728_(4).m_128445_("Slot") & 0xFF) != 6)
            throw new AssertionError("Legacy Copper Pot inventory migrated more than once");
    }

    static org.objectweb.asm.tree.MethodNode method(ClassNode clazz, String name, String desc) {
        return clazz.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
            .findFirst().orElseThrow(() -> new AssertionError("Missing method " + name + desc));
    }

    static void assertCalls(org.objectweb.asm.tree.MethodNode method, String owner, String name, int expected) {
        int calls = 0;
        for (var node : method.instructions) {
            if (node instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name)) calls++;
        }
        if (calls != expected) throw new AssertionError("Expected " + expected + " calls to " + owner + "." + name);
    }

    static void assertHasInt(org.objectweb.asm.tree.MethodNode method, int value) {
        assertCountInt(method, value, 1);
    }

    static void assertContainsInt(org.objectweb.asm.tree.MethodNode method, int value) {
        int count = 0;
        for (var node : method.instructions) {
            Integer actual = intValue(node);
            if (actual != null && actual == value) count++;
        }
        if (count == 0) throw new AssertionError("Missing integer constant " + value +
            " in " + method.name + method.desc);
    }

    static void assertCountInt(org.objectweb.asm.tree.MethodNode method, int value, int expected) {
        int count = 0;
        for (var node : method.instructions) {
            Integer actual = intValue(node);
            if (actual != null && actual == value) count++;
        }
        if (count != expected)
            throw new AssertionError("Expected " + expected + " integer constants " + value +
                " in " + method.name + method.desc + ", got " + count);
    }

    static Integer intValue(AbstractInsnNode node) {
        int opcode = node.getOpcode();
        if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) return opcode - Opcodes.ICONST_0;
        if (node instanceof IntInsnNode value &&
                (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH)) return value.operand;
        return null;
    }

    static void analyze(ClassNode clazz, String name, String desc) throws Exception {
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
            .analyze(clazz.name, method(clazz, name, desc));
    }

    static void verifyRaidHornVolume(Path root) throws Exception {
        var allowedClasses = java.util.Set.of(
            "org.objectweb.asm.Opcodes", "org.objectweb.asm.tree.InsnNode",
            "org.objectweb.asm.tree.LdcInsnNode");
        var engine = new NashornScriptEngineFactory().getScriptEngine(
            new String[] {"--language=es6"}, Thread.currentThread().getContextClassLoader(),
            allowedClasses::contains);
        Path jarPath = root.resolve("mods/immersive_pillagers-forge-0.1.5+1.20.1.jar");
        ClassNode horde = read(jarPath, "net/conczin/immersive_pillagers/hordes/HordeSpawnUtil.class");
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/raid_horn_volume.js")));
        var method = horde.methods.stream().filter(m -> m.name.equals("soundAlarm")
                && m.desc.equals("(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V"))
                .findFirst().orElseThrow();
        int originalFloatOnes = 0;
        for (var node : method.instructions) {
            if (node.getOpcode() == Opcodes.FCONST_1) originalFloatOnes++;
        }
        engine.put("method", method);
        engine.eval("initializeCoreMod().raid_horn_volume.transformer(method)");
        int normalVolume = 0;
        int originalVolume = 0;
        int originalRange = 0;
        for (var node : method.instructions) {
            if (node.getOpcode() == Opcodes.FCONST_1) normalVolume++;
            if (node instanceof org.objectweb.asm.tree.LdcInsnNode ldc
                    && ldc.cst instanceof Double range && range.doubleValue() == 128.0)
                originalRange++;
            if (!(node instanceof org.objectweb.asm.tree.LdcInsnNode ldc)
                    || !(ldc.cst instanceof Float volume)) continue;
            if (volume.floatValue() == 1.0f) normalVolume++;
            if (volume.floatValue() == 128.0f) originalVolume++;
        }
        if (normalVolume != originalFloatOnes + 1 || originalVolume != 0 || originalRange != 1)
            throw new AssertionError("Raid horn alarm must use normal volume instead of 128x");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(horde.name, method);
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().raid_horn_volume.transformer(method)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Raid horn transformer accepted an already-patched method");
    }

    static void verifyVillagerRestock(Path root, Path minecraft, javax.script.ScriptEngine engine) throws Exception {
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/villager_restock.js")));
        ClassNode villagers = read(minecraft, "net/minecraft/world/entity/npc/Villager.class");
        engine.put("clazz", villagers);
        engine.eval("initializeCoreMod().villager_restock_limit.transformer(clazz)");
        for (String name : new String[] {"m_35521_", "m_35522_"}) {
            var method = villagers.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
            int sixes = 0;
            for (var node : method.instructions) {
                if (node instanceof org.objectweb.asm.tree.IntInsnNode value && value.operand == 6) sixes++;
            }
            if (sixes != 1) throw new AssertionError("Villager restock limit not raised in " + name);
            new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(villagers.name, method);
        }
        boolean rejected = false;
        try { engine.eval("initializeCoreMod().villager_restock_limit.transformer(clazz)"); }
        catch (javax.script.ScriptException expected) { rejected = true; }
        if (!rejected) throw new AssertionError("Restock transformer accepted already-patched methods");
    }

    static void verifyVaultLookup(Path root, javax.script.ScriptEngine engine) throws Exception {
        engine.eval(Files.readString(root.resolve("tools/pack-overhaul-compat/coremods/create_vault_controller.js")));
        verifyControllerLookup(root, engine, "create_vault_controller",
                "com/simibubi/create/content/logistics/vault/ItemVaultBlockEntity.class");
        verifyControllerLookup(root, engine, "create_tank_controller",
                "com/simibubi/create/content/fluids/tank/FluidTankBlockEntity.class");
    }

    static void verifyControllerLookup(Path root, javax.script.ScriptEngine engine, String coremod, String entry)
            throws Exception {
        var clazz = read(root.resolve("mods/create-1.20.1-6.0.8.jar"), entry);
        var transformer = "initializeCoreMod()." + coremod;
        engine.put("controllerClass", clazz.name.replace('/', '.'));
        if (!Boolean.TRUE.equals(engine.eval(transformer + ".target.class === controllerClass")))
            throw new AssertionError("Wrong coremod class for " + coremod);
        var name = engine.eval(transformer + ".target.methodName");
        var desc = engine.eval(transformer + ".target.methodDesc");
        var controller = clazz.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc))
                .findFirst().orElseThrow();
        engine.put("method", controller);
        engine.eval(transformer + ".transformer(method)");
        new org.objectweb.asm.tree.analysis.Analyzer<>(new org.objectweb.asm.tree.analysis.BasicVerifier())
                .analyze(clazz.name, controller);
        int lookups = 0;
        for (var node : controller.instructions) {
            if (!(node instanceof MethodInsnNode call)) continue;
            if (call.name.equals("m_7702_")) throw new AssertionError("Blocking controller lookup remains: " + coremod);
            if (call.owner.equals("serverfixes/overhaul/VaultController")
                    && call.name.equals("getBlockEntityIfLoaded") && call.getOpcode() == Opcodes.INVOKESTATIC
                    && call.desc.equals("(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)"
                            + "Lnet/minecraft/world/level/block/entity/BlockEntity;")) lookups++;
        }
        if (lookups != 1) throw new AssertionError("Controller lookup not redirected: " + coremod);
    }

    static ClassNode read(Path path, String entry) throws Exception {
        try (var jar = new JarFile(path.toFile())) {
            var node = new ClassNode();
            new ClassReader(jar.getInputStream(jar.getJarEntry(entry))).accept(node, 0);
            return node;
        }
    }
}
