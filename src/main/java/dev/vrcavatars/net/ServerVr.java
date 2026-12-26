package dev.vrcavatars.net;

import dev.vrcavatars.core.vr.VrPose;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Passes on where the head, hands and fingers of players in VR are. */
public final class ServerVr {
    private static final double RANGE = 64;
    /** Tick and number of packets in it, per player. */
    private static final Map<UUID, int[]> seen = new HashMap<>();

    @SubscribeEvent
    public static void onLeave(PlayerEvent.PlayerLoggedOutEvent e) {
        seen.remove(e.getEntity().getUUID());
    }

    static void pose(ServerPlayer from, byte[] data) {
        if (data.length != 0 && VrPose.decode(data) == null) return;
        int[] s = seen.computeIfAbsent(from.getUUID(), k -> new int[2]);
        int now = from.server.getTickCount();
        if (s[0] != now) s[1] = 0;
        s[0] = now;
        // one per tick is normal; a few more arrive together after a hiccup
        if (++s[1] > 4) return;
        Network.OtherVr m = new Network.OtherVr(from.getUUID(), data);
        for (ServerPlayer p : from.serverLevel().players()) if (p != from && p.distanceToSqr(from) < RANGE * RANGE) Network.to(p, m);
    }

    private ServerVr() {
    }
}
