package dev.vrcavatars.core.net;

import java.util.ArrayDeque;

/**
 * Decides when the next part may be sent. Everything on a Minecraft connection waits in one line, so sending faster than the line can
 * carry would hold up the game itself until the server gives the player up. Only a few parts are therefore under way at a time; how many
 * depends on how quickly the other side confirms them.
 */
public final class SendWindow {
    private static final int MIN = 1, MAX = 24;
    /** Milliseconds a part may take before the line counts as full. */
    private static final long GOOD = 350, BAD = 900;
    private final ArrayDeque<Long> sent = new ArrayDeque<>();
    private double size = 2;

    public boolean open() {
        return sent.size() < (int) size;
    }

    public void sent(long now) {
        sent.add(now);
    }

    /** One part was confirmed. */
    public void confirmed(long now) {
        Long at = sent.poll();
        if (at == null) return;
        long took = now - at;
        if (took < GOOD) size = Math.min(MAX, size + 1 / size);
        else if (took > BAD) size = Math.max(MIN, size * 0.7);
    }

    /** Nothing has been confirmed for a long time. */
    public boolean stuck(long now) {
        return !sent.isEmpty() && now - sent.peek() > 60_000;
    }

    public void reset() {
        sent.clear();
    }

    public int underWay() {
        return sent.size();
    }

    public int limit() {
        return (int) size;
    }
}
