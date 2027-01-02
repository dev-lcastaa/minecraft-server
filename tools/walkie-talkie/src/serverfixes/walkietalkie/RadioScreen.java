package serverfixes.walkietalkie;

import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** The walkie talkie's menu: a power switch and one button per dimension. */
final class RadioScreen extends Screen {
    private static final int COLUMNS = 2;
    private static final int ROWS = 6;
    private static final int WIDTH = 150;

    private final InteractionHand hand;
    private final List<String> channels;
    private String channel;
    private boolean on;
    private int page;

    static void open(InteractionHand hand) {
        Minecraft.m_91087_().m_91152_(new RadioScreen(hand));
    }

    private RadioScreen(InteractionHand hand) {
        super(Component.m_237115_("item.walkie_talkie.walkie_talkie"));
        this.hand = hand;
        Minecraft minecraft = Minecraft.m_91087_();
        ItemStack stack = minecraft.f_91074_.m_21120_(hand);
        channel = WalkieItem.channel(stack);
        on = WalkieItem.on(stack);
        // The client is told every dimension when it joins; vanilla's three lead the list.
        channels = minecraft.f_91074_.f_108617_.m_105151_().stream()
            .map(level -> level.m_135782_().toString())
            .sorted(Comparator.<String, Boolean>comparing(id -> !id.startsWith("minecraft:"))
                .thenComparing(Comparator.naturalOrder()))
            .toList();
        page = Math.max(0, channels.indexOf(channel)) / (COLUMNS * ROWS);
    }

    private int pages() {
        return Math.max(1, (channels.size() + COLUMNS * ROWS - 1) / (COLUMNS * ROWS));
    }

    @Override
    protected void m_7856_() {
        int left = f_96543_ / 2 - WIDTH - 2;
        int top = f_96544_ / 2 - 90;
        add(Component.m_237115_(on ? "walkie_talkie.on" : "walkie_talkie.off"), f_96543_ / 2 - WIDTH / 2, top,
            WIDTH, true, () -> tune(channel, !on));
        for (int i = page * COLUMNS * ROWS, cell = 0; i < channels.size() && cell < COLUMNS * ROWS; i++, cell++) {
            String id = channels.get(i);
            Component label = id.equals(channel)
                ? Component.m_237110_("walkie_talkie.selected", WalkieItem.name(id)) : WalkieItem.name(id);
            add(label, left + (cell % COLUMNS) * (WIDTH + 4), top + 28 + (cell / COLUMNS) * 22, WIDTH,
                true, () -> tune(id, on));
        }
        int bottom = top + 28 + ROWS * 22 + 6;
        add(Component.m_237113_("<"), left, bottom, 40, page > 0, () -> turn(-1));
        add(Component.m_237115_("gui.done"), f_96543_ / 2 - 50, bottom, 100, true, this::m_7379_);
        add(Component.m_237113_(">"), f_96543_ / 2 + WIDTH + 2 - 40, bottom, 40, page < pages() - 1, () -> turn(1));
    }

    private void add(Component label, int x, int y, int width, boolean active, Runnable press) {
        Button button = Button.m_253074_(label, pressed -> press.run()).m_252987_(x, y, width, 20).m_253136_();
        button.f_93623_ = active;
        m_142416_(button);
    }

    private void turn(int step) {
        page += step;
        m_232761_();
    }

    private void tune(String chosen, boolean power) {
        channel = chosen;
        on = power;
        WalkieTalkie.NETWORK.sendToServer(new Tune(hand == InteractionHand.OFF_HAND, channel, on));
        m_232761_();
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        graphics.m_280653_(f_96547_, f_96539_, f_96543_ / 2, f_96544_ / 2 - 106, 0xFFFFFF);
        super.m_88315_(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean m_7043_() {
        return false;
    }
}
