package dev.vrcavatars.client.gui;

import dev.vrcavatars.client.AvatarLibrary;
import dev.vrcavatars.client.ClientSettings;
import dev.vrcavatars.client.RadialMenu;
import dev.vrcavatars.client.VrcClient;
import dev.vrcavatars.client.render.PlayerAvatar;
import dev.vrcavatars.client.vr.VrMode;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.BodyHeight;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Kind;
import dev.vrcavatars.core.model.AvatarModel.Option;
import dev.vrcavatars.client.voice.Voice;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Choosing and adjusting avatars, with a live preview. */
public final class AvatarScreen extends Screen {
    private enum Tab { SETTINGS, CLOTHES, ACCESSORIES, BODY, COLORS, ANIMATIONS, SHAPES, PARTS }

    private final Screen parent;
    private final RowList left = new RowList(), right = new RowList();
    private Tab tab = Tab.SETTINGS;
    private String hash;
    private CompletableFuture<AvatarModel> loading;
    private PlayerAvatar preview;
    private AvatarLibrary.Source waiting;
    private float yaw = 0.35f, tilt, zoom = 1, panY;
    private int view0, view1;
    private boolean turning;
    private Button wear, edit, reset;
    private int listed = -1;
    private long cache;

    public AvatarScreen(Screen parent) {
        super(Text.c("vrcavatars.menu.title"));
        this.parent = parent;
        hash = VrcClient.selected();
    }

    @Override
    public boolean isPauseScreen() {
        return parent != null;
    }

    @Override
    protected void init() {
        int side = Mth.clamp(width / 4, 100, 170), rw = Mth.clamp(width / 3, 130, 230);
        left.place(6, 24, side, height - 76);
        right.place(width - rw - 6, 44, rw, height - 72);
        view0 = side + 10;
        view1 = width - rw - 10;
        addRenderableWidget(Button.builder(Text.c("vrcavatars.menu.folder"), b -> Util.getPlatform().openFile(VrcClient.library().folder.toFile())).bounds(6, height - 48, side, 20).build());
        addRenderableWidget(Button.builder(Text.c("vrcavatars.menu.refresh"), b -> {
            VrcClient.library().refresh();
            Icons.clear();
            listed = -1;
        }).bounds(6, height - 26, side, 20).build());
        addRenderableWidget(Button.builder(net.minecraft.network.chat.Component.literal("<"), b -> tab(-1)).bounds(width - rw - 6, 22, 20, 20).build());
        addRenderableWidget(Button.builder(net.minecraft.network.chat.Component.literal(">"), b -> tab(1)).bounds(width - 26, 22, 20, 20).build());
        int mid = (view0 + view1) / 2, bw = Math.min(100, (view1 - view0) / 2 - 2);
        wear = addRenderableWidget(Button.builder(Text.c("vrcavatars.menu.wear"), b -> {
            VrcClient.select(VrcClient.selected().equals(hash) ? "" : hash);
        }).bounds(mid - bw - 1, height - 26, bw, 20).build());
        edit = addRenderableWidget(Button.builder(Text.c("vrcavatars.menu.radial"), b -> minecraft.setScreen(new RadialEditor(this, hash, preview.instance.model))).bounds(mid + 1, height - 26, bw, 20).build());
        reset = addRenderableWidget(Button.builder(Text.c("vrcavatars.menu.reset"), b -> {
            VrcClient.reset(hash);
            apply();
        }).bounds(width - rw - 6, height - 26, rw, 20).build());
        listed = -1;
        fill();
    }

    /** Development helper for the self test. */
    public void demoSettings(int scroll) {
        tab = Tab.SETTINGS;
        right.scroll = scroll;
        fill();
    }

    private void tab(int d) {
        tab = Tab.values()[Math.floorMod(tab.ordinal() + d, Tab.values().length)];
        right.scroll = 0;
        fill();
    }

    private Map<String, Float> values() {
        return VrcClient.values(hash);
    }

    private void set(String key, float v) {
        VrcClient.set(hash, key, v);
        apply();
    }

    private void apply() {
        if (preview != null) preview.setValues(values());
    }

    private void choose(String h) {
        if (h.equals(hash) && preview != null) return;
        close();
        hash = h;
        fill();
    }

