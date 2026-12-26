package dev.vrcavatars.client.vr;

import net.minecraft.client.renderer.item.ClampedItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.item.ItemPropertyFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraftforge.registries.ForgeRegistries;

/** Shows a bow as far drawn as the player in VR has it; Minecraft itself only knows about players holding down a button. */
public final class VrBow {
    private static float pull = -1;
    private static boolean ready;

    public static boolean is(ItemStack s) {
        return s.getUseAnimation() == UseAnim.BOW;
    }

    /** From now on bows look drawn this far; a negative value ends that. */
    public static void drawn(float amount) {
        if (!ready) {
            ready = true;
            for (Item i : ForgeRegistries.ITEMS) if (i instanceof BowItem) {
                wrap(i, "pulling", true);
                wrap(i, "pull", false);
            }
        }
        pull = amount;
    }

    private static void wrap(Item item, String name, boolean whether) {
        ResourceLocation id = new ResourceLocation(name);
        ItemPropertyFunction before = ItemProperties.getProperty(item, id);
        if (before == null) return;
        ClampedItemPropertyFunction f = (stack, level, entity, seed) -> pull >= 0 ? whether ? 1 : pull : before.call(stack, level, entity, seed);
        ItemProperties.register(item, id, f);
    }

    private VrBow() {
    }
}
