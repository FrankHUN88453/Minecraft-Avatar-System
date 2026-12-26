package dev.vrcavatars.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.vrcavatars.client.RadialMenu;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.AvatarModel.Option;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** The ring that is open while R is held. Letting go closes it, and starts the function under the pointer if nothing was clicked yet. */
public final class RadialScreen extends Screen {
    private static final int PER_PAGE = 8;

    private static final class Level {
        final String title;
        final List<RadialMenu> items;
        final Control slider;
        int page;

        Level(String title, List<RadialMenu> items, Control slider) {
            this.title = title;
            this.items = items;
            this.slider = slider;
        }
    }

    private final Deque<Level> stack = new ArrayDeque<>();
    private final String hash = VrcClient.selected();
    private AvatarModel model;
    private boolean dragging, clicked;
    private int last = -1;
    private long opened;

    public RadialScreen() {
        super(Text.c("vrcavatars.radial.title"));
    }

    @Override
    protected void init() {
        model = VrcClient.myModel();
        if (model == null) {
            onClose();
            return;
        }
        if (stack.isEmpty()) {
            opened = net.minecraft.Util.getMillis();
            Sounds.open();
        }
        if (stack.isEmpty()) {
            stack.push(new Level("", VrcClient.menu(hash, model).items, null));
            resume();
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private float value(Control c) {
        return VrcClient.values(hash).getOrDefault(c.id, c.def);
    }

    private Control control(String id) {
        for (Control c : model.controls) if (c.id.equals(id)) return c;
        return null;
    }

    private float inner() {
        return outer() * 0.36f;
    }

    private float outer() {
        return Math.min(Math.min(width, height) * 0.42f, 130);
    }

    /** Items of the current page; null stands for the "more" button. */
    private List<RadialMenu> page(Level l) {
        if (l.items.size() <= PER_PAGE) return l.items;
        int per = PER_PAGE - 1, pages = (l.items.size() + per - 1) / per;
        l.page = Math.floorMod(l.page, pages);
        List<RadialMenu> p = new ArrayList<>(l.items.subList(l.page * per, Math.min(l.items.size(), (l.page + 1) * per)));
        p.add(null);
        return p;
    }

    private int hovered(double mx, double my, int n) {
        double dx = mx - width / 2.0, dy = my - height / 2.0, d = Math.sqrt(dx * dx + dy * dy);
        if (n == 0 || d < inner() || d > outer() * 1.25f) return -1;
        double a = Math.atan2(dx, -dy) / (Math.PI * 2);
        return Math.floorMod((int) Math.floor(a * n + 0.5), n);
    }

    static void ring(Matrix4f m, float cx, float cy, float r0, float r1, float a0, float a1, int color) {
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        int steps = Math.max(2, (int) ((a1 - a0) * 12));
        for (int i = 0; i <= steps; i++) {
            float a = a0 + (a1 - a0) * i / steps, x = Mth.sin(a), y = -Mth.cos(a);
            b.vertex(m, cx + x * r1, cy + y * r1, 0).color(color).endVertex();
            b.vertex(m, cx + x * r0, cy + y * r0, 0).color(color).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (model == null || stack.isEmpty()) return;
        Level l = stack.peek();
        float cx = width / 2f, cy = height / 2f, r0 = inner(), r1 = outer();
        Matrix4f m = g.pose().last().pose();
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        if (l.slider != null) {
            float v = Mth.clamp(value(l.slider), 0, 1);
            ring(m, cx, cy, r0, r1, 0, Mth.TWO_PI, 0xb0101418);
            ring(m, cx, cy, r0 + 4, r1 - 4, 0, Math.max(0.001f, v * Mth.TWO_PI), 0xd020b8c8);
            ring(m, cx, cy, 0, r0 - 3, 0, Mth.TWO_PI, 0xc0181d23);
            RenderSystem.enableCull();
            float hx = cx + Mth.sin(v * Mth.TWO_PI) * (r0 + r1) / 2, hy = cy - Mth.cos(v * Mth.TWO_PI) * (r0 + r1) / 2;
            g.fill((int) hx - 4, (int) hy - 4, (int) hx + 4, (int) hy + 4, 0xffffffff);
            g.drawCenteredString(font, Math.round(v * 100) + "%", (int) cx, (int) cy - 4, 0xffffffff);
            g.drawCenteredString(font, l.title, (int) cx, (int) (cy - r1) - 14, 0xffffffff);
            hint(g, cy + r1);
            return;
        }
        List<RadialMenu> items = page(l);
        int n = items.size(), hot = hovered(mx, my, n);
        if (hot != last) {
            if (hot >= 0) Sounds.hover();
            last = hot;
        }
        float gap = n > 1 ? 0.018f : 0;
        for (int i = 0; i < n; i++) {
            float a0 = (i - 0.5f) / n * Mth.TWO_PI + gap, a1 = (i + 0.5f) / n * Mth.TWO_PI - gap;
            ring(m, cx, cy, r0, r1 + (i == hot ? 4 : 0), a0, a1, i == hot ? 0xe0157f8f : 0xb0101418);
            if (items.get(i) != null && on(items.get(i))) ring(m, cx, cy, r1 - 5, r1 - 1, a0, a1, 0xff2fe0c0);
        }
        ring(m, cx, cy, 0, r0 - 3, 0, Mth.TWO_PI, 0xc0181d23);
        RenderSystem.enableCull();
        int text = (int) Math.min(r1 * 0.62f, Mth.TWO_PI * (r0 + r1) / 2 / Math.max(1, n) - 6);
        for (int i = 0; i < n; i++) {
            RadialMenu e = items.get(i);
            float a = i / (float) n * Mth.TWO_PI, r = (r0 + r1) / 2;
            int x = (int) (cx + Mth.sin(a) * r), y = (int) (cy - Mth.cos(a) * r);
            String s = e == null ? Text.of("vrcavatars.radial.more") : Text.of(e.label);
            boolean pic = e != null && !e.icon.isEmpty();
            if (pic) Icons.draw(g, e.icon, model, hash, x, y - 6, 22);
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(net.minecraft.network.chat.Component.literal(s), Math.max(30, text));
            int rows = Math.min(pic ? 1 : 3, lines.size()), top = pic ? y + 7 : y - rows * 5;
            if (pic && lines.size() > 1) g.drawCenteredString(font, Text.fit(font, s, Math.max(30, text)), x, top, 0xffffffff);
            else for (int k = 0; k < rows; k++) g.drawCenteredString(font, lines.get(k), x, top + k * 10, 0xffffffff);
        }
        if (stack.size() > 1) g.drawCenteredString(font, Text.of("vrcavatars.radial.back"), (int) cx, (int) cy - 4, 0xffd0d8e0);
        else {
            // the name of the mod, the same in every language
            g.drawCenteredString(font, "Avatar", (int) cx, (int) cy - 10, 0xffd0d8e0);
            g.drawCenteredString(font, "System", (int) cx, (int) cy + 1, 0xffd0d8e0);
        }
        String title = hot >= 0 && items.get(hot) != null ? full(items.get(hot)) : l.title;
        if (!title.isEmpty()) g.drawCenteredString(font, title, (int) cx, (int) (cy - r1) - 16, 0xffffffff);
        hint(g, cy + r1);
    }

    private void hint(GuiGraphics g, float y) {
        if (stack.size() > 1) g.drawCenteredString(font, Text.of("vrcavatars.radial.hint"), width / 2, (int) y + 8, 0xff9aa6b2);
    }

    private String full(RadialMenu e) {
        String s = Text.of(e.label);
        Control c = e.type == RadialMenu.Type.CONTROL ? control(e.control) : null;
        if (c != null && c.kind != Kind.TOGGLE && c.kind != Kind.SLIDER && c.kind != Kind.ACTION) {
            Option o = dev.vrcavatars.core.anim.Look.option(c, value(c));
            s += ": " + (o.label().isEmpty() ? Text.of("vrcavatars.option.default") : Text.of(o.label()));
        } else if (c != null && c.kind == Kind.SLIDER) s += ": " + Math.round(value(c) * 100) + "%";
        return s;
    }

    private boolean on(RadialMenu e) {
        Control c = control(e.control);
        if (c == null) return false;
        if (e.type == RadialMenu.Type.SET) return Math.abs(value(c) - e.value) < 0.01f;
        return e.type == RadialMenu.Type.CONTROL && c.kind != Kind.SLIDER && c.kind != Kind.ACTION && Math.abs(value(c) - c.def) > 0.01f;
    }

    private void open(RadialMenu e) {
        switch (e.type) {
            case MENU -> {
                Sounds.enter();
                last = -1;
                stack.push(new Level(Text.of(e.label), e.items, null));
            }
            case SCREEN -> minecraft.setScreen(new AvatarScreen(null));
            case RESET -> {
                Sounds.off();
                VrcClient.reset(hash);
            }
            case SET -> {
                Control c = control(e.control);
                if (c == null) return;
                if (c.kind == Kind.ACTION) {
                    Sounds.on();
                    VrcClient.play(hash, model, c);
                } else {
                    // an entry may bring its own slider
                    Control s = e.items.isEmpty() ? null : control(e.items.get(0).control);
                    if (s != null && s.kind == Kind.SLIDER && e.value == 200) {
                        Sounds.enter();
                        stack.push(new Level(Text.of(e.label.isEmpty() ? s.label : e.label), List.of(), s));
                    } else {
                        VrcClient.choose(hash, model, c, e.value);
                        if (on(e)) Sounds.on(); else Sounds.off();
                    }
                }
            }
            case CONTROL -> {
                Control c = control(e.control);
                if (c == null) return;
                switch (c.kind) {
                    case TOGGLE -> {
                        VrcClient.set(hash, c.id, next(c, value(c)));
                        if (on(e)) Sounds.on(); else Sounds.off();
                    }
                    case ACTION -> {
                        Sounds.on();
                        VrcClient.play(hash, model, c);
                    }
                    case SLIDER -> {
                        Sounds.enter();
                        stack.push(new Level(Text.of(e.label), List.of(), c));
                    }
                    default -> {
                        Sounds.enter();
                        List<RadialMenu> o = new ArrayList<>();
                        for (Option p : c.options) o.add(RadialMenu.of(c, p));
                        stack.push(new Level(Text.of(e.label), o, null));
                    }
                }
            }
        }
    }

    /** Development helper for the self test: opens an entry by its label, else by its position. */
    public void demo(String label, int position) {
        List<RadialMenu> l = stack.peek().items;
        RadialMenu e = l.get(position);
        for (RadialMenu i : l) if (i.label.equals(label)) e = i;
        open(e);
        while (e.items.size() == 1 && e.items.get(0).type == RadialMenu.Type.MENU) open(e = e.items.get(0));
    }

    static float next(Control c, float v) {
        int at = 0;
        for (int i = 0; i < c.options.size(); i++) if (Math.abs(c.options.get(i).value() - v) < 0.01f) at = i;
        return c.options.get((at + 1) % c.options.size()).value();
    }

    private void slide(double mx, double my) {
        Level l = stack.peek();
        double a = Math.atan2(mx - width / 2.0, height / 2.0 - my) / (Math.PI * 2);
        float v = (float) (a < 0 ? a + 1 : a), old = value(l.slider);
        // the ends of the ring touch: do not jump from full to empty while dragging
        if (dragging && Math.abs(v - old) > 0.5f) v = old > 0.5f ? 1 : 0;
        if ((int) (v * 20) != (int) (old * 20)) Sounds.slide(v);
        VrcClient.set(hash, l.slider.id, v);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (model == null || stack.isEmpty()) return false;
        Level l = stack.peek();
        double d = Math.hypot(mx - width / 2.0, my - height / 2.0);
        clicked = true;
        if (button == 1 || d < inner() - 3) {
            back();
            return true;
        }
        if (l.slider != null) {
            slide(mx, my);
            dragging = true;
            return true;
        }
        List<RadialMenu> items = page(l);
        int i = hovered(mx, my, items.size());
        if (i < 0) return false;
        if (items.get(i) == null) {
            Sounds.enter();
            l.page++;
        }
        else open(items.get(i));
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!dragging || stack.isEmpty() || stack.peek().slider == null) return false;
        slide(mx, my);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (stack.isEmpty()) return false;
        Level l = stack.peek();
        if (l.slider != null) VrcClient.set(hash, l.slider.id, Mth.clamp(value(l.slider) + (float) delta * 0.02f, 0, 1));
        else l.page -= (int) Math.signum(delta);
        return true;
    }

    /** Goes back to the submenu that was open last time, as far as it still exists. */
    private void resume() {
        List<Integer> place = VrcClient.settings().places.get(VrcClient.library().id(hash));
        if (place == null || place.isEmpty()) return;
        for (int i = 0; i < place.size() - 1; i++) {
            List<RadialMenu> l = stack.peek().items;
            int at = place.get(i);
            if (at < 0 || at >= l.size() || l.get(at).type != RadialMenu.Type.MENU) return;
            stack.push(new Level(Text.of(l.get(at).label), l.get(at).items, null));
        }
        stack.peek().page = place.get(place.size() - 1);
    }

    private void remember() {
        List<Integer> place = new ArrayList<>();
        Level above = null;
        int page = 0;
        for (java.util.Iterator<Level> i = stack.descendingIterator(); i.hasNext(); ) {
            Level l = i.next();
            if (above != null) {
                int at = -1;
                for (int k = 0; k < above.items.size(); k++) if (above.items.get(k).type == RadialMenu.Type.MENU && above.items.get(k).items == l.items) at = k;
                // sliders and lists of choices are not places of their own
                if (at < 0) break;
                place.add(at);
            }
            page = l.page;
            above = l;
        }
        place.add(page);
        VrcClient.settings().places.put(VrcClient.library().id(hash), place);
    }

    private void back() {
        if (stack.size() > 1) {
            Sounds.back();
            last = -1;
            stack.pop();
        } else onClose();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            back();
            return true;
        }
        // the held key repeats
        if (VrcClient.RADIAL.matches(key, scan)) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (!VrcClient.RADIAL.matches(key, scan)) return super.keyReleased(key, scan, mods);
        if (dev.vrcavatars.client.vr.VrMode.running()) return true;
        letGo();
        return true;
    }

    private void letGo() {
        if (model != null && !stack.isEmpty() && !clicked && stack.peek().slider == null) {
            List<RadialMenu> items = page(stack.peek());
            double mx = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth(), my = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
            int i = hovered(mx, my, items.size());
            RadialMenu e = i < 0 ? null : items.get(i);
            // submenus and sliders need the ring to stay open, so letting go over them only closes it
            if (e != null && (e.type == RadialMenu.Type.SET || e.type == RadialMenu.Type.RESET || e.type == RadialMenu.Type.SCREEN || direct(control(e.control)))) open(e);
        }
        if (minecraft.screen == this) onClose();
    }

    private static boolean direct(Control c) {
        return c != null && (c.kind == Kind.TOGGLE || c.kind == Kind.ACTION);
    }

    /** The key can also be bound to a mouse button, or be let go before the ring was there. */
    @Override
    public void tick() {
        if (held && net.minecraft.Util.getMillis() - opened > 150 && !down()) letGo();
    }

    /** In VR a button press is over at once; there the ring stays until something is chosen. */
    private boolean held = !dev.vrcavatars.client.vr.VrMode.running();

    /** Title of the open level; for the self test. */
    public String where() {
        return stack.isEmpty() ? "-" : stack.peek().title;
    }

    /** Keeps the ring open without a held key; for the self test. */
    public RadialScreen pinned() {
        held = false;
        return this;
    }

    private static boolean down() {
        var k = VrcClient.RADIAL.getKey();
        long w = net.minecraft.client.Minecraft.getInstance().getWindow().getWindow();
        return switch (k.getType()) {
            case KEYSYM -> com.mojang.blaze3d.platform.InputConstants.isKeyDown(w, k.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(w, k.getValue()) == GLFW.GLFW_PRESS;
            default -> true;
        };
    }

    @Override
    public void removed() {
        Sounds.close();
        if (model != null && !stack.isEmpty()) remember();
        VrcClient.save();
    }
}
