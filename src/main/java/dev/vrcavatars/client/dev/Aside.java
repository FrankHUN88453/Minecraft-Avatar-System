package dev.vrcavatars.client.dev;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** Moves the window of a test off the screen, so that nobody plays in it by mistake. */
final class Aside {
    static void move() {
        long w = Minecraft.getInstance().getWindow().getWindow();
        GLFW.glfwSetWindowTitle(w, "TEST");
        GLFW.glfwSetWindowPos(w, -6000, 100);
    }

    private Aside() {
    }
}
