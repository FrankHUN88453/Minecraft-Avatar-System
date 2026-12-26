package dev.vrcavatars.mirror;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Hangs on a wall like a painting and takes the largest size that fits, but shatters like glass. */
public class WallMirror extends HangingEntity implements IEntityAdditionalSpawnData {
    /** Width and height in blocks: the painting sizes, plus two tall ones for a full figure. */
    private static final int[][] SIZES = {{1, 1}, {1, 2}, {2, 1}, {2, 2}, {2, 3}, {3, 3}, {4, 2}, {4, 3}, {4, 4}};
    private int across = 1, tall = 1;

    public WallMirror(EntityType<? extends WallMirror> type, Level level) {
        super(type, level);
    }

    private WallMirror(Level level, BlockPos pos) {
        super(Mirrors.WALL.get(), level, pos);
    }

    /** As with paintings, one of the largest fitting sizes is picked at random. */
    public static Optional<WallMirror> create(Level level, BlockPos pos, Direction side) {
        WallMirror m = new WallMirror(level, pos);
        List<int[]> fit = new ArrayList<>();
        int best = 0;
        for (int[] s : SIZES) {
            m.across = s[0];
            m.tall = s[1];
            m.setDirection(side);
            if (!m.survives()) continue;
            fit.add(s);
            best = Math.max(best, s[0] * s[1]);
        }
        if (fit.isEmpty()) return Optional.empty();
        int area = best;
        fit.removeIf(s -> s[0] * s[1] < area);
        int[] s = fit.get(level.random.nextInt(fit.size()));
        m.across = s[0];
        m.tall = s[1];
        m.setDirection(side);
        return Optional.of(m);
    }

    @Override
    public int getWidth() {
        return Math.max(1, across) * 16;
    }

    @Override
    public int getHeight() {
        return Math.max(1, tall) * 16;
    }

    @Override
    public void dropItem(Entity by) {
        // the block-breaking event brings both the glass sound and the splinters
        int glass = Block.getId(Blocks.GLASS.defaultBlockState());
        Direction right = direction.getCounterClockWise();
        for (int x = 0; x < across; x++) for (int y = 0; y < tall; y++) {
            Vec3 p = position().add(right.getStepX() * (x + 0.5 - across / 2.0), y + 0.5 - tall / 2.0, right.getStepZ() * (x + 0.5 - across / 2.0));
            level().levelEvent(2001, BlockPos.containing(p.x, p.y, p.z), glass);
        }
        if (!level().getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS) || (by instanceof Player p && p.getAbilities().instabuild)) return;
        spawnAtLocation(getPickResult());
    }

    @Override
    public void playPlacementSound() {
        playSound(SoundEvents.GLASS_PLACE, 1, 1);
    }

    @Override
    public ItemStack getPickResult() {
        return new ItemStack(Mirrors.WALL_ITEM.get());
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        t.putByte("facing", (byte) direction.get2DDataValue());
        t.putByte("Across", (byte) across);
        t.putByte("Tall", (byte) tall);
        super.addAdditionalSaveData(t);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        across = Mth.clamp(t.getByte("Across"), 1, 4);
        tall = Mth.clamp(t.getByte("Tall"), 1, 4);
        direction = Direction.from2DDataValue(t.getByte("facing"));
        super.readAdditionalSaveData(t);
        setDirection(direction);
    }

    @Override
    public void moveTo(double x, double y, double z, float yaw, float pitch) {
        setPos(x, y, z);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        setPos(x, y, z);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public void writeSpawnData(FriendlyByteBuf b) {
        b.writeBlockPos(pos);
        b.writeByte(direction.get2DDataValue());
        b.writeByte(across);
        b.writeByte(tall);
    }

    @Override
    public void readSpawnData(FriendlyByteBuf b) {
        pos = b.readBlockPos();
        Direction d = Direction.from2DDataValue(b.readByte());
        across = Mth.clamp(b.readByte(), 1, 4);
        tall = Mth.clamp(b.readByte(), 1, 4);
        setDirection(d);
    }
}
