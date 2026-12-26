package dev.vrcavatars.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** Texts in the game's language. */
public final class Text {
    /** Translates the mod's own keys; names that come from the avatar stay as its author wrote them. */
    public static String of(String s) {
        return s.startsWith("vrcavatars.") ? I18n.get(s) : s;
    }

    public static Component c(String key) {
        return Component.translatable(key);
    }

    public static String fit(Font f, String s, int w) {
        return f.width(s) <= w ? s : f.plainSubstrByWidth(s, Math.max(4, w - f.width("…"))) + "…";
    }

    private Text() {
    }
}
