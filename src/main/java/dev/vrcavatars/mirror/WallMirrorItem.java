package dev.vrcavatars.mirror;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

/** Places a {@link WallMirror} the way a painting is placed. */
public class WallMirrorItem extends Item {
    public WallMirrorItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResult useOn(UseOnContext c) {
        Direction side = c.getClickedFace();
        BlockPos at = c.getClickedPos().relative(side);
        Player player = c.getPlayer();
        ItemStack stack = c.getItemInHand();
        Level level = c.getLevel();
        if (side.getAxis().isVertical() || level.isOutsideBuildHeight(at) || (player != null && !player.mayUseItemAt(at, side, stack))) return InteractionResult.FAIL;
        WallMirror m = WallMirror.create(level, at, side).orElse(null);
        if (m == null) return InteractionResult.CONSUME;
        if (!level.isClientSide) {
            m.playPlacementSound();
            level.gameEvent(player, GameEvent.ENTITY_PLACE, m.position());
            level.addFreshEntity(m);
        }
        stack.shrink(1);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
