package dev.vrcavatars.mirror;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** A glass pane that reflects. Connects and breaks like the vanilla one. */
public class MirrorPaneBlock extends IronBarsBlock implements EntityBlock {
    public MirrorPaneBlock(Properties p) {
        super(p);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Entity(pos, state);
    }

    /** Holds no data; it only gives the pane a renderer. */
    public static class Entity extends BlockEntity {
        public Entity(BlockPos pos, BlockState state) {
            super(Mirrors.PANE_ENTITY.get(), pos, state);
        }
    }
}
