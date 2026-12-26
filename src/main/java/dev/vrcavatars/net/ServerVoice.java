package dev.vrcavatars.net;

import io.netty.channel.Channel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Passes speech on to the players nearby. Nothing is kept. */
public final class ServerVoice {
    /** Packets per second are 25; a little more is allowed after a hiccup. */
    private static final double RATE = 30, BURST = 60;
    private static final long FULL = 1 << 20;

    private static final class Budget {
        double left = BURST;
        long at = System.currentTimeMillis();
    }

    private static final Map<UUID, Budget> budgets = new HashMap<>();

    @SubscribeEvent
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) Network.to(p, new Network.VoiceInfo(ServerConfig.VOICE.get(), ServerConfig.VOICE_DISTANCE.get()));
    }

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent e) {
        budgets.remove(e.getEntity().getUUID());
    }

    static void talk(ServerPlayer from, byte[] data) {
        if (!ServerConfig.VOICE.get() || data.length != 0 && data.length != dev.vrcavatars.core.voice.VoiceCodec.BYTES) return;
        Budget b = budgets.computeIfAbsent(from.getUUID(), k -> new Budget());
        long now = System.currentTimeMillis();
        b.left = Math.min(BURST, b.left + (now - b.at) * RATE / 1000);
        b.at = now;
        if (b.left < 1) return;
        b.left--;
        double range = ServerConfig.VOICE_DISTANCE.get();
        Network.Heard m = new Network.Heard(from.getUUID(), data);
        for (ServerPlayer p : from.serverLevel().players()) {
            if (p == from || p.distanceToSqr(from) > range * range || from.isSpectator() && !p.isSpectator() || crowded(p)) continue;
            Network.to(p, m);
        }
    }

    /** Speech that arrives late is worthless, and piling it up could cost the player the connection. */
    private static boolean crowded(ServerPlayer p) {
        Channel c = p.connection.connection.channel();
        var out = c == null ? null : c.unsafe().outboundBuffer();
        return out != null && out.totalPendingWriteBytes() > FULL;
    }

    private ServerVoice() {
    }
}
