package dev.vrcavatars.client;

import dev.vrcavatars.core.model.AvatarModel;
import dev.vrcavatars.core.model.AvatarModel.Control;
import dev.vrcavatars.core.model.AvatarModel.Option;

import java.util.ArrayList;
import java.util.List;

/** One entry of the radial menu. The player can rearrange and edit the whole tree. */
public final class RadialMenu {
    public enum Type { MENU, CONTROL, SET, SCREEN, RESET }

    /** Shown text; a value starting with "vrcavatars." is a translation key. */
    public String label = "";
    /** {@code item:<id>}, {@code file:<name.png>} (from avatars/icons), {@code avatar:<number>} or empty. */
    public String icon = "";
    public Type type = Type.MENU;
    /** Control id for CONTROL and SET. */
    public String control = "";
    public float value;
    public List<RadialMenu> items = new ArrayList<>();

    public RadialMenu() {
    }

    public RadialMenu(String label, String icon, Type type) {
        this.label = label;
        this.icon = icon;
        this.type = type;
    }

    private static String avatarIcon(int i) {
        return i < 0 ? "" : "avatar:" + i;
    }

    /** Name of a control; the mod's own ones have translated names. */
    public static String label(Control c) {
        return switch (c.kind) {
            case GESTURE -> c.id.equals("GestureLeft") ? "vrcavatars.control.left" : "vrcavatars.control.right";
            default -> switch (c.id) {
                // these have only an icon in the package
                case "Go/Stationary" -> "vrcavatars.control.stationary";
                case "Go/Locomotion" -> "vrcavatars.control.nowalk";
                case "Go/JumpAndFall" -> "vrcavatars.control.nojump";
                default -> c.label;
            };
        };
    }

    public static RadialMenu of(Control c) {
        RadialMenu r = new RadialMenu(label(c), avatarIcon(c.icon), Type.CONTROL);
        r.control = c.id;
        return r;
    }

    public static RadialMenu of(Control c, Option o) {
        RadialMenu r = new RadialMenu(o.label().isEmpty() ? "vrcavatars.option.default" : o.label(), avatarIcon(o.icon()), Type.SET);
        r.control = c.id;
        r.value = o.value();
        return r;
    }

    private static RadialMenu of(AvatarModel.MenuItem i) {
        RadialMenu r = new RadialMenu(i.label(), avatarIcon(i.icon()), i.control().isEmpty() ? Type.MENU : i.set() ? Type.SET : Type.CONTROL);
        r.control = i.control();
        r.value = i.value();
        for (AvatarModel.MenuItem k : i.items()) r.items.add(of(k));
        return r;
    }

    /** Exactly the avatar's own menu, followed by the mod's two entries. */
    public static RadialMenu standard(AvatarModel m) {
        RadialMenu root = new RadialMenu("", "", Type.MENU);
        for (AvatarModel.MenuItem i : m.menu) root.items.add(of(i));
        root.items.add(new RadialMenu("vrcavatars.menu.title", "item:minecraft:player_head", Type.SCREEN));
        root.items.add(new RadialMenu("vrcavatars.menu.reset", "item:minecraft:barrier", Type.RESET));
        return root;
    }

    /** Repairs what a hand-edited settings file may have broken. */
    public RadialMenu clean(int depth) {
        if (label == null) label = "";
        if (icon == null) icon = "";
        if (type == null) type = Type.MENU;
        if (control == null) control = "";
        if (!Float.isFinite(value)) value = 0;
        if (items == null || depth > 8) items = new ArrayList<>();
        items.removeIf(java.util.Objects::isNull);
        items.forEach(i -> i.clean(depth + 1));
        return this;
    }

    public RadialMenu copy() {
        RadialMenu r = new RadialMenu(label, icon, type);
        r.control = control;
        r.value = value;
        for (RadialMenu i : items) r.items.add(i.copy());
        return r;
    }
}
