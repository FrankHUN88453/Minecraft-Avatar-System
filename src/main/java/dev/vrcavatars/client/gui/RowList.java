package dev.vrcavatars.client.gui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

/** A scrolling list of toggles, choices, sliders and buttons. */
final class RowList {
    static final int H = 20;

    interface Row {
        void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover);

        /** {@code rx} is relative to the row; returns true when handled. */
        default boolean click(double rx, int w, int button) {
            return false;
        }

        default void drag(double rx, int w) {
        }
    }

    int x, y, w, h;
    final List<Row> rows = new ArrayList<>();
    double scroll;
    private Row held;
    private boolean bar;

    void place(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    private int max() {
        return Math.max(0, rows.size() * H - h);
    }

    void draw(GuiGraphics g, Font f, int mx, int my) {
        g.fill(x, y, x + w, y + h, 0x90101418);
        scroll = Mth.clamp(scroll, 0, max());
        g.enableScissor(x, y, x + w, y + h);
        int rw = max() > 0 ? w - 5 : w;
        for (int i = (int) (scroll / H); i < rows.size(); i++) {
            int ry = y + i * H - (int) scroll;
            if (ry > y + h) break;
            boolean hot = mx >= x && mx < x + rw && my >= ry && my < ry + H && my >= y && my < y + h;
            if (hot) g.fill(x, ry, x + rw, ry + H, 0x30ffffff);
            rows.get(i).draw(g, f, x, ry, rw, hot);
        }
        g.disableScissor();
        if (max() > 0) {
            int bh = Math.max(12, h * h / (rows.size() * H)), by = y + (int) ((h - bh) * scroll / max());
            g.fill(x + w - 4, by, x + w - 1, by + bh, 0xff20b8c8);
        }
    }

    boolean click(double mx, double my, int button) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) return false;
        if (max() > 0 && mx >= x + w - 5) {
            bar = true;
            return true;
        }
        int i = (int) ((my - y + scroll) / H);
        if (i < 0 || i >= rows.size()) return true;
        held = rows.get(i);
        if (held.click(mx - x, max() > 0 ? w - 5 : w, button))
            net.minecraft.client.Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
        return true;
    }

    boolean drag(double mx, double my) {
        if (bar) scroll = (my - y) / h * max();
        else if (held != null) held.drag(mx - x, max() > 0 ? w - 5 : w);
        return bar || held != null;
    }

    void release() {
        held = null;
        bar = false;
    }

    boolean wheel(double mx, double my, double d) {
        if (mx < x || mx >= x + w || my < y || my >= y + h) return false;
        scroll -= d * H;
        return true;
    }

    // ---- kinds of rows ----

    static Row title(String s) {
        return (g, f, x, y, w, hover) -> g.drawString(f, Text.fit(f, s, w - 8), x + 4, y + 7, 0xff20d8e8);
    }

    static Row caption(String s) {
        return (g, f, x, y, w, hover) -> g.drawString(f, Text.fit(f, s, w - 8), x + 4, y + 8, 0xffffffff);
    }

    /** A choice that needs the whole width, for long names. */
    static Row wide(Supplier<String> now, Consumer<Integer> step) {
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                g.fill(x + 4, y + 2, x + w - 2, y + 18, 0xff2a313a);
                g.drawString(f, "<", x + 7, y + 6, 0xff20d8e8);
                g.drawString(f, ">", x + w - 9, y + 6, 0xff20d8e8);
                g.drawCenteredString(f, Text.fit(f, now.get(), w - 30), x + w / 2 + 1, y + 6, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                step.accept(rx < w / 2.0 && button == 0 || button == 1 ? -1 : 1);
                return true;
            }
        };
    }

    /** Loudness between -70 and 0 decibels, with an optional mark. */
    static Row meter(String s, DoubleSupplier now, DoubleSupplier mark) {
        return (g, f, x, y, w, hover) -> {
            int half = w / 2, len = w - half - 5;
            double v = now.getAsDouble(), m = mark.getAsDouble();
            g.drawString(f, Text.fit(f, s, half - 6), x + 4, y + 6, 0xffffffff);
            g.fill(x + half, y + 7, x + half + len, y + 13, 0xff3a424c);
            int k = (int) (Mth.clamp((v + 70) / 70, 0, 1) * len);
            g.fill(x + half, y + 7, x + half + k, y + 13, v > -3 ? 0xffe05040 : Double.isNaN(m) || v >= m ? 0xff40c060 : 0xff708090);
            if (!Double.isNaN(m)) {
                int at = x + half + (int) (Mth.clamp((m + 70) / 70, 0, 1) * len);
                g.fill(at, y + 4, at + 1, y + 16, 0xffffffff);
            }
        };
    }

    static Row toggle(String s, BooleanSupplier on, Runnable flip) {
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                g.drawString(f, Text.fit(f, s, w - 34), x + 4, y + 6, 0xffffffff);
                boolean b = on.getAsBoolean();
                g.fill(x + w - 26, y + 5, x + w - 4, y + 15, b ? 0xff1a9aa8 : 0xff3a424c);
                g.fill(x + w - (b ? 14 : 25), y + 6, x + w - (b ? 5 : 16), y + 14, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                flip.run();
                return true;
            }
        };
    }

    static Row choice(String s, Supplier<String> now, Consumer<Integer> step) {
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                int half = w / 2;
                g.drawString(f, Text.fit(f, s, half - 6), x + 4, y + 6, 0xffffffff);
                g.fill(x + half, y + 2, x + w - 2, y + 18, 0xff2a313a);
                g.drawString(f, "<", x + half + 3, y + 6, 0xff20d8e8);
                g.drawString(f, ">", x + w - 9, y + 6, 0xff20d8e8);
                g.drawCenteredString(f, Text.fit(f, now.get(), half - 26), x + half + (w - half) / 2, y + 6, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                if (rx < w / 2.0) return false;
                step.accept(rx < w * 0.75 && button == 0 || button == 1 ? -1 : 1);
                return true;
            }
        };
    }

    /** A slider that also shows its value. */
    static Row slider(Supplier<String> s, float lo, float hi, DoubleSupplier now, DoubleConsumer set) {
        Row r = slider("", lo, hi, now, set);
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                r.draw(g, f, x, y, w, hover);
                g.drawString(f, Text.fit(f, s.get(), w / 2 - 6), x + 4, y + 6, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                return r.click(rx, w, button);
            }

            @Override
            public void drag(double rx, int w) {
                r.drag(rx, w);
            }
        };
    }

    static Row slider(String s, float lo, float hi, DoubleSupplier now, DoubleConsumer set) {
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                int half = w / 2;
                float v = (float) ((now.getAsDouble() - lo) / (hi - lo));
                g.drawString(f, Text.fit(f, s, half - 6), x + 4, y + 6, 0xffffffff);
                g.fill(x + half, y + 8, x + w - 5, y + 12, 0xff3a424c);
                int k = (int) (Mth.clamp(v, 0, 1) * (w - half - 5));
                g.fill(x + half, y + 8, x + half + k, y + 12, 0xff1a9aa8);
                g.fill(x + half + k - 2, y + 4, x + half + k + 2, y + 16, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                if (rx < w / 2.0 - 4) return false;
                drag(rx, w);
                return true;
            }

            @Override
            public void drag(double rx, int w) {
                double half = w / 2;
                set.accept(lo + Mth.clamp((rx - half) / (w - half - 5), 0, 1) * (hi - lo));
            }
        };
    }

    static Row button(Supplier<String> s, BooleanSupplier lit, Consumer<Integer> run) {
        return new Row() {
            @Override
            public void draw(GuiGraphics g, Font f, int x, int y, int w, boolean hover) {
                if (lit.getAsBoolean()) g.fill(x, y, x + w, y + H, 0x80157f8f);
                g.drawString(f, Text.fit(f, s.get(), w - 8), x + 4, y + 6, 0xffffffff);
            }

            @Override
            public boolean click(double rx, int w, int button) {
                run.accept(button);
                return true;
            }
        };
    }
}
