package dev.vrcavatars.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.client.gui.AvatarScreen;
import dev.vrcavatars.client.gui.Icons;
import dev.vrcavatars.client.gui.RadialScreen;
import dev.vrcavatars.client.render.PlayerAvatar;
import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.net.ClientAvatars;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Client side of the mod: what everyone wears, keys and hooks into rendering. */
public final class VrcClient {
    public static final KeyMapping RADIAL = new KeyMapping("key.vrcavatars.radial", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.vrcavatars");
    public static final KeyMapping MENU = new KeyMapping("key.vrcavatars.menu", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, "key.categories.vrcavatars");

    private static ClientSettings settings;
    private static AvatarLibrary library;
    private static Path settingsFile;

    /** What a player wears. */
    public static final class Worn {
        public final String hash;
        public Map<String, Float> values;
        public PlayerAvatar avatar;
        private boolean failed;
        /** Where the model comes from for other players; null for one's own avatar. */
        public ClientAvatars.Remote remote;
        /** Set once all textures are there; until then the vanilla player is shown. */
        public boolean shown;

        /** Nothing left to wait for, for better or worse. */
        public boolean settled() {
            return shown || failed || (remote != null && remote.failed);
        }

        /** Still on its way through the network. */
        public boolean downloading() {
            return remote != null && remote.model == null && !remote.unpacking();
        }


        Worn(String hash, Map<String, Float> values) {
            this.hash = hash;
            this.values = values;
        }
    }

    private static Worn mine;
    private static final Map<UUID, Worn> others = new HashMap<>();
    /** Told about local changes; set by the network code. */
    public static Runnable onAvatar = () -> { }, onValues = () -> { };

    public static void init() {
        Minecraft mc = Minecraft.getInstance();
        Path game = mc.gameDirectory.toPath();
        settingsFile = game.resolve("config/vrcavatars/settings.json");
        settings = ClientSettings.load(settingsFile);
        // packages are read while the game itself is still loading
        library().refresh();
        FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
            e.register(RADIAL);
            e.register(MENU);
            dev.vrcavatars.client.voice.Voice.keys(e);
        });
        MinecraftForge.EVENT_BUS.register(VrcClient.class);
        MinecraftForge.EVENT_BUS.register(PoseCamera.class);
        MinecraftForge.EVENT_BUS.register(ClientAvatars.class);
        ClientAvatars.init();
        MinecraftForge.EVENT_BUS.register(dev.vrcavatars.client.vr.VrMode.class);
        MinecraftForge.EVENT_BUS.register(dev.vrcavatars.client.vr.ArmHotbar.class);
        MinecraftForge.EVENT_BUS.register(dev.vrcavatars.client.voice.Voice.class);
        dev.vrcavatars.client.voice.Voice.sender = b -> {
            if (mc.getConnection() != null) dev.vrcavatars.net.Network.CHANNEL.sendToServer(new dev.vrcavatars.net.Network.Talk(b));
        };
        dev.vrcavatars.client.voice.Voice.init();
        FMLJavaModLoadingContext.get().getModEventBus().addListener(dev.vrcavatars.client.mirror.MirrorRenderers::register);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(dev.vrcavatars.client.mirror.Reflections::shaders);
        FMLJavaModLoadingContext.get().getModEventBus().addListener(dev.vrcavatars.client.render.AvatarInstance::shaders);
        MinecraftForge.EVENT_BUS.addListener(dev.vrcavatars.client.mirror.Reflections::onStage);
        MinecraftForge.EVENT_BUS.addListener(dev.vrcavatars.client.mirror.Reflections::onNameTag);
        String test = Boolean.getBoolean("vrcavatars.selftest") ? "SelfTest" : System.getProperty("vrcavatars.multitest") != null ? "MultiTest" : null;
        if (test != null) try {
            Class.forName("dev.vrcavatars.client.dev." + test).getMethod("start").invoke(null);
        } catch (ReflectiveOperationException e) {
            VrcAvatars.LOG.warn("Self test is not part of this build");
        }
    }

    public static ClientSettings settings() {
        return settings;
    }

    public static AvatarLibrary library() {
        if (library == null) library = new AvatarLibrary(Minecraft.getInstance().gameDirectory.toPath().resolve("avatars"));
        return library;
    }

    public static void save() {
        try {
            settings.save(settingsFile);
        } catch (IOException e) {
            VrcAvatars.LOG.warn("Could not save avatar settings", e);
        }
    }

    // ---- own avatar ----

    /** Puts on an avatar; an empty hash returns to the vanilla skin. */
    public static void select(String hash) {
        settings.selected = hash.isEmpty() ? "" : library().id(hash);
        if (mine != null && mine.avatar != null) mine.avatar.close();
        mine = null;
        save();
    }

    /** Converted file of the avatar in use, or empty while there is none (yet). */
    public static String selected() {
        return settings.selected.isEmpty() ? "" : library().hash(settings.selected);
    }

    /** Saved values of an avatar, kept under its id in the Unity package. */
    public static Map<String, Float> values(String hash) {
        return settings.of(library().id(hash));
    }

    public static Worn mine() {
        String hash = selected();
        if (hash.isEmpty()) return null;
        if (mine == null || !mine.hash.equals(hash)) {
            if (!library().has(hash)) return null;
            if (mine != null && mine.avatar != null) mine.avatar.close();
            mine = new Worn(hash, values(hash));
        }
        load(mine);
        return mine;
    }

    public static AvatarModel myModel() {
        Worn w = mine();
        return w == null || w.avatar == null ? null : w.avatar.instance.model;
    }

    /** Changes one value of an avatar; the one being worn updates at once. */
    public static void set(String hash, String key, float value) {
        Map<String, Float> v = values(hash);
        v.put(key, value);
        changed(hash);
    }

    /** Back to what the avatar brings along. */
    public static void unset(String hash, String key) {
        if (values(hash).remove(key) != null) changed(hash);
    }

    /** Picks a menu value the way the avatar's own menu would; a value that is already on goes back to the default. */
    public static void choose(String hash, AvatarModel m, Control c, float value) {
        if (c.id.equals("VRCEmote") && (value == 201 || value == 202)) {
            // the arrows of GoGo Loco nudge the height
            for (Control h : m.controls) if (h.id.equals("Go/Float"))
                set(hash, h.id, Math.min(1, Math.max(0, values(hash).getOrDefault(h.id, h.def) + (value == 201 ? 0.02f : -0.02f))));
            return;
        }
        if (c.id.equals("VRCEmote") && value == 255) {
            for (Control h : m.controls) if (h.id.equals("Go/Float")) set(hash, h.id, h.def);
            set(hash, c.id, c.def);
            return;
        }
        set(hash, c.id, Math.abs(values(hash).getOrDefault(c.id, c.def) - value) < 0.01f ? c.def : value);
    }

    public static void reset(String hash) {
        Map<String, Float> v = values(hash);
        Float play = v.get(PlayerAvatar.PLAY);
        v.clear();
        if (play != null) v.put(PlayerAvatar.PLAY, play);
        changed(hash);
    }

    private static void changed(String hash) {
        if (mine != null && mine.hash.equals(hash) && mine.avatar != null) mine.avatar.setValues(values(hash));
        if (hash.equals(selected())) onValues.run();
    }

    /** Starts a one-shot animation. */
    public static void play(String hash, AvatarModel m, Control c) {
        int i = m.controls.indexOf(c), n = Math.floorMod(values(hash).getOrDefault(PlayerAvatar.PLAY, 0f).intValue() / 1000 + 1, 100);
        set(hash, PlayerAvatar.PLAY, i + 1000 * n);
    }

    public static RadialMenu menu(String hash, AvatarModel m) {
        RadialMenu r = settings.menus.get(library().id(hash));
        return r != null ? r : RadialMenu.standard(m);
    }

    /** The avatar once it can be shown as a whole, or null. */
    private static PlayerAvatar complete(Worn w) {
        load(w);
        if (!w.shown && w.avatar != null) {
            w.avatar.instance.prepare();
            w.shown = w.avatar.instance.ready();
        }
        return w.shown ? w.avatar : null;
    }

    private static void load(Worn w) {
        if (w.avatar != null || w.failed) return;
        try {
            AvatarModel m;
            if (w.remote != null) {
                ClientAvatars.ensure(w.remote);
                m = w.remote.model;
                if (m == null) return;
            } else {
                var f = library().load(w.hash);
                if (!f.isDone()) return;
                m = f.join();
            }
            w.avatar = new PlayerAvatar(m);
            w.avatar.setValues(w.values);
        } catch (RuntimeException e) {
            w.failed = true;
            VrcAvatars.LOG.warn("Avatar {} could not be loaded", w.hash, e);
        }
    }

    // ---- everyone else ----

    public static void other(UUID id, ClientAvatars.Remote remote, Map<String, Float> values) {
        Worn old = others.get(id);
        if (old != null && old.remote == remote) {
            otherValues(id, values);
            return;
        }
        forget(id);
        Worn w = new Worn(remote.hash, values);
        w.remote = remote;
        others.put(id, w);
    }

    public static void otherValues(UUID id, Map<String, Float> values) {
        Worn w = others.get(id);
        if (w == null) return;
        w.values = values;
        if (w.avatar != null) w.avatar.setValues(values);
    }

    public static void forget(UUID id) {
        Worn w = others.remove(id);
        if (w != null && w.avatar != null) w.avatar.close();
    }

    public static void forgetAll() {
        Set.copyOf(others.keySet()).forEach(VrcClient::forget);
    }

    public static Map<UUID, Worn> others() {
        return others;
    }

    public static PlayerAvatar of(Player p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && p.getUUID().equals(mc.player.getUUID())) {
            Worn w = mine();
            return w == null ? null : complete(w);
        }
        if (!settings.showOthers || settings.hidden.contains(p.getUUID().toString())) return null;
        Worn w = others.get(p.getUUID());
        if (w == null) return null;
        return complete(w);
    }

    // ---- hooks ----

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlayer(RenderPlayerEvent.Pre e) {
        if (!(e.getEntity() instanceof AbstractClientPlayer p) || p.isSpectator()) return;
        PlayerAvatar a = of(p);
        if (a == null) return;
        e.setCanceled(true);
        PlayerRenderer r = e.getRenderer();
        if (!p.isInvisible()) a.render(p, r, e.getPartialTick(), e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
        RenderNameTagEvent tag = new RenderNameTagEvent(p, p.getDisplayName(), r, e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight(), e.getPartialTick());
        MinecraftForge.EVENT_BUS.post(tag);
        if (tag.getResult() != Event.Result.DENY && (tag.getResult() == Event.Result.ALLOW || r.shouldShowName(p))) {
            e.getPoseStack().pushPose();
            e.getPoseStack().translate(0, Math.max(0, a.scale() * a.instance.model.height - 1.95f), 0);
            r.renderNameTag(p, tag.getContent(), e.getPoseStack(), e.getMultiBufferSource(), e.getPackedLight());
            e.getPoseStack().popPose();
        }
    }

    /** Only reached while the vanilla model is shown: tells how far downloading or loading is. */
    @SubscribeEvent
    public static void onPlayerDone(RenderPlayerEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean me = mc.player != null && e.getEntity().getUUID().equals(mc.player.getUUID());
        Worn w = me ? mine() : others.get(e.getEntity().getUUID());
        if (w == null || w.settled() || !me && (!settings.showOthers || settings.hidden.contains(e.getEntity().getUUID().toString()))
                || mc.options.hideGui || mc.screen != null && me || e.getEntity().isInvisible() || dev.vrcavatars.client.mirror.Reflections.active()) return;
        dev.vrcavatars.client.render.DownloadBar.draw(w, e.getEntity(), e.getPoseStack(), e.getMultiBufferSource());
    }

    /** Shows the owner that the avatar is being uploaded. */
    @SubscribeEvent
    public static void onHud(net.minecraftforge.client.event.RenderGuiEvent.Post e) {
        int up = ClientAvatars.uploading();
        if (up < 0 || Minecraft.getInstance().options.hideGui) return;
        var font = Minecraft.getInstance().font;
        String t = net.minecraft.client.resources.language.I18n.get("vrcavatars.net.uploading", up);
        int w = Math.max(110, font.width(t) + 12);
        var g = e.getGuiGraphics();
        g.fill(4, 4, 4 + w, 26, 0xb0101418);
        g.drawString(font, t, 10, 8, 0xffffffff);
        g.fill(10, 20, w - 2, 22, 0xff3a424c);
        g.fill(10, 20, 10 + (w - 12) * up / 100, 22, 0xff20d8e8);
    }

    @SubscribeEvent
    public static void onArm(RenderArmEvent e) {
        PlayerAvatar a = settings.firstPersonArms ? of(e.getPlayer()) : null;
        if (a == null) return;
        e.setCanceled(true);
        if (e.getMultiBufferSource() instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource b) b.endLastBatch();
        a.firstPersonArm(e.getPoseStack(), e.getArm(), e.getPackedLight());
    }

    @SubscribeEvent
    public static void onHand(net.minecraftforge.client.event.RenderHandEvent e) {
        Minecraft mc = Minecraft.getInstance();
        var p = mc.player;
        var stack = e.getItemStack();
        // maps already show the arms through onArm; while eating, aiming or blocking the game moves the item away from the hand
        if (!settings.firstPersonArms || p == null || stack.isEmpty() || p.isInvisible() || p.isScoping() || stack.is(net.minecraft.world.item.Items.FILLED_MAP)
                || (p.isUsingItem() && p.getUsedItemHand() == e.getHand())) return;
        PlayerAvatar a = of(p);
        if (a == null) return;
        if (e.getMultiBufferSource() instanceof net.minecraft.client.renderer.MultiBufferSource.BufferSource b) b.endBatch();
        var arm = e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND ? p.getMainArm() : p.getMainArm().getOpposite();
        if (a.firstPersonHold(p, stack, e.getPoseStack(), e.getMultiBufferSource(), arm, e.getSwingProgress(), e.getEquipProgress(), e.getPackedLight())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent e) {
        if (e.phase == TickEvent.Phase.START) PlayerAvatar.currentFrame++;
    }

    /** The ring only opens for an avatar that is completely loaded. */
    private static void openRadial(Minecraft mc) {
        Worn w = mine();
        if (w != null && w.shown) mc.setScreen(new RadialScreen());
        // while it is still loading the key does nothing
        else if (settings.selected.isEmpty() || (w != null ? w.settled() : library().current() == null)) mc.setScreen(new AvatarScreen(null));
    }

    private static int ticks;
    private static String announced = "";

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (MENU.consumeClick()) if (mc.screen == null) mc.setScreen(new AvatarScreen(null));
        while (RADIAL.consumeClick()) if (mc.screen == null) openRadial(mc);
        String now = selected();
        if (!now.equals(announced)) {
            announced = now;
            onAvatar.run();
        }
        if (++ticks % 200 == 0 && library != null) {
            Set<String> used = new HashSet<>();
            used.add(selected());
            if (!(mc.screen instanceof AvatarScreen)) {
                library.keepOnly(used);
                Icons.trim();
            }
        }
    }

    /** Tells on the title screen how far reading the packages is. */
    @SubscribeEvent
    public static void onTitle(ScreenEvent.Render.Post e) {
        if (!(e.getScreen() instanceof net.minecraft.client.gui.screens.TitleScreen)) return;
        AvatarLibrary.Source s = library().current();
        if (s == null) return;
        var g = e.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        String t = net.minecraft.client.resources.language.I18n.get("vrcavatars.title.reading", s.title(), Math.round(s.progress * 100));
        int w = Math.max(160, font.width(t) + 12);
        g.fill(4, 4, 4 + w, 26, 0xc0101418);
        g.drawString(font, t, 10, 8, 0xffffffff);
        g.fill(10, 20, w - 2, 22, 0xff3a424c);
        g.fill(10, 20, 10 + (int) ((w - 12) * s.progress), 22, 0xff20d8e8);
    }

    @SubscribeEvent
    public static void onScreen(ScreenEvent.Init.Post e) {
        if (!(e.getScreen() instanceof PauseScreen s) || e.getListenersList().isEmpty()) return;
        e.addListener(Button.builder(Component.translatable("vrcavatars.menu.title"), b -> Minecraft.getInstance().setScreen(new AvatarScreen(s))).bounds(6, 6, 98, 20).build());
    }

    private VrcClient() {
    }
}
