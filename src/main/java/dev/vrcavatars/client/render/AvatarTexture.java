package dev.vrcavatars.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.vrcavatars.core.anim.LookBaker;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/** A baked picture on the graphics card, smoothed and with mipmaps. */
final class AvatarTexture {
    final int id;

    AvatarTexture(LookBaker.Picture p) {
        RenderSystem.assertOnRenderThread();
        id = TextureUtil.generateTextureId();
        int levels = Math.max(0, Math.min(4, 31 - Integer.numberOfLeadingZeros(Math.min(p.width(), p.height()))));
        TextureUtil.prepareImage(id, levels, p.width(), p.height());
        try (NativeImage im = new NativeImage(p.width(), p.height(), false)) {
            for (int y = 0, i = 0; y < p.height(); y++) for (int x = 0; x < p.width(); x++, i++) {
                int c = p.argb()[i];
                im.setPixelRGBA(x, y, (c & 0xff00ff00) | (c >> 16 & 255) | (c & 255) << 16);
            }
            im.upload(0, 0, 0, 0, 0, p.width(), p.height(), true, false, levels > 0, false);
        }
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, levels > 0 ? GL11.GL_LINEAR_MIPMAP_LINEAR : GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, levels);
    }

    void close() {
        TextureUtil.releaseTextureId(id);
    }
}
