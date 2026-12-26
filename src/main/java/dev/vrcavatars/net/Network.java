package dev.vrcavatars.net;

import dev.vrcavatars.VrcAvatars;
import dev.vrcavatars.core.net.AvatarCrypt;
import dev.vrcavatars.core.net.AvatarTransfer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Packets. Both sides work without the mod on the other one. */
public final class Network {
    private static final String VERSION = "5";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(VrcAvatars.ID, "main"), () -> VERSION,
            NetworkRegistry.acceptMissingOr(VERSION), NetworkRegistry.acceptMissingOr(VERSION));

    /** Server to client on joining: the mod is there and accepts files up to this size. */
    public record Hello(int maxBytes, int uploadPerSecond) {
    }

    /** Client to server: what I wear. An empty hash means nothing. {@code hash} and {@code size} describe the encrypted file. */
    public record Wear(String hash, int size, byte[] key, Map<String, Float> values) {
    }

    /** Server to client: what somebody else wears. */
    public record Worn(UUID player, String hash, int size, byte[] key, Map<String, Float> values) {
    }

    public record MyValues(Map<String, Float> values) {
    }

    public record PlayerValues(UUID player, Map<String, Float> values) {
    }

    /** Client to server: please send me this file. */
    public record Want(String hash) {
    }

    /** Server to client: somebody needs your avatar, please upload it. */
    public record Ask(String hash) {
    }

    public record Part(String hash, int index, byte[] data) {
    }

    /** Answer to every part, so that the sender never runs ahead of the connection. */
    public record Got(String hash, int index) {
    }

    /** Server to client: the avatar cannot be shared; {@code reason} is a translation key. */
    public record Refused(String reason) {
    }

    /** Server to client on joining: whether players can talk, and how far voices carry. */
    public record VoiceInfo(boolean on, int distance) {
    }

    /** Client to server: 40 ms of speech, or nothing at the end of a sentence. */
    public record Talk(byte[] data) {
    }

    /** Server to client: somebody nearby speaks. */
    public record Heard(UUID player, byte[] data) {
    }

    /** Client to server: my head, hands and fingers in VR; empty when VR ends. */
    public record MyVr(byte[] pose) {
    }

    /** Server to client: the same of somebody nearby. */
    public record OtherVr(UUID player, byte[] pose) {
    }

    private static int id;

    private static <T> void add(Class<T> type, NetworkDirection dir, BiConsumer<T, FriendlyByteBuf> write, Function<FriendlyByteBuf, T> read, BiConsumer<T, ServerPlayer> handle) {
        CHANNEL.registerMessage(id++, type, write, read, (m, c) -> {
            c.get().enqueueWork(() -> handle.accept(m, c.get().getSender()));
            c.get().setPacketHandled(true);
        }, dir == null ? Optional.empty() : Optional.of(dir));
    }

    private static void client(Supplier<Runnable> r) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, r);
    }

    private static void values(FriendlyByteBuf b, Map<String, Float> v) {
        Map<String, Float> c = AvatarTransfer.clean(v);
        b.writeVarInt(c.size());
        c.forEach((k, f) -> {
            b.writeUtf(k, AvatarTransfer.MAX_KEY);
            b.writeFloat(f);
        });
    }

    private static Map<String, Float> values(FriendlyByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > AvatarTransfer.MAX_VALUES) throw new IllegalArgumentException("too many values");
        Map<String, Float> v = new HashMap<>();
        for (int i = 0; i < n; i++) v.put(b.readUtf(AvatarTransfer.MAX_KEY), b.readFloat());
        return AvatarTransfer.clean(v);
    }

    public static void register() {
        NetworkDirection up = NetworkDirection.PLAY_TO_SERVER, down = NetworkDirection.PLAY_TO_CLIENT;
        add(Hello.class, down, (m, b) -> {
            b.writeInt(m.maxBytes);
            b.writeInt(m.uploadPerSecond);
        }, b -> new Hello(b.readInt(), b.readInt()), (m, p) -> client(() -> () -> ClientAvatars.hello(m)));
        add(Wear.class, up, (m, b) -> {
            b.writeUtf(m.hash, 64);
            b.writeInt(m.size);
            b.writeByteArray(m.key);
            values(b, m.values);
        }, b -> new Wear(b.readUtf(64), b.readInt(), b.readByteArray(AvatarCrypt.KEY), values(b)), (m, p) -> ServerAvatars.wear(p, m));
        add(Worn.class, down, (m, b) -> {
            b.writeUUID(m.player);
            b.writeUtf(m.hash, 64);
            b.writeInt(m.size);
            b.writeByteArray(m.key);
            values(b, m.values);
        }, b -> new Worn(b.readUUID(), b.readUtf(64), b.readInt(), b.readByteArray(AvatarCrypt.KEY), values(b)), (m, p) -> client(() -> () -> ClientAvatars.worn(m)));
        add(MyValues.class, up, (m, b) -> values(b, m.values), b -> new MyValues(values(b)), (m, p) -> ServerAvatars.values(p, m.values));
        add(PlayerValues.class, down, (m, b) -> {
            b.writeUUID(m.player);
            values(b, m.values);
        }, b -> new PlayerValues(b.readUUID(), values(b)), (m, p) -> client(() -> () -> ClientAvatars.values(m)));
        add(Want.class, up, (m, b) -> b.writeUtf(m.hash, 64), b -> new Want(b.readUtf(64)), (m, p) -> ServerAvatars.want(p, m.hash));
        add(Ask.class, down, (m, b) -> b.writeUtf(m.hash, 64), b -> new Ask(b.readUtf(64)), (m, p) -> client(() -> () -> ClientAvatars.upload(m.hash)));
        add(Part.class, null, (m, b) -> {
            b.writeUtf(m.hash, 64);
            b.writeVarInt(m.index);
            b.writeByteArray(m.data);
        }, b -> new Part(b.readUtf(64), b.readVarInt(), b.readByteArray(AvatarTransfer.PART)), (m, p) -> {
            if (p != null) ServerAvatars.part(p, m);
            else client(() -> () -> ClientAvatars.part(m));
        });
        add(Got.class, null, (m, b) -> {
            b.writeUtf(m.hash, 64);
            b.writeVarInt(m.index);
        }, b -> new Got(b.readUtf(64), b.readVarInt()), (m, p) -> {
            if (p != null) ServerAvatars.got(p);
            else client(() -> ClientAvatars::got);
        });
        add(Refused.class, down, (m, b) -> b.writeUtf(m.reason, 100), b -> new Refused(b.readUtf(100)), (m, p) -> client(() -> () -> ClientAvatars.refused(m.reason)));
        add(VoiceInfo.class, down, (m, b) -> {
            b.writeBoolean(m.on);
            b.writeVarInt(m.distance);
        }, b -> new VoiceInfo(b.readBoolean(), b.readVarInt()), (m, p) -> client(() -> () -> dev.vrcavatars.client.voice.Voice.server(m.on, m.distance)));
        add(Talk.class, up, (m, b) -> b.writeByteArray(m.data), b -> new Talk(b.readByteArray(1024)), (m, p) -> ServerVoice.talk(p, m.data));
        // straight to the sound thread; waiting for the next picture would only add delay
        CHANNEL.registerMessage(id++, Heard.class, (m, b) -> {
            b.writeUUID(m.player);
            b.writeByteArray(m.data);
        }, b -> new Heard(b.readUUID(), b.readByteArray(1024)), (m, c) -> {
            client(() -> () -> dev.vrcavatars.client.voice.Voice.heard(m.player, m.data));
            c.get().setPacketHandled(true);
        }, Optional.of(down));
        add(MyVr.class, up, (m, b) -> b.writeByteArray(m.pose), b -> new MyVr(b.readByteArray(128)), (m, p) -> ServerVr.pose(p, m.pose));
        add(OtherVr.class, down, (m, b) -> {
            b.writeUUID(m.player);
            b.writeByteArray(m.pose);
        }, b -> new OtherVr(b.readUUID(), b.readByteArray(128)), (m, p) -> client(() -> () -> dev.vrcavatars.client.vr.VrMode.received(m.player, m.pose)));
    }

    public static boolean has(ServerPlayer p) {
        return CHANNEL.isRemotePresent(p.connection.connection);
    }

    public static void to(ServerPlayer p, Object m) {
        if (has(p)) CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), m);
    }

    private Network() {
    }
}