    private void close() {
        if (preview != null) preview.close();
        preview = null;
        loading = null;
    }

    private void list() {
        List<AvatarLibrary.Source> all = VrcClient.library().sources();
        int state = all.hashCode();
        for (AvatarLibrary.Source s : all) state = state * 31 + (s.avatars == null ? 0 : s.avatars.hashCode());
        if (state == listed) return;
        listed = state;
        left.rows.clear();
        for (AvatarLibrary.Source s : all) {
            List<AvatarLibrary.Known> k = s.avatars;
            if (k == null) left.rows.add(new SourceRow(s));
            else for (AvatarLibrary.Known a : k)
                left.rows.add(RowList.button(() -> (a.hash().equals(VrcClient.selected()) ? "✔ " : "") + (k.size() == 1 ? s.title() : a.name()), () -> a.hash().equals(hash), b -> choose(a.hash())));
        }
    }

    /** A package that has not been read yet, is being read, or failed. */
    private final class SourceRow implements RowList.Row {
        private final AvatarLibrary.Source s;

        SourceRow(AvatarLibrary.Source s) {
            this.s = s;
        }

        @Override
        public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
            if (s.busy) g.fill(x, y + RowList.H - 3, x + (int) (w * s.progress), y + RowList.H - 1, 0xff20d8e8);
            g.drawString(f, Text.fit(f, s.title(), w - 8), x + 4, y + 6, s.error != null ? 0xffff7070 : s == waiting ? 0xffffffff : 0xffb0bac4);
        }

