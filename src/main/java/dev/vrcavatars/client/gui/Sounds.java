package dev.vrcavatars.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Sounds of the radial menu, made from the game's own ones so that resource packs apply. */
final class Sounds {
    private static void play(SoundEvent s, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    static void open() {
        play(SoundEvents.BOOK_PAGE_TURN, 1.3f, 0.6f);
    }

    static void close() {
        play(SoundEvents.BOOK_PAGE_TURN, 0.9f, 0.45f);
    }

    static void hover() {
        play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.7f, 0.12f);
    }

    static void enter() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 1.25f, 0.25f);
    }

    static void back() {
        play(SoundEvents.UI_BUTTON_CLICK.value(), 0.8f, 0.25f);
    }

    static void on() {
        play(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f, 0.25f);
    }

    static void off() {
        play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.9f, 0.25f);
    }

    static void slide(float value) {
        play(SoundEvents.NOTE_BLOCK_HAT.value(), 0.8f + value, 0.1f);
    }

    private Sounds() {
    }
}
