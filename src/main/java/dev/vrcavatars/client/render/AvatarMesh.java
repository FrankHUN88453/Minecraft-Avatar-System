package dev.vrcavatars.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/** Vertices of a whole avatar in Minecraft's entity format; positions are rewritten every frame, the rest once. */
final class AvatarMesh {
    private static final VertexFormat FORMAT = DefaultVertexFormat.NEW_ENTITY;
    static final int STRIDE = 36;
    private final int vao, vbo, ibo;
    final ByteBuffer data;
    private boolean closed;

    AvatarMesh(int vertices, int[] indices) {
        if (FORMAT.getVertexSize() != STRIDE) throw new IllegalStateException("entity vertex format changed by another mod: " + FORMAT.getVertexSize());
        data = MemoryUtil.memAlloc(vertices * STRIDE);
        vao = GlStateManager._glGenVertexArrays();
        vbo = GlStateManager._glGenBuffers();
        ibo = GlStateManager._glGenBuffers();
        BufferUploader.reset();
        GlStateManager._glBindVertexArray(vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data.capacity(), GL15.GL_STREAM_DRAW);
        FORMAT.setupBufferState();
        IntBuffer ib = MemoryUtil.memAllocInt(indices.length);
        ib.put(indices).flip();
        GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, ib, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(ib);
        GlStateManager._glBindVertexArray(0);
    }

    void upload() {
        BufferUploader.reset();
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        data.clear();
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STREAM_DRAW);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    void bind() {
        BufferUploader.reset();
        GlStateManager._glBindVertexArray(vao);
    }

    static void unbind() {
        GlStateManager._glBindVertexArray(0);
    }

    /** Same uniforms vanilla sets for its own buffers. */
    static void draw(ShaderInstance s, Matrix4f view, int first, int count) {
        if (s == null || count == 0) return;
        for (int i = 0; i < 12; i++) s.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
        if (s.MODEL_VIEW_MATRIX != null) s.MODEL_VIEW_MATRIX.set(view);
        if (s.PROJECTION_MATRIX != null) s.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
        if (s.INVERSE_VIEW_ROTATION_MATRIX != null) s.INVERSE_VIEW_ROTATION_MATRIX.set(RenderSystem.getInverseViewRotationMatrix());
        if (s.COLOR_MODULATOR != null) s.COLOR_MODULATOR.set(RenderSystem.getShaderColor());
        if (s.GLINT_ALPHA != null) s.GLINT_ALPHA.set(RenderSystem.getShaderGlintAlpha());
        if (s.FOG_START != null) s.FOG_START.set(RenderSystem.getShaderFogStart());
        if (s.FOG_END != null) s.FOG_END.set(RenderSystem.getShaderFogEnd());
        if (s.FOG_COLOR != null) s.FOG_COLOR.set(RenderSystem.getShaderFogColor());
        if (s.FOG_SHAPE != null) s.FOG_SHAPE.set(RenderSystem.getShaderFogShape().getIndex());
        if (s.TEXTURE_MATRIX != null) s.TEXTURE_MATRIX.set(RenderSystem.getTextureMatrix());
        if (s.GAME_TIME != null) s.GAME_TIME.set(RenderSystem.getShaderGameTime());
        if (s.SCREEN_SIZE != null) s.SCREEN_SIZE.set((float) Minecraft.getInstance().getWindow().getWidth(), (float) Minecraft.getInstance().getWindow().getHeight());
        RenderSystem.setupShaderLights(s);
        s.apply();
        GL11.glDrawElements(GL11.GL_TRIANGLES, count, GL11.GL_UNSIGNED_INT, first * 4L);
        s.clear();
    }

    void close() {
        if (closed) return;
        closed = true;
        MemoryUtil.memFree(data);
        GlStateManager._glDeleteBuffers(vbo);
        GlStateManager._glDeleteBuffers(ibo);
        GlStateManager._glDeleteVertexArrays(vao);
    }
}