        @Override
        public boolean click(double rx, int w, int button) {
            waiting = s;
            close();
            hash = "";
            fill();
            VrcClient.library().convert(s);
            return true;
        }
    }

    private void fill() {
        right.rows.clear();
        if (tab == Tab.SETTINGS) {
            settings();
            return;
        }
        if (preview == null) return;
        AvatarModel m = preview.instance.model;
        if (tab == Tab.PARTS) {
            for (int i = 0; i < m.parts.size(); i++) {
                int k = i;
                String n = m.parts.get(i).name;
                right.rows.add(RowList.toggle(n, () -> preview != null && preview.instance.look().visible(m, k), () -> set("part:" + n, preview.instance.look().visible(m, k) ? 0 : 1)));
            }
        } else if (tab == Tab.SHAPES) {
            for (AvatarModel.Part p : m.parts) {
                if (p.shapes.isEmpty()) continue;
                right.rows.add(RowList.title(p.name));
                for (AvatarModel.Shape s : p.shapes) {
                    String key = "shape:" + p.name + ":" + s.name;
                    right.rows.add(RowList.slider(s.name, 0, 1, () -> values().getOrDefault(key, s.weight), v -> set(key, (float) v)));
                }
            }
        } else for (Control c : m.controls) if (c.category.name().equals(tab.name())) right.rows.add(row(m, c));
    }

    private RowList.Row row(AvatarModel m, Control c) {
        String s = Text.of(RadialMenu.label(c));
        java.util.function.DoubleSupplier now = () -> values().getOrDefault(c.id, c.def);
        return switch (c.kind) {
            case TOGGLE -> RowList.toggle(s, () -> Math.abs(now.getAsDouble() - c.options.get(0).value()) > 0.01, () -> set(c.id, RadialScreen.next(c, (float) now.getAsDouble())));
            case SLIDER -> RowList.slider(s, 0, 1, now, v -> set(c.id, (float) v));
            case ACTION -> RowList.button(() -> "▶ " + s, () -> false, b -> {
                VrcClient.play(hash, m, c);
                apply();
            });
            default -> RowList.choice(s, () -> {
                Option o = dev.vrcavatars.core.anim.Look.option(c, (float) now.getAsDouble());
                return Text.of(o.label().isEmpty() ? "vrcavatars.option.default" : o.label());
            }, d -> {
                int at = c.options.indexOf(dev.vrcavatars.core.anim.Look.option(c, (float) now.getAsDouble()));
                set(c.id, c.options.get(Math.floorMod(at + d, c.options.size())).value());
            });
        };
    }

    /** Playing on a screen and in VR are two modes with settings of their own; only those of the present one are listed. */
    private void modes(ClientSettings s) {
        boolean vr = VrMode.enabled();
        if (VrMode.present()) {
            right.rows.add(RowList.choice(Text.of("vrcavatars.mode"), () -> VrMode.enabled() ? "VR" : "Desktop", d -> {
                if (!VrMode.switchable()) return;
                VrMode.enable(!VrMode.enabled());
                fill();
            }));
            if (!VrMode.switchable()) right.rows.add(RowList.caption(Text.of("vrcavatars.vr.locked")));
            else if (vr) right.rows.add((g, f, x, y, w, hover) -> g.drawString(f, Text.fit(f, Text.of(VrMode.running() ? "vrcavatars.vr.running" : "vrcavatars.vr.waiting"), w - 8), x + 4, y + 6, VrMode.running() ? 0xff40c060 : 0xffa0a8b0));
            right.rows.add(RowList.title(Text.of(vr ? "vrcavatars.vr.title" : "vrcavatars.mode.desktop")));
        }
        if (!hash.isEmpty()) {
            String id = VrcClient.library().id(hash);
            java.util.function.IntSupplier now = () -> vr ? VrMode.height(id, model()) : BodyHeight.of(values(), model());
            java.util.function.IntConsumer to = cm -> {
                if (vr) VrMode.height(id, model(), cm);
                else if (cm == BodyHeight.own(model())) {
                    VrcClient.unset(hash, BodyHeight.KEY);
                    apply();
                } else set(BodyHeight.KEY, cm);
            };
            // the panel is narrow in VR
            right.rows.add(RowList.slider(() -> (vr ? "" : Text.of("vrcavatars.setting.size") + ": ") + now.getAsInt() + " cm", vr ? 150 : BodyHeight.LEAST, vr ? 220 : BodyHeight.MOST, now::getAsInt, v -> to.accept((int) Math.round(v))));
            right.rows.add(RowList.button(() -> (now.getAsInt() == BodyHeight.own(model()) ? "\u2714 " : "\u21bb ") + I18n.get("vrcavatars.vr.own", BodyHeight.own(model())), () -> false, b -> to.accept(BodyHeight.own(model()))));
        }
        if (vr) right.rows.add(RowList.button(() -> "\u25b6 " + Text.of("vrcavatars.vr.open"), () -> false, b -> minecraft.setScreen(new VrScreen(this))));
        else right.rows.add(RowList.toggle(Text.of("vrcavatars.setting.arms"), () -> s.firstPersonArms, () -> s.firstPersonArms = !s.firstPersonArms));
    }

    private AvatarModel model() {
        return preview == null ? null : preview.instance.model;
    }

    private void settings() {
        ClientSettings s = VrcClient.settings();
        modes(s);
        right.rows.add(RowList.title(Text.of("vrcavatars.setting.avatar")));
        if (!hash.isEmpty()) {
            right.rows.add(RowList.toggle(Text.of("vrcavatars.setting.armor"), () -> values().getOrDefault(PlayerAvatar.ARMOR, 0f) > 0.5f, () -> set(PlayerAvatar.ARMOR, values().getOrDefault(PlayerAvatar.ARMOR, 0f) > 0.5f ? 0 : 1)));
        }
        right.rows.add(RowList.slider(Text.of("vrcavatars.setting.light"), 0, 15, () -> s.avatarLight, v -> s.avatarLight = (float) v));
        right.rows.add(RowList.slider(Text.of("vrcavatars.setting.physics"), 0, 2, () -> s.physics, v -> s.physics = (float) v));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.setting.others"), () -> s.showOthers, () -> s.showOthers = !s.showOthers));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.setting.share"), () -> s.share, () -> {
            if (s.share) {
                s.share = false;
                VrcClient.onAvatar.run();
            } else minecraft.setScreen(new ConfirmScreen(yes -> {
                s.share = yes;
                VrcClient.save();
                VrcClient.onAvatar.run();
                minecraft.setScreen(this);
            }, Text.c("vrcavatars.share.title"), Text.c("vrcavatars.share.text")));
        }));
        cache = dev.vrcavatars.net.ClientAvatars.cacheSize();
        right.rows.add(RowList.button(() -> net.minecraft.client.resources.language.I18n.get("vrcavatars.setting.clear", dev.vrcavatars.client.render.DownloadBar.size(cache)), () -> false, b -> {
            dev.vrcavatars.net.ClientAvatars.clearCache();
            cache = dev.vrcavatars.net.ClientAvatars.cacheSize();
        }));
        voice(s);
        right.rows.add(RowList.title(Text.of("vrcavatars.mirror.title")));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.mirror.particles"), () -> s.mirrorParticles, () -> s.mirrorParticles = !s.mirrorParticles));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.mirror.nested"), () -> s.mirrorInMirror, () -> {
            s.mirrorInMirror = !s.mirrorInMirror;
            fill();
        }));
        if (s.mirrorInMirror) right.rows.add(RowList.toggle(Text.of("vrcavatars.mirror.endless"), () -> s.mirrorEndless, () -> s.mirrorEndless = !s.mirrorEndless));
        right.rows.add(RowList.choice(Text.of("vrcavatars.mirror.distance"), () -> I18n.get("vrcavatars.mirror.blocks", s.mirrorDistance), d -> s.mirrorDistance = Mth.clamp(s.mirrorDistance + 8 * d, 8, 64)));
        List<AbstractClientPlayer> near = new ArrayList<>(minecraft.level == null ? List.of() : minecraft.level.players());
        near.removeIf(p -> p == minecraft.player);
        if (!near.isEmpty()) right.rows.add(RowList.title(Text.of("vrcavatars.setting.players")));
        for (AbstractClientPlayer p : near) {
            String id = p.getUUID().toString();
            right.rows.add(RowList.toggle(p.getGameProfile().getName(), () -> !s.hidden.contains(id), () -> {
                if (!s.hidden.remove(id)) s.hidden.add(id);
            }));
            if (s.voice) right.rows.add(RowList.slider(Text.of("vrcavatars.voice.player"), 0, 2, () -> s.voiceVolumes.getOrDefault(id, 1f), v -> s.voiceVolumes.put(id, (float) v)));
        }
    }

    private void voice(ClientSettings s) {
        right.rows.add(RowList.title(Text.of("vrcavatars.voice.title")));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.voice.on"), () -> s.voice, () -> {
            s.voice = !s.voice;
            fill();
        }));
        if (!s.voice) return;
        List<String> all = new ArrayList<>(Voice.microphones());
        all.add(0, "");
        right.rows.add(RowList.caption(Text.of("vrcavatars.voice.microphone")));
        right.rows.add(RowList.wide(() -> s.microphone.isEmpty() ? Text.of("vrcavatars.voice.default") : s.microphone.replaceFirst("^OpenAL Soft on ", ""),
                d -> s.microphone = all.get(Math.floorMod(Math.max(0, all.indexOf(s.microphone)) + d, all.size()))));
        right.rows.add(RowList.meter(Text.of("vrcavatars.voice.level"), Voice::level, () -> s.micThreshold));
        right.rows.add(RowList.toggle(Text.of("vrcavatars.voice.test"), Voice::testing, () -> Voice.test(!Voice.testing())));
        right.rows.add(RowList.slider(Text.of("vrcavatars.voice.threshold"), -70, 0, () -> s.micThreshold, v -> s.micThreshold = (float) v));
        right.rows.add(RowList.toggle(I18n.get("vrcavatars.voice.muted", Voice.MUTE.getTranslatedKeyMessage().getString()), () -> s.micMuted, () -> Voice.mute(!s.micMuted)));
        right.rows.add(RowList.slider(Text.of("vrcavatars.voice.gain"), 0, 4, () -> s.micGain, v -> s.micGain = (float) v));
        right.rows.add(RowList.slider(Text.of("vrcavatars.voice.volume"), 0, 2, () -> s.voiceVolume, v -> s.voiceVolume = (float) v));
    }

    @Override
    public void tick() {
        if (waiting != null && waiting.avatars != null) {
            AvatarLibrary.Source w = waiting;
            waiting = null;
            if (!w.avatars.isEmpty()) choose(w.avatars.get(0).hash());
        }
        if (preview == null && !hash.isEmpty() && VrcClient.library().has(hash)) {
            if (loading == null) loading = VrcClient.library().load(hash);
            if (loading.isDone() && !loading.isCompletedExceptionally()) {
                preview = new PlayerAvatar(loading.join());
                apply();
                fill();
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        list();
        Voice.menuOpen();
        boolean on = !hash.isEmpty() && preview != null;
        wear.active = on;
        edit.active = on;
        reset.active = on;
        wear.setMessage(Text.c(on && VrcClient.selected().equals(hash) ? "vrcavatars.menu.takeoff" : "vrcavatars.menu.wear"));
        g.fill(view0, 24, view1, height - 30, 0x60101418);
        if (preview != null) {
            g.flush();
            g.enableScissor(view0, 24, view1, height - 30);
            float s = (height - 90) / Math.max(2.3f, preview.scale() * preview.instance.model.height * 1.05f) * zoom;
            Matrix4f m = new Matrix4f(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).invert().mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix());
            m.translate((view0 + view1) / 2f, height - 42 + panY + (zoom - 1) * (height - 90) * 0.55f, 200).scale(s, -s, s).rotateX(tilt).rotateY(yaw);
            float cx = (view0 + view1) / 2f, look = turning ? 0 : Mth.clamp((mx - cx) / 160f, -0.8f, 0.8f);
            preview.preview(m, Mth.clamp(look - Mth.clamp(yaw, -0.6f, 0.6f), -0.9f, 0.9f), Mth.clamp((my - height * 0.3f) / 260f, -0.4f, 0.5f));
            g.disableScissor();
            com.mojang.blaze3d.systems.RenderSystem.clear(256, false);
            if (!preview.instance.ready()) g.drawCenteredString(font, Text.of("vrcavatars.menu.loading"), (view0 + view1) / 2, 30, 0xffffffff);
        } else message(g);
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        left.draw(g, font, mx, my);
        right.draw(g, font, mx, my);
        g.drawCenteredString(font, title, (view0 + view1) / 2, 9, 0xffffffff);
        g.drawString(font, Text.of("vrcavatars.menu.avatars"), 8, 11, 0xffffffff);
        g.drawCenteredString(font, Text.of("vrcavatars.category." + tab.name().toLowerCase(Locale.ROOT)), right.x + right.w / 2, 28, 0xffffffff);
        super.render(g, mx, my, pt);
        g.pose().popPose();
    }

    private void message(GuiGraphics g) {
        String s;
        AvatarLibrary.Source w = waiting;
        if (w != null && w.error != null) s = Text.of(w.error);
        else if (w != null) s = Text.of(w.step) + " " + Math.round(w.progress * 100) + "%";
        else if (loading != null) s = Text.of(loading.isCompletedExceptionally() ? "vrcavatars.error.damaged" : "vrcavatars.menu.loading");
        else s = Text.of(left.rows.isEmpty() ? "vrcavatars.menu.empty" : "vrcavatars.menu.pick");
        int y = height / 2 - 20;
        for (var l : font.split(net.minecraft.network.chat.Component.literal(s), view1 - view0 - 20)) {
            g.drawCenteredString(font, l, (view0 + view1) / 2, y, 0xffffffff);
            y += 11;
        }
        if (w != null && w.error == null) {
            int x0 = view0 + 20, x1 = view1 - 20;
            g.fill(x0, y + 6, x1, y + 12, 0xff3a424c);
            g.fill(x0, y + 6, x0 + (int) ((x1 - x0) * w.progress), y + 12, 0xff20d8e8);
        }
    }

    private boolean inView(double mx, double my) {
        return mx >= view0 && mx < view1 && my >= 24 && my < height - 30;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button) || left.click(mx, my, button) || right.click(mx, my, button)) return true;
        turning = inView(mx, my);
        return turning;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (turning) {
            if (button == 0) {
                yaw += (float) dx * 0.012f;
                tilt = Mth.clamp(tilt + (float) dy * 0.008f, -0.7f, 0.7f);
            } else panY += (float) dy;
            return true;
        }
        return left.drag(mx, my) || right.drag(mx, my) || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        turning = false;
        left.release();
        right.release();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double d) {
        if (left.wheel(mx, my, d) || right.wheel(mx, my, d)) return true;
        if (!inView(mx, my)) return false;
        zoom = Mth.clamp(zoom * (float) Math.pow(1.12, d), 0.5f, 5);
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void removed() {
        close();
        VrcClient.save();
    }
}
