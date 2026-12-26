package dev.vrcavatars.mirror;

import dev.vrcavatars.VrcAvatars;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Registration of the two mirrors. */
public final class Mirrors {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, VrcAvatars.ID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, VrcAvatars.ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, VrcAvatars.ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, VrcAvatars.ID);

    public static final RegistryObject<Block> PANE = BLOCKS.register("mirror_pane", () -> new MirrorPaneBlock(BlockBehaviour.Properties.copy(Blocks.GLASS_PANE)));
    public static final RegistryObject<Item> PANE_ITEM = ITEMS.register("mirror_pane", () -> new BlockItem(PANE.get(), new Item.Properties()));
    @SuppressWarnings("DataFlowIssue")
    public static final RegistryObject<BlockEntityType<MirrorPaneBlock.Entity>> PANE_ENTITY = BLOCK_ENTITIES.register("mirror_pane", () -> BlockEntityType.Builder.of(MirrorPaneBlock.Entity::new, PANE.get()).build(null));
    public static final RegistryObject<EntityType<WallMirror>> WALL = ENTITIES.register("wall_mirror", () -> EntityType.Builder.<WallMirror>of(WallMirror::new, MobCategory.MISC).sized(0.5f, 0.5f)
            .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).setShouldReceiveVelocityUpdates(false).setCustomClientFactory((p, l) -> new WallMirror(Mirrors.WALL.get(), l)).build("wall_mirror"));
    public static final RegistryObject<Item> WALL_ITEM = ITEMS.register("wall_mirror", () -> new WallMirrorItem(new Item.Properties()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        ENTITIES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS || e.getTabKey() == CreativeModeTabs.COLORED_BLOCKS) {
                e.accept(PANE_ITEM);
                if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) e.accept(WALL_ITEM);
            }
        });
    }

    private Mirrors() {
    }
}
