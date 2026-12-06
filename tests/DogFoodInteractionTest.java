import doggytalents.api.feature.FoodHandler;
import doggytalents.api.inferface.AbstractDog;
import doggytalents.api.inferface.IDogFoodHandler;
import doggytalents.api.inferface.IDogItem;
import doggytalents.client.screen.DogNewInfoScreen.DogNewInfoScreen;
import doggytalents.common.entity.Dog;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import serverfixes.overhaul.DogFood;

class DogFoodInteractionTest {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    // Exercise the installed mod's interaction methods with lightweight world stubs.
    static void installRealInteractionMethods(Path jarPath, Path classes) throws Exception {
        var dogFile = classes.resolve("doggytalents/common/entity/Dog.class");
        var stub = new ClassNode();
        new ClassReader(Files.readAllBytes(dogFile)).accept(stub, 0);
        var real = new ClassNode();
        try (var jar = new JarFile(jarPath.toFile())) {
            new ClassReader(jar.getInputStream(jar.getJarEntry("doggytalents/common/entity/Dog.class"))).accept(real, 0);
        }
        for (String name : Set.of("m_6071_", "handleAlterationsAndOtherHandlers", "handleOpenDogScreen",
                                  "handleOpenDogScreenDedicated", "handleDogSitStand")) {
            var matches = real.methods.stream().filter(method -> method.name.equals(name)).toList();
            check(matches.size() == 1, "Dog interaction method changed: " + name);
            var method = matches.get(0);
            int index = -1;
            for (int i = 0; i < stub.methods.size(); i++) {
                var existing = stub.methods.get(i);
                if (existing.name.equals(name) && existing.desc.equals(method.desc)) index = i;
            }
            check(index >= 0, "Missing matching test method: " + name);
            stub.methods.set(index, method);
        }
        var writer = new ClassWriter(0);
        stub.accept(writer);
        Files.write(dogFile, writer.toByteArray());
    }

    static final class NativeFood implements IDogFoodHandler {
        int consumed;

        public boolean isFood(ItemStack stack) {
            return stack.m_41720_().m_41473_() != null;
        }

        public boolean canConsume(AbstractDog dog, ItemStack stack, Entity feeder) {
            return isFood(stack) && !dog.isDefeated();
        }

        public InteractionResult consume(AbstractDog dog, ItemStack stack, Entity feeder) {
            consumed++;
            return InteractionResult.SUCCESS;
        }
    }

    static final class DogItem extends Item implements IDogItem {
        int used;

        DogItem() {
            super(null);
        }

        public InteractionResult processInteract(AbstractDog dog, Level level, Player player, InteractionHand hand) {
            used++;
            return InteractionResult.SUCCESS;
        }
    }

    static void exerciseClicks(boolean client, NativeFood nativeFood) {
        var dog = new Dog(client);
        var player = new Player(new ItemStack(new Item(null), false), false);
        var hand = InteractionHand.MAIN_HAND;
        String side = client ? "client" : "server";

        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS && dog.sitting, side + " empty-hand sit");
        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS && !dog.sitting, side + " empty-hand stand");

        player.sneaking = true;
        int before = DogNewInfoScreen.opens;
        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS && !dog.sitting, side + " sneak interaction");
        check(DogNewInfoScreen.opens == before + (client ? 1 : 0), side + " opens menu only on client");

        player.sneaking = false;
        var special = new DogItem();
        player.stack = new ItemStack(special, false);
        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS && special.used == 1 && !dog.sitting,
              side + " dog-specific items retain their interaction");

        player.stack = new ItemStack(new Item(new FoodProperties()), false);
        int fed = nativeFood.consumed;
        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS && nativeFood.consumed == fed + 1,
              side + " native food handler remains reachable");

        dog.allowed = false;
        player.stack = new ItemStack(new Item(null), false);
        player.sneaking = true;
        before = DogNewInfoScreen.opens;
        check(dog.m_6071_(player, hand) == InteractionResult.PASS && !dog.sitting
              && DogNewInfoScreen.opens == before, side + " unauthorized access remains blocked");

        dog.allowed = true;
        player.stack = new ItemStack(Items.f_42398_, false);
        before = DogNewInfoScreen.opens;
        check(dog.m_6071_(player, hand) == InteractionResult.SUCCESS
              && DogNewInfoScreen.opens == before + (client ? 1 : 0), side + " stick shortcut remains available");
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            installRealInteractionMethods(Path.of(args[0]), Path.of(args[1]));
            return;
        }
        var handlersField = FoodHandler.class.getDeclaredField("commonHandlers");
        handlersField.setAccessible(true);
        var handlers = (List<IDogFoodHandler>) handlersField.get(null);
        var nativeFood = new NativeFood();
        handlers.add(nativeFood);
        var register = DogFood.class.getDeclaredMethod("register");
        register.setAccessible(true);
        register.invoke(null);
        check(handlers.get(0) instanceof DogFood, "custom handler should precede native food");

        exerciseClicks(true, nativeFood);
        exerciseClicks(false, nativeFood);

        var dog = new Dog(false);
        var tagged = new ItemStack(new Item(new FoodProperties()), true);
        var ordinary = new ItemStack(new Item(new FoodProperties()), false);
        var nonfood = new ItemStack(new Item(null), true);
        check(FoodHandler.getMatch(dog, tagged, null).orElseThrow() instanceof DogFood, "tagged dog food matches");
        check(FoodHandler.getMatch(dog, ordinary, null).orElseThrow() == nativeFood, "other food reaches native handler");
        check(FoodHandler.getMatch(dog, nonfood, null).isEmpty(), "non-food tag entries are not food");
        dog.defeated = true;
        check(FoodHandler.getMatch(dog, tagged, null).isEmpty(), "defeated dogs cannot eat");
        System.out.println("Dog menu, sit/stand, item and food interactions passed");
    }
}
