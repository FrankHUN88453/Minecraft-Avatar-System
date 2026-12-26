package dev.vrcavatars.client.gui;

import dev.vrcavatars.client.ClientSettings;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.vr.VrMode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;

/** Everything about playing in virtual reality; only offered when Vivecraft is installed. */
public final class VrScreen extends Screen {
    private final Screen parent;
    private final RowList list = new RowList();

    public VrScreen(Screen parent) {
        super(Text.c("vrcavatars.vr.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = Math.min(320, width - 20);
        list.place((width - w) / 2, 28, w, height - 64);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 75, height - 28, 150, 20).build());
        fill();
    }

    private void lines(String s) {
        for (var l : font.getSplitter().splitLines(s, list.w - 14, net.minecraft.network.chat.Style.EMPTY)) list.rows.add(RowList.caption(l.getString()));
    }

    private void fill() {
        list.rows.clear();
        ClientSettings s = VrcClient.settings();
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.on"), VrMode::enabled, () -> {
            if (VrMode.switchable()) VrMode.enable(!VrMode.enabled());
        }));
        list.rows.add((g, f, x, y, w, hover) -> g.drawString(f, Text.fit(f, state(), w - 8), x + 4, y + 6, VrMode.running() ? 0xff40c060 : 0xffa0a8b0));
        // SteamVR refuses folders with accents
        if (!minecraft.gameDirectory.getAbsolutePath().chars().allMatch(c -> c < 128)) lines("\u26a0 " + Text.of("vrcavatars.vr.path"));
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.sitting"), () -> s.vrSitting, () -> {
            VrMode.sit(!s.vrSitting);
            fill();
        }));
        lines(Text.of("vrcavatars.vr.sitting.about"));
        if (s.vrSitting) list.rows.add(RowList.button(() -> "\u21bb " + Text.of("vrcavatars.vr.recentre"), () -> false, b -> VrMode.sit(true)));
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.controllers"), () -> s.vrControllers, () -> s.vrControllers = !s.vrControllers));
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.trigger"), () -> s.vrTrigger, () -> s.vrTrigger = !s.vrTrigger));
        list.rows.add(heightRow(Text.of("vrcavatars.vr.height") + ": "));
        list.rows.add(RowList.button(() -> (VrMode.height() == VrMode.ownHeight() ? "\u2714 " : "\u21bb ") + net.minecraft.client.resources.language.I18n.get("vrcavatars.vr.own", VrMode.ownHeight()), () -> false, b -> VrMode.height(VrMode.ownHeight())));
        list.rows.add(RowList.slider(Text.of("vrcavatars.vr.items"), 0.2f, 1, () -> s.vrItemSize, v -> s.vrItemSize = (float) v));
        list.rows.add(RowList.title(Text.of("vrcavatars.vr.arm")));
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.hotbar"), () -> s.vrHotbar, () -> s.vrHotbar = !s.vrHotbar));
        list.rows.add(RowList.slider(Text.of("vrcavatars.vr.size"), 0.6f, 1.6f, () -> s.vrHotbarSize, v -> s.vrHotbarSize = (float) v));
        lines(Text.of("vrcavatars.vr.grips"));
        list.rows.add(RowList.title(Text.of("vrcavatars.setting.avatar")));
        list.rows.add(RowList.toggle(Text.of("vrcavatars.vr.body"), () -> s.vrBody, () -> s.vrBody = !s.vrBody));
        list.rows.add((g, f, x, y, w, hover) -> g.drawString(f, Text.fit(f, Text.of("vrcavatars.vr.fingers") + ": " + Text.of(VrMode.hasFingers() ? "vrcavatars.vr.found" : "vrcavatars.vr.none"), w - 8), x + 4, y + 6, 0xffffffff));
        list.rows.add(RowList.button(() -> Text.of("vrcavatars.vr.more"), () -> false, b -> minecraft.setScreen(VrMode.screen(this))));
    }

    private static String state() {
        if (!VrMode.switchable()) return Text.of("vrcavatars.vr.locked");
        return Text.of(VrMode.running() ? "vrcavatars.vr.running" : VrMode.enabled() ? "vrcavatars.vr.waiting" : "vrcavatars.vr.off");
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        list.draw(g, font, mx, my);
        g.drawCenteredString(font, title, width / 2, 12, 0xffffffff);
        super.render(g, mx, my, pt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        return super.mouseClicked(mx, my, b) || list.click(mx, my, b);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int b, double dx, double dy) {
        return list.drag(mx, my) || super.mouseDragged(mx, my, b, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int b) {
        list.release();
        return super.mouseReleased(mx, my, b);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double d) {
        return list.wheel(mx, my, d);
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null && parent.isPauseScreen();
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        VrcClient.save();
    }

    static RowList.Row heightRow(String label) {
        return RowList.slider(() -> label + VrMode.height() + " cm", 150, 220, VrMode::height, v -> VrMode.height((int) Math.round(v)));
    }
}
