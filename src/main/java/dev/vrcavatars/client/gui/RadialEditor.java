package dev.vrcavatars.client.gui;

import dev.vrcavatars.client.RadialMenu;
import dev.vrcavatars.client.RadialMenu.Type;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.AvatarModel.Option;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lets the player decide what is in the radial menu: picture, text and what each entry does. */
public final class RadialEditor extends Screen {
    private enum Pick { NONE, ICON, ACTION }

    private final Screen parent;
    private final String hash;
    private final AvatarModel model;
    private RadialMenu root;
    /** Open submenus, outermost first. */
    private final List<RadialMenu> path = new ArrayList<>();
    private RadialMenu chosen;
    private Pick pick = Pick.NONE;
    private final RowList entries = new RowList(), choices = new RowList();
    private EditBox text, search;
    private final List<String> icons = new ArrayList<>();
    private int iconRow;
    private boolean bad;
    private Button up, down, remove, enter, openButton, iconButton, actionButton;

    public RadialEditor(Screen parent, String hash, AvatarModel model) {
        super(Text.c("vrcavatars.editor.title"));
        this.parent = parent;
        this.hash = hash;
        this.model = model;
        // starts from the avatar's own menu; the edited copy is saved beside the settings, the package stays as it is
        root = VrcClient.menu(hash, model).copy();
    }

    private RadialMenu here() {
        return path.isEmpty() ? root : path.get(path.size() - 1);
    }

    private void keep() {
        VrcClient.settings().menus.put(VrcClient.library().id(hash), root);
    }

    private int split() {
        return width / 2;
    }

    @Override
    protected void init() {
        int w = split() - 12;
        entries.place(6, 40, w, height - 92);
        int q = (w - 6) / 4;
        addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.add"), b -> {
            RadialMenu n = new RadialMenu(Text.of("vrcavatars.editor.new"), "item:minecraft:paper", Type.MENU);
            here().items.add(chosen == null ? here().items.size() : here().items.indexOf(chosen) + 1, n);
            keep();
            choose(n);
        }).bounds(6, height - 48, q, 20).build());
        remove = addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.remove"), b -> {
            here().items.remove(chosen);
            keep();
            choose(null);
        }).bounds(8 + q, height - 48, q, 20).build());
        up = addRenderableWidget(Button.builder(Component.literal("▲"), b -> move(-1)).bounds(10 + q * 2, height - 48, q, 20).build());
        down = addRenderableWidget(Button.builder(Component.literal("▼"), b -> move(1)).bounds(12 + q * 3, height - 48, q, 20).build());
        addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.restore"), b -> {
            VrcClient.settings().menus.remove(VrcClient.library().id(hash));
            root = RadialMenu.standard(model);
            path.clear();
            choose(null);
        }).bounds(6, height - 26, w / 2 - 1, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(7 + w / 2, height - 26, w / 2 - 1, 20).build());

        int x = split() + 6, rw = width - x - 6;
        text = addRenderableWidget(new EditBox(font, x, 40, rw, 18, Text.c("vrcavatars.editor.text")));
        text.setMaxLength(60);
        text.setResponder(s -> {
            if (chosen != null && !s.equals(Text.of(chosen.label))) {
                chosen.label = s;
                keep();
                list();
            }
        });
        int half = (rw - 30) / 2;
        openButton = addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.open"), b -> openPicture()).bounds(x + 28, 74, half, 20).build());
        iconButton = addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.gallery"), b -> pick(pick == Pick.ICON ? Pick.NONE : Pick.ICON)).bounds(x + 30 + half, 74, rw - 30 - half, 20).build());
        actionButton = addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.action"), b -> pick(pick == Pick.ACTION ? Pick.NONE : Pick.ACTION)).bounds(x, 98, rw / 2 - 1, 20).build());
        enter = addRenderableWidget(Button.builder(Text.c("vrcavatars.editor.enter"), b -> enter(chosen)).bounds(x + rw / 2 + 1, 98, rw - rw / 2 - 1, 20).build());
        search = addRenderableWidget(new EditBox(font, x, 122, rw, 16, Text.c("vrcavatars.editor.search")));
        search.setHint(Text.c("vrcavatars.editor.search"));
        search.setResponder(s -> refill());
        choices.place(x, 142, rw, height - 148);
        choose(chosen);
    }

    private void openPicture() {
        RadialMenu m = chosen;
        if (m == null) return;
        bad = false;
        PictureFile.choose(Text.of("vrcavatars.editor.open"), name -> {
            bad = name == null;
            if (name == null) return;
            m.icon = "file:" + name;
            keep();
            VrcClient.save();
            refill();
        });
    }

    /** Development helper for the self test. */
    public void demo(int step) {
        choose(here().items.get(0));
        pick(step == 0 ? Pick.NONE : step == 1 ? Pick.ICON : Pick.ACTION);
    }

    private void enter(RadialMenu m) {
        if (m == null || m.type != Type.MENU) return;
        path.add(m);
        choose(null);
    }

    private void move(int d) {
        List<RadialMenu> l = here().items;
        int i = l.indexOf(chosen), j = i + d;
        if (i < 0 || j < 0 || j >= l.size()) return;
        l.remove(i);
        l.add(j, chosen);
        keep();
        list();
    }

    private void choose(RadialMenu m) {
        chosen = m;
        bad = false;
        text.setValue(m == null ? "" : Text.of(m.label));
        text.setEditable(m != null);
        pick(m == null ? Pick.NONE : pick);
        list();
    }

    private void pick(Pick p) {
        pick = p;
        choices.scroll = 0;
        iconRow = 0;
        boolean has = chosen != null;
        for (Button b : new Button[]{up, down, remove}) b.active = has;
        for (Button b : new Button[]{openButton, iconButton, actionButton}) b.visible = has;
        text.visible = has;
        enter.visible = has && chosen.type == Type.MENU;
        search.visible = p != Pick.NONE;
        refill();
    }

    private void list() {
        entries.rows.clear();
        if (!path.isEmpty()) entries.rows.add(RowList.button(() -> "◀ " + Text.of("vrcavatars.radial.back"), () -> false, b -> {
            RadialMenu m = path.remove(path.size() - 1);
            choose(m);
        }));
        for (RadialMenu m : here().items) entries.rows.add(new RowList.Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                if (m == chosen) g.fill(x, y, x + w, y + RowList.H, 0x80157f8f);
                if (!m.icon.isEmpty()) Icons.draw(g, m.icon, model, hash, x + 11, y + 10, 16);
                int half = (w - 24) * 3 / 5;
                g.drawString(f, Text.fit(f, Text.of(m.label), half - 4), x + 24, y + 6, 0xffffffff);
                g.drawString(f, Text.fit(f, describe(m), w - 28 - half), x + 24 + half, y + 6, 0xff8f9ba8);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                long now = Util.getMillis();
                if (m == chosen && m.type == Type.MENU && now - lastClick < 300) enter(m);
                else choose(m);
                lastClick = now;
                return true;
            }
        });
    }

    private long lastClick;

    private Control control(String id) {
        for (Control c : model.controls) if (c.id.equals(id)) return c;
        return null;
    }

    private String describe(RadialMenu m) {
        switch (m.type) {
            case MENU: return Text.of("vrcavatars.editor.type.menu") + " (" + m.items.size() + ")";
            case SCREEN: return Text.of("vrcavatars.menu.title");
            case RESET: return Text.of("vrcavatars.menu.reset");
            default:
                Control c = control(m.control);
                if (c == null) return "?";
                String s = Text.of(RadialMenu.label(c));
                return m.type == Type.SET ? s + " = " + option(dev.vrcavatars.core.anim.Look.option(c, m.value)) : s;
        }
    }

    private static String option(Option o) {
        return Text.of(o.label().isEmpty() ? "vrcavatars.option.default" : o.label());
    }

    private void action(String label, Type t, String control, float value) {
        if (!label.toLowerCase(Locale.ROOT).contains(search.getValue().toLowerCase(Locale.ROOT))) return;
        choices.rows.add(RowList.button(() -> label, () -> chosen != null && chosen.type == t && chosen.control.equals(control) && (t != Type.SET || Math.abs(chosen.value - value) < 0.01f), b -> {
            chosen.type = t;
            chosen.control = control;
            chosen.value = value;
            keep();
            enter.visible = t == Type.MENU;
            list();
        }));
    }

    private void refill() {
        choices.rows.clear();
        icons.clear();
        if (chosen == null || pick == Pick.NONE) return;
        if (pick == Pick.ACTION) {
            action(Text.of("vrcavatars.editor.type.menu"), Type.MENU, "", 0);
            action(Text.of("vrcavatars.menu.title"), Type.SCREEN, "", 0);
            action(Text.of("vrcavatars.menu.reset"), Type.RESET, "", 0);
            for (Control c : model.controls) {
                String s = Text.of(RadialMenu.label(c));
                action(s, Type.CONTROL, c.id, 0);
                if (c.kind != Kind.SLIDER && c.kind != Kind.ACTION && c.options.size() > 2) for (Option o : c.options) action("   " + s + " = " + option(o), Type.SET, c.id, o.value());
            }
            return;
        }
        String q = search.getValue().toLowerCase(Locale.ROOT);
        icons.add("");
        if (q.isEmpty()) for (int i = 0; i < model.icons.size(); i++) icons.add("avatar:" + i);
        for (String f : Icons.files()) if (f.toLowerCase(Locale.ROOT).contains(q)) icons.add("file:" + f);
        BuiltInRegistries.ITEM.forEach(i -> {
            var id = BuiltInRegistries.ITEM.getKey(i);
            if (i != net.minecraft.world.item.Items.AIR && (id.getPath().contains(q) || i.getDescription().getString().toLowerCase(Locale.ROOT).contains(q))) icons.add("item:" + id);
        });
    }

    private int columns() {
        return Math.max(1, choices.w / 22);
    }

    private int iconAt(double mx, double my) {
        if (pick != Pick.ICON || mx < choices.x || mx >= choices.x + columns() * 22 || my < choices.y || my >= choices.y + choices.h) return -1;
        int i = (iconRow + (int) (my - choices.y) / 22) * columns() + (int) (mx - choices.x) / 22;
        return i < icons.size() ? i : -1;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 8, 0xffffffff);
        StringBuilder p = new StringBuilder(Text.of("vrcavatars.editor.root"));
        for (RadialMenu m : path) p.append(" › ").append(Text.of(m.label));
        g.drawString(font, Text.fit(font, p.toString(), split() - 14), 8, 28, 0xffb0bac4);
        entries.draw(g, font, mx, my);
        int x = split() + 6;
        if (chosen == null) {
            int y = 60;
            for (var l : font.split(Text.c("vrcavatars.editor.hint"), width - x - 10)) {
                g.drawString(font, l, x, y, 0xffb0bac4);
                y += 11;
            }
        } else {
            g.drawString(font, Text.of("vrcavatars.editor.text"), x, 28, 0xffb0bac4);
            g.drawString(font, Text.fit(font, describe(chosen), width - x - 8), x, 62, 0xff20d8e8);
            g.fill(x, 74, x + 22, 94, 0x90101418);
            if (!chosen.icon.isEmpty()) Icons.draw(g, chosen.icon, model, hash, x + 11, 84, 18);
            if (bad) g.drawString(font, Text.of("vrcavatars.editor.badpicture"), x, 124, 0xffff7070);
            if (pick == Pick.ACTION) choices.draw(g, font, mx, my);
            else if (pick == Pick.ICON) {
                g.fill(choices.x, choices.y, choices.x + choices.w, choices.y + choices.h, 0x90101418);
                int c = columns(), hot = iconAt(mx, my);
                g.enableScissor(choices.x, choices.y, choices.x + choices.w, choices.y + choices.h);
                for (int i = iconRow * c; i < icons.size(); i++) {
                    int ix = choices.x + i % c * 22, iy = choices.y + (i / c - iconRow) * 22;
                    if (iy > choices.y + choices.h) break;
                    if (i == hot || icons.get(i).equals(chosen.icon)) g.fill(ix, iy, ix + 21, iy + 21, 0x80157f8f);
                    if (icons.get(i).isEmpty()) g.drawCenteredString(font, "–", ix + 11, iy + 7, 0xffb0bac4);
                    else Icons.draw(g, icons.get(i), model, hash, ix + 11, iy + 11, 16);
                }
                g.disableScissor();
                if (icons.size() <= 1) g.drawCenteredString(font, Text.of("vrcavatars.editor.nothing"), choices.x + choices.w / 2, choices.y + 30, 0xffb0bac4);
            }
        }
        super.render(g, mx, my, pt);
        int hot = iconAt(mx, my);
        if (hot > 0) g.renderTooltip(font, Component.literal(icons.get(hot).substring(icons.get(hot).indexOf(':') + 1)), mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button) || entries.click(mx, my, button)) return true;
        int i = iconAt(mx, my);
        if (i >= 0 && chosen != null) {
            chosen.icon = icons.get(i);
            keep();
            return true;
        }
        return pick == Pick.ACTION && choices.click(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int b, double dx, double dy) {
        return entries.drag(mx, my) || choices.drag(mx, my) || super.mouseDragged(mx, my, b, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int b) {
        entries.release();
        choices.release();
        return super.mouseReleased(mx, my, b);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double d) {
        if (entries.wheel(mx, my, d)) return true;
        if (pick == Pick.ICON) {
            iconRow = Mth.clamp(iconRow - (int) Math.signum(d) * 2, 0, Math.max(0, (icons.size() - 1) / columns() - choices.h / 22 + 1));
            return true;
        }
        return choices.wheel(mx, my, d);
    }

    @Override
    public void onClose() {
        VrcClient.save();
        minecraft.setScreen(parent);
    }
}
